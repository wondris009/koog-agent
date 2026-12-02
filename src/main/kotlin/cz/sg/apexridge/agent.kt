package cz.sg.apexridge

import ai.koog.agents.core.agent.AIAgent
import ai.koog.agents.core.agent.config.AIAgentConfig
import ai.koog.agents.core.dsl.builder.strategy
import ai.koog.agents.core.dsl.extension.nodeDoNothing
import ai.koog.agents.core.dsl.extension.nodeExecuteTools
import ai.koog.agents.core.dsl.extension.nodeLLMRequest
import ai.koog.agents.core.dsl.extension.nodeLLMSendToolResults
import ai.koog.agents.core.dsl.extension.onTextMessage
import ai.koog.agents.core.dsl.extension.onToolCalls
import ai.koog.agents.core.tools.ToolDescriptor
import ai.koog.agents.core.tools.ToolRegistry
import ai.koog.agents.ext.tool.file.ListDirectoryTool
import ai.koog.agents.ext.tool.file.ReadFileTool
import ai.koog.prompt.Prompt
import ai.koog.prompt.dsl.ModerationResult
import ai.koog.prompt.dsl.prompt
import ai.koog.prompt.executor.clients.LLMClientException
import ai.koog.prompt.executor.model.PromptExecutor
import ai.koog.prompt.llm.LLModel
import ai.koog.prompt.message.LLMChoice
import ai.koog.prompt.message.Message
import ai.koog.prompt.streaming.StreamFrame
import ai.koog.rag.base.files.JVMFileSystemProvider
import cz.sg.apexridge.model.AnthropicProviderConfig
import cz.sg.apexridge.model.GoogleProviderConfig
import cz.sg.apexridge.model.LlmProviderConfig
import cz.sg.apexridge.model.ModelTier
import cz.sg.apexridge.tools.ImageGenerationTools
import cz.sg.apexridge.tools.MarketingTools
import cz.sg.apexridge.tools.SkillScriptTools
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll

internal fun isHighLoadError(error: Throwable): Boolean {
    var current: Throwable? = error
    while (current != null) {
        val message = current.message.orEmpty()
        if (current is LLMClientException || current.javaClass.simpleName == "KoogHttpClientException") {
            if (
                message.contains("Status code: 503") ||
                message.contains("Status code: 529") ||
                message.contains("\"code\": 503") ||
                message.contains("\"status\": \"UNAVAILABLE\"") ||
                message.contains("\"type\": \"overloaded_error\"") ||
                message.contains("high demand", ignoreCase = true) ||
                message.contains("overloaded", ignoreCase = true)
            ) {
                return true
            }
        }
        current = current.cause
    }
    return false
}

internal class HighLoadFallbackPromptExecutor(
    private val delegate: PromptExecutor,
    private val primaryModel: LLModel,
    private val fallbackModel: LLModel,
) : PromptExecutor() {
    private val logger = KotlinLogging.logger {}

    private fun shouldFallback(model: LLModel, error: Throwable): Boolean =
        error !is CancellationException && model == primaryModel && isHighLoadError(error)

    private fun logFallback() {
        logger.warn { "Model '${primaryModel.id}' is experiencing high load, falling back to '${fallbackModel.id}'" }
    }

    private inline fun <T> withFallback(model: LLModel, block: (LLModel) -> T): T {
        return try {
            block(model)
        } catch (e: Exception) {
            if (shouldFallback(model, e)) {
                logFallback()
                block(fallbackModel)
            } else {
                throw e
            }
        }
    }

    override suspend fun execute(
        prompt: Prompt,
        model: LLModel,
        tools: List<ToolDescriptor>
    ): Message.Assistant = withFallback(model) {
        delegate.execute(prompt, it, tools)
    }

    override suspend fun executeMultipleChoices(
        prompt: Prompt,
        model: LLModel,
        tools: List<ToolDescriptor>
    ): LLMChoice = withFallback(model) {
        delegate.executeMultipleChoices(prompt, it, tools)
    }

    override fun executeStreaming(
        prompt: Prompt,
        model: LLModel,
        tools: List<ToolDescriptor>
    ): Flow<StreamFrame> {
        return delegate.executeStreaming(prompt, model, tools).catch { e ->
            if (shouldFallback(model, e)) {
                logFallback()
                emitAll(delegate.executeStreaming(prompt, fallbackModel, tools))
            } else {
                throw e
            }
        }
    }

    override suspend fun moderate(prompt: Prompt, model: LLModel): ModerationResult =
        withFallback(model) {
            delegate.moderate(prompt, it)
        }

    override fun close() {
        delegate.close()
    }
}

private fun resolvePromptExecutor(
    providerConfig: LlmProviderConfig,
    selectedModel: LLModel,
    fallbackOnHighLoad: Boolean,
    apiKey: String,
    promptExecutor: PromptExecutor?,
): PromptExecutor = promptExecutor ?: run {
    val baseExecutor = providerConfig.createExecutor(apiKey)
    if (fallbackOnHighLoad && selectedModel != providerConfig.cheapModel) {
        HighLoadFallbackPromptExecutor(
            delegate = baseExecutor,
            primaryModel = selectedModel,
            fallbackModel = providerConfig.cheapModel,
        )
    } else {
        baseExecutor
    }
}

fun createProductImageAgent(
    imageTools: ImageGenerationTools,
    providerConfig: LlmProviderConfig = AnthropicProviderConfig(),
    modelTier: ModelTier = ModelTier.CHEAP,
    fallbackOnHighLoad: Boolean = true,
    apiKey: String = providerConfig.apiKey(),
    promptExecutor: PromptExecutor? = null,
): AIAgent<String, String> {
    val selectedModel = providerConfig.modelFor(modelTier)
    val resolvedExecutor = resolvePromptExecutor(
        providerConfig = providerConfig,
        selectedModel = selectedModel,
        fallbackOnHighLoad = fallbackOnHighLoad,
        apiKey = apiKey,
        promptExecutor = promptExecutor,
    )

    val toolRegistry = ToolRegistry {
        tools(imageTools.asTools())
    }

    val systemPrompt = """
        Jsi specialista na produktovou grafiku a technické ilustrace značky ApexRidge Gear.
        Tvým úkolem je pro zadaný horolezecký produkt vygenerovat přes nástroj 'generateProductImage' přesně 2 vektorové SVG obrázky pomocí Anthropic Claude:
        1. Malý úvodní obrázek (imageType=SMALL, název '<sku>-small.svg'): čistý, minimalistický produktový náhled na neutrálním světlém pozadí, vhodný na úplný začátek Markdown dokumentu.
        2. Větší detailní obrázek (imageType=DETAIL, název '<sku>-detail.svg'): vysoce detailní technická vektorová ilustrace produktu v autentickém horském prostředí se zaměřením na materiály, zpracování a konstrukční detaily.
        Pro oba obrázky napiš přesný a bohatý anglický vizuální prompt vycházející ze specifikace produktu.
        Nevypisuj žádnou textovou odpověď, dokud oba obrázky úspěšně neuložíš. Po uložení vrať stručný přehled obou relativních cest ('images/<sku>-small.svg' a 'images/<sku>-detail.svg').
    """.trimIndent()

    return AIAgent(
        promptExecutor = resolvedExecutor,
        agentConfig = AIAgentConfig(
            prompt = prompt(
                id = "product-image-agent",
                params = providerConfig.createPromptParams(),
            ) {
                system(systemPrompt)
            },
            model = selectedModel,
            maxAgentIterations = 12,
        ),
        toolRegistry = toolRegistry,
    )
}

fun createMarketingAgent(
    tools: MarketingTools,
    providerConfig: LlmProviderConfig = GoogleProviderConfig(),
    modelTier: ModelTier = ModelTier.EXPENSIVE,
    fallbackOnHighLoad: Boolean = true,
    apiKey: String = providerConfig.apiKey(),
    promptExecutor: PromptExecutor? = null,
    skillsPrompt: String = "",
    skillScriptTools: SkillScriptTools? = null,
    includeImages: Boolean = true,
    mcpToolRegistry: ToolRegistry? = null,
): AIAgent<String, String> {
    val selectedModel = providerConfig.modelFor(modelTier)
    val resolvedExecutor = resolvePromptExecutor(
        providerConfig = providerConfig,
        selectedModel = selectedModel,
        fallbackOnHighLoad = fallbackOnHighLoad,
        apiKey = apiKey,
        promptExecutor = promptExecutor,
    )

    val baseToolRegistry = ToolRegistry {
        tools(tools.asTools())
        if (skillsPrompt.isNotBlank()) {
            tool(ListDirectoryTool(JVMFileSystemProvider.ReadOnly))
            tool(ReadFileTool(JVMFileSystemProvider.ReadOnly))
        }
        if (skillScriptTools != null) {
            tools(skillScriptTools.asTools())
        }
    }
    val toolRegistry = if (mcpToolRegistry != null) baseToolRegistry + mcpToolRegistry else baseToolRegistry

    val imageInstructions = if (includeImages) {
        """
        3. Do Markdown dokumentu povinně vložit 2 vygenerované obrázky ze složky 'images/':
           - malý úvodní obrázek hned na začátek dokumentu pod hlavní nadpis (`![...](images/<sku>-small.svg)`),
           - větší detailní obrázek do sekce e-shop popisku nebo samostatné vizuální sekce (`![...](images/<sku>-detail.svg)`).
        """.trimIndent()
    } else {
        "3. Generování obrázků je vypnuté — do Markdown dokumentu nevkládej žádné obrázky ani odkazy do složky 'images/'."
    }

    val mcpInstructions = if (mcpToolRegistry != null && mcpToolRegistry.tools.isNotEmpty()) {
        """
        1b. Pokud máš k dispozici MCP databázové nástroje (např. 'get_product_inventory', 'get_product_reviews'), povinně je zavolej pro získání aktuální ceny, skladové dostupnosti a ověřených zákaznických recenzí a zapracuj je do e-shop popisku i příspěvků.
        """.trimIndent()
    } else {
        ""
    }

    val baseSystemPrompt = """
        Jsi marketingový specialista značky ApexRidge Gear.
        Tvým úkolem je pro zadaný horolezecký produkt:
        1. Zjistit pravidla komunikace pomocí nástroje 'getPricingGuidelines'.
        ${if (mcpInstructions.isNotBlank()) "$mcpInstructions\n        " else ""}2. Napsat produktový popisek na e-shop a 3 příspěvky na sociální sítě.
        $imageInstructions
        4. Výsledek povinně uložit přes nástroj 'saveMarketingAsset' pod názvem '<sku>-kampan.md' s neprázdným parametrem 'content'.
        5. Nevypisuj žádnou textovou odpověď ani průběžné poznámky, dokud nástroj 'saveMarketingAsset' úspěšně neuloží soubor. Krátké potvrzení vrať až po uložení.
    """.trimIndent()

    val fullSystemPrompt = if (skillsPrompt.isNotBlank()) {
        """
        $baseSystemPrompt

        Máš k dispozici následující dovednosti (skills). Než začneš psát kampaň, projdi si relevantní skill pomocí nástrojů pro čtení souborů (__list_directory__, __read_file__) a řiď se jeho pokyny i následnou validací:

        $skillsPrompt
        """.trimIndent()
    } else {
        baseSystemPrompt
    }

    println("")
    logger.info { "Skill prompt jez je soucasti system promptu: $skillsPrompt" }
    println("")
    logger.info { "Full system prompt: $fullSystemPrompt" }
    println("")

    val reminderPrompt =
        "Soubor kampaně ještě nebyl uložen přes nástroj 'saveMarketingAsset'. " +
            "Nevypisuj průběžné poznámky jako finální odpověď — pokračuj rovnou voláním nástrojů " +
            "(přečti skill přes '__read_file__', sestav kampaň, ulož ji přes 'saveMarketingAsset' a případně ověř přes 'executeSkillScript')."

    val marketingStrategy = strategy<String, String>("marketing-agent") {
        val nodeSendInput by nodeLLMRequest()
        val nodeExecuteTool by nodeExecuteTools()
        val nodeSendToolResult by nodeLLMSendToolResults()
        val nodeCheckSaved by nodeDoNothing<String>()

        edge(nodeStart forwardTo nodeSendInput)

        edge(nodeSendInput forwardTo nodeExecuteTool onToolCalls { true })
        edge(nodeSendInput forwardTo nodeCheckSaved onTextMessage { true })

        edge(nodeExecuteTool forwardTo nodeSendToolResult)

        edge(nodeSendToolResult forwardTo nodeExecuteTool onToolCalls { true })
        edge(nodeSendToolResult forwardTo nodeCheckSaved onTextMessage { true })

        edge(nodeCheckSaved forwardTo nodeFinish onCondition { tools.hasSavedAsset() })
        edge(
            nodeCheckSaved forwardTo nodeSendInput
                onCondition { !tools.hasSavedAsset() }
                transformed { reminderPrompt }
        )
    }

    return AIAgent(
        promptExecutor = resolvedExecutor,
        agentConfig = AIAgentConfig(
            prompt = prompt(
                id = "marketing-agent",
                params = providerConfig.createPromptParams(),
            ) {
                system(fullSystemPrompt)
            },
            model = selectedModel,
            maxAgentIterations = 20 // Důležitá pojistka proti zacyklení a vyčerpání kreditu!
        ),
        strategy = marketingStrategy,
        toolRegistry = toolRegistry
    )
}

private val logger = KotlinLogging.logger {}
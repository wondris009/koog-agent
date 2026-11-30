package cz.sg.cz.sg.apexridge

import ai.koog.agents.core.agent.AIAgent
import ai.koog.agents.core.agent.config.AIAgentConfig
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
import cz.sg.cz.sg.apexridge.tools.MarketingTools
import cz.sg.cz.sg.apexridge.tools.SkillScriptTools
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

fun createMarketingAgent(
    tools: MarketingTools,
    providerConfig: LlmProviderConfig = GoogleProviderConfig(),
    modelTier: ModelTier = ModelTier.EXPENSIVE,
    fallbackOnHighLoad: Boolean = true,
    apiKey: String = providerConfig.apiKey(),
    promptExecutor: PromptExecutor? = null,
    skillsPrompt: String = "",
    skillScriptTools: SkillScriptTools? = null,
): AIAgent<String, String> {
    val selectedModel = providerConfig.modelFor(modelTier)
    val resolvedExecutor = promptExecutor ?: run {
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

    val toolRegistry = ToolRegistry {
        tools(tools.asTools())
        if (skillsPrompt.isNotBlank()) {
            tool(ListDirectoryTool(JVMFileSystemProvider.ReadOnly))
            tool(ReadFileTool(JVMFileSystemProvider.ReadOnly))
        }
        if (skillScriptTools != null) {
            tools(skillScriptTools.asTools())
        }
    }

    val baseSystemPrompt = """
        Jsi marketingový specialista značky ApexRidge Gear.
        Tvým úkolem je pro zadaný horolezecký produkt:
        1. Zjistit pravidla komunikace pomocí nástroje 'getPricingGuidelines'.
        2. Napsat produktový popisek na e-shop a 3 příspěvky na sociální sítě.
        3. Výsledek povinně uložit přes nástroj 'saveMarketingAsset' pod názvem '<sku>-kampan.md' s neprázdným parametrem 'content'.
        4. Nevypisuj žádnou textovou odpověď ani průběžné poznámky, dokud nástroj 'saveMarketingAsset' úspěšně neuloží soubor. Krátké potvrzení vrať až po uložení.
    """.trimIndent()

    val fullSystemPrompt = if (skillsPrompt.isNotBlank()) {
        """
        $baseSystemPrompt

        Máš k dispozici následující dovednosti (skills). Než začneš psát kampaň, projdi si relevantní skill pomocí nástrojů pro čtení souborů (ListDirectoryTool, ReadFileTool) a řiď se jeho pokyny i následnou validací:

        $skillsPrompt
        """.trimIndent()
    } else {
        baseSystemPrompt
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
        toolRegistry = toolRegistry
    )
}

package cz.sg.apexridge

import ai.koog.prompt.llm.LLModel
import ai.koog.rag.base.files.JVMFileSystemProvider
import ai.koog.skills.discovery.discoverSkills
import ai.koog.skills.prompt.SkillsPromptFormat
import ai.koog.skills.prompt.generateSkillsPrompt
import cz.sg.apexridge.mcp.DEFAULT_MCP_SSE_URL
import cz.sg.apexridge.mcp.connectMcpSse
import cz.sg.apexridge.model.AnthropicProviderConfig
import cz.sg.apexridge.model.HardwareType.OBLECENI
import cz.sg.apexridge.model.LlmProviderConfig
import cz.sg.apexridge.model.ModelTier
import cz.sg.apexridge.model.ProductBrief
import cz.sg.apexridge.tools.ImageGenerationTools
import cz.sg.apexridge.tools.MarketingTools
import cz.sg.apexridge.tools.SkillScriptTools
import cz.sg.common.toTimestampString
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File
import kotlin.system.measureTimeMillis

private val logger = KotlinLogging.logger {}

suspend fun loadSkillsPrompt(skillsDir: File = File("./skills")): String {
    val canonicalSkillsDir = skillsDir.canonicalFile
    if (!canonicalSkillsDir.isDirectory) {
        logger.warn { "Adresář se skills neexistuje: ${canonicalSkillsDir.absolutePath}" }
        return ""
    }
    val discoveredSkills = discoverSkills(
        fs = JVMFileSystemProvider.ReadOnly,
        directoriesToSearch = listOf(canonicalSkillsDir.absolutePath),
    )
    if (discoveredSkills.isEmpty()) {
        logger.warn { "V adresáři ${canonicalSkillsDir.absolutePath} nebyly nalezeny žádné skills." }
        return ""
    }
    logger.info { "Načteno ${discoveredSkills.size} skills: ${discoveredSkills.joinToString { it.name }}" }
    return generateSkillsPrompt(discoveredSkills, SkillsPromptFormat.XML)
}

suspend fun runParallelCampaign(
    products: List<ProductBrief>,
    maxConcurrency: Int = 10,
    providerConfig: LlmProviderConfig = AnthropicProviderConfig(),
    modelTier: ModelTier = ModelTier.CHEAP,
    fallbackOnHighLoad: Boolean = true,
    skillsDir: File = File("./skills"),
    outputDir: File = File("./campaign_outputs"),
    generateImages: Boolean = true,
    imageProviderConfig: LlmProviderConfig = AnthropicProviderConfig(),
    imageModel: LLModel = imageProviderConfig.cheapModel,
    mcpSseUrl: String? = System.getenv("MCP_SSE_URL")?.takeIf { it.isNotBlank() } ?: DEFAULT_MCP_SSE_URL,
) = coroutineScope {
    val apiKey = providerConfig.apiKey()
    val imageApiKey = if (generateImages) imageProviderConfig.apiKey() else ""
    val canonicalSkillsDir = skillsDir.canonicalFile
    val skillsPrompt = loadSkillsPrompt(canonicalSkillsDir)
    val mcpConnection = mcpSseUrl?.let { connectMcpSse(it) }

    // Řízení paralelismu (rate-limit ochrana)
    val semaphore = Semaphore(maxConcurrency)

    try {
        val jobs = products.map { product ->
            async(Dispatchers.IO) {
                semaphore.withPermit {
                    logger.info { "[START] Zpracovávám ${product.sku} - ${product.name}" }
                    try {
                        val safeProductDirName = File(product.sku).name
                        val productOutputDir = File(outputDir, safeProductDirName).apply { mkdirs() }

                        if (generateImages) {
                            val productImagesDir = File(productOutputDir, "images").apply { mkdirs() }

                            val imageTools = ImageGenerationTools(
                                imagesDir = productImagesDir,
                                imageModel = imageModel,
                                promptExecutorFactory = { imageProviderConfig.createExecutor(imageApiKey) },
                            )
                            val imageAgent = createProductImageAgent(
                                imageTools = imageTools,
                                providerConfig = imageProviderConfig,
                                modelTier = ModelTier.CHEAP,
                                fallbackOnHighLoad = fallbackOnHighLoad,
                                apiKey = imageApiKey,
                            )

                            val imagePrompt = """
                            Vygeneruj 2 produktové obrázky pro produkt:
                            SKU: ${product.sku}
                            Název: ${product.name}
                            Kategorie: ${product.category}
                            Specifikace: ${product.specs}
                            
                            Ulož je jako '${product.sku}-small.svg' (imageType=SMALL) a '${product.sku}-detail.svg' (imageType=DETAIL).
                        """.trimIndent()

                            val imageResult = imageAgent.run(imagePrompt)
                            logger.info { "[OBRÁZKY HOTOVY] ${product.sku}: $imageResult" }
                        } else {
                            logger.info { "[OBRÁZKY PŘESKOČENY] ${product.sku}: generování obrázků je vypnuté." }
                        }

                        val tools = MarketingTools(productOutputDir)
                        val skillScriptTools = if (skillsPrompt.isNotBlank()) {
                            SkillScriptTools(
                                skillsRootDir = canonicalSkillsDir,
                                outputDir = productOutputDir,
                                includeImages = generateImages,
                            )
                        } else {
                            null
                        }

                        // Každý úkol má čistý stav agenta
                        val agent = createMarketingAgent(
                            tools = tools,
                            providerConfig = providerConfig,
                            modelTier = modelTier,
                            fallbackOnHighLoad = fallbackOnHighLoad,
                            apiKey = apiKey,
                            skillsPrompt = skillsPrompt,
                            skillScriptTools = skillScriptTools,
                            includeImages = generateImages,
                            mcpToolRegistry = mcpConnection?.toolRegistry,
                        )

                        logger.info { "" }

                        val prompt = buildString {
                            appendLine("Vytvoř kampaň pro produkt:")
                            appendLine("SKU: ${product.sku}")
                            appendLine("Název: ${product.name}")
                            appendLine("Kategorie: ${product.category}")
                            appendLine("Specifikace: ${product.specs}")
                            if (generateImages) {
                                appendLine()
                                appendLine("Vygenerované obrázky (relativní cesty v adresáři produktu):")
                                appendLine("- Malý úvodní obrázek (na začátek MD souboru): images/${product.sku}-small.svg")
                                appendLine("- Detailní obrázek (větší s vyššími detaily): images/${product.sku}-detail.svg")
                            }
                        }.trim()

                        logger.info { "prompt: $prompt" }
                        logger.info { "" }

                        val result = agent.run(prompt)
                        logger.info { "[HOTOVO] ${product.sku}: $result" }
                    } catch (e: Exception) {
                        logger.error(e) { "[ERROR] ${product.sku}: ${e.message}" }
                    }
                }
            }
        }
        jobs.awaitAll()
    } finally {
        mcpConnection?.close()
    }
}

fun main(): Unit = runBlocking {
    val catalog = listOf(
        ProductBrief("AR-001", "Bunda Summit Pro 3L", OBLECENI, "Gore-Tex Pro, 420g, vodní sloupec 28 000 mm"),
//        ProductBrief("AR-002", "Cepín NorthFace Carbon", HARDWARE, "Karbonové topůrko, ocelový hrot T-rated, 290g"),
//        ProductBrief("AR-003", "Lano Glacier Dry 9.2mm", LANA, "Trojitá impregnace UIAA Dry, 60m, pádový faktor 1.77"),
    )

    val generateImages = false

    logger.info { "Zacinam vytvaret marketingovou strategii (generateImages=$generateImages)" }
    val formattedTime = measureTimeMillis {
        runParallelCampaign(
            products = catalog,
            generateImages = generateImages,
        )
    }
    logger.info { "Strategie hotova za ${formattedTime.toTimestampString()}" }
}

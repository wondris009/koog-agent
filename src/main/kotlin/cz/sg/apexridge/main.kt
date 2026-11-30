package cz.sg.cz.sg.apexridge

import cz.sg.cz.sg.apexridge.model.HardwareType.*
import cz.sg.cz.sg.apexridge.model.ProductBrief
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File

private val logger = KotlinLogging.logger {}

suspend fun runParallelCampaign(
    products: List<ProductBrief>,
    maxConcurrency: Int = 10,
    providerConfig: LlmProviderConfig = AnthropicProviderConfig(),
    modelTier: ModelTier = ModelTier.CHEAP,
    fallbackOnHighLoad: Boolean = true,
) = coroutineScope {
    val apiKey = providerConfig.apiKey()
    val outputDir = File("./campaign_outputs")
    val tools = MarketingTools(outputDir)

    // Řízení paralelismu (rate-limit ochrana)
    val semaphore = Semaphore(maxConcurrency)

    val jobs = products.map { product ->
        async(Dispatchers.IO) {
            semaphore.withPermit {
                logger.info { "[START] Zpracovávám ${product.sku} - ${product.name}" }
                try {
                    // Každý úkol má čistý stav agenta
                    val agent = createMarketingAgent(
                        tools = tools,
                        providerConfig = providerConfig,
                        modelTier = modelTier,
                        fallbackOnHighLoad = fallbackOnHighLoad,
                        apiKey = apiKey,
                    )

                    val prompt = """
                        Vytvoř kampaň pro produkt:
                        SKU: ${product.sku}
                        Název: ${product.name}
                        Kategorie: ${product.category}
                        Specifikace: ${product.specs}
                    """.trimIndent()

                    val result = agent.run(prompt)
                    logger.info { "[HOTOVO] ${product.sku}: $result" }
                } catch (e: Exception) {
                    logger.error(e) { "[ERROR] ${product.sku}: ${e.message}" }
                }
            }
        }
    }

    // Počkáme na dokončení všech paralelních agentů
    jobs.awaitAll()
}

fun main(): Unit = runBlocking {
    val catalog = listOf(
        ProductBrief("AR-001", "Bunda Summit Pro 3L", OBLECENI, "Gore-Tex Pro, 420g, vodní sloupec 28 000 mm"),
        ProductBrief("AR-002", "Cepín NorthFace Carbon", HARDWARE, "Karbonové topůrko, ocelový hrot T-rated, 290g"),
        ProductBrief("AR-003", "Lano Glacier Dry 9.2mm", LANA, "Trojitá impregnace UIAA Dry, 60m, pádový faktor 1.77"),
        // ... zde může být 100+ dalších položek z databáze
    )

    runParallelCampaign(products = catalog)
}

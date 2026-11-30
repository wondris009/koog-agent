package cz.sg.cz.sg.apexridge

import ai.koog.agents.core.agent.AIAgent
import ai.koog.agents.core.tools.ToolRegistry
import ai.koog.prompt.executor.clients.anthropic.AnthropicModels
import ai.koog.prompt.executor.llms.all.simpleAnthropicExecutor

data class ProductBrief(
    val sku: String,
    val name: String,
    val category: String,
    val specs: String
)

fun createMarketingAgent(
    apiKey: String,
    tools: MarketingTools
): AIAgent<String, String> {
    val toolRegistry = ToolRegistry {
        tools(tools.asTools())
    }

    return AIAgent(
        promptExecutor = simpleAnthropicExecutor(apiKey),
        llmModel = AnthropicModels.Opus_5,
        systemPrompt = """
            Jsi marketingový specialista značky ApexRidge Gear.
            Tvým úkolem je pro zadaný horolezecký produkt:
            1. Zjistit pravidla komunikace pomocí nástroje 'getPricingGuidelines'.
            2. Napsat produktový popisek na e-shop a 3 příspěvky na sociální sítě.
            3. Výsledek povinně uložit přes nástroj 'saveMarketingAsset' pod názvem '<sku>-kampan.md'.
            4. Po uložení vrátit krátké potvrzení.
        """.trimIndent(),
        toolRegistry = toolRegistry,
        maxIterations = 3 // Důležitá pojistka proti zacyklení a vyčerpání kreditu!
    )
}

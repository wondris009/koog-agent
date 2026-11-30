package cz.sg.cz.sg.apexridge

import ai.koog.agents.core.agent.AIAgent
import ai.koog.agents.core.agent.config.AIAgentConfig
import ai.koog.agents.core.tools.ToolRegistry
import ai.koog.prompt.dsl.prompt
import ai.koog.prompt.executor.clients.google.GoogleModels
import ai.koog.prompt.executor.clients.google.GoogleParams
import ai.koog.prompt.executor.clients.google.models.GoogleThinkingConfig
import ai.koog.prompt.executor.llms.all.simpleGoogleAIExecutor
import ai.koog.prompt.llm.LLMProvider
import ai.koog.prompt.llm.LLModel

private val Gemini4Hydrogen = LLModel(
    provider = LLMProvider.Google,
    id = "gemini-4-hydrogen",
    capabilities = GoogleModels.Gemini3_7Flash.capabilities,
    contextLength = 1_048_576,
    maxOutputTokens = 65_536,
)

fun createMarketingAgent(
    apiKey: String,
    tools: MarketingTools
): AIAgent<String, String> {
    val toolRegistry = ToolRegistry {
        tools(tools.asTools())
    }

    return AIAgent(
        promptExecutor = simpleGoogleAIExecutor(apiKey),
        agentConfig = AIAgentConfig(
            prompt = prompt(
                id = "marketing-agent",
                params = GoogleParams(
                    maxTokens = 8192,
                    // Koog 1.3.0-beta GoogleThinkingLevel only defines LOW and HIGH; use thinkingBudget for medium effort.
                    thinkingConfig = GoogleThinkingConfig(thinkingBudget = 8192)
                )
            ) {
                system(
                    """
                    Jsi marketingový specialista značky ApexRidge Gear.
                    Tvým úkolem je pro zadaný horolezecký produkt:
                    1. Zjistit pravidla komunikace pomocí nástroje 'getPricingGuidelines'.
                    2. Napsat produktový popisek na e-shop a 3 příspěvky na sociální sítě.
                    3. Výsledek povinně uložit přes nástroj 'saveMarketingAsset' pod názvem '<sku>-kampan.md' s neprázdným parametrem 'content'.
                    4. Nevypisuj žádnou textovou odpověď ani průběžné poznámky, dokud nástroj 'saveMarketingAsset' úspěšně neuloží soubor. Krátké potvrzení vrať až po uložení.
                    """.trimIndent()
                )
            },
            model = Gemini4Hydrogen,
            maxAgentIterations = 15 // Důležitá pojistka proti zacyklení a vyčerpání kreditu!
        ),
        toolRegistry = toolRegistry
    )
}

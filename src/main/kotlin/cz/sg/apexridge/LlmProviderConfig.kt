package cz.sg.cz.sg.apexridge

import ai.koog.prompt.executor.clients.anthropic.AnthropicModels
import ai.koog.prompt.executor.clients.anthropic.AnthropicParams
import ai.koog.prompt.executor.clients.google.GoogleModels
import ai.koog.prompt.executor.clients.google.GoogleParams
import ai.koog.prompt.executor.clients.google.models.GoogleThinkingConfig
import ai.koog.prompt.executor.llms.all.simpleAnthropicExecutor
import ai.koog.prompt.executor.llms.all.simpleGoogleAIExecutor
import ai.koog.prompt.executor.model.PromptExecutor
import ai.koog.prompt.llm.LLMProvider
import ai.koog.prompt.llm.LLModel
import ai.koog.prompt.params.LLMParams
import cz.sg.cz.sg.common.getClaudeApiKey
import cz.sg.cz.sg.common.getGoogleApiKey

enum class ModelTier {
    EXPENSIVE,
    CHEAP,
}

val Gemini4Hydrogen = LLModel(
    provider = LLMProvider.Google,
    id = "gemini-4-hydrogen",
    capabilities = GoogleModels.Gemini3_7Flash.capabilities,
    contextLength = 1_048_576,
    maxOutputTokens = 65_536,
)

sealed interface LlmProviderConfig {
    val expensiveModel: LLModel
    val cheapModel: LLModel

    fun modelFor(tier: ModelTier): LLModel = when (tier) {
        ModelTier.EXPENSIVE -> expensiveModel
        ModelTier.CHEAP -> cheapModel
    }

    fun apiKey(): String
    fun createExecutor(apiKey: String): PromptExecutor
    fun createPromptParams(): LLMParams
}

data class GoogleProviderConfig(
    override val expensiveModel: LLModel = Gemini4Hydrogen,
    override val cheapModel: LLModel = GoogleModels.Gemini3_6Flash,
    private val maxTokens: Int = 8192,
    // Koog 1.3.0-beta GoogleThinkingLevel only defines LOW and HIGH; use thinkingBudget for medium effort.
    private val thinkingBudget: Int = 8192,
) : LlmProviderConfig {
    override fun apiKey(): String = getGoogleApiKey()

    override fun createExecutor(apiKey: String): PromptExecutor = simpleGoogleAIExecutor(apiKey)

    override fun createPromptParams(): LLMParams = GoogleParams(
        maxTokens = maxTokens,
        thinkingConfig = GoogleThinkingConfig(thinkingBudget = thinkingBudget),
    )
}

data class AnthropicProviderConfig(
    override val expensiveModel: LLModel = AnthropicModels.Opus_5,
    override val cheapModel: LLModel = AnthropicModels.Haiku_4_5,
    private val maxTokens: Int = 8192,
) : LlmProviderConfig {
    override fun apiKey(): String = getClaudeApiKey()

    override fun createExecutor(apiKey: String): PromptExecutor = simpleAnthropicExecutor(apiKey)

    override fun createPromptParams(): LLMParams = AnthropicParams(
        maxTokens = maxTokens,
    )
}

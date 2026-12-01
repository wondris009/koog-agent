package cz.sg.apexridge.model

import ai.koog.prompt.executor.clients.google.GoogleModels
import ai.koog.prompt.executor.model.PromptExecutor
import ai.koog.prompt.llm.LLMCapability
import ai.koog.prompt.llm.LLMProvider
import ai.koog.prompt.llm.LLModel
import ai.koog.prompt.params.LLMParams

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

private val geminiImageCapabilities = listOf(
    LLMCapability.Temperature,
    LLMCapability.Completion,
    LLMCapability.Vision.Image,
)

val GeminiNanoBanana = LLModel(
    provider = LLMProvider.Google,
    id = "gemini-2.5-flash-image",
    capabilities = geminiImageCapabilities,
    contextLength = 32_768,
    maxOutputTokens = 32_768,
)

val GeminiNanoBanana2 = LLModel(
    provider = LLMProvider.Google,
    id = "gemini-3.1-flash-image-preview",
    capabilities = geminiImageCapabilities,
    contextLength = 65_536,
    maxOutputTokens = 32_768,
)

val GeminiNanoBananaPro = LLModel(
    provider = LLMProvider.Google,
    id = "gemini-3-pro-image-preview",
    capabilities = geminiImageCapabilities,
    contextLength = 65_536,
    maxOutputTokens = 32_768,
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


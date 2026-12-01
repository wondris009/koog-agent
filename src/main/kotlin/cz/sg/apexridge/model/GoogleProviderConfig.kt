package cz.sg.apexridge.model

import ai.koog.prompt.executor.clients.google.GoogleModels
import ai.koog.prompt.executor.clients.google.GoogleParams
import ai.koog.prompt.executor.clients.google.models.GoogleThinkingConfig
import ai.koog.prompt.executor.llms.all.simpleGoogleAIExecutor
import ai.koog.prompt.executor.model.PromptExecutor
import ai.koog.prompt.llm.LLModel
import ai.koog.prompt.params.LLMParams
import cz.sg.common.getGoogleApiKey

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
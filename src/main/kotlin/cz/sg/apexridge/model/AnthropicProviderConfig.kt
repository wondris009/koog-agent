package cz.sg.apexridge.model

import ai.koog.prompt.executor.clients.anthropic.AnthropicModels
import ai.koog.prompt.executor.clients.anthropic.AnthropicParams
import ai.koog.prompt.executor.llms.all.simpleAnthropicExecutor
import ai.koog.prompt.executor.model.PromptExecutor
import ai.koog.prompt.llm.LLModel
import ai.koog.prompt.params.LLMParams
import cz.sg.common.getClaudeApiKey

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
package cz.sg.cz.sg.common

enum class LLMProvider(val envVar: String, val providerName: String) {
    GOOGLE("GEMINI_API_KEY", "Gemini"),
    CLAUDE("CLAUDE_API_KEY", "Claude")
}

private fun getApiKey(llmProvider: LLMProvider): String {
    return System.getenv(llmProvider.envVar)?.takeIf { it.isNotBlank() }
        ?: error(
            """
            ${llmProvider.providerName} API key is missing! Please set the ${llmProvider.envVar} environment variable.
            Example: export ${llmProvider.envVar}="your-api-key"
            """.trimIndent()
        )
}

fun getGoogleApiKey(): String {
    return getApiKey(LLMProvider.GOOGLE)
}

fun getClaudeApiKey(): String {
    return getApiKey(LLMProvider.CLAUDE)
}
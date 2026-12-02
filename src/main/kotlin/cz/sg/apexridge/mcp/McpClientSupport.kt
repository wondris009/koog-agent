package cz.sg.apexridge.mcp

import ai.koog.agents.core.tools.ToolRegistry
import ai.koog.agents.mcp.McpToolRegistryProvider
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CancellationException

private val logger = KotlinLogging.logger {}

const val DEFAULT_MCP_SSE_URL = "http://127.0.0.1:8931/sse"

class McpSseConnection(
    val sseUrl: String,
    val toolRegistry: ToolRegistry,
    private val closeAction: suspend () -> Unit,
) {
    suspend fun close() {
        try {
            closeAction()
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            logger.warn(e) { "Chyba při zavírání MCP SSE spojení ($sseUrl): ${e.message}" }
        }
    }
}

suspend fun connectMcpSse(
    sseUrl: String = System.getenv("MCP_SSE_URL")?.takeIf { it.isNotBlank() } ?: DEFAULT_MCP_SSE_URL,
): McpSseConnection? {
    return try {
        val registry = McpToolRegistryProvider.fromSseUrl(sseUrl)
        val toolNames = registry.tools.joinToString { it.name }
        logger.info { "Připojeno k MCP serveru ($sseUrl), načteno ${registry.tools.size} nástrojů: [$toolNames]" }
        McpSseConnection(
            sseUrl = sseUrl,
            toolRegistry = registry,
            closeAction = {},
        )
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        logger.warn {
            "Nepodařilo se připojit k MCP serveru na $sseUrl (${e.message}). " +
                    "Spusťte lokální server příkazem 'npm start --prefix mcp-server'. Pokračuji bez MCP nástrojů."
        }
        null
    }
}

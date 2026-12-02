package cz.sg.apexridge.mcp

import ai.koog.agents.core.annotation.InternalAgentsApi
import ai.koog.agents.mcp.McpTool
import ai.koog.serialization.JSONObject
import ai.koog.serialization.JSONPrimitive
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import java.io.File
import java.net.HttpURLConnection
import java.net.ServerSocket
import java.net.URI
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class McpClientSupportTest {

    private fun findFreePort(): Int = ServerSocket(0).use { it.localPort }

    @Test
    fun `connectMcpSse returns null when server is unavailable`() = runBlocking {
        val unusedPort = findFreePort()
        val connection = connectMcpSse("http://127.0.0.1:$unusedPort/sse")
        assertNull(connection)
    }

    @OptIn(InternalAgentsApi::class)
    @Test
    fun `connectMcpSse connects to local SQLite MCP server and executes tools`() = runBlocking {
        val port = findFreePort()
        val tempDb = Files.createTempFile("apexridge-mcp-test-", ".db").toFile().apply { deleteOnExit() }
        val serverDir = File("mcp-server").canonicalFile
        assertTrue(serverDir.isDirectory, "Adresář mcp-server musí existovat")

        val process = ProcessBuilder("node", "server.mjs")
            .directory(serverDir)
            .apply {
                environment()["MCP_PORT"] = port.toString()
                environment()["MCP_DB_PATH"] = tempDb.absolutePath
            }
            .redirectErrorStream(true)
            .start()

        try {
            // Počkáme, až lokální SSE server naběhne
            var healthy = false
            repeat(30) {
                if (!process.isAlive) {
                    val output = process.inputStream.bufferedReader().readText()
                    error("MCP server předčasně skončil: $output")
                }
                val ok = runCatching {
                    val conn = URI("http://127.0.0.1:$port/health").toURL().openConnection() as HttpURLConnection
                    conn.connectTimeout = 500
                    conn.readTimeout = 500
                    conn.responseCode == 200
                }.getOrDefault(false)
                if (ok) {
                    healthy = true
                    return@repeat
                }
                delay(150)
            }
            assertTrue(healthy, "MCP server nenaběhl na portu $port včas")

            val connection = connectMcpSse("http://127.0.0.1:$port/sse")
            assertNotNull(connection, "Očekáváno úspěšné připojení k lokálnímu MCP SSE serveru")

            try {
                val toolNames = connection.toolRegistry.tools.map { it.name }.toSet()
                assertEquals(
                    setOf("get_product_inventory", "get_product_reviews", "query_catalog"),
                    toolNames,
                )

                val inventoryTool = connection.toolRegistry.getTool("get_product_inventory") as McpTool
                val result = inventoryTool.execute(
                    JSONObject(mapOf("sku" to JSONPrimitive("AR-001")))
                )
                val resultText = result.content.toString()
                assertTrue(resultText.contains("13990"), "Výsledek by měl obsahovat cenu 13990 Kč: $resultText")
                assertTrue(resultText.contains("Gore-Tex Pro 3L"), "Výsledek by měl obsahovat materiály: $resultText")
            } finally {
                connection.close()
            }
        } finally {
            process.destroyForcibly()
            process.waitFor()
            tempDb.delete()
        }
    }
}

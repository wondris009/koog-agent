import http from "node:http";
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { DatabaseSync } from "node:sqlite";
import { McpServer } from "@modelcontextprotocol/sdk/server/mcp.js";
import { SSEServerTransport } from "@modelcontextprotocol/sdk/server/sse.js";
import { z } from "zod";

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const PORT = Number(process.env.MCP_PORT || 8931);
const DB_PATH = process.env.MCP_DB_PATH || path.join(__dirname, "apexridge.db");
const INIT_SQL_PATH = path.join(__dirname, "init-db.sql");

function openDatabase() {
  const db = new DatabaseSync(DB_PATH);
  const initSql = fs.readFileSync(INIT_SQL_PATH, "utf8");
  db.exec(initSql);
  return db;
}

const db = openDatabase();

function createMcpServer() {
  const server = new McpServer({
    name: "apexridge-sqlite-mcp",
    version: "1.0.0",
  });

  server.tool(
    "get_product_inventory",
    "Vrátí aktuální cenu v Kč, skladovou dostupnost, záruku, hmotnost, materiály a cílovou skupinu produktu z lokální SQLite databáze podle SKU.",
    {
      sku: z.string().describe("SKU produktu, např. AR-001"),
    },
    async ({ sku }) => {
      const stmt = db.prepare(
        `SELECT sku, name, category, price_czk, stock_count, warranty_years, weight_grams, key_materials, target_audience
         FROM products WHERE sku = ?`
      );
      const row = stmt.get(sku);
      if (!row) {
        return {
          content: [{ type: "text", text: `Produkt s SKU '${sku}' nebyl v databázi nalezen.` }],
          isError: true,
        };
      }
      return {
        content: [{ type: "text", text: JSON.stringify(row, null, 2) }],
      };
    }
  );

  server.tool(
    "get_product_reviews",
    "Vrátí ověřené zákaznické recenze a průměrné hodnocení produktu z lokální SQLite databáze podle SKU.",
    {
      sku: z.string().describe("SKU produktu, např. AR-001"),
    },
    async ({ sku }) => {
      const statsStmt = db.prepare(
        `SELECT COUNT(*) AS review_count, ROUND(AVG(rating), 2) AS avg_rating
         FROM reviews WHERE sku = ?`
      );
      const stats = statsStmt.get(sku);
      const reviewsStmt = db.prepare(
        `SELECT author, rating, title, comment, verified_purchase, created_at
         FROM reviews WHERE sku = ? ORDER BY created_at DESC`
      );
      const reviews = reviewsStmt.all(sku);
      return {
        content: [
          {
            type: "text",
            text: JSON.stringify({ sku, ...stats, reviews }, null, 2),
          },
        ],
      };
    }
  );

  server.tool(
    "query_catalog",
    "Spustí bezpečný read-only SQL SELECT dotaz nad lokální SQLite databází (tabulky: products, reviews).",
    {
      sql: z.string().describe("Read-only SQL dotaz začínající na SELECT"),
    },
    async ({ sql }) => {
      const trimmed = sql.trim();
      if (!/^select\b/i.test(trimmed) || trimmed.includes(";")) {
        return {
          content: [
            {
              type: "text",
              text: "Povolený je pouze jeden read-only SELECT dotaz bez středníku.",
            },
          ],
          isError: true,
        };
      }
      const rows = db.prepare(trimmed).all();
      return {
        content: [{ type: "text", text: JSON.stringify(rows, null, 2) }],
      };
    }
  );

  return server;
}

const transports = new Map();

const httpServer = http.createServer(async (req, res) => {
  const url = new URL(req.url || "/", `http://${req.headers.host || "localhost"}`);

  if (req.method === "GET" && url.pathname === "/sse") {
    const transport = new SSEServerTransport("/messages", res);
    transports.set(transport.sessionId, transport);
    res.on("close", () => {
      transports.delete(transport.sessionId);
    });
    const mcpServer = createMcpServer();
    await mcpServer.connect(transport);
    return;
  }

  if (req.method === "POST" && url.pathname === "/messages") {
    const sessionId = url.searchParams.get("sessionId");
    const transport = sessionId ? transports.get(sessionId) : undefined;
    if (!transport) {
      res.writeHead(404, { "Content-Type": "text/plain" });
      res.end("Unknown or expired MCP sessionId");
      return;
    }
    await transport.handlePostMessage(req, res);
    return;
  }

  if (req.method === "GET" && url.pathname === "/health") {
    res.writeHead(200, { "Content-Type": "application/json" });
    res.end(JSON.stringify({ status: "ok", dbPath: DB_PATH }));
    return;
  }

  res.writeHead(404, { "Content-Type": "text/plain" });
  res.end("Not found");
});

httpServer.listen(PORT, "127.0.0.1", () => {
  console.log(`ApexRidge SQLite MCP server (SSE) běží na http://127.0.0.1:${PORT}/sse`);
  console.log(`SQLite databáze: ${DB_PATH}`);
});

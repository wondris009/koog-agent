# Lokální SQLite MCP Server (SSE)

Samostatně běžící lokální MCP server pro **ApexRidge Gear**, který nad SQLite databází (`apexridge.db`) vystavuje přes SSE nástroje:

- `get_product_inventory(sku)` – aktuální cena v Kč, sklad, záruka, hmotnost, materiály a cílová skupina
- `get_product_reviews(sku)` – ověřené zákaznické recenze a průměrné hodnocení
- `query_catalog(sql)` – read-only `SELECT` dotaz nad tabulkami `products` a `reviews`

## Požadavky

- Node.js 22.5+ (využívá vestavěný modul `node:sqlite`)

## Spuštění na lokále

```bash
cd mcp-server
npm install
npm start
```

Server poběží na `http://127.0.0.1:8931/sse` (port lze změnit přes `MCP_PORT`, cestu k DB přes `MCP_DB_PATH`).
Při prvním spuštění se automaticky vytvoří a naplní databáze `mcp-server/apexridge.db` ze souboru `init-db.sql`.

CREATE TABLE IF NOT EXISTS products (
    sku TEXT PRIMARY KEY,
    name TEXT NOT NULL,
    category TEXT NOT NULL,
    price_czk INTEGER NOT NULL,
    stock_count INTEGER NOT NULL,
    warranty_years INTEGER NOT NULL,
    weight_grams INTEGER NOT NULL,
    key_materials TEXT NOT NULL,
    target_audience TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS reviews (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    sku TEXT NOT NULL,
    author TEXT NOT NULL,
    rating INTEGER NOT NULL CHECK (rating BETWEEN 1 AND 5),
    title TEXT NOT NULL,
    comment TEXT NOT NULL,
    verified_purchase INTEGER NOT NULL DEFAULT 1,
    created_at TEXT NOT NULL,
    FOREIGN KEY (sku) REFERENCES products(sku)
);

INSERT OR IGNORE INTO products (sku, name, category, price_czk, stock_count, warranty_years, weight_grams, key_materials, target_audience) VALUES
('AR-001', 'Bunda Summit Pro 3L', 'OBLECENI', 13990, 18, 10, 420, 'Gore-Tex Pro 3L, YKK AquaGuard zipy, podlepené švy', 'Alpinisté, skialpinisté a horští vůdci do extrémních podmínek'),
('AR-002', 'Cepín NorthFace Carbon', 'HARDWARE', 5490, 7, 5, 290, 'Karbonové topůrko, kovaný ocelový hrot T-rated', 'Technické lezení v ledu, mixové cesty a zimní alpinismus'),
('AR-003', 'Lano Glacier Dry 9.2mm', 'LANA', 4890, 34, 3, 3360, 'Polyamid s trojitou impregnací UIAA Dry, délka 60 m', 'Vícedélkové lezení, ledovcové túry a alpské výstupy');

INSERT OR IGNORE INTO reviews (id, sku, author, rating, title, comment, verified_purchase, created_at) VALUES
(1, 'AR-001', 'Tomáš K.', 5, 'Obstála v severce Eigeru', 'V silném větru a mokrém sněhu nepromokla ani po 10 hodinách. Kapuce perfektně sedí i přes helmu.', 1, '2026-09-14'),
(2, 'AR-001', 'Klára N.', 5, 'Skvělý střih a nízká váha', 'Na to, jak odolná je 3L membrána, v batohu skoro nic neváží. Odvětrávání v podpaží funguje výborně.', 1, '2026-10-02'),
(3, 'AR-002', 'Marek D.', 5, 'Lehký, ale kouše do ledu jistě', 'Karbon ušetří spoustu energie při dlouhých nástupech a ocelový hrot drží i v tvrdém vodním ledu.', 1, '2026-10-19'),
(4, 'AR-002', 'Petr V.', 4, 'Výborné vyvážení', 'Skvělá ergonomie rukojeti v rukavicích. Při koupi posledních kusů doporučuji vzít rovnou i náhradní hrot.', 1, '2026-11-03'),
(5, 'AR-003', 'Jana S.', 5, 'Nezůstává těžké ani na mokrém sněhu', 'Impregnace drží výborně, lano nenasáklo ani při celodenním přechodu ledovce a hladce prochází jistítkem.', 1, '2026-08-27');

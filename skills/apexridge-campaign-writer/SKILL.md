---
name: apexridge-campaign-writer
description: Generuje konzistentní marketingové materiály pro horolezecké vybavení ApexRidge Gear (e-shop popisek, 3 příspěvky na sociální sítě a validaci výstupu). Použij při tvorbě produktové kampaně.
---

# ApexRidge Campaign Writer

Tento skill definuje standardizovaný postup pro tvorbu produktových kampaní značky **ApexRidge Gear**.

## Postup práce

1. Nejprve si přečti `references/channel-specs.md`, kde najdeš tón komunikace a limity pro jednotlivé kanály.
2. Zavolej nástroj `getPricingGuidelines` pro kategorii daného produktu, abys respektoval maržové a komunikační mantinely.
3. Sestav Markdown dokument podle níže uvedené struktury.
4. Ulož dokument přes `saveMarketingAsset` pod názvem `<sku>-kampan.md`.
5. Po uložení ověř výsledek pomocí skriptu `scripts/check_campaign.py` přes nástroj `executeSkillScript` (argument `file` nastav na název uloženého souboru v `campaign_outputs`, např. `AR-001-kampan.md`). Pokud validace odhalí chybějící sekci, dokument oprav a znovu ulož.

## Povinná struktura souboru `<sku>-kampan.md`

```markdown
# <Název produktu> (<SKU>)

## E-shop popisek
- Krátký úvodní odstavec (2–3 věty) zaměřený na reálné použití v horách.
- Technické přednosti v odrážkách (materiál, hmotnost, certifikace / parametry).

## Sociální sítě

### Instagram
<Text příspěvku + max 5 relevantních hashtagů>

### LinkedIn
<Odbornější příspěvek zaměřený na konstrukci, bezpečnost nebo udržitelnost>

### Facebook
<Komunitní příspěvek s jasnou výzvou k akci (CTA)>
```

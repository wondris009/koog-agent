#!/usr/bin/env python3
"""Kontrola povinných sekcí v vygenerovaném souboru kampaně."""

import sys
from pathlib import Path

REQUIRED_HEADINGS = [
    "## E-shop popisek",
    "## Sociální sítě",
    "### Instagram",
    "### LinkedIn",
    "### Facebook",
]


def main() -> int:
    if len(sys.argv) < 2:
        print("Použití: check_campaign.py <cesta_k_souboru>", file=sys.stderr)
        return 2

    target = Path(sys.argv[1])
    if not target.is_file():
        print(f"CHYBA: Soubor '{target}' neexistuje.", file=sys.stderr)
        return 1

    content = target.read_text(encoding="utf-8")
    missing = [heading for heading in REQUIRED_HEADINGS if heading not in content]

    if missing:
        print("VALIDACE SELHALA. Chybějící sekce:")
        for item in missing:
            print(f" - {item}")
        return 1

    word_count = len(content.split())
    print(f"VALIDACE OK: '{target.name}' obsahuje všechny povinné sekce ({word_count} slov).")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

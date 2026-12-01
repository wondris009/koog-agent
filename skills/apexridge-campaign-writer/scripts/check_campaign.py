#!/usr/bin/env python3
"""Kontrola povinných sekcí v vygenerovaném souboru kampaně."""

import re
import sys
from pathlib import Path

REQUIRED_HEADINGS = [
    "## E-shop popisek",
    "## Sociální sítě",
    "### Instagram",
    "### LinkedIn",
    "### Facebook",
]

IMAGE_PATTERN = re.compile(r"!\[[^\]]*\]\(images/[^)]+\)")


def main() -> int:
    args = sys.argv[1:]
    require_images = True
    if "--no-images" in args:
        require_images = False
        args = [arg for arg in args if arg != "--no-images"]

    if len(args) < 1:
        print("Použití: check_campaign.py [--no-images] <cesta_k_souboru>", file=sys.stderr)
        return 2

    target = Path(args[0])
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

    images = IMAGE_PATTERN.findall(content)
    if require_images and len(images) < 2:
        print(
            f"VALIDACE SELHALA. Dokument musí obsahovat alespoň 2 obrázky ze složky 'images/' (nalezeno: {len(images)})."
        )
        return 1
    if not require_images and images:
        print(
            f"VALIDACE SELHALA. Generování obrázků je vypnuto, dokument nesmí obsahovat odkazy na 'images/' (nalezeno: {len(images)})."
        )
        return 1

    word_count = len(content.split())
    if require_images:
        print(
            f"VALIDACE OK: '{target.name}' obsahuje všechny povinné sekce a {len(images)} obrázky ({word_count} slov)."
        )
    else:
        print(
            f"VALIDACE OK: '{target.name}' obsahuje všechny povinné sekce bez obrázků ({word_count} slov)."
        )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

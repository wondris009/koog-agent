#!/bin/zsh

docker run --rm \
  --name apexridge-marketing-run \
  --memory="1g" \
  --cpus="1.0" \
  --security-opt=no-new-privileges \
  -e ANTHROPIC_API_KEY="$CLAUDE_API_KEY" \
  -v "$(pwd)/workspace:/workspace" \
  marketing-agent-sandbox \
  "Vytvoř kompletní launch kampaň pro naši novou hardshell bundu ApexRidge Summit Pro (3L membrána, 420g). Chci: 1) positioning.md (cílovka a USP), 2) web_copy.md (texty na produktovou stránku), 3) social_posts.md (5 příspěvků na Instagram/LinkedIn)."


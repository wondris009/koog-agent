FROM node:22-bookworm-slim

# Základní nástroje, které může agent potřebovat pro práci se soubory a webem
RUN apt-get update && apt-get install -y --no-install-recommends \
    git \
    curl \
    jq \
    ca-certificates \
    && rm -rf /var/lib/apt/lists/*

# Globální instalace Claude Code CLI
RUN npm install -g @anthropic-ai/claude-code

# Vytvoření neprivilegovaného uživatele 'agent'
RUN useradd -m -s /bin/bash agent
USER agent
WORKDIR /workspace

# Výchozí entrypoint - očekává prompt jako argument
ENTRYPOINT ["claude", "--dangerously-skip-permissions", "-p"]

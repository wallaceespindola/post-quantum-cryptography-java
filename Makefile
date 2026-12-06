# Post-quantum cryptography in Java: code (Maven), docs, articles, slides and diagrams.
PUML := $(shell find docs -name '*.puml')
MMD  := $(shell find docs -name '*.mmd')
DECK := docs/presentations/slides.md
DECK_NAME := post-quantum-cryptography-java
# Mermaid CLI and Marp need a browser; use local Chrome on macOS if puppeteer has none.
MAC_CHROME := /Applications/Google Chrome.app/Contents/MacOS/Google Chrome
export PUPPETEER_EXECUTABLE_PATH ?= $(shell test -x "$(MAC_CHROME)" && echo "$(MAC_CHROME)")
export CHROME_PATH ?= $(PUPPETEER_EXECUTABLE_PATH)

.PHONY: help build test run diagrams lint links slides pptx check clean

help: ## Show targets
	@grep -E '^[a-z-]+:.*## ' $(MAKEFILE_LIST) | awk -F':.*## ' '{printf "  %-10s %s\n", $$1, $$2}'

build: ## Compile (Java 25)
	mvn -q -B compile

test: ## Run JUnit tests with the 80% coverage gate
	mvn -B verify

run: ## Run the demo that prints every key and signature size
	mvn -q -B compile exec:java -Dexec.mainClass=com.wallaceespindola.pqc.Demo

diagrams: ## Render all PlantUML and Mermaid sources to PNG next to their source
	@for f in $(PUML); do plantuml -tpng "$$f"; done
	@for f in $(MMD); do npx -y @mermaid-js/mermaid-cli -i "$$f" -o "$${f%.mmd}.png" -b white -s 2; done

lint: ## Lint Markdown
	npx -y markdownlint-cli2 "**/*.md" "#node_modules" "#target"

links: ## Check relative links between Markdown files (offline)
	lychee --offline --no-progress --exclude-path target "**/*.md"

slides: ## Export the Marp deck to PDF (Speaker Deck)
	npx -y @marp-team/marp-cli $(DECK) --pdf --allow-local-files -o docs/presentations/$(DECK_NAME).pdf </dev/null

pptx: ## Build the editable PPTX for Google Slides and Keynote
	uv run --with python-pptx --with pillow docs/presentations/build_pptx.py

check: test lint links ## Run all checks

clean: ## Remove build output and generated HTML exports
	mvn -q clean
	rm -f docs/presentations/*.html

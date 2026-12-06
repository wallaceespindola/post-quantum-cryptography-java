# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## What this repo is

Tested Java 25 examples of post-quantum cryptography for financial institutions (ML-KEM, ML-DSA, SLH-DSA, a hybrid
X25519 + ML-KEM envelope, hybrid TLS 1.3 and a crypto inventory), plus the research notes, diagrams, platform
articles and talk deck of an article series built on them. One repo holds everything; articles quote the code here.

Source of truth for facts: `docs/context.md` (validation markers: verified, secondary source, wrong). Keep
`README.md`, the articles and the slides consistent with it and with the code. Terms go in `docs/glossary.md`.

## Layout

- `src/main/java/com/wallaceespindola/pqc/`: `MlKemKeyExchange`, `HybridEnvelope`, `PaymentSigner`, `ArchiveSigner`,
  `HybridTls`, `CryptoInventory`, `Demo`. Plain JCA; Bouncy Castle only for SLH-DSA, passed per call.
- `src/test/java/...`: JUnit 5 tests. `TestKeyStores` builds PKCS12 stores with the JDK's keytool (no key material
  in git). `HybridTlsTest` runs a real local TLS 1.3 handshake.
- `docs/context.md`, `docs/glossary.md`: research notes and glossary.
- `docs/diagrams/`: canonical shared diagram sources (`.puml`, `.mmd`) with PNGs.
- `docs/articles/<platform>/`: `article.md`, banner, `diagrams/`, `images/`. `SERIES_PLAN.md` holds angles and rules;
  `BANNER_DESIGN.md` and `banners.py` the banner family.
- `docs/presentations/`: Marp `slides.md`, `build_pptx.py`, exported PPTX and PDF, `GOOGLE_SLIDES.md`.

## Commands

```bash
make test       # mvn verify: JUnit + JaCoCo 80% line coverage gate (needs JDK 25.0.5+ for the TLS default test)
make run        # Demo: prints sizes and TLS groups
make diagrams   # render every .puml (plantuml) and .mmd (mermaid-cli via npx) next to its source
make lint       # markdownlint-cli2, config in .markdownlint.json
make links      # offline relative-link check (lychee)
make slides     # Marp deck to PDF; make pptx for the editable PPTX
uv run --with pillow --with numpy python docs/articles/banners.py   # regenerate banners
```

## Conventions

- Java 25, max line length 120, records for value types, no global `Security.addProvider`.
- Code snippets in articles are copied from `src/` (trimmed is fine, say so). Change code here first, then articles.
- Mermaid config uses `fontFamily: arial` (a quoted font list renders serif and clips labels). Check every rendered
  PNG visually.
- Prose: sentence-case headings, no em dashes, no fabricated stats or anecdotes, never name the author's employer.
- Regulatory dates and quantum estimates change; re-check `docs/context.md` sources before restating them.
- Author: Wallace Espindola, Solution Architect, <wallace.espindola@gmail.com>,
  <https://www.linkedin.com/in/wallaceespindola/>, <https://github.com/wallaceespindola/>

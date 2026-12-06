# Post-quantum cryptography in Java for financial institutions

![Quantum-safe Java](docs/images/banner.png)

[![MIT License](https://img.shields.io/badge/License-MIT-yellow)](LICENSE)
[![Java 25](https://img.shields.io/badge/Java-25_LTS-ED8B00?logo=openjdk&logoColor=white)](https://openjdk.org/projects/jdk/25/)
[![Maven](https://img.shields.io/badge/Build-Maven-C71A36?logo=apachemaven&logoColor=white)](pom.xml)
[![Bouncy Castle](https://img.shields.io/badge/Bouncy_Castle-1.87-2f6f4e)](https://www.bouncycastle.org/)
[![NIST PQC](https://img.shields.io/badge/NIST-FIPS_203_%7C_204_%7C_205-0b5394)](https://csrc.nist.gov/projects/post-quantum-cryptography)
[![ci](https://github.com/wallaceespindola/post-quantum-cryptography-java/actions/workflows/ci.yml/badge.svg)](https://github.com/wallaceespindola/post-quantum-cryptography-java/actions/workflows/ci.yml)

The idea: banks, insurers and payment processors do not need to wait for a quantum computer to have a quantum
problem. Traffic and backups recorded today can be decrypted once a cryptographically relevant quantum computer
exists ("harvest now, decrypt later"), and signatures that must stay trustworthy for decades can be forged later.
Java 25 already ships the NIST post-quantum standards, so for most Java estates the first steps are inventory,
configuration and crypto agility, with a small amount of code.

This repo holds working, tested Java 25 examples of each building block, written for financial use cases, plus the
research notes they are based on.

## What's inside

| Class | What it shows | Standard / JEP |
|-------|---------------|----------------|
| `MlKemKeyExchange` | ML-KEM key encapsulation between a payment gateway and a bank | FIPS 203, JEP 496 |
| `HybridEnvelope` | X25519 + ML-KEM-768 combined with HKDF, then AES-256-GCM, for payment records at rest | JEP 452, JEP 510 |
| `PaymentSigner` | ML-DSA signatures on an ISO 20022 `pacs.008` message | FIPS 204, JEP 497 |
| `ArchiveSigner` | SLH-DSA signatures for long-term archives, via Bouncy Castle | FIPS 205 |
| `HybridTls` | Hybrid TLS 1.3 key exchange (`X25519MLKEM768`), default since the October 2026 JDK 25 CPU | JEP 527 |
| `CryptoInventory` | Scan providers and keystores for quantum-vulnerable algorithms | migration step 1 |

All of it is plain JCA except SLH-DSA, which the JDK does not ship.

![Where post-quantum cryptography lands in a bank's architecture](docs/diagrams/bank-pqc-touchpoints.png)

## Quick start

Needs JDK 25 (25.0.5 or later for the hybrid TLS default) and Maven.

```bash
make test   # 15 JUnit tests, JaCoCo 80% line coverage gate
make run    # prints key, encapsulation and signature sizes, TLS groups and an inventory count
```

Output on Corretto 25.0.5:

```text
ML-KEM-768   public key 1206 B, encapsulation 1088 B, shared secret 32 B, match=true
Hybrid       envelope overhead 1148 B, round trip=true
ML-DSA-65    public key 1974 B, signature 3309 B, valid=true
SLH-DSA-128s signature 7856 B, valid=true
TLS groups   [X25519MLKEM768, x25519, secp256r1, secp384r1, secp521r1, x448, ffdhe2048, ...]
Hybrid first true
Inventory    12 quantum-vulnerable key-pair/KEM services in this JVM
```

The TLS test runs a real local handshake: a server that allows only `X25519MLKEM768` accepts a hybrid client and
rejects a client that offers only x25519.

## Hybrid by default

```java
KEM.Encapsulated ecdh = KEM.getInstance("DHKEM").newEncapsulator(x25519).encapsulate();
KEM.Encapsulated pq = MlKemKeyExchange.encapsulate(mlKem);
SecretKey key = combine(ecdh.key(), pq.key(), ecdh.encapsulation(), pq.encapsulation());
```

An attacker has to break both X25519 and ML-KEM to read the record. The combiner in
`HybridEnvelope` is a teaching version; production systems should use a reviewed construction such as HPKE with a
hybrid KEM.

![Hybrid envelope sequence](docs/diagrams/hybrid-envelope.png)

## Research notes

- [docs/context.md](docs/context.md): threat model, validated standards and regulator timeline as of December 2026,
  Java support matrix, financial use cases, migration playbook and a claims check, with sources.
- [docs/glossary.md](docs/glossary.md): every term and acronym used in the repo.
- [docs/diagrams/](docs/diagrams/): PlantUML and Mermaid sources with rendered PNGs.

## Repository layout

| Path | Contents |
|------|----------|
| `src/main/java/com/wallaceespindola/pqc/` | The examples |
| `src/test/java/com/wallaceespindola/pqc/` | JUnit 5 tests, including the TLS handshake test |
| `docs/context.md`, `docs/glossary.md` | Research notes and glossary |
| `docs/diagrams/` | Shared diagram sources and PNGs |
| `docs/articles/` | Platform articles, banners and their diagrams |
| `docs/presentations/` | Talk deck (Marp source, PPTX, PDF) |

## Development

```bash
make help       # list targets
make test       # build and test with coverage gate
make run        # run the demo
make diagrams   # render every .puml and .mmd to PNG (plantuml, mermaid-cli via npx)
make lint       # markdownlint
make links      # offline link check (lychee)
make slides     # export the Marp deck to PDF
make pptx       # build the editable PPTX
```

CI builds and tests with Temurin 25 and lints the Markdown on every push and pull request.

## Support

If you find this project helpful, please consider:

[![Buy Me A Coffee](https://img.shields.io/badge/Buy%20Me%20A%20Coffee-support%20my%20work-FFDD00?style=flat&labelColor=101010&logo=buy-me-a-coffee&logoColor=white)](https://www.buymeacoffee.com/wallace.espindola)
[![Star on GitHub](https://img.shields.io/badge/Star%20on%20GitHub-post--quantum--cryptography--java-181717?style=flat&logo=github)](https://github.com/wallaceespindola/post-quantum-cryptography-java)

[![GitHub stars](https://img.shields.io/github/stars/wallaceespindola/post-quantum-cryptography-java?style=social)](https://github.com/wallaceespindola/post-quantum-cryptography-java/stargazers)
[![GitHub forks](https://img.shields.io/github/forks/wallaceespindola/post-quantum-cryptography-java?style=social)](https://github.com/wallaceespindola/post-quantum-cryptography-java/network/members)
[![GitHub watchers](https://img.shields.io/github/watchers/wallaceespindola/post-quantum-cryptography-java?style=social)](https://github.com/wallaceespindola/post-quantum-cryptography-java/watchers)
[![GitHub issues](https://img.shields.io/github/issues/wallaceespindola/post-quantum-cryptography-java)](https://github.com/wallaceespindola/post-quantum-cryptography-java/issues)
[![GitHub last commit](https://img.shields.io/github/last-commit/wallaceespindola/post-quantum-cryptography-java)](https://github.com/wallaceespindola/post-quantum-cryptography-java/commits/main)

Star the repo on GitHub if it helps your team. It motivates me a lot!

## Author

Wallace Espindola, Solution Architect

- Email: <wallace.espindola@gmail.com>
- LinkedIn: <https://www.linkedin.com/in/wallaceespindola/>
- GitHub: <https://github.com/wallaceespindola/>

## License

[MIT](LICENSE)

# Series plan: post-quantum cryptography in Java for financial institutions

One repo, nine platform articles and one talk. Every article takes a different angle and title, shares no paragraph
with another, and quotes code only from this repo. Source of truth for facts: [../context.md](../context.md).
Terms: [../glossary.md](../glossary.md).

## Shared facts (verified in this repo)

Measured with `make run` on Corretto 25.0.5 (October 2026 CPU) and Bouncy Castle 1.87:

```text
ML-KEM-768   public key 1206 B, encapsulation 1088 B, shared secret 32 B, match=true
Hybrid       envelope overhead 1148 B, round trip=true
ML-DSA-65    public key 1974 B, signature 3309 B, valid=true
SLH-DSA-128s signature 7856 B, valid=true
TLS groups   [X25519MLKEM768, x25519, secp256r1, secp384r1, secp521r1, x448, ffdhe2048, ffdhe3072, ffdhe4096, ffdhe6144, ffdhe8192]
Hybrid first true
Inventory    12 quantum-vulnerable key-pair/KEM services in this JVM
```

- `make test`: 19 JUnit tests, 99% line coverage, JaCoCo gate at 80%.
- `HybridTlsTest` runs a real local TLS 1.3 handshake: a server that allows only `X25519MLKEM768` accepts a hybrid
  client and rejects an x25519-only client (JSSE throws `SSLProtocolException`, which the test asserts).
- `MlKemKeyExchangeTest`: a tampered ML-KEM encapsulation does not throw; it yields a different secret (implicit
  rejection), so the failure appears later as `AEADBadTagException` in AES-GCM.
- `JdkBehaviorTest`: sizes per ML-KEM and ML-DSA parameter set, seed-encoded private keys (86 B and 54 B), randomized
  ML-DSA signatures, `DecapsulateException` on a wrong-length encapsulation, encapsulations bound into the hybrid key.
- Raw sizes for reference: ML-KEM-768 public key 1184 B, ML-DSA-65 public key 1952 B (encoded X.509 adds the header).
  Ed25519 signature 64 B, ECDSA P-256 about 72 B (DER), RSA-2048 256 B, ML-DSA-44 2420 B, ML-DSA-87 4627 B.

Code (quote from these files; trimming is fine if the article says so):

| File | Shows |
|------|-------|
| `src/main/java/com/wallaceespindola/pqc/MlKemKeyExchange.java` | ML-KEM keygen, encapsulate, decapsulate (JEP 496) |
| `src/main/java/com/wallaceespindola/pqc/HybridEnvelope.java` | X25519 + ML-KEM-768 into HKDF (JEP 510) into AES-256-GCM |
| `src/main/java/com/wallaceespindola/pqc/PaymentSigner.java` | ML-DSA sign and verify of a pacs.008 message (JEP 497) |
| `src/main/java/com/wallaceespindola/pqc/ArchiveSigner.java` | SLH-DSA via Bouncy Castle for long-term archives |
| `src/main/java/com/wallaceespindola/pqc/HybridTls.java` | default TLS named groups, pin `X25519MLKEM768` (JEP 527) |
| `src/main/java/com/wallaceespindola/pqc/CryptoInventory.java` | provider and keystore scan, quantum-vulnerable flags |
| `src/main/java/com/wallaceespindola/pqc/Demo.java` | prints the sizes above |
| `src/test/java/com/wallaceespindola/pqc/*Test.java` | the tests listed above |

Shared diagrams (canonical sources in `docs/diagrams/`, copy the source and PNG into the article's `diagrams/`):

| Diagram | Shows |
|---------|-------|
| `hndl-timeline` (.mmd) | harvest now, decrypt later, Mosca's inequality |
| `hybrid-envelope` (.puml) | sequence of the hybrid envelope |
| `hybrid-tls-handshake` (.puml) | ClientHello and ServerHello with the hybrid group |
| `bank-pqc-touchpoints` (.mmd) | where PQC lands in a bank's architecture |
| `migration-roadmap` (.mmd) | bank program 2026 to 2035 with regulator milestones |
| `signature-sizes` (.mmd) | measured signature sizes, classical vs PQC |

## Platform outline

| Platform | Angle | Working title | Code | Diagrams |
|----------|-------|---------------|------|----------|
| Dev.to | Hands-on: the four JCA calls that matter and how to run them | Post-quantum Java 25: ML-KEM, ML-DSA and hybrid TLS in JCA | `MlKemKeyExchange`, `HybridEnvelope`, `PaymentSigner`, `HybridTls` | hybrid-envelope, hybrid-tls-handshake |
| DZone | Solution architect's reference architecture: layers (edge, service TLS, envelopes, signing, HSM/PKI), crypto agility, size budgets, failure modes, CI gate, rollout | A post-quantum reference architecture for a bank's Java estate | `HybridTls`, `HybridEnvelope.seal`, `ArchiveSigner`, `CryptoInventory`, `HybridTlsTest`, `CryptoInventoryTest` | migration-roadmap, bank-pqc-touchpoints (JPEG) |
| Medium | Opinion essay: harvest now, decrypt later is a data-retention problem, not a future one | Is your bank already late for a computer that doesn't exist? | one short `HybridTls` call at most | hndl-timeline |
| LinkedIn | Solution architect's comparison: TLS by default vs application-level hybrid, JDK vs Bouncy Castle, ML-DSA vs SLH-DSA, HSM timing | Hybrid or pure post-quantum? My choices for a bank's Java | `HybridEnvelope.combine`, `HybridTls.requireHybrid` | bank-pqc-touchpoints, signature-sizes |
| Substack | Code & Coffee habit: check which key exchange your JVM picks first, every patch cycle | Is your JVM post-quantum yet? Two questions to ask after every patch | `HybridTls.defaultNamedGroups`, `CryptoInventory` | hybrid-tls-handshake |
| InfoQ | Trend analysis: PQC moved from standards documents to runtime defaults, and what that shifts for finance | Post-Quantum Cryptography Moves from Standards to Runtime Defaults in Finance | none or one short call | own originals (JPEG) |
| JavaPro | Code walkthrough: design choices, full listings, test mapping | FIPS 203 to tested Java: quantum-safe payments on JDK 25 | all classes and tests | own originals |
| Hashnode | Explainer: how post-quantum cryptography works in Java, JDK support, parameter sets and surprising behavior, each pinned by a test | Post-quantum cryptography in Java 25, explained with tests | `HybridEnvelope`, `ArchiveSigner`, `MlKemKeyExchangeTest`, `JdkBehaviorTest` | hybrid-envelope |
| HackerNoon | Story and contrarian take: the JVM went post-quantum quietly, and TLS was the easy part | Your JVM went post-quantum. Your bank's data didn't. | `HybridTls.defaultNamedGroups` output | hndl-timeline, signature-sizes |
| Speaker Deck | Talk: Post-Quantum Cryptography in Java for Financial Institutions | same | short snippets | shared diagrams |

## Rules every article follows

- Read `~/.claude/skills/article-cross-writing/references/AUTHOR_STYLE.md` and the platform skill
  (`~/.claude/skills/<skill>/SKILL.md`) before drafting.
- Banner already exists in the article folder (`banner.png`, `banner.jpg` for DZone and InfoQ). Embed it at the top
  with alt text.
- `**TL;DR:**` paragraph after title, banner and byline: one or two plain sentences, 25 to 50 words.
- Facts only from `docs/context.md` or this file. Respect its markers: anything marked as needing verification is
  attributed ("according to EY", "a proposal") or left out. No invented numbers, quotes or anecdotes.
- No em dashes, no emojis, no exclamation marks in prose, sentence-case headings (InfoQ title excepted), never name
  the author's employer. No AI-assistance statement.
- At least one diagram embedded from the article's own `diagrams/` folder, with descriptive alt text.
- Leave one line `<!-- unsplash-photo: <search query> -->` near the middle of the article, at the end of a section
  right before a `##` heading, not next to another image. The photo is added afterwards.
- End with a summary, one question to the reader, then exactly this line and the footer (JavaPro: one author bio, no
  byline or footer block, at the editor's request):

```markdown
**Examples repository:** every example in this article (the Java 25 code, the JUnit tests, the diagrams and the research notes) is in <https://github.com/wallaceespindola/post-quantum-cryptography-java>.

Need more tech insights?<br>
Check out my GitHub, LinkedIn, and Speaker Deck.<br>
Happy coding!

Wallace Espindola, Solution Architect

GitHub: <https://github.com/wallaceespindola/><br>
LinkedIn: <https://www.linkedin.com/in/wallaceespindola/><br>
Speaker Deck: <https://speakerdeck.com/wallacese>
```

# Glossary: post-quantum cryptography in Java

Every acronym used in this repo's Markdown (README, research notes, articles and slides), then the main concept terms.
Alphabetical. Source of truth for facts: [context.md](context.md).

## Acronyms

| Acronym | Stands for | In this project |
|---------|------------|-----------------|
| AAD | Additional Authenticated Data | The `payments-v1` label authenticated, not encrypted, by AES-GCM in `HybridEnvelope` |
| AEAD | Authenticated Encryption with Associated Data | AES-GCM: confidentiality and integrity in one step |
| AES | Advanced Encryption Standard | AES-256 protects the payload; considered quantum-safe |
| AI | Artificial intelligence | Mentioned only in platform rules (AI-text policies) |
| ANSSI | Agence nationale de la sécurité des systèmes d'information | French cybersecurity agency; favours PQC over QKD |
| API | Application programming interface | The JCA `KEM` and `KDF` APIs |
| ATM | Automated teller machine | Example of long-lived devices that need trusted code signing |
| BIS | Bank for International Settlements | Ran Project Leap on quantum-safe links between central banks |
| BSI | Bundesamt für Sicherheit in der Informationstechnik | German cybersecurity agency; favours PQC over QKD |
| CA | Certificate authority | Root CAs live 10 to 25 years, a long-term signature risk |
| CBOM | Cryptography bill of materials | CycloneDX inventory format; output of a real crypto inventory |
| CDN | Content delivery network | Among the first to deploy hybrid TLS groups |
| CEG | Cyber Expert Group (G7) | Published the January 2026 financial-sector PQC roadmap |
| CI | Continuous integration | GitHub Actions runs `mvn verify` and Markdown checks |
| CMS | Cryptographic Message Syntax | Bouncy Castle added KEM-based key management for CMS (also the name of a law firm cited as a source) |
| CNSA | Commercial National Security Algorithm Suite | NSA's CNSA 2.0 timeline, which banks often copy |
| CPU | Critical Patch Update | Oracle's quarterly Java patch; the October 2026 one brought hybrid TLS to JDK 25 |
| CRQC | Cryptographically relevant quantum computer | A quantum computer able to break RSA and ECC; none exists as of 2026 |
| CSA | Cloud Security Alliance | Published a research note on NIST IR 8547 |
| CSIS | Center for Strategic and International Studies | Analysis of US banking post-quantum readiness |
| CVE | Common Vulnerabilities and Exposures | Bouncy Castle 1.87 fixed twelve CVEs |
| DER | Distinguished Encoding Rules | Encoding of ECDSA signatures (about 72 bytes for P-256) |
| DH | Diffie-Hellman | Classical key exchange; broken by Shor's algorithm |
| DHKEM | Diffie-Hellman-based key encapsulation mechanism | `KEM.getInstance("DHKEM")` with X25519, the classical half of the hybrid envelope |
| DORA | Digital Operational Resilience Act | EU regulation on ICT risk in finance, including cryptography |
| DR | (as in TL;DR) didn't read | The summary paragraph at the top of each article |
| DSA | Digital Signature Algorithm | Classical signatures; quantum-vulnerable |
| DSS | Data Security Standard (PCI DSS) | Requirement 12.3.3: annual review of the cryptography in use |
| EC | Elliptic curve | JCA key-pair algorithm flagged by `CryptoInventory` |
| ECC | Elliptic-curve cryptography | ECDH, ECDSA, EdDSA; broken by Shor's algorithm |
| ECDH | Elliptic-curve Diffie-Hellman | Classical key agreement; replaced by ML-KEM or hybrid |
| ECDSA | Elliptic Curve Digital Signature Algorithm | Classical signatures; replaced by ML-DSA |
| EMV | Europay, Mastercard, Visa | Chip-card standard with its own long-lived PKI |
| EO | Executive Order | US EO 14412 on federal PQC deadlines (to verify against the primary source) |
| EU | European Union | Coordinated PQC roadmap: start by 2026, high-risk use cases by 2030 |
| EY | Ernst & Young | Consultancy; source of the FINMA guidance summary |
| FCA | Financial Conduct Authority | UK regulator; urged firms to act on quantum risk |
| FI | Financial institution | Banks, insurers and payment processors, the series' audience |
| FINMA | Swiss Financial Market Supervisory Authority | Recommends a board-approved PQC roadmap by mid-2027; 8% of 60 surveyed institutions had one |
| FIPS | Federal Information Processing Standard | FIPS 203, 204 and 205 are the final PQC standards |
| FN | (as in FN-DSA) FFT over NTRU lattices | FN-DSA (Falcon), FIPS 206, still a draft |
| GCM | Galois/Counter Mode | AES-GCM in `HybridEnvelope` |
| HKDF | HMAC-based Key Derivation Function | Combines the X25519 and ML-KEM secrets via the JDK 25 KDF API |
| HKMA | Hong Kong Monetary Authority | Published a Quantum Preparedness Index for banks |
| HMAC | Hash-based message authentication code | Quantum-safe; the base of HKDF |
| HNDL | Harvest now, decrypt later | Recording encrypted data today to decrypt it once a CRQC exists |
| HPKE | Hybrid Public Key Encryption (RFC 9180) | The reviewed construction to use in production instead of a home-made combiner |
| HQC | Hamming Quasi-Cyclic | Code-based KEM selected by NIST as a backup to ML-KEM |
| HSM | Hardware security module | Holds bank keys; PQC support lags software |
| HTML | HyperText Markup Language | Speaker notes live in HTML comments in the Marp deck |
| HTTP | Hypertext Transfer Protocol | Header size limits matter for large PQC signatures in tokens |
| ICT | Information and communication technology | DORA's ICT risk-management rules |
| ID | Identifier | Algorithm IDs in ciphertext headers make crypto agility possible |
| IETF | Internet Engineering Task Force | Standardises hybrid TLS groups and PQ certificates |
| IR | Interagency or Internal Report (NIST) | NIST IR 8547, the PQC transition report, final October 2026 |
| ISO | International Organization for Standardization | ISO 20022 payment messages and ISO 8583 card messages |
| IT | Information technology | Used in its general sense |
| IV | Initialization vector | The 12-byte random nonce for AES-GCM |
| JCA | Java Cryptography Architecture | `KeyPairGenerator`, `KEM`, `KDF`, `Signature`, `Cipher`; all examples use it |
| JDK | Java Development Kit | JDK 25 LTS ships ML-KEM, ML-DSA, HKDF and (since the October 2026 CPU) hybrid TLS |
| JEP | JDK Enhancement Proposal | JEPs 452, 496, 497, 510 and 527 |
| JMH | Java Microbenchmark Harness | Planned for performance numbers; none are quoted yet |
| JOSE | JSON Object Signing and Encryption | PQ algorithm identifiers are still IETF drafts |
| JPEG | Joint Photographic Experts Group (image format) | Banner and diagram format for InfoQ and DZone |
| JSON | JavaScript Object Notation | The sample payment record in `HybridEnvelope` |
| JSSE | Java Secure Socket Extension | The JDK's TLS stack; gets hybrid key exchange by default |
| JVM | Java Virtual Machine | `HybridTls` asks it which key-exchange group it offers first |
| JWT | JSON Web Token | Short-lived; lower harvest-now-decrypt-later priority |
| KB | Kilobyte | Signature and handshake sizes |
| KDF | Key derivation function | `javax.crypto.KDF` (JEP 510) |
| KEM | Key encapsulation mechanism | `javax.crypto.KEM`; produces a shared secret plus an encapsulation |
| KMS | Key management service | Cloud key stores to check for PQC support |
| KYC | Know your customer | Identity records kept for years, a prime harvest target |
| LAMPS | Limited Additional Mechanisms for PKIX and SMIME (IETF working group) | Defines PQ and composite certificate formats |
| LTS | Long-term support | Java 25 is the current LTS |
| MAC | Message Authentication Code | Keyed integrity check, for example HMAC; not broken by quantum computers |
| MAS | Monetary Authority of Singapore | Proposed migration plans by June 2027 |
| MIT | Massachusetts Institute of Technology (license) | The repo's license |
| ML | Module-lattice (as in ML-KEM, ML-DSA) | FIPS 203 ML-KEM and FIPS 204 ML-DSA |
| MR1 | Maintenance Release 1 | Brought the KEM API to Java SE 17 |
| MTU | Maximum transmission unit | Larger PQC handshakes can exceed one packet |
| NCSC | National Cyber Security Centre (UK) | Favours PQC over QKD |
| NIST | National Institute of Standards and Technology | Publishes the PQC standards and IR 8547 |
| NSA | National Security Agency | Publishes CNSA 2.0 |
| NSS | National security systems | The US systems CNSA 2.0 applies to |
| OAEP | Optimal Asymmetric Encryption Padding | RSA-OAEP key wrapping, which a KEM replaces |
| OMB | Office of Management and Budget | US memo M-26-15 on federal PQC deadlines (to verify) |
| OSFI | Office of the Superintendent of Financial Institutions | Canadian regulator; published quantum readiness phases |
| PACT | HKMA practitioner guide for quantum preparedness | Hong Kong guidance for banks |
| PCI | Payment Card Industry | PCI DSS requirement 12.3.3 |
| PDF | Portable Document Format | The Speaker Deck upload |
| PII | Personally identifiable information | Customer data encrypted with the hybrid envelope |
| PKCS | Public-Key Cryptography Standards | PKCS#1 RSA encoding, PKCS#8 private keys |
| PKCS12 | Public-Key Cryptography Standards #12 | Keystore format built by `TestKeyStores` with keytool |
| PKI | Public key infrastructure | CAs, certificates and keys; the slow part of the migration |
| PNG | Portable Network Graphics | Rendered diagrams and banners |
| POS | Point of sale | Long-lived terminals signed with quantum-vulnerable keys |
| PPTX | PowerPoint Open XML presentation | The editable deck for Google Slides and Keynote |
| PQ | Post-quantum | PQ roots, PQ signatures |
| PQC | Post-quantum cryptography | Classical algorithms designed to resist quantum attacks |
| PRD | Product requirements document | `docs/context.md` serves as the series PRD |
| QKD | Quantum key distribution | Physics-based key exchange; not a replacement for PQC |
| RACI | Responsible, accountable, consulted, informed | Ownership matrix in the DZone governance article |
| RFC | Request for Comments (IETF) | RFC 9180 (HPKE), RFC 8446 (TLS 1.3) |
| RSA | Rivest-Shamir-Adleman | Classical public-key algorithm; broken by Shor's algorithm |
| RTGS | Real-time gross settlement | Market infrastructure that needs hybrid TLS and PQ signatures |
| RTS | Regulatory Technical Standards | DORA's ICT risk-management RTS |
| SE | Standard Edition (Java SE) | Java SE 17 received the KEM API via MR1 |
| SHA | Secure Hash Algorithm | SHA-256 and SHA-384 stay quantum-safe |
| SHA2 | SHA-2 family | As in SLH-DSA-SHA2-128s |
| SHA256 | SHA-256 | As in HKDF-SHA256 |
| SIB | Systemically important bank (D-SIB) | Singapore's D-SIBs in the MAS proposal |
| SLH | Stateless hash-based (as in SLH-DSA) | FIPS 205; `ArchiveSigner` via Bouncy Castle |
| SPHINCS | Original name of SLH-DSA (SPHINCS+) | Renamed SLH-DSA in FIPS 205 |
| SWIFT | Society for Worldwide Interbank Financial Telecommunication | Global messaging network with its own PKI |
| TL | (as in TL;DR) too long | The summary paragraph at the top of each article |
| TLS | Transport Layer Security | TLS 1.3 with the hybrid `X25519MLKEM768` group |
| UK | United Kingdom | FCA and NCSC |
| US | United States | NIST, NSA, OMB, Treasury |
| X25519MLKEM768 | X25519 + ML-KEM-768 hybrid TLS group | First default named group in JDK 27 and patched JDK 25 |
| XML | Extensible Markup Language | ISO 20022 `pacs.008` messages signed with ML-DSA |

## Other terms

| Term | Meaning |
|------|---------|
| Bouncy Castle | Open-source Java crypto provider; used here only for SLH-DSA, passed per call |
| Crypto agility | Changing algorithms through configuration and versioned formats, without rewriting applications |
| Grover's algorithm | Quantum search with a quadratic speed-up against symmetric keys; answered by AES-256 |
| Hybrid key exchange | Combining a classical and a post-quantum secret so the result holds if either one does |
| Implicit rejection | ML-KEM returns a pseudo-random secret for a tampered encapsulation instead of throwing |
| Lattice-based cryptography | Cryptography built on hard lattice problems (Module-LWE); basis of ML-KEM and ML-DSA |
| Mosca's inequality | If data shelf life plus migration time exceeds time to a CRQC, the data is already at risk |
| pacs.008 | ISO 20022 FI-to-FI customer credit transfer message |
| Shor's algorithm | Quantum algorithm that breaks RSA, DH and ECC |
| Trust now, forge later | Classical signatures become forgeable once a CRQC exists |

Bouncy Castle, Corretto, Temurin, Marp and Keynote are product names, not acronyms.

# InfoQ submission form answers

Answers for the InfoQ "Propose an article" form
(<https://docs.google.com/forms/d/e/1FAIpQLSc2FVGgAh-_QTuXWLDolKfpRLr9nI5R80WtGIlntl-CMb9Dvg/viewform>).
The author fills and submits the form, confirms the Generative AI and imagery policies, and shares the Google Doc.
Edit any answer that doesn't match your own experience before pasting it.

- **Queue:** Java
- **Full name:** Wallace Espindola
- **Socials:** X: (none) · GitHub: wallaceespindola · LinkedIn: <https://www.linkedin.com/in/wallaceespindola/>
- **Current employer:** leave blank, or fill it yourself
- **Google Doc:** the draft in Drive, "InfoQ - Post-Quantum Cryptography Moves from Standards to Runtime Defaults
  in Finance". Set sharing to "Anyone with the link can view" before submitting.

## 1. Title

Post-Quantum Cryptography Moves from Standards to Runtime Defaults in Finance

## 2. Abstract

Between August 2024 and October 2026, post-quantum cryptography moved from three NIST standards to a default in the
Java runtime: a patched JDK 25 now offers the hybrid X25519MLKEM768 group first in TLS 1.3 handshakes with no code
change. This article traces how that happened and what it means for financial institutions. Runtime defaults absorb
the cheapest part of the migration, key exchange on connections where both ends are patched, and leave the expensive
parts where they were: signatures, PKI, HSMs, long-lived data and governance. It covers where that remaining work
concentrates, how regulators are converging on 2030 and 2035, the risks and counterpoints, and what architects
should do first.

## 3. Outline

1. From a future threat to a configuration default
2. How the idea reached the runtime: standards (2024-2025), the moving threat estimate, the Java platform (2025-2026)
3. The pattern: defaults absorb the cheap part (default named groups on JDK 25, a tested hybrid-only TLS handshake)
4. Where the remaining work concentrates: signatures, PKI/HSMs/vendors, application code, long-lived data and
   governance
5. Regulators converge on 2030 and 2035
6. Risks and counterpoints: false comfort, uneven runtimes, algorithm risk, performance claims, the quantum
   timeline, QKD as an alternative
7. What it means for architects
8. Conclusion and references

## 4. Topic focus

The shift of post-quantum cryptography from standards to runtime defaults in Java, and what work that leaves for
architects in financial services.

## 5. Target reader

Software architects, senior Java engineers and security architects in banks, insurers and payment processors who
own TLS, PKI, signing and data-retention decisions.

## 6. What makes it different

Most PQC writing is either an algorithm explainer or a regulatory summary. This article looks at the moment the
Java runtime made hybrid key exchange a default, and uses it to separate the part of a bank's migration that is now
free from the part that is not. Every Java claim is backed by tested code in a public repository: the default named
groups on Corretto 25.0.5, and a real local TLS 1.3 handshake test where a hybrid-only server accepts an
X25519MLKEM768 client and rejects an x25519-only client. It then maps the remaining work (signature sizes in
certificate chains and fixed-length message fields, HSM and vendor timelines, KEM-shaped application code, data
retention) onto the 2030 and 2035 regulatory dates.

## 7. Real-world basis

> Fill in yourself: the projects, systems or migrations from your own work that this draws on. Keep it to what you
> can stand behind; the editors check this.

The companion repository (<https://github.com/wallaceespindola/post-quantum-cryptography-java>) holds the tested
Java 25 code, JUnit tests and research notes behind every technical claim.

## 8. Technologies and tools

Java 25 (JCA: KEM, KDF/HKDF, Signature, SSLParameters, KeyStore), JEP 496, 497, 510 and 527, ML-KEM (FIPS 203),
ML-DSA (FIPS 204), SLH-DSA (FIPS 205) via Bouncy Castle, TLS 1.3 hybrid key exchange (X25519MLKEM768), HSMs and
internal PKI, JUnit 6.

## 9. Case studies and use cases

Interbank TLS links where both ends are patched (pinning the hybrid group as policy), signed payment messages and
certificate chains under larger post-quantum signatures, fixed-length card message fields, long-term archives that
must stay trustworthy for decades, and a cryptographic inventory as the first migration step.

## 10. Code examples

Short Java 25 snippets from the companion repository: reading the default TLS named groups, and the result on a
patched JDK; the repository also has ML-KEM, hybrid envelope, ML-DSA, SLH-DSA, hybrid TLS and inventory examples
with tests.

## 11. Five key takeaways

1. Between August 2024 and October 2026, post-quantum cryptography moved from three NIST standards to a default in
   the Java runtime, so a current JDK 25 build now offers the hybrid X25519MLKEM768 group first by default in TLS 1.3
   handshakes without any code change.
2. Runtime defaults absorb the cheapest part of the migration, key exchange on connections where both ends support
   the hybrid group, and leave the expensive parts where they were: signatures, PKI, HSMs, long-lived data and
   governance.
3. Post-quantum signatures are an order of magnitude larger than the classical ones they replace, which turns
   certificate chains, fixed-length card message fields, database columns and message size limits into design
   questions rather than library questions.
4. Regulators and standards bodies are converging on two dates, 2030, when NIST deprecates quantum-vulnerable
   public-key algorithms and the EU expects high-risk use cases migrated, and 2035 as the outer horizon, with
   supervisors such as FINMA asking for board-approved roadmaps well before that.
5. For a financial institution the useful first step is not a new library but an inventory of where cryptography
   lives, ranked by how long the protected data or signature has to stay trustworthy.

## 12. Timeframe

The full draft is ready and linked as a Google Doc.

## 13. Biography

Wallace Espindola is a solution architect and senior software engineer with more than 20 years of building
software, working across Java/Spring Boot and Python/FastAPI backends, cloud-native microservices on Kubernetes and
OpenShift, and system architecture, mostly in financial services. He maintains the open-source repository behind
this article, with tested Java 25 examples of ML-KEM, ML-DSA, SLH-DSA, hybrid envelopes, hybrid TLS 1.3 and a
cryptographic inventory.

## Before you submit

- Generative AI policy: InfoQ rejects articles or substantial sections written by AI. Make the text your own, and
  declare any AI use in the form as the policy asks.
- Imagery policy: the banner and both diagrams are your own; the stock-exchange photo is from Unsplash (Maxim
  Klimashin), credited in the article. Check it fits InfoQ's imagery policy or drop it.
- Exclusivity: InfoQ takes 4 weeks of exclusive rights. The InfoQ text is not posted anywhere else.

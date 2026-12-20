<!--
Meta description: Post-quantum cryptography moved from NIST standards to Java runtime defaults between 2024 and 2026. What that shifts for banks: the easy part is free, the rest is signatures, PKI, HSMs, long-lived data and governance.
Tags: post-quantum cryptography, Java, ML-KEM, ML-DSA, financial services, security architecture
-->

![Abstract banner for an article on post-quantum cryptography moving from standards to runtime defaults](banner.jpg)

# Post-Quantum Cryptography Moves from Standards to Runtime Defaults in Finance

**Key Takeaways**

- Between August 2024 and October 2026, post-quantum cryptography moved from three NIST standards to a default in the Java runtime, so a current JDK 25 build now offers the hybrid `X25519MLKEM768` group first by default in TLS 1.3 handshakes without any code change.
- Runtime defaults absorb the cheapest part of the migration, key exchange on connections where both ends support the hybrid group, and leave the expensive parts where they were: signatures, PKI, HSMs, long-lived data and governance.
- Post-quantum signatures are an order of magnitude larger than the classical ones they replace, which turns certificate chains, fixed-length card message fields, database columns and message size limits into design questions rather than library questions.
- Regulators and standards bodies are converging on two dates, 2030, when NIST deprecates quantum-vulnerable public-key algorithms and the EU expects high-risk use cases migrated, and 2035 as the outer horizon, with supervisors such as FINMA asking for board-approved roadmaps well before that.
- For a financial institution the useful first step is not a new library but an inventory of where cryptography lives, ranked by how long the protected data or signature has to stay trustworthy.

---

*By Wallace Espindola, Solution Architect · [LinkedIn](https://www.linkedin.com/in/wallaceespindola/) · [GitHub](https://github.com/wallaceespindola/)*

**TL;DR:** Post-quantum key exchange is now a default in the Java runtime, which makes the cheapest part of a bank's migration nearly free. The remaining work concentrates in signatures, PKI, HSMs, long-lived data and governance, and regulators are converging on 2030 and 2035.

*Companion repository with the Java 25 examples, JUnit tests and research notes referenced here: [github.com/wallaceespindola/post-quantum-cryptography-java](https://github.com/wallaceespindola/post-quantum-cryptography-java)*

---

## From a future threat to a configuration default

For most of the last decade, post-quantum cryptography (PQC) was discussed in financial institutions as a research topic with a date attached to it, usually the year someone expected a large quantum computer to appear.

That is no longer the situation. NIST published the first three post-quantum standards in August 2024. The Java platform shipped the key encapsulation and signature algorithms from those standards in JDK 24 and the JDK 25 long-term support release. In October 2026, the quarterly Critical Patch Update (CPU) for JDK 25 made a hybrid post-quantum key exchange the first choice in TLS 1.3. A bank that applies that patch now negotiates post-quantum key exchange with any peer that supports it, on every service that uses the JDK's TLS stack with default groups, whether or not it has a quantum program.

This article looks at that shift as a pattern: a security capability that moved from standards documents into runtime defaults in roughly two years, and what that does to the shape of the remaining work. The focus is on banks, insurers and payment processors running large Java estates, because their data lifetimes and their regulators make the question concrete. The analysis draws on the companion repository, which contains Java 25 examples and tests for ML-KEM, ML-DSA, SLH-DSA and hybrid TLS, verified on Corretto 25.0.5 with the October 2026 CPU. It does not report results from a production migration.

## How the idea reached the runtime

The path from standard to default was short. Post-quantum key exchange went from a final NIST standard to the first TLS group offered by a patched Java runtime in a little over two years, while the regulatory dates that frame the rest of the work were set in the same period.

![Timeline from 2024 to 2035 in six year columns. 2024: FIPS 203, 204 and 205 final in August, G7 Cyber Expert Group statement in September. 2025: JDK 24 ships ML-KEM and ML-DSA in March, EU coordinated PQC roadmap in June, JDK 25 LTS adds the KDF API in September. 2026: G7 roadmap for the financial sector in January, FINMA Guidance 05/2026 in July, JDK 27 hybrid TLS key exchange in September, October CPU puts X25519MLKEM768 first in JDK 25 and adds ML-KEM and ML-DSA to JDK 21 and 17, NIST IR 8547 final in October. 2027: FINMA recommends board-approved roadmaps by mid-year, Oracle roadmap for hybrid TLS in JDK 21 and 17 and all PQC in JDK 11 and 8. 2030: NIST deprecation and EU high-risk deadline. 2035: NIST disallows quantum-vulnerable algorithms, EU and G7 planning horizon. Blue marks standards, green the Java platform, orange regulators.](diagrams/pqc-standards-to-defaults-timeline.jpg)

*Figure 1: From standards to runtime defaults to regulator deadlines. Blue: standards. Green: Java platform. Orange: regulators and supervisors.*

### Standards, 2024 and 2025

In August 2024 NIST published [FIPS 203, 204 and 205](https://csrc.nist.gov/projects/post-quantum-cryptography). FIPS 203 defines ML-KEM, a lattice-based key encapsulation mechanism derived from Kyber. FIPS 204 defines ML-DSA, a lattice-based signature scheme derived from Dilithium. FIPS 205 defines SLH-DSA, a stateless hash-based signature scheme derived from SPHINCS+, whose security rests only on hash functions. In March 2025 NIST selected HQC as a backup key encapsulation mechanism based on different mathematics from ML-KEM. FIPS 206, which will define FN-DSA (Falcon) with smaller signatures, is still a draft.

The standards answered the question that had blocked engineering work: what to migrate to. They did not answer when, and they did not ship code.

### The threat estimate kept moving

The urgency comes from two directions. The first is "harvest now, decrypt later": an adversary records encrypted traffic or steals encrypted backups today and decrypts them once a cryptographically relevant quantum computer (CRQC) exists. Michele Mosca's framing makes the arithmetic explicit. If the years the data must stay confidential plus the years the migration takes exceed the years until a CRQC exists, the data is already at risk. A mortgage file kept for 25 years fails that test under almost any assumption about the third term.

The second is that the resource estimates keep falling. In 2019, Gidney and Ekerå estimated that factoring RSA-2048 would take about eight hours on roughly 20 million noisy qubits. In May 2025, [Craig Gidney revised that](https://arxiv.org/abs/2505.15917) to under one million noisy qubits in under a week. Later preprints and vendor estimates claim far fewer qubits, but they rest on different hardware assumptions and are not directly comparable. None of these estimates gives a date, and no CRQC exists in 2026. They do show the gap between what is needed and what is being built narrowing.

### The Java platform, 2025 and 2026

The Java platform followed the standards closely. JDK 21 had already introduced a key encapsulation API, `javax.crypto.KEM` ([JEP 452](https://openjdk.org/jeps/452)). JDK 24, released in March 2025, added ML-KEM ([JEP 496](https://openjdk.org/jeps/496)) and ML-DSA ([JEP 497](https://openjdk.org/jeps/497)) to the built-in providers. JDK 25, the long-term support release of September 2025, made the Key Derivation Function API final ([JEP 510](https://openjdk.org/jeps/510)), which is what a hybrid scheme needs to combine a classical and a post-quantum secret.

The step that changes the economics came next. [JEP 527](https://openjdk.org/jeps/527) adds hybrid key exchange groups to TLS 1.3 in JSSE, the Java TLS implementation: `X25519MLKEM768`, `SecP256r1MLKEM768` and `SecP384r1MLKEM1024`. It shipped in JDK 27 in September 2026 and, as planned in [Oracle's LTS roadmap](https://blogs.oracle.com/java/post-quantum-cryptography-in-long-term-support-jdk-releases), was backported to JDK 25 with the October 2026 CPU (verified on Corretto 25.0.5). On that build, `X25519MLKEM768` is the first entry in the default list of named groups, so the client offers it first by default. The same CPU brought ML-KEM and ML-DSA to JDK 21.0.13 and 17.0.21. Hybrid TLS for those two releases is planned for the first half of 2027, and all of it for JDK 11 and 8 in the second half. The 2027 dates are a roadmap, not shipped code.

Outside the JDK, [Bouncy Castle](https://bouncycastle.org/latest_releases.html) has offered ML-KEM, ML-DSA and SLH-DSA since release 1.79, and it remains the option for SLH-DSA, which the JDK does not provide, and for JDK builds without the October 2026 CPU.

## The pattern: defaults absorb the cheap part

A runtime default is a specific kind of change. Nobody files a ticket for it, nobody writes code for it and it reaches every service that is patched. Querying the default named groups on a patched JDK 25 shows the effect. The companion repository does it with the body of `HybridTls.defaultNamedGroups()`, trimmed:

```java
SSLContext ctx = SSLContext.getInstance("TLSv1.3");
ctx.init(null, null, null);
return List.of(ctx.getDefaultSSLParameters().getNamedGroups());
```

On Corretto 25.0.5 the result starts with the hybrid group:

```text
[X25519MLKEM768, x25519, secp256r1, secp384r1, secp521r1, x448, ffdhe2048, ffdhe3072, ffdhe4096, ffdhe6144, ffdhe8192]
```

The hybrid group combines classical X25519 with ML-KEM-768, so an attacker would have to break both to recover the session key. That design hedges against a weakness being found in the newer algorithm, which is the usual argument for running hybrids during the transition rather than pure post-quantum key exchange. A test in the repository runs a real local TLS 1.3 handshake against a server that allows only `X25519MLKEM768`: a hybrid client connects, and a client limited to `x25519` is rejected with an `SSLException`. For an interbank link where both ends are known to be patched, pinning the group this way turns a default into an enforced policy.

This change addresses the harvest-now-decrypt-later risk for traffic in transit, which is the part of the threat that is happening now. A recorded session negotiated with the hybrid group cannot be decrypted later by breaking X25519 alone.

It also depends on the peer. A Java client offers the hybrid group, and the connection uses it only if the server also supports it. Connections to legacy endpoints, partner systems or appliances that terminate TLS fall back to classical groups without any error. A default raises the average without showing which connections are still classical.

And it covers key exchange only. JEP 527 does not add ML-DSA certificates to TLS authentication. Server and client certificates are still RSA or ECDSA, and so is everything else that relies on a signature.

So the cheap part of the migration, the part that a platform team can deliver with a patch cycle and some testing of firewalls and TLS-inspecting proxies that may drop the larger ClientHello, is now close to free. The rest does not move with a JDK upgrade.

![Facade of the New York Stock Exchange building with its columns](images/stock-exchange.jpg)

*Photo by [Maxim Klimashin](https://unsplash.com/@maxim_klimashin) on [Unsplash](https://unsplash.com/photos/1QSXCd0LHVs)*

## Where the remaining work concentrates

The remaining work sits in four layers above the platform, each with a different owner and a different pace. Figure 2 groups it that way.

![Layered diagram of who carries the remaining post-quantum work, from bottom to top. Platform, JDK 25 after the October 2026 CPU, in green: hybrid TLS 1.3 key exchange by default, ML-KEM, ML-DSA and KDF APIs, upgrade then test middleboxes. Application teams in yellow: hard-coded algorithm names to configuration, RSA key wrapping to KEM shape, signature size in columns, headers and topics. PKI, HSMs and schemes in orange: post-quantum roots and certificate chains, HSM firmware with FIPS 140-3 PQC, code signing for apps, ATMs and POS, card schemes and ISO 8583 sizes. Long-lived data in red: re-encrypt data kept 10 to 30 years, re-sign archives with SLH-DSA as a candidate, keep old formats readable with an algorithm ID in the header. Governance in red: crypto inventory and CBOM, board-approved roadmap, annual PCI DSS 12.3.3 review, vendor and contract clauses.](diagrams/pqc-remaining-work-layers.jpg)

*Figure 2: Who carries the work once the platform default is in place. Colors reflect the author's view of where the remaining effort sits, from green (mostly arrives with a JDK upgrade) to red (multi-year program work).*

### Signatures are the slow part

Key exchange protects confidentiality for the length of a session. Signatures protect integrity and authenticity for as long as someone relies on them, which in finance can mean the life of a contract, an audit retention period or the validity of a root certificate. Once a CRQC can derive an RSA or ECDSA private key from its public key, it can forge signatures under that key. This is sometimes called "trust now, forge later".

The replacement signatures are much larger. Measured in the companion repository on JDK 25, an ML-DSA-65 signature is 3,309 bytes and its encoded public key is 1,974 bytes. For reference, an Ed25519 signature is 64 bytes, an ECDSA P-256 signature about 72 bytes in DER encoding and an RSA-2048 signature 256 bytes. SLH-DSA-SHA2-128s, the conservative hash-based option, produced 7,856-byte signatures with Bouncy Castle 1.87.

Size is a design constraint. A 3 KB signature fits inside an ISO 20022 XML payment message. It does not fit into fixed-length ISO 8583 card message fields, which is why card payments depend on the schemes and HSM vendors rather than on individual banks. Certificate chains grow by several kilobytes, TLS handshakes can exceed a single packet and database columns, message broker size limits and HTTP header limits (JSON Web Tokens in headers are the usual case) can break.

### PKI, HSMs and vendors move at their own pace

The keys that matter most in a bank rarely live in application code. Root and issuing certificate authorities, EMV issuer hierarchies, code-signing keys for mobile banking apps, ATMs and point-of-sale terminals, and HSM master keys sit in hardware security modules and have lifetimes of 10 to 25 years. Keys generated in software through the Java Cryptography Architecture are not acceptable for many of these uses.

That makes HSM firmware the gating item. A bank can only issue post-quantum roots, or sign payment messages with ML-DSA under its key-management policy, once its HSMs support the algorithms with FIPS 140-3 validation. Cloud key management services, core-banking vendors and payment schemes have the same dependency. The work here is procurement, contract clauses and test environments, and its schedule is set by vendors.

### Application code changes shape, not just names

Application teams still have real work, even with the algorithms in the JDK. A key encapsulation mechanism is not public-key encryption. Code that wrapped an AES key with `Cipher.getInstance("RSA/ECB/OAEP...")` chooses the secret itself. With ML-KEM the mechanism produces the secret and an encapsulation to send, so the code changes shape as well as the algorithm string. The repository's ML-KEM test shows a less obvious consequence: a tampered encapsulation does not throw. ML-KEM uses implicit rejection and returns a different secret, so the failure appears later, as an authentication tag error in AES-GCM. Error handling and monitoring built around an exception at decryption time need a second look.

The larger task is crypto agility: algorithm names moved from code into configuration or a policy service, and ciphertext and signature formats versioned with an algorithm identifier so that data written today stays readable after the next change. Hybrid schemes at the application level need a reviewed combiner construction, such as HPKE with a hybrid KEM or the IETF hybrid design, rather than one written for the occasion.

### Long-lived data and governance

Data at rest is where Mosca's arithmetic bites hardest. Customer identity records, mortgage files and archived contracts kept for 10 to 30 years are exposed if encrypted backups are stolen today. Re-encrypting them under a post-quantum or hybrid scheme, and re-signing long-term archives (SLH-DSA is a candidate because its security rests only on hash functions), is a data migration with all the usual concerns about volume, downtime and verification.

Governance starts with an inventory: which algorithms, keys, certificates, libraries and vendors are in use, ideally recorded as a Cryptography Bill of Materials (CBOM) in the CycloneDX format. PCI DSS v4.0.1 requirement 12.3.3 has required an annual review of the cipher suites and protocols in use since 31 March 2025, which makes a cryptographic inventory a compliance task for card-handling institutions whether or not they think about quantum risk. For illustration, the inventory class in the repository flags 12 quantum-vulnerable key-pair and KEM services in the JVM used for the examples, before any application code is scanned.

## Regulators converge on 2030 and 2035

While the platform made key exchange cheap, standards bodies and financial supervisors moved toward a common set of dates.

NIST's transition guidance, [NIST IR 8547](https://nvlpubs.nist.gov/nistpubs/ir/2026/NIST.IR.8547.pdf), was finalized on 27 October 2026. According to the [Cloud Security Alliance research note](https://labs.cloudsecurityalliance.org/research/csa-research-note-nist-ir8547-pqc-transition-20261030-csa-st/), it deprecates quantum-vulnerable public-key algorithms after 2030 and disallows them after 2035, and it recommends ML-KEM-768 as the default parameter set for key establishment.

The European Union's [coordinated roadmap](https://digital-strategy.ec.europa.eu/en/library/coordinated-implementation-roadmap-transition-post-quantum-cryptography), published in June 2025, asks member states to start by the end of 2026, to migrate high-risk use cases, which include finance, by the end of 2030, and to migrate as much as is feasible by 2035. In January 2026 the G7 Cyber Expert Group published a [coordinated roadmap for the financial sector](https://home.treasury.gov/system/files/136/G7-CEG-Quantum-Roadmap.pdf). It is non-binding, and legal summaries describe it as working to a 2035 planning horizon. Europol's Quantum Safe Financial Forum followed with a 2026 [report on prioritizing migration](https://www.europol.europa.eu/cms/sites/default/files/documents/Post-quantum-cryptography-report.pdf) in financial services.

Individual supervisors are adding nearer milestones. According to summaries by [EY](https://www.ey.com/en_ch/insights/cybersecurity/finma-guidance-on-quantum-computing-risk) and [CMS](https://cms.law/en/che/legal-updates/finma-guidance-warns-swiss-financial-institutions-should-prepare-for-post-quantum-cyber-risks), the Swiss supervisor FINMA's Guidance 05/2026 of 9 July 2026 recommends a board-approved post-quantum roadmap by mid-2027. FINMA's survey of 60 institutions found that only 8% had one. The Monetary Authority of Singapore [has proposed](https://www.allenandgledhill.com/sg/publication/articles/34901/mas-consults-on-circular-on-quantum-safe-migration-and-timelines-for-financial-sector) that domestic systemically important banks and critical infrastructure owners submit migration plans by 30 June 2027. This is a proposal, not a final rule. Canada's OSFI has published [quantum readiness phases and timelines](https://www.osfi-bsif.gc.ca/en/risks/technology-cyber-risk-management/technology-risk-bulletin/quantum-readiness-phases-timelines), the Hong Kong Monetary Authority has published a [practitioner guide](https://www.hkma.gov.hk/media/eng/key-functions/banking/fintech-knowledge-hub/quantum-preparedness/PACT_Practitioner_Guide.pdf) and the UK FCA has told firms to ["act now"](https://www.fca.org.uk/news/blogs/act-now-be-resilient-quantum-future) without setting a formal deadline.

Read together, these documents put the outer edge at 2035, high-risk systems at 2030 in the EU, and FINMA's first checkpoint in 2027.

## Risks and counterpoints

The pattern described here has limits, and some of them argue against reading the runtime default as progress.

### False comfort

A dashboard that shows every Java service on a patched JDK 25 says little about which connections actually negotiate the hybrid group. Peers that do not support it fall back silently. Without measurement at the endpoints, or pinning on links where both sides are controlled, the default can be reported as coverage it does not provide.

### Uneven runtimes

Estates on JDK 17 or 21 have had ML-KEM and ML-DSA since the October 2026 CPU, but not hybrid TLS, and the roadmap date for that may move. Services that use Netty with a native OpenSSL or BoringSSL transport depend on that library rather than on JSSE. Non-Java components, appliances and SaaS providers each have their own schedule.

### Algorithm risk

The new schemes are young compared with RSA and elliptic curves. NIST's selection of HQC as a backup, with different mathematics, reflects that. Hybrid key exchange hedges this for confidentiality. For signatures the hedge is less mature: composite certificates that combine a classical and a post-quantum signature are still an IETF draft, and FN-DSA is not final. Teams that adopt a scheme early need the crypto agility to replace it.

### Performance claims without measurement

ML-KEM is generally fast and ML-DSA signing is practical. SLH-DSA signing is slow and its signatures are large. Published comparisons vary by implementation and hardware, and the companion repository does not yet include benchmarks, so this article makes no throughput claims. Institutions should measure on their own HSMs and message paths.

### The quantum timeline itself

It is possible that a CRQC arrives much later than the falling estimates suggest, or not at all in a relevant time frame. That counterpoint weakens the urgency for short-lived data. It does not weaken it for data that must stay confidential for 25 years, and it does not change the dates already set by NIST, the EU and FINMA.

### Quantum key distribution as an alternative

Some vendors present quantum key distribution (QKD) as a substitute. The national security agencies of the US, UK, France and Germany favor post-quantum cryptography instead, because QKD needs special hardware and does not provide authentication. For a bank, QKD is at most a niche addition for specific links.

## What it means for architects

Three practical consequences follow from the pattern.

The first is that platform currency became a security control. Being on a current JDK 25 patch level now delivers hybrid key exchange, so the services that lag on patching are the ones without it. Tracking which services run which JDK build, and which TLS group each important connection negotiates, is a cheap and measurable first step.

The second is that the migration plan should be organized by data and signature lifetime rather than by technology. Long-lived confidentiality comes first, because the harvest-now-decrypt-later risk is present today. Long-lived signatures and roots come next, because they depend on HSM and vendor schedules that take years. Short-lived authentication, such as tokens between microservices that are valid for minutes, comes last.

The third is that most of the remaining work is organizational. Ownership of the inventory, vendor clauses, HSM procurement, board reporting and the annual PCI review are governance tasks that a central security or architecture function has to drive. Application teams can make their code agile, and platform teams can keep runtimes current, but neither can issue a post-quantum root certificate or set a vendor's firmware schedule.

## Conclusion

Post-quantum cryptography moved from standards to runtime defaults in about two years. Between August 2024 and October 2026 it went from three NIST documents to the first TLS group offered by a patched JDK 25. For financial institutions that change makes key exchange on supported connections nearly free, and it makes the rest of the migration more visible: larger signatures, PKI and HSM dependencies, long-lived archives and a governance program that some supervisors, FINMA first, expect to see by 2027, with EU high-risk systems due around 2030.

How is your organization measuring which of its connections actually use the hybrid group today?

## References

- NIST, [Post-Quantum Cryptography project: FIPS 203, FIPS 204, FIPS 205](https://csrc.nist.gov/projects/post-quantum-cryptography), August 2024
- NIST, [IR 8547: Transition to Post-Quantum Cryptography Standards](https://nvlpubs.nist.gov/nistpubs/ir/2026/NIST.IR.8547.pdf), October 2026
- NIST, [FIPS 206 FN-DSA (Falcon) presentation](https://csrc.nist.gov/presentations/2025/fips-206-fn-dsa-falcon), 2025
- Cloud Security Alliance, [Research note on NIST IR 8547](https://labs.cloudsecurityalliance.org/research/csa-research-note-nist-ir8547-pqc-transition-20261030-csa-st/), October 2026
- Craig Gidney, [How to factor 2048 bit RSA integers with less than a million noisy qubits](https://arxiv.org/abs/2505.15917), arXiv 2505.15917, May 2025
- OpenJDK, [JEP 452: Key Encapsulation Mechanism API](https://openjdk.org/jeps/452)
- OpenJDK, [JEP 496: Quantum-Resistant Module-Lattice-Based Key Encapsulation Mechanism](https://openjdk.org/jeps/496)
- OpenJDK, [JEP 497: Quantum-Resistant Module-Lattice-Based Digital Signature Algorithm](https://openjdk.org/jeps/497)
- OpenJDK, [JEP 510: Key Derivation Function API](https://openjdk.org/jeps/510)
- OpenJDK, [JEP 527: Post-Quantum Hybrid Key Exchange for TLS 1.3](https://openjdk.org/jeps/527)
- Inside.java, [Article on post-quantum hybrid key exchange in TLS](https://inside.java/2026/02/17/tls-post-quantum-hybrid-key-exchange/), February 2026
- Oracle, [Post-quantum cryptography in long-term support JDK releases](https://blogs.oracle.com/java/post-quantum-cryptography-in-long-term-support-jdk-releases), August 2026
- Oracle, [JDK 21.0.13 release notes](https://www.oracle.com/java/technologies/javase/21-0-13-relnotes.html), October 2026
- European Commission, [Coordinated implementation roadmap for the transition to post-quantum cryptography](https://digital-strategy.ec.europa.eu/en/library/coordinated-implementation-roadmap-transition-post-quantum-cryptography), June 2025
- Bouncy Castle, [Latest releases](https://bouncycastle.org/latest_releases.html)
- G7 Cyber Expert Group, [Quantum roadmap for the financial sector](https://home.treasury.gov/system/files/136/G7-CEG-Quantum-Roadmap.pdf), January 2026
- G7 Cyber Expert Group, [Statement on advancing a coordinated roadmap](https://www.gov.uk/government/publications/advancing-a-coordinated-roadmap-for-the-transition-to-post-quantum-cryptography-in-the-financial-sector/g7-cyber-expert-group-statement-on-advancing-a-coordinated-roadmap-for-the-transition-to-post-quantum-cryptography-in-the-financial-sector-january-20), January 2026
- Europol, [Post-quantum cryptography report](https://www.europol.europa.eu/cms/sites/default/files/documents/Post-quantum-cryptography-report.pdf)
- EY, [FINMA guidance on quantum computing risk](https://www.ey.com/en_ch/insights/cybersecurity/finma-guidance-on-quantum-computing-risk)
- CMS, [FINMA guidance on post-quantum cyber risks](https://cms.law/en/che/legal-updates/finma-guidance-warns-swiss-financial-institutions-should-prepare-for-post-quantum-cyber-risks)
- OSFI, [Quantum readiness phases and timelines](https://www.osfi-bsif.gc.ca/en/risks/technology-cyber-risk-management/technology-risk-bulletin/quantum-readiness-phases-timelines)
- HKMA, [PACT practitioner guide](https://www.hkma.gov.hk/media/eng/key-functions/banking/fintech-knowledge-hub/quantum-preparedness/PACT_Practitioner_Guide.pdf)
- FCA, [Act now to be resilient in a quantum future](https://www.fca.org.uk/news/blogs/act-now-be-resilient-quantum-future)
- Companion repository with the Java 25 examples, tests and research notes: [github.com/wallaceespindola/post-quantum-cryptography-java](https://github.com/wallaceespindola/post-quantum-cryptography-java)

## About the author

**Wallace Espindola, Solution Architect**

Wallace Espindola is a senior software engineer and solution architect working across Java/Spring Boot and Python/FastAPI backends, cloud-native microservices on Kubernetes and OpenShift, and system architecture design. He maintains the open-source repository behind this article, which contains tested Java 25 examples of ML-KEM, ML-DSA, SLH-DSA, hybrid envelopes, hybrid TLS 1.3 and a cryptographic inventory for financial-services use cases.

Contact: [LinkedIn](https://www.linkedin.com/in/wallaceespindola/) · [GitHub](https://github.com/wallaceespindola/)

---

**Publishing note**: This article is submitted for InfoQ's 4-week exclusive publishing window. It will not be cross-posted to other platforms until that window closes.

**Examples repository:** every example in this article (the Java 25 code, the JUnit tests, the diagrams and the research notes) is in <https://github.com/wallaceespindola/post-quantum-cryptography-java>.

Need more tech insights?<br>
Check out my GitHub, LinkedIn, and Speaker Deck.<br>
Happy coding!

Wallace Espindola, Solution Architect

GitHub: <https://github.com/wallaceespindola/><br>
LinkedIn: <https://www.linkedin.com/in/wallaceespindola/><br>
Speaker Deck: <https://speakerdeck.com/wallacese>

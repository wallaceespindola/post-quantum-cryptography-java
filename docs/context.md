# Context File: Post-Quantum Cryptography in Java for Financial Institutions

> Article PRD and research base. Source material for future articles, talks and repo examples.
> Status as of **2026-12-14**. Re-validate everything marked ⚠️ before publishing.

- **Author:** Wallace Espindola, Solution Architect
- **Repo:** <https://github.com/wallaceespindola/post-quantum-cryptography-java>
- **Audience:** Java developers, architects and security leads in banks, insurers, payment processors and fintechs
- **Java baseline:** Java 25 LTS (examples verified on Corretto 25.0.5, October 2026 CPU)

---

## 1. Purpose of this file

One place for everything future articles need: thesis, threat model, validated facts, regulatory timeline,
Java support matrix, tested code, financial use cases, pitfalls and sources. Articles pull from here; they do
not re-research from scratch.

Validation legend used below:

| Mark | Meaning                                                                                                 |
| ---- | ------------------------------------------------------------------------------------------------------- |
| ✅   | Verified against a primary source or by running code in this repo                                       |
| ⚠️   | From secondary sources (vendor, press, consultancy). Check primary text before quoting numbers or dates |
| ❌   | Common claim that is wrong or misleading. Do not use                                                    |

---

## 2. Core thesis and article angles

**Thesis:** Financial institutions do not need to wait for a quantum computer to have a quantum problem.
Data stolen today can be decrypted later, and signatures trusted for decades can be forged later. The Java
platform now ships the standard post-quantum algorithms, so for most Java estates the migration is an
inventory, configuration and crypto-agility exercise first, and a coding exercise second.

Candidate angles (one per platform article, no overlap):

1. **"Harvest now, decrypt later" is a data-retention problem.** Mortgage files, KYC records and trade data
   kept 10 to 30 years are already exposed if captured in transit today.
2. **Your JVM already speaks post-quantum.** JDK 25 after the October 2026 CPU offers hybrid
   `X25519MLKEM768` in TLS 1.3 by default. What that covers and what it does not.
3. **Hands-on: ML-KEM, ML-DSA and hybrid envelopes with plain JCA.** No third-party library needed on JDK 25.
4. **Crypto agility as architecture.** Inventory, abstraction, policy-driven algorithm choice, HSM readiness.
5. **Signatures are the slow part.** PKI, payment message signing, code signing, long-lived documents.
6. **Regulator view.** G7, NIST IR 8547 final, EU roadmap, FINMA, HKMA, MAS, PCI DSS, DORA: what each asks
   a bank to do and by when.
7. **Size and performance reality.** Keys and signatures grow 10x to 50x. ISO 8583 fields, certificate
   chains, HSM throughput and message brokers feel it.

---

## 3. Why financial institutions are afraid (threat model)

### 3.1 Threats

| Threat                                | What happens                                                                                                                    | Financial example                                                                                                   |
| ------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------- |
| **Harvest now, decrypt later (HNDL)** | Adversary records encrypted traffic or backups today, decrypts once a cryptographically relevant quantum computer (CRQC) exists | Captured TLS sessions between bank and clearing house; exfiltrated encrypted database backups with customer PII     |
| **Trust now, forge later**            | Once RSA/ECDSA keys can be derived from public keys, signatures can be forged                                                   | Forged payment instructions, fake code-signing updates for ATMs or mobile banking apps, forged root CA certificates |
| **Long-lived identity keys**          | Root CAs, HSM master keys, card issuer keys live 10 to 25 years                                                                 | EMV issuer CA hierarchies, internal PKI roots, SWIFT PKI                                                            |
| **Supply-chain and firmware**         | Unpatchable devices signed with quantum-vulnerable keys                                                                         | POS terminals, HSM firmware, ATMs                                                                                   |
| **Regulatory and reputational**       | Missing a regulator deadline or a crypto inventory finding                                                                      | PCI DSS 12.3.3 audit finding, FINMA roadmap expectation                                                             |

### 3.2 Mosca's inequality (use as the framing device)

If `X + Y > Z`, the data is already at risk:

- `X` = how long the data must stay confidential (KYC: 5 to 10 years after relationship ends; mortgages: 30 years)
- `Y` = how long migration takes (large banks: realistically 5 to 10 years)
- `Z` = years until a CRQC exists (nobody knows; estimates cluster in the early to mid 2030s)

Example: a 25-year mortgage file, 7-year migration, CRQC in 2035 (9 years from now): 25 + 7 > 9. Already late.

### 3.3 What a CRQC breaks and what it does not

| Primitive                                   | Quantum impact                                                           | Action                                                            |
| ------------------------------------------- | ------------------------------------------------------------------------ | ----------------------------------------------------------------- |
| RSA, ECDH, ECDSA, EdDSA, DH, DSA            | Broken by Shor's algorithm                                               | Replace with ML-KEM / ML-DSA / SLH-DSA (hybrid during transition) |
| AES-128                                     | Grover gives quadratic speed-up, still not practical, but margin shrinks | Prefer AES-256 (required by CNSA 2.0)                             |
| AES-256, SHA-256, SHA-384, HMAC             | Considered safe                                                          | Keep                                                              |
| ❌ "Quantum computers break all encryption" | Wrong. Symmetric crypto and hashes survive with adequate sizes           | Do not use                                                        |
| ❌ "Quantum computers can break RSA today"  | Wrong as of 2026. No CRQC exists                                         | Do not use                                                        |

---

## 4. Validated landscape (state on 2026-12-14)

### 4.1 Standards

| Item                                                   | Status                                                                                                                                                                                                           | Mark                                              |
| ------------------------------------------------------ | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ------------------------------------------------- |
| **FIPS 203 ML-KEM** (Kyber), key encapsulation         | Final, August 2024                                                                                                                                                                                               | ✅                                                |
| **FIPS 204 ML-DSA** (Dilithium), signatures            | Final, August 2024                                                                                                                                                                                               | ✅                                                |
| **FIPS 205 SLH-DSA** (SPHINCS+), hash-based signatures | Final, August 2024                                                                                                                                                                                               | ✅                                                |
| **FIPS 206 FN-DSA** (Falcon), compact signatures       | Still draft; finalisation expected late 2026 or early 2027. CAs say no production use until final                                                                                                                | ⚠️                                                |
| **HQC**                                                | Selected March 2025 as backup KEM (different math from ML-KEM); draft standard pending                                                                                                                           | ✅                                                |
| **NIST IR 8547** (transition)                          | **Final, 27 October 2026.** Quantum-vulnerable public-key algorithms deprecated after 2030, disallowed after 2035. Final removed the draft's extra runway for P-256 / RSA-3072. Recommends ML-KEM-768 as default | ✅ read in primary PDF |
| **IETF hybrid TLS groups** (`X25519MLKEM768`, etc.)    | Widely deployed (browsers, CDNs, JDK). RFC status of the drafts not confirmed                                                                                                                                    | ⚠️                                                |
| **NSA CNSA 2.0**                                       | National security systems: prefer PQC from 2025, exclusive by 2030 to 2033 by category, all by 2035                                                                                                              | ✅ (US NSS only, but banks copy it)               |

### 4.2 Quantum threat estimates (for "how close is it?" sections)

| Estimate                            | Claim                                                                      | Mark        |
| ----------------------------------- | -------------------------------------------------------------------------- | ----------- |
| Gidney & Ekerå 2019                 | RSA-2048 in ~8 hours with ~20 million noisy qubits                         | ✅          |
| Gidney, May 2025 (arXiv 2505.15917) | RSA-2048 in under a week with under 1 million noisy qubits                 | ✅          |
| Iceberg Quantum, Feb 2026           | Under 100,000 physical qubits using qLDPC codes                            | ⚠️ preprint |
| Alice & Bob, Oct 2026               | 22,593 cat qubits, ~3.14 days for RSA-2048; ~29,588 qubits for 256-bit ECC | ⚠️ vendor   |

Message for articles: resource estimates fell roughly 1000x in seven years, while hardware roadmaps aim for
large machines around 2030. The two curves are converging. Do not predict a date; show the trend.
Note: estimates use different hardware assumptions and are not directly comparable.

### 4.3 Financial-sector regulation and guidance

| Body                                                       | What                                                                                                                                              | Mark                              |
| ---------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------- | --------------------------------- |
| **G7 Cyber Expert Group**                                  | Sept 2024 statement on quantum risk; **Jan 2026** coordinated roadmap for financial sector, non-binding, 2035 planning horizon                    | ✅ / ⚠️ horizon via legal summary |
| **NIST IR 8547 final** + US **EO 14412** / **OMB M-26-15** | US federal high-value systems: PQC key establishment by 31 Dec 2030, signatures by 31 Dec 2031                                                    | ⚠️ verify on Federal Register     |
| **US Treasury**                                            | Task force to coordinate financial-sector migration, launched Aug 2026                                                                            | ⚠️                                |
| **EU coordinated roadmap** (June 2025)                     | Member states start by end 2026, high-risk use cases (incl. finance) by end 2030, as much as feasible by 2035                                     | ✅                                |
| **DORA** (EU, applies since Jan 2025)                      | ICT risk RTS requires crypto policy and key management that track cryptanalysis developments                                                      | ⚠️ cite exact RTS article         |
| **Europol Quantum Safe Financial Forum**                   | Feb 2025 call to action for banks; 2026 report on prioritising migration in financial services                                                    | ✅                                |
| **FINMA** (Switzerland) Guidance 05/2026, 9 July 2026      | Recommends board-approved PQC roadmap by mid-2027. FINMA survey of 60 institutions: 8% had one (via EY, CMS)                                                                 | ⚠️                                |
| **HKMA** (Hong Kong)                                       | Quantum Preparedness Index, July 2026: banking sector at 2.3; PACT practitioner guide                                                             | ⚠️                                |
| **MAS** (Singapore)                                        | Proposal: D-SIBs and critical infrastructure owners submit migration plans by 30 June 2027                                                        | ⚠️ proposal only                  |
| **OSFI** (Canada)                                          | Published quantum readiness phases and timelines                                                                                                  | ⚠️                                |
| **UK FCA**                                                 | Blog "Act now to be resilient in a quantum future"; no formal deadline                                                                            | ✅                                |
| **PCI DSS v4.0.1** req. 12.3.3                               | Annual review of cryptographic cipher suites and protocols in use, mandatory since 31 March 2025. A crypto inventory is the first PQC step anyway | ✅                                |
| **BIS Project Leap**                                       | Phase 1 (2023, with Banque de France and Deutsche Bundesbank) showed quantum-safe channels between central banks are feasible                     | ✅                                |

### 4.4 Java platform support matrix

| Feature                                                                                            | JDK                                                                                                                                                                                                                | Mark                           |
| -------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ | ------------------------------ |
| KEM API `javax.crypto.KEM` (JEP 452)                                                               | 21 (backported to Java SE 17 via MR1)                                                                                                                                                                              | ✅                             |
| ML-KEM (JEP 496)                                                                                   | 24+, so in 25 LTS                                                                                                                                                                                                  | ✅ ran                         |
| ML-DSA (JEP 497)                                                                                   | 24+, so in 25 LTS                                                                                                                                                                                                  | ✅ ran                         |
| KDF API, HKDF (JEP 510)                                                                            | Final in 25                                                                                                                                                                                                        | ✅ ran                         |
| Hybrid TLS 1.3 key exchange (JEP 527): `X25519MLKEM768`, `SecP256r1MLKEM768`, `SecP384r1MLKEM1024` | 27 (Sept 2026); **backported to JDK 25 with the October 2026 CPU**. `X25519MLKEM768` is first in default named groups                                                                                              | ✅ ran on 25.0.5               |
| ML-KEM, ML-DSA in JDK 21 and 17 | **Shipped October 2026** (21.0.13, 17.0.21; ran on Corretto). Not the KDF API | ✅ ran |
| Hybrid TLS in JDK 21 and 17 | Oracle roadmap: H1 2027. Absent from the 21.0.13 default groups and both release notes | ✅ roadmap |
| ML-KEM, ML-DSA and hybrid TLS in JDK 11 and 8 | Oracle roadmap: H2 2027 | ✅ roadmap |
| JDK 25 builds before 25.0.5 | `make test` fails: 4 of 19 tests on 25 GA and 25.0.2 (2 `HybridTlsTest`, 2 `JdkBehaviorTest` private-key sizes), the 2 `HybridTlsTest` ones on 25.0.4 | ✅ ran |
| HPKE as a JDK cipher | Not in JDK 25: `Cipher.getInstance("HPKE")` fails; use an external implementation | ✅ ran on 25.0.5 |
| SLH-DSA                                                                                            | Not in JDK; use Bouncy Castle                                                                                                                                                                                      | ✅ (absent from provider list) |
| ML-DSA certificates in JSSE TLS authentication                                                     | Not covered by JEP 527 (key exchange only)                                                                                                                                                                         | ✅                             |
| Defaults when no parameter set is given | Plain `"ML-KEM"` generates ML-KEM-768; plain `"ML-DSA"` generates ML-DSA-65 | ✅ ran on 25.0.5 |
| PKCS#8 private-key encoding | Selected with the security properties `jdk.mlkem.pkcs8.encoding` and `jdk.mldsa.pkcs8.encoding` | ✅ ran on 25.0.5 |
| Hybrid-only server, classical-only client | Handshake fails on the client with `SSLProtocolException` ("Received fatal alert: unexpected_message"); pinned by `HybridTlsTest` | ✅ ran on 25.0.5 |
| **Bouncy Castle** 1.79+                                                                            | ML-KEM, ML-DSA, SLH-DSA since 1.79 (Nov 2024). 1.84 (May 2026): ML-KEM via KEM API on Java 17. 1.85: more PQC signatures, KEM-based CMS. **1.87 (11 Nov 2026)**: security release, 12 CVEs fixed. LTS line 2.73.13 | ⚠️ check release notes         |

Article point: JEP 527 needs **zero code change**. Upgrading to a current JDK 25 build protects TLS traffic
against HNDL immediately, provided the peer also supports the hybrid group. That is the cheapest PQC win a bank
can take this quarter.

---

## 5. Java examples (verified)

The repo code lives in [`src/main/java/com/wallaceespindola/pqc/`](../src/main/java/com/wallaceespindola/pqc/)
(`MlKemKeyExchange`, `HybridEnvelope`, `PaymentSigner`, `ArchiveSigner`, `HybridTls`, `CryptoInventory`, `Demo`)
with JUnit tests in `src/test/java`. Verified with `make test` (19 tests, 99% line coverage) on Corretto 25.0.5.
The snippets below are the first research versions; articles quote the repo classes. Terms: see [glossary.md](glossary.md).

Measured output:

```text
ML-KEM-768: pk=1206 B, ct=1088 B, shared=32 B
Hybrid X25519+ML-KEM-768 envelope round-trip OK, ct=81 B
ML-DSA-65: pk=1974 B, sig=3309 B, tamper detected
Default TLS named groups: X25519MLKEM768, x25519, secp256r1, secp384r1, secp521r1, x448, ffdhe2048, ...
X25519MLKEM768 available: true
```

(Public key sizes are X.509-encoded; raw ML-KEM-768 key is 1184 B, raw ML-DSA-65 key is 1952 B.)

### 5.1 ML-KEM key encapsulation (FIPS 203)

Use case: a payment gateway establishes a shared AES key with a bank's settlement service.

```java
KeyPairGenerator kpg = KeyPairGenerator.getInstance("ML-KEM");
kpg.initialize(NamedParameterSpec.ML_KEM_768);
KeyPair bankKeys = kpg.generateKeyPair();

// Sender (payment gateway) encapsulates against the bank's public key
KEM.Encapsulator enc = KEM.getInstance("ML-KEM").newEncapsulator(bankKeys.getPublic());
KEM.Encapsulated sealed = enc.encapsulate();
byte[] ciphertext = sealed.encapsulation();      // 1088 bytes, sent over the wire

// Bank decapsulates with its private key
KEM.Decapsulator dec = KEM.getInstance("ML-KEM").newDecapsulator(bankKeys.getPrivate());
SecretKey bankSide = dec.decapsulate(ciphertext);
// sealed.key() and bankSide hold the same 32-byte secret
```

Teaching point: a KEM is not "encrypt with public key". You do not choose the secret; the KEM produces it.
Code that used `Cipher.getInstance("RSA/ECB/OAEP...")` to wrap AES keys has to change shape, not only name.

### 5.2 Hybrid envelope encryption: X25519 + ML-KEM-768 + HKDF + AES-256-GCM

Use case: encrypting a customer payment record at rest or in a message queue, so an attacker must break
**both** classical and post-quantum crypto. Mirrors what `X25519MLKEM768` does inside TLS.

```java
// Sender: classical ECDH via DHKEM + post-quantum ML-KEM
KEM.Encapsulated ecdh = KEM.getInstance("DHKEM").newEncapsulator(recipientX.getPublic()).encapsulate();
KEM.Encapsulated pq   = KEM.getInstance("ML-KEM").newEncapsulator(recipientK.getPublic()).encapsulate();
SecretKey key = combine(ecdh.key(), pq.key());

byte[] iv = new byte[12];
SecureRandom.getInstanceStrong().nextBytes(iv);
Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
c.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(128, iv));
c.updateAAD("payments-v1".getBytes(StandardCharsets.UTF_8));
byte[] ct = c.doFinal(record.getBytes(StandardCharsets.UTF_8));
// Ship: ecdh.encapsulation(), pq.encapsulation(), iv, ct

// Both secrets feed HKDF (JEP 510): attacker must break X25519 AND ML-KEM
static SecretKey combine(SecretKey classical, SecretKey pq) throws Exception {
    KDF hkdf = KDF.getInstance("HKDF-SHA256");
    AlgorithmParameterSpec params = HKDFParameterSpec.ofExtract()
            .addIKM(classical).addIKM(pq)
            .thenExpand("pqc-demo hybrid v1".getBytes(StandardCharsets.UTF_8), 32);
    return hkdf.deriveKey("AES", params);
}
```

Caveat for the article: this is a teaching combiner. Production should follow a reviewed construction
(for example HPKE with a hybrid KEM, or the IETF hybrid design that binds ciphertexts and public keys into the
KDF input) rather than a home-made one.

### 5.3 ML-DSA signature on an ISO 20022 payment message (FIPS 204)

Use case: signing a `pacs.008` credit transfer so tampering is detected and the signature stays trustworthy
past 2035.

```java
KeyPairGenerator kpg = KeyPairGenerator.getInstance("ML-DSA");
kpg.initialize(NamedParameterSpec.ML_DSA_65);
KeyPair signer = kpg.generateKeyPair();

Signature s = Signature.getInstance("ML-DSA");
s.initSign(signer.getPrivate());
s.update(pacs008);
byte[] sig = s.sign();                           // 3309 bytes

Signature v = Signature.getInstance("ML-DSA");
v.initVerify(signer.getPublic());
v.update(pacs008);
boolean ok = v.verify(sig);                      // flipping one bit in pacs008 makes this false
```

Teaching point: 3309 B signature vs 64 to 72 B for ECDSA P-256 and 256 B for RSA-2048. Fits XML/JSON
payloads; does not fit fixed-length ISO 8583 card message fields.

### 5.4 Hybrid TLS 1.3 (JEP 527), no code change

```java
SSLContext ctx = SSLContext.getInstance("TLSv1.3");
ctx.init(null, null, null);
String[] groups = ctx.getDefaultSSLParameters().getNamedGroups();
// JDK 25.0.5: [X25519MLKEM768, x25519, secp256r1, ...]
```

Force it (for example on an internal bank-to-bank link where both sides are known to support it):

```bash
java -Djdk.tls.namedGroups=X25519MLKEM768,x25519 -jar settlement-service.jar
```

Or per connection: `SSLParameters.setNamedGroups(new String[] {"X25519MLKEM768"})` (API since JDK 20).
Spring Boot services behind embedded Tomcat or Netty inherit this through JSSE (Netty with OpenSSL/BoringSSL
native transport depends on the native library instead: ⚠️ verify per stack).

### 5.5 Mini crypto inventory of a JVM

First step of every migration: know what you use. This lists key-pair and KEM algorithms per provider and
flags the quantum-vulnerable ones.

```java
for (Provider prov : Security.getProviders()) {
    for (Provider.Service svc : prov.getServices()) {
        if (svc.getType().equals("KeyPairGenerator") || svc.getType().equals("KEM")) {
            String a = svc.getAlgorithm();
            boolean pq = a.startsWith("ML-") || a.startsWith("SLH-");
            System.out.printf("%-10s %-16s %-14s %s%n", prov.getName(), svc.getType(), a,
                    pq ? "PQ-safe" : "check");
        }
    }
}
```

Article extension: real inventory means scanning keystores (`KeyStore.aliases()` + key algorithm and size),
TLS endpoints, JWT `alg` headers, `Cipher.getInstance` calls in code (Semgrep/CodeQL rules), HSM key lists
and certificate chains. Output feeds a CBOM (CycloneDX Cryptography Bill of Materials).

### 5.6 Examples still to build in the repo

- Variant for JDK 17.0.21/21.0.13 (ML-KEM and ML-DSA are in the JDK there; KDF API and hybrid TLS are not)
- SLH-DSA for long-term archival signatures (contracts, audit logs)
- Hybrid X.509 / composite certificates with Bouncy Castle (LAMPS composite signatures draft ⚠️)
- Crypto-agile `CryptoPolicy` service: algorithm chosen by config, not hard-coded (Spring Boot)
- JMH benchmark: RSA-2048 / ECDSA P-256 vs ML-DSA-44/65/87, X25519 vs ML-KEM-768
- Keystore and source-code scanner producing CycloneDX CBOM
- Spring Boot TLS demo with JEP 527 and Wireshark capture showing the hybrid key share

---

## 6. Financial use cases to map in articles

| Use case                                | Data lifetime           | Threat                 | PQC response                                              | Example         |
| --------------------------------------- | ----------------------- | ---------------------- | --------------------------------------------------------- | --------------- |
| Interbank and clearing TLS links        | Transient, but recorded | HNDL                   | Hybrid TLS (JEP 527)                                      | 5.4             |
| Customer PII and KYC at rest            | 5 to 30 years           | HNDL on stolen backups | Hybrid KEM envelope, AES-256                              | 5.2             |
| ISO 20022 payment messages              | Audit 7 to 10 years     | Forgery                | ML-DSA signatures                                         | 5.3             |
| Long-term contracts, audit logs         | Decades                 | Forgery                | SLH-DSA (conservative, hash-based)                        | 5.6             |
| Mobile banking app and ATM code signing | Device lifetime         | Malicious updates      | ML-DSA, hybrid during transition                          | 5.3             |
| Internal PKI, root CAs                  | 10 to 25 years          | Root forgery           | Plan PQ roots now; HSM support needed                     | 5.6             |
| Card payments (EMV, ISO 8583)           | Card lifetime           | Forgery                | Ecosystem-driven (schemes, HSM vendors); size constraints | Discussion only |
| JWT / OAuth between microservices       | Minutes                 | Low HNDL value         | Lower priority; watch JOSE PQ drafts ⚠️                   | Discussion only |

Prioritisation rule for articles: **long-lived confidentiality first** (HNDL is happening now), then
**long-lived signatures and roots**, then short-lived authentication.

---

## 7. Migration playbook (the architecture section)

1. **Inventory.** Discover all crypto: code, configs, keystores, HSMs, certificates, vendors. Produce a CBOM.
2. **Classify.** Apply Mosca per data class. Rank by data lifetime and exposure.
3. **Quick wins.** Upgrade JDK 25 to the October 2026 CPU or later; hybrid TLS on. AES-128 to AES-256.
4. **Crypto agility.** Remove hard-coded algorithm names; centralise in a policy service or config; version
   ciphertext and signature formats (algorithm ID in header) so old data stays readable.
5. **Hybrid first.** Classical + PQC together during transition; gives defence if a PQC scheme is weakened.
6. **Vendors and HSMs.** Check HSM firmware PQC support (FIPS 140-3 validation of ML-KEM / ML-DSA), cloud KMS,
   payment schemes, core-banking vendors. Add PQC clauses to contracts.
7. **Re-encrypt and re-sign** long-lived data and archives.
8. **Test.** Size limits, latency, MTU / handshake size, middleboxes dropping large ClientHello.
9. **Govern.** Board-level roadmap (FINMA expectation), reporting to regulators, annual PCI 12.3.3 review.

---

## 8. Pitfalls and sharp edges (good material for "lessons learned")

- **Sizes.** ML-DSA-65 signature 3309 B, public key ~1.9 KB. Certificate chains grow several KB; TLS
  handshakes may exceed one packet. Database columns, Kafka message limits and HTTP header limits (JWT in
  headers) can break.
- **Old middleboxes** can drop large ClientHello messages carrying the hybrid key share. Test bank firewalls,
  load balancers, TLS-inspecting proxies.
- **KEM is not RSA encryption.** Key-wrapping code changes shape.
- **Hybrid combiner design matters.** Do not invent one for production.
- **HSMs lag software.** Keys generated in software JCA are not acceptable for many bank use cases.
- **FN-DSA is not final.** Do not recommend it for production yet.
- **JDK 17/21 estates** have ML-KEM and ML-DSA since the October 2026 CPU, but no KDF API and no hybrid TLS (roadmap H1
  2027). Recommend JDK 25.
- **Side channels.** Use vetted implementations (JDK, Bouncy Castle), never hand-rolled lattice code.
- **Performance.** ML-KEM is fast (often faster than ECDH); ML-DSA signing is fine; SLH-DSA signing is slow and
  signatures are large (7.8 KB to ~50 KB). Measure with JMH before claiming numbers.

---

## 9. Claims check (validation of common statements)

| Claim                                        | Verdict                                                                                                                             |
| -------------------------------------------- | ----------------------------------------------------------------------------------------------------------------------------------- |
| "NIST published final PQC standards in 2024" | ✅ FIPS 203/204/205, Aug 2024                                                                                                       |
| "Java supports PQC natively"                 | ✅ Since JDK 24; in 25 LTS. Hybrid TLS in 27 and 25 (Oct 2026 CPU)                                                                  |
| "Hybrid TLS in Java needs code changes"      | ❌ Default on in current JDK 25 builds                                                                                              |
| "RSA-2048 needs millions of qubits"          | ⚠️ Outdated. Gidney 2025: under 1 million; newer preprints claim far fewer                                                          |
| "Quantum computers break AES"                | ❌ Grover only halves effective key length; AES-256 fine                                                                            |
| "Banks have until 2035"                      | ⚠️ 2035 is a planning horizon; NIST deprecates after 2030; FINMA recommends roadmap by mid-2027; HNDL makes long-lived data urgent now |
| "Only 8% of Swiss FIs have a PQC roadmap"    | ⚠️ FINMA survey of 60 institutions, reported by EY and CMS                                                                                                            |
| "Falcon/FN-DSA is standardised"              | ❌ Still draft (FIPS 206)                                                                                                           |
| "QKD replaces PQC"                           | ❌ NSA, NCSC, ANSSI and BSI favour PQC; QKD needs special hardware and does not authenticate                                        |

---

## 10. Diagrams to produce

1. HNDL timeline: capture today, CRQC later, Mosca X + Y > Z (Mermaid timeline)
2. Hybrid key exchange: X25519 + ML-KEM-768 into HKDF into AES-GCM (sequence diagram)
3. Bank architecture with PQC touchpoints: mobile app, API gateway, core banking, clearing, HSM, PKI, archive
4. Migration roadmap swimlane: inventory, quick wins, agility, hybrid, full PQC, 2026 to 2035 with regulator
   milestones
5. Size comparison bar chart: RSA / ECDSA / ML-DSA / SLH-DSA keys and signatures

---

## 11. Sources

Standards and government:

- NIST FIPS 203 / 204 / 205: <https://csrc.nist.gov/projects/post-quantum-cryptography>
- NIST IR 8547 final (Oct 2026): <https://nvlpubs.nist.gov/nistpubs/ir/2026/NIST.IR.8547.pdf>
- FIPS 206 status (pqc-forum): <https://groups.google.com/a/list.nist.gov/g/pqc-forum/c/1HXzjlMUU6Y/m/HUXz-ml0AQAJ>
- FIPS 206 FN-DSA presentation: <https://csrc.nist.gov/presentations/2025/fips-206-fn-dsa-falcon>
- G7 CEG Quantum Roadmap (Jan 2026): <https://home.treasury.gov/system/files/136/G7-CEG-Quantum-Roadmap.pdf>
- G7 CEG statement: <https://www.gov.uk/government/publications/advancing-a-coordinated-roadmap-for-the-transition-to-post-quantum-cryptography-in-the-financial-sector/g7-cyber-expert-group-statement-on-advancing-a-coordinated-roadmap-for-the-transition-to-post-quantum-cryptography-in-the-financial-sector-january-20>
- Europol PQC report: <https://www.europol.europa.eu/cms/sites/default/files/documents/Post-quantum-cryptography-report.pdf>
- EU coordinated PQC roadmap: <https://digital-strategy.ec.europa.eu/en/library/coordinated-implementation-roadmap-transition-post-quantum-cryptography>
- MAS consultation summary (Allen & Gledhill): <https://www.allenandgledhill.com/sg/publication/articles/34901/mas-consults-on-circular-on-quantum-safe-migration-and-timelines-for-financial-sector>
- FCA blog: <https://www.fca.org.uk/news/blogs/act-now-be-resilient-quantum-future>
- HKMA PACT guide: <https://www.hkma.gov.hk/media/eng/key-functions/banking/fintech-knowledge-hub/quantum-preparedness/PACT_Practitioner_Guide.pdf>
- OSFI readiness phases: <https://www.osfi-bsif.gc.ca/en/risks/technology-cyber-risk-management/technology-risk-bulletin/quantum-readiness-phases-timelines>
- CSIS on US banking: <https://www.csis.org/analysis/us-banking-system-ready-post-quantum-future>

Java:

- JEP 496 ML-KEM: <https://openjdk.org/jeps/496>
- JEP 497 ML-DSA: <https://openjdk.org/jeps/497>
- JEP 510 KDF API: <https://openjdk.org/jeps/510>
- JEP 527 hybrid TLS: <https://openjdk.org/jeps/527>
- Inside.java on JEP 527: <https://inside.java/2026/02/17/tls-post-quantum-hybrid-key-exchange/>
- PQC in LTS JDK releases (Oracle, with dates): <https://blogs.oracle.com/java/post-quantum-cryptography-in-long-term-support-jdk-releases>
- JDK 25.0.5 release notes: <https://www.oracle.com/java/technologies/javase/25-0-5-relnotes.html>
- JDK 21.0.13 release notes: <https://www.oracle.com/java/technologies/javase/21-0-13-relnotes.html>
- JDK 17.0.21 release notes: <https://www.oracle.com/java/technologies/javase/17-0-21-relnotes.html>
- Bouncy Castle releases: <https://bouncycastle.org/latest_releases.html>
- Bouncy Castle PQC Almanac: <https://downloads.bouncycastle.org/java/docs/PQC-Almanac.pdf>

Quantum threat:

- Gidney 2025: <https://arxiv.org/abs/2505.15917>
- Alice & Bob estimate (Oct 2026): <https://thequantuminsider.com/2026/10/29/alice-bob-22593-qubits-break-rsa-2048/>
- Overview of 2026 estimates: <https://postquantum.com/quantum-research/quantum-breakthrough-rsa-2048/>

Secondary (cite with attribution only):

- FINMA guidance summary (EY): <https://www.ey.com/en_ch/insights/cybersecurity/finma-guidance-on-quantum-computing-risk>
- FINMA guidance summary (CMS): <https://cms.law/en/che/legal-updates/finma-guidance-warns-swiss-financial-institutions-should-prepare-for-post-quantum-cyber-risks>
- Deloitte Swiss readiness: <https://www.deloitte.com/ch/en/services/consulting/perspectives/post-quantum-readiness-for-swiss-financial-institutions.html>
- CSA note on IR 8547: <https://labs.cloudsecurityalliance.org/research/csa-research-note-nist-ir8547-pqc-transition-20261030-csa-st/>

---

## 12. Open items before writing

- [x] Read NIST IR 8547 final primary text; 2030 / 2035 wording confirmed
- [ ] Confirm EO 14412 and OMB M-26-15 on Federal Register / whitehouse.gov
- [ ] Read FINMA Guidance 05/2026, HKMA circular and MAS consultation in original
- [x] Confirm exact Oracle backport dates for JDK 21 / 17 / 11 / 8 (Oracle Java blog, 6 August 2026)
- [ ] Check RFC status of IETF hybrid TLS drafts
- [ ] Cite exact DORA RTS article on cryptography
- [ ] Build JMH benchmarks before quoting any performance numbers
- [x] Turn the examples into the repo's Maven project with tests (done: `src/`, `make test`)
- [x] SLH-DSA archive signing with Bouncy Castle 1.87 (`ArchiveSigner`, 7,856-byte signatures)
- [x] Real hybrid TLS handshake test: hybrid-only server accepts hybrid client, rejects x25519-only client

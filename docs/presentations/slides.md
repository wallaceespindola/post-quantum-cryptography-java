---
marp: true
theme: default
paginate: true
size: 16:9
footer: 'Post-Quantum Cryptography in Java'
style: |
  @import url('https://fonts.googleapis.com/css2?family=Inter:wght@400;500;600;700;800&family=JetBrains+Mono:wght@400;500&display=swap');
  :root {
    --ink: #0b1530; --text: #1e293b; --muted: #64748b; --line: #e2e8f0;
    --teal: #14b8a6; --teal-dark: #0f766e; --teal-soft: #ecfdf9; --indigo: #6366f1;
  }
  section {
    font-family: 'Inter', 'Helvetica Neue', Arial, sans-serif;
    font-size: 26px; line-height: 1.5; color: var(--text);
    padding: 64px 80px 70px;
    background:
      radial-gradient(circle at 100% 0%, rgba(20, 184, 166, 0.10), transparent 32%),
      radial-gradient(circle at 0% 100%, rgba(99, 102, 241, 0.08), transparent 30%),
      #f8fafc;
    justify-content: flex-start;
  }
  h1 {
    position: relative; font-size: 44px; font-weight: 800; letter-spacing: -0.02em;
    color: var(--ink); margin: 0 0 26px; padding-top: 22px;
  }
  h1::before {
    content: ''; position: absolute; top: 0; left: 0; width: 72px; height: 6px; border-radius: 3px;
    background: linear-gradient(90deg, var(--teal), var(--indigo));
  }
  h2 { color: var(--ink); }
  strong { color: var(--teal-dark); font-weight: 700; }
  a { color: var(--teal-dark); text-decoration: none; }
  ul { list-style: none; padding-left: 0; margin: 0 0 18px; }
  ul > li { position: relative; padding-left: 34px; margin: 10px 0; }
  ul > li::before {
    content: ''; position: absolute; left: 4px; top: 0.55em; width: 12px; height: 12px; border-radius: 3px;
    background: linear-gradient(135deg, var(--teal), var(--indigo));
  }
  ol { list-style: none; counter-reset: step; padding-left: 0; margin: 0; }
  ol > li { counter-increment: step; position: relative; padding-left: 52px; margin: 9px 0; font-size: 24px; }
  ol > li::before {
    content: counter(step); position: absolute; left: 0; top: 2px; width: 34px; height: 34px; border-radius: 50%;
    background: var(--ink); color: #fff; font-size: 17px; font-weight: 700; text-align: center; line-height: 34px;
  }
  ul + p, ol + p, table + p {
    margin-top: 18px; padding: 16px 24px; border-left: 6px solid var(--teal); border-radius: 0 14px 14px 0;
    background: var(--teal-soft); color: var(--ink); font-weight: 500;
  }
  code {
    font-family: 'JetBrains Mono', Menlo, Consolas, monospace; font-size: 0.86em; font-variant-ligatures: none;
    background: #e6f7f4; color: var(--teal-dark); padding: 2px 8px; border-radius: 6px;
  }
  pre {
    background: #0f172a; border-radius: 16px; padding: 18px 26px; margin: 0;
    box-shadow: 0 18px 40px -18px rgba(15, 23, 42, 0.55); font-size: 0.6em; line-height: 1.45;
  }
  pre code { background: none; color: #e2e8f0; padding: 0; font-size: 1em; }
  pre + p { margin-top: 10px; font-size: 18px; color: var(--muted); }
  pre + p code { background: none; color: var(--muted); padding: 0; }
  .hljs-keyword, .hljs-built_in { color: #c4b5fd; }
  .hljs-title, .hljs-title.function_ { color: #5eead4; }
  .hljs-string { color: #fcd34d; }
  .hljs-comment { color: #94a3b8; font-style: italic; }
  .hljs-type, .hljs-class { color: #7dd3fc; }
  .hljs-literal, .hljs-number { color: #fda4af; }
  .hljs-variable, .hljs-params { color: #bae6fd; }
  .hljs-operator, .hljs-punctuation, .hljs-meta { color: #e2e8f0; }
  table {
    display: table; border-collapse: separate; border-spacing: 0; width: 100%; font-size: 19px;
    border-radius: 14px; overflow: hidden; box-shadow: 0 10px 30px -18px rgba(15, 23, 42, 0.45);
  }
  th { background: var(--ink); color: #fff; font-weight: 600; text-align: left; padding: 7px 20px; border: none; }
  td { background: #fff; padding: 5px 20px; border: none; border-bottom: 1px solid var(--line); }
  tr:nth-child(even) td { background: #f1f5f9; }
  td:first-child { font-weight: 600; color: var(--ink); }
  footer { left: 80px; bottom: 26px; font-size: 15px; color: var(--muted); letter-spacing: 0.04em; }
  section::after {
    right: 64px; bottom: 22px; font-size: 15px; font-weight: 600; color: #fff;
    background: var(--ink); border-radius: 999px; padding: 4px 14px;
  }
  section.diagram p { text-align: center; }
  section.diagram img {
    background: #fff; border-radius: 18px; padding: 18px;
    box-shadow: 0 18px 40px -20px rgba(15, 23, 42, 0.45);
  }
  section.diagram p:last-child:not(:has(img)) {
    margin-top: 22px; font-size: 24px; color: var(--ink);
  }
  section.lead {
    justify-content: center; padding: 80px 110px;
    color: #e2e8f0;
    background:
      radial-gradient(circle at 85% 15%, rgba(45, 212, 191, 0.35), transparent 40%),
      radial-gradient(circle at 5% 95%, rgba(99, 102, 241, 0.45), transparent 45%),
      linear-gradient(135deg, #0b1530 0%, #111c44 60%, #1e1b4b 100%);
  }
  section.lead h1 {
    font-size: 76px; line-height: 1.08; margin-bottom: 18px; padding-top: 30px;
    color: #ffffff;
  }
  section.lead h1::before { width: 96px; height: 8px; border-radius: 4px; }
  section.lead h2 { color: #cbd5e1; font-size: 34px; font-weight: 500; margin: 0 0 46px; }
  section.lead p { color: #cbd5e1; font-size: 23px; margin: 4px 0; }
  section.lead strong { color: #fff; }
  section.lead a { color: #5eead4; }
---

<!-- _class: lead -->
<!-- _footer: '' -->
<!-- _paginate: false -->

# Post-Quantum Cryptography in Java for Financial Institutions

## What Java 25 already does, and what banks still have to do

**Wallace Espindola**
Solution Architect

<wallace.espindola@gmail.com>
linkedin.com/in/wallaceespindola | github.com/wallaceespindola

<!--
Hi, I'm Wallace. This talk is about post-quantum cryptography in Java, seen from a bank, an insurer or a payment processor.
The short version: the standards are final, the JDK already ships them, and since the October 2026 patch your TLS traffic on JDK 25 is already hybrid post-quantum by default. The hard part is everything else, and that's what I want to spend most of the time on.
Every example in this talk runs and is tested in a public repo. Link at the end.
-->

---

# The threat is already here

- Nobody can break RSA or ECC today: no **cryptographically relevant quantum computer** (CRQC) exists
- But traffic and backups can be **recorded now and decrypted later**
- Signatures trusted for decades can be **forged later**: payments, code, root certificates
- Banks keep data a long time: KYC files, mortgages, trade and audit records

The question isn't when the machine arrives. It's how long your data must stay secret.

<!--
I want to be precise here, because this topic attracts hype. There is no quantum computer today that breaks RSA-2048. That's a fact as of December 2026.
The problem is that encryption protects data in the future too. If someone records a TLS session between a bank and a clearing house today, they can sit on it. Disks are cheap. The day a CRQC exists, that recording opens.
The same goes for signatures: if your root CA key or your payment signing key can be derived from its public key, every signature it made becomes forgeable.
-->

---

<!-- _class: diagram -->

# Harvest now, decrypt later

![w:1060](diagrams/hndl-timeline.png)

<!--
This is the timeline. The attacker's cost today is storage. The payoff comes later.
Mosca's inequality puts it in one line: if the years your data must stay secret plus the years your migration takes are more than the years until a CRQC exists, you are already late.
-->

---

# Mosca, with bank data

| Data | Must stay secret or trustworthy |
|------|---------------------------------|
| KYC records | 5 to 10 years after the relationship ends |
| Mortgage files | 25 to 30 years |
| Payment and audit records | 7 to 10 years |
| Root CA and HSM master keys | 10 to 25 years |

A 25-year mortgage file, a 7-year migration and a CRQC in 9 years: 25 + 7 > 9.

<!--
Let me put real numbers in. A mortgage file lives 25 years. A large bank's migration realistically takes five to ten years; I'm using seven. Nobody knows when a CRQC arrives; estimates cluster in the early to mid 2030s, so say nine years from now.
25 plus 7 is a lot more than 9. The mortgage file encrypted with RSA or ECDH today is already late. That's the whole argument for starting now.
-->

---

# What breaks, what survives

| Primitive | With a CRQC |
|-----------|-------------|
| RSA, ECDH, ECDSA, EdDSA, DH | Broken by Shor's algorithm: replace |
| AES-128 | Weakened by Grover: prefer AES-256 |
| AES-256, SHA-256, SHA-384, HMAC | Considered safe: keep |
| ML-KEM, ML-DSA, SLH-DSA | Designed to resist both |

Symmetric crypto survives. Public-key crypto has to change.

<!--
This slide kills two myths. "Quantum breaks all encryption": wrong. AES-256 and SHA-2 are fine. Grover's algorithm halves the effective key length, which is why AES-128 loses margin and CNSA 2.0 requires AES-256.
What breaks is the public-key layer: key exchange and signatures. That's exactly what the new NIST standards replace.
-->

---

# The standards are final

- **FIPS 203 ML-KEM**: key encapsulation (August 2024)
- **FIPS 204 ML-DSA**: signatures (August 2024)
- **FIPS 205 SLH-DSA**: conservative hash-based signatures (August 2024)
- FIPS 206 FN-DSA is still a draft; HQC is the backup KEM
- **NIST IR 8547** (final, October 2026): RSA and ECC deprecated after 2030, disallowed after 2035

No more waiting for standards. The dates are set.

<!--
Three standards have been final since August 2024. FN-DSA, the compact Falcon signatures, is still a draft, so I don't recommend it for production yet.
The big one this year is NIST IR 8547, the transition report, published in final form in October 2026. Quantum-vulnerable public-key algorithms are deprecated after 2030 and disallowed after 2035. The final version also removed the extra runway the draft gave P-256 and RSA-3072.
-->

---

# Regulators are converging

- **G7 Cyber Expert Group** (Jan 2026): coordinated roadmap for finance, 2035 horizon
- **EU roadmap**: start by end of 2026, high-risk use cases by 2030
- **FINMA** (Switzerland): board-approved PQC roadmap recommended by mid-2027
- **MAS** (Singapore, proposal): migration plans by June 2027
- **PCI DSS 4.0.1** req. 12.3.3: annual review of the crypto you use

Different documents, the same message: inventory now, plan by 2027, finish by 2035.

<!--
I'm careful with these dates: the G7 roadmap is non-binding, MAS is a proposal, and the FINMA detail comes from law-firm and consultancy summaries, so check the originals before quoting them.
But the direction is the same everywhere. Know your cryptography, have a plan approved at board level, and be done in the early to mid 2030s.
-->

---

<!-- _class: diagram -->

# A bank program against those dates

![h:430](diagrams/migration-roadmap.png)

<!--
This is how I'd lay it out for a bank. Inventory first, quick wins in parallel, then crypto agility, then the long work on data and signatures, and only at the end retiring RSA and ECC.
The quick wins box is where Java gives you something for free, and that's next.
-->

---

# What the JDK already ships

| Feature | JDK |
|---------|-----|
| KEM API (JEP 452) | 21, backported to Java SE 17 |
| ML-KEM, ML-DSA (JEP 496, 497) | 24, so in 25 LTS |
| HKDF via KDF API (JEP 510) | 25 |
| Hybrid TLS 1.3 (JEP 527) | 27, and 25 since the October 2026 CPU |
| SLH-DSA | not in the JDK: Bouncy Castle |

Plain JCA covers almost everything. No new library for ML-KEM or ML-DSA.

<!--
If you're on JDK 25 you have ML-KEM, ML-DSA and HKDF in the standard library. Hybrid TLS arrived in JDK 27 and was brought to JDK 25 with the October 2026 critical patch update; I checked it on Corretto 25.0.5.
JDK 17.0.21 and 21.0.13 got ML-KEM and ML-DSA in the same October update, but hybrid TLS there is on Oracle's roadmap for the first half of 2027. If you want it now, move to 25.
-->

---

# ML-KEM in four calls

```java
KeyPairGenerator kpg = KeyPairGenerator.getInstance("ML-KEM");
kpg.initialize(NamedParameterSpec.ML_KEM_768);
KeyPair bank = kpg.generateKeyPair();

KEM.Encapsulated sent = KEM.getInstance("ML-KEM")
        .newEncapsulator(bank.getPublic()).encapsulate();     // gateway side
SecretKey received = KEM.getInstance("ML-KEM")
        .newDecapsulator(bank.getPrivate()).decapsulate(sent.encapsulation()); // bank side
```

Condensed from `MlKemKeyExchange.java`. Public key 1,206 B, encapsulation 1,088 B, secret 32 B.

<!--
This is the whole ML-KEM flow. A KEM is not "encrypt with the public key": you don't choose the secret, the KEM produces it and gives you a ciphertext to send.
That matters for migration. Code that wraps AES keys with RSA-OAEP has to change shape, not just the algorithm name.
-->

---

# Hybrid: break both or read nothing

```java
KEM.Encapsulated ecdh = KEM.getInstance("DHKEM").newEncapsulator(x25519).encapsulate();
KEM.Encapsulated pq = MlKemKeyExchange.encapsulate(mlKem);
SecretKey key = combine(ecdh.key(), pq.key(), ecdh.encapsulation(), pq.encapsulation());

AlgorithmParameterSpec params = HKDFParameterSpec.ofExtract()
        .addIKM(classical).addIKM(pq)
        .thenExpand(info.toByteArray(), KEY_BYTES);  // info = label + both encapsulations
return KDF.getInstance("HKDF-SHA256").deriveKey("AES", params);
```

Trimmed from `HybridEnvelope.java`. AES-256-GCM with AAD on top.

<!--
For data at rest, payment records in a queue or a database, I combine both worlds. X25519 and ML-KEM each produce a secret, both go into HKDF, and the encapsulations are bound into the context info.
An attacker has to break both. A quantum computer breaks X25519, ML-KEM still holds; if ML-KEM ever turns out weaker than we think, X25519 still holds today.
This combiner is a teaching version. In production use a reviewed construction such as HPKE with a hybrid KEM.
-->

---

<!-- _class: diagram -->

# The envelope, step by step

![h:450](diagrams/hybrid-envelope.png)

<!--
Same thing as a sequence. The recipient publishes two public keys, the sender encapsulates against both, derives one AES key, encrypts with AAD, and ships two encapsulations, the IV and the ciphertext. Overhead in the demo is 1,148 bytes per record.
-->

---

# Signing a payment message

```java
KeyPairGenerator kpg = KeyPairGenerator.getInstance("ML-DSA");
kpg.initialize(NamedParameterSpec.ML_DSA_65);
KeyPair signer = kpg.generateKeyPair();

Signature s = Signature.getInstance("ML-DSA");
s.initSign(signer.getPrivate());
s.update(pacs008);
byte[] sig = s.sign();   // 3,309 bytes
```

Condensed from `PaymentSigner.java`. Fits ISO 20022 XML, not fixed ISO 8583 fields.

<!--
Signatures look exactly like the JCA you know. The difference is size: 3,309 bytes for ML-DSA-65 against 64 to 72 bytes for Ed25519 or ECDSA and 256 for RSA-2048.
For an ISO 20022 message in XML that's fine. For card messages with fixed-length fields, it's not, and that part will be driven by the schemes and HSM vendors.
-->

---

<!-- _class: diagram -->

# Signatures get big

![h:420](diagrams/signature-sizes.png)

<!--
ML-DSA-65 and SLH-DSA are measured in the repo on JDK 25 and Bouncy Castle 1.87; the classical bars are standard sizes. SLH-DSA is the conservative choice, hash-based, good for archives and contracts that must verify in 30 years, at almost 8 KB a signature and slow signing.
Plan for this in database columns, Kafka message limits, HTTP headers if you put signed tokens there, and certificate chains.
-->

---

# Hybrid TLS with zero code change

```java
SSLContext ctx = SSLContext.getInstance("TLSv1.3");
ctx.init(null, null, null);
List.of(ctx.getDefaultSSLParameters().getNamedGroups());
// [X25519MLKEM768, x25519, secp256r1, secp384r1, ...]   on Corretto 25.0.5
```

```bash
java -Djdk.tls.namedGroups=X25519MLKEM768,x25519 -jar settlement-service.jar
```

Patch the JDK, and JSSE offers the hybrid group first, unless `jdk.tls.namedGroups` overrides it.

<!--
This is the cheapest post-quantum win a bank can take this quarter. Upgrade JDK 25 to the October 2026 patch or later, and the first group your Java clients and servers offer is X25519MLKEM768.
It only helps when the peer supports it too, and native TLS stacks like Netty with OpenSSL follow their own library, so check per stack.
-->

---

# Tested: a real handshake

- A local TLS 1.3 server that allows **only** `X25519MLKEM768`
- A hybrid client: handshake succeeds
- An x25519-only client: handshake fails with an `SSLException`
- Keystores built at test time with the JDK's `keytool`, no key material in git

`make test`: 19 tests, 99% line coverage, 80% gate in CI.

<!--
I didn't want to just print a list and trust it. HybridTlsTest starts a real server that accepts only the hybrid group. A hybrid client connects; a classical-only client is rejected.
One surprise while building it: JSSE reports the rejection as SSLProtocolException, not SSLHandshakeException, so the test asserts the common parent.
-->

---

# Start with an inventory

```java
for (Provider provider : Security.getProviders()) {
    for (Provider.Service service : provider.getServices()) {
        if (service.getType().equals("KeyPairGenerator") || service.getType().equals("KEM")) {
            findings.add(new Finding(provider.getName() + "/" + service.getType(),
                    service.getAlgorithm(), classify(service.getAlgorithm())));
        }
    }
}
```

Trimmed from `CryptoInventory.java`, which also scans keystores alias by alias.

<!--
Every migration starts with knowing what you use. This is a small start: providers and keystores, flagged as quantum-vulnerable or safe.
A real inventory goes further: TLS endpoints, JWT algorithms, Cipher.getInstance calls in code via Semgrep or CodeQL, HSM key lists, certificate chains. The output is a CBOM, a cryptography bill of materials.
-->

---

<!-- _class: diagram -->

# Where PQC lands in a bank

![h:410](diagrams/bank-pqc-touchpoints.png)

<!--
Red is long-lived confidentiality: core banking data and archives. That's where harvest now, decrypt later hurts most, so it goes first.
Amber is signatures and trust: payments, PKI, HSMs, market infrastructure. Slower, because it depends on vendors and counterparties.
Blue is what the JDK patch largely covers already.
-->

---

# Pitfalls I'd plan for

- **Sizes**: certificate chains, columns, message limits, larger ClientHello
- **Middleboxes**: old firewalls and TLS-inspecting proxies can drop big handshakes
- **HSMs lag software**: check FIPS 140-3 validated ML-KEM and ML-DSA support
- **JDK 17 and 21 estates**: ML-KEM and ML-DSA since October 2026, no hybrid TLS yet: move to 25
- **Home-made combiners**: fine for learning, not for production

None of these is a reason to wait. All of them are reasons to start early.

<!--
These are the things that will cost time. Sizes and middleboxes show up in testing. HSMs show up in procurement. Old JDKs show up in the inventory.
-->

---

# The playbook

1. Inventory your cryptography and build a CBOM
2. Classify data with Mosca: lifetime and exposure
3. Take the quick wins: JDK patch, hybrid TLS, AES-256
4. Build crypto agility: algorithm IDs in formats, policy over hard-coding
5. Go hybrid for long-lived data, then re-encrypt
6. Move signatures, PKI and HSM roots
7. Govern it: board roadmap, regulator reporting, annual review

<!--
If you remember one slide, take this one. Steps one and three you can start next week. Steps four to six are the multi-year program. Step seven is what your regulator will ask about.
-->

---

# Wrapping up

- The standards are final and the JDK ships them
- Hybrid TLS is already on in patched JDK 25 and JDK 27
- The hard part is long-lived data, signatures, PKI and HSMs
- Start with an inventory; the regulator timeline gives you until 2035, Mosca gives you less

Where is your organization on this today: inventory, pilot, or not started?

<!--
That's the summary. I'd love to hear where your team is. Find me after the talk or on LinkedIn.
-->

---

<!-- _class: lead -->
<!-- _footer: '' -->
<!-- _paginate: false -->

# Thank you

## Code, tests, diagrams and slides

[github.com/wallaceespindola/post-quantum-cryptography-java](https://github.com/wallaceespindola/post-quantum-cryptography-java)

**Wallace Espindola**, Solution Architect
linkedin.com/in/wallaceespindola | speakerdeck.com/wallacese

<!--
Everything is in the repo: the Java 25 code, the tests, the research notes with sources, the diagrams and this deck. Thank you.
-->

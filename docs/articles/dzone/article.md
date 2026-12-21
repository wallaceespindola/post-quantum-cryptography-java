<!--
DZone submission metadata
TL;DR: A reference architecture for post-quantum Java in a bank, layer by layer: where hybrid TLS, envelopes and signing go, size budgets, failure modes and the rollout.
Article type: Analysis
Summary (meta description): Post-quantum reference architecture for a bank Java estate: TLS layers, hybrid envelopes, signing, HSM and PKI, agility, size budgets, failure modes, rollout.
Primary zone: Software Design and Architecture. Additional zones: Security, Java.
Tags: post-quantum-cryptography, java, software-architecture, security, tls, banking
-->

# A post-quantum reference architecture for a bank's Java estate

![Dark abstract banner with a padlock at the center of atom-like orbits over a dotted lattice grid, with the words Layer by layer](banner.jpg)

**TL;DR:** A reference architecture for post-quantum Java in a bank, layer by layer: where hybrid TLS, envelopes and signing go, size budgets, failure modes and the rollout.

A bank's Java estate uses public-key cryptography in more places than any single team sees: the TLS endpoints at the edge, the mutual TLS between services, encrypted records in databases and queues, signatures on payment messages, signed archives, keys in hardware security modules (HSMs) and the internal public key infrastructure (PKI) that issues the certificates. Each of those places uses RSA or elliptic-curve cryptography (ECC) today, and each moves to post-quantum cryptography (PQC) through a different mechanism, on a different clock.

The building blocks are no longer the open question. NIST finalized ML-KEM, ML-DSA and SLH-DSA in August 2024 ([FIPS 203, 204 and 205](https://csrc.nist.gov/projects/post-quantum-cryptography)), and JDK 25 ships ML-KEM, ML-DSA, the KDF API and, since the October 2026 Critical Patch Update (CPU), hybrid TLS 1.3 key exchange by default. The open question is architectural: which mechanism goes in which layer, what interfaces sit between the layers, how big the messages get and what breaks when one side of a connection isn't ready.

This article is the solution architect's view of that. It walks through a reference architecture layer by layer, then covers crypto agility, size budgets, failure modes, a CI gate and a rollout order. Every snippet comes from the tested Java 25 code in the [companion repository](https://github.com/wallaceespindola/post-quantum-cryptography-java), and the numbers are measured there on Corretto 25.0.5. It's a reference design, not a report from a live bank rollout.

## The reference architecture at a glance

The figure shows the touchpoints I design around and what each one moves to.

![Architecture diagram of post-quantum touchpoints in a bank: a mobile banking app with ML-DSA code signing connects over TLS to an API gateway using hybrid TLS 1.3; the gateway calls core banking, which uses a hybrid envelope for PII and feeds a payments hub signing ISO 20022 messages with ML-DSA and an archive and audit log store using SLH-DSA and AES-256; an internal PKI and HSM with PQ roots and FIPS 140-3 supplies certificates and keys to the gateway and payments hub; the payments hub sends signed messages to clearing, RTGS and SWIFT over hybrid TLS with PQ signatures](diagrams/bank-pqc-touchpoints.jpg)

*Figure 1: Post-quantum touchpoints in a bank's Java services, by layer.*

| Color | Meaning |
| --- | --- |
| Red | Long-lived data at rest: the most exposure to harvest now, decrypt later |
| Amber | Signatures, PKI and external links: gated by HSMs, vendors and partners |
| Blue | Moves mostly with a JDK update and configuration |

The colors map to three kinds of change. Blue boxes move with the platform. Red boxes need application changes, because the data outlives any TLS session that carried it. Amber boxes depend on parties outside the service team, so their schedule isn't yours to set.

The table below is the same picture as a layer model. I keep it next to every design review, because it answers "which mechanism, which repo example, what does it depend on" for each layer:

| Layer | Post-quantum mechanism | Repo example | Hard dependency |
| --- | --- | --- | --- |
| Edge and TLS termination | Hybrid key exchange `X25519MLKEM768`, fallback kept | `HybridTls.defaultNamedGroups` | Terminator's TLS stack, client support |
| Service-to-service TLS | Hybrid key exchange, hybrid-only on known links | `HybridTls.requireHybrid` | Both ends on a patched JDK 25 |
| Data at rest and messages | Hybrid envelope: X25519 + ML-KEM-768, HKDF, AES-256-GCM | `HybridEnvelope` | Versioned record format, key management |
| Payment signing | ML-DSA-65 | `PaymentSigner` | Field and message size limits, HSM |
| Archive signatures | SLH-DSA-SHA2-128s (Bouncy Castle) | `ArchiveSigner` | Signing throughput, provider patching |
| HSM, KMS and PKI | PQ keys and roots | none (vendor side) | FIPS 140-3 validated firmware |
| Pipeline | Inventory and gate | `CryptoInventory` | Access to built keystores |

Each section below takes one row.

## Edge and TLS termination

The edge is where the public talks to the bank: mobile apps, browsers, partner APIs. [JEP 527](https://openjdk.org/jeps/527) added three hybrid named groups to JSSE (`X25519MLKEM768`, `SecP256r1MLKEM768` and `SecP384r1MLKEM1024`), and on a JDK 25 build with the October 2026 CPU the hybrid group comes first in the default list. Running `make run` in the repo prints the defaults:

```text
TLS groups   [X25519MLKEM768, x25519, secp256r1, secp384r1, secp521r1, x448, ffdhe2048, ffdhe3072, ffdhe4096, ffdhe6144, ffdhe8192]
Hybrid first true
```

The second entry is the design decision at the edge. Clients you don't control send whatever their TLS library supports, so the classical groups have to stay in the list. A client that offers the hybrid group gets protection against recorded traffic; a client that doesn't still connects with `x25519`. For public endpoints I wouldn't change that default.

Two architecture questions matter more than the Java code here. First, where does TLS actually terminate? If a load balancer, CDN or API gateway product terminates it in front of the Java service, the hybrid key exchange depends on that product's TLS stack and not on the JDK. Hybrid groups are widely deployed in browsers and CDNs, so the question is usually about configuration and version, but it has to be asked per hop. Second, what sits on the path? A TLS-inspecting proxy re-terminates the connection, so the segment behind it is only as strong as the groups the proxy offers on its own outbound side.

JEP 527 covers key exchange only. Server authentication in the handshake still uses the classical certificate the server presents, because ML-DSA certificates for TLS authentication are outside its scope. I think that order is right for a bank: recorded traffic is the threat that exists today, and forging a handshake signature needs a quantum computer at the moment of the attack.

## Service-to-service TLS

Inside the bank both ends belong to you, which changes the trade-off. A silent fallback to `x25519` on a settlement link is a downgrade that nobody sees in a dashboard. So on internal links where both sides are known to run a patched JDK 25, I'd allow only the hybrid group. The repo does it per socket, trimmed from `HybridTls.java`:

```java
public static final String HYBRID_GROUP = "X25519MLKEM768";

/** Allow only the hybrid group on this connection: a peer without ML-KEM fails the handshake. */
public static SSLParameters requireHybrid(SSLParameters params) {
    params.setProtocols(new String[] {"TLSv1.3"});
    params.setNamedGroups(new String[] {HYBRID_GROUP});
    return params;
}
```

The same policy can also be set for the whole JVM with a system property, the form the repo's research notes use for a settlement service:

```bash
java -Djdk.tls.namedGroups=X25519MLKEM768,x25519 -jar settlement-service.jar
```

The two knobs have different blast radii, and I'd choose between them on purpose:

| Knob | Scope | Where it lives | Good for |
| --- | --- | --- | --- |
| `jdk.tls.namedGroups` | Every JSSE connection in the JVM, inbound and outbound | Launch config, container image | A service with one role, all peers internal |
| `SSLParameters.setNamedGroups` (JDK 20+) | One socket or engine | Code, driven by per-peer config | A service that talks to public clients and to internal peers |

A typical payments hub does both: it accepts calls from the API gateway and opens links to clearing. A JVM-wide hybrid-only setting would apply to every one of those connections, so the per-connection API, with the group list read from per-peer configuration, is the safer default for mixed services. The JVM-wide property suits single-purpose services whose peers are all known.

One caveat for Spring Boot estates. Embedded Tomcat or Netty on the JDK provider inherit these settings through JSSE. Netty on a native OpenSSL or BoringSSL transport depends on the native library instead, so check each stack before you count it as covered.

## Data at rest and messages: the hybrid envelope

TLS protects bytes on the wire and stops there. A KYC record in a database column, a payment instruction parked on a queue and a nightly backup are encrypted by the application or the storage layer, and an attacker who copies them today can keep them until a quantum computer exists. That's the red layer in Figure 1, and it needs an application-level hybrid envelope.

The repo's envelope runs X25519 and ML-KEM-768 side by side, feeds both shared secrets into HKDF ([JEP 510](https://openjdk.org/jeps/510)) and encrypts with AES-256-GCM. The part that matters to an architect is the record shape and the seal path. Trimmed from `HybridEnvelope.java`:

```java
private static final byte[] LABEL = "pqc-java hybrid envelope v1".getBytes(UTF_8);

/** Everything the recipient needs to decrypt, except its private keys. */
public record Sealed(byte[] ecdhEncapsulation, byte[] mlKemEncapsulation, byte[] iv, byte[] ciphertext) {
}

public static Sealed seal(PublicKey x25519, PublicKey mlKem, byte[] plaintext, byte[] aad)
        throws GeneralSecurityException {
    KEM.Encapsulated ecdh = KEM.getInstance("DHKEM").newEncapsulator(x25519).encapsulate();
    KEM.Encapsulated pq = MlKemKeyExchange.encapsulate(mlKem);
    SecretKey key = combine(ecdh.key(), pq.key(), ecdh.encapsulation(), pq.encapsulation());

    byte[] iv = new byte[IV_BYTES];
    RANDOM.nextBytes(iv);
    Cipher cipher = Cipher.getInstance(CIPHER);
    cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
    cipher.updateAAD(aad);
    return new Sealed(ecdh.encapsulation(), pq.encapsulation(), iv, cipher.doFinal(plaintext));
}
```

Read `Sealed` as a wire format, because that's what it becomes once it's stored. It has four fields, and the measured overhead per record is 1,148 bytes: a 32-byte X25519 encapsulation, a 1,088-byte ML-KEM-768 encapsulation, a 12-byte IV and the 16-byte GCM tag. The `aad` parameter (`payments-v1` in the demo) binds context such as a table name or a message type, so a ciphertext copied into another context fails to decrypt.

Three design points follow for the layer. The recipient holds two private keys (the `RecipientKeys` record pairs them), so key management handles key pairs in twos for every recipient. Sealing per record is simple and costs a kilobyte per record. For high-volume stores I'd encapsulate once per file, partition or batch and encrypt the records under that data key, which is the usual envelope pattern applied to a new KEM. And the class comment is explicit that this is a teaching combiner: in production I'd use a reviewed construction such as HPKE with a hybrid KEM and keep the repo's version as the reference for what it has to do.

## Signing services for payments and archives

Signatures carry the second threat, trust now, forge later. A signature on a payment message or a contract has to stay verifiable for years, and RSA and ECDSA signatures can be forged once their keys can be derived from public keys. I'd treat signing as a service with its own boundary rather than as a library call scattered across applications: a signing API that takes a document and a key reference and returns a signature with its algorithm identifier. That boundary is where the HSM sits and where the algorithm changes later.

Two algorithms land behind it. For payment messages such as ISO 20022 `pacs.008`, ML-DSA-65 from the JDK (`PaymentSigner`). For contracts, statements and audit logs that must stay verifiable for decades, SLH-DSA, whose security rests only on hash functions. The JDK doesn't ship SLH-DSA, so `ArchiveSigner` uses Bouncy Castle, and how it does that is an architecture decision in itself. Trimmed from `ArchiveSigner.java`:

```java
private static final String ALGORITHM = "SLH-DSA";
private static final Provider BC = new BouncyCastleProvider();

public static byte[] sign(PrivateKey key, byte[] document) throws GeneralSecurityException {
    Signature signer = Signature.getInstance(ALGORITHM, BC);
    signer.initSign(key);
    signer.update(document);
    return signer.sign();
}
```

The provider is passed per call. Nothing calls `Security.addProvider`, so Bouncy Castle never enters the JVM-wide provider list. That keeps provider resolution for every other `getInstance` call in the process exactly as it was, keeps the third-party provider confined to the one class that needs it, and makes the inventory scan of installed providers report the JDK's own algorithms instead of whatever a library registered at startup. If you later swap Bouncy Castle for an HSM provider, the change is one field.

Two properties of ML-DSA reach beyond the signing service. Signatures are randomized: the repo's `JdkBehaviorTest` signs the same message twice and asserts that the two signatures differ, so any downstream system that deduplicates or caches by signature bytes needs to change. And signing slowness matters for archives: SLH-DSA-SHA2-128s trades slow signing for 7,856-byte signatures, which suits documents that are signed once and verified rarely, and doesn't suit a per-transaction path.

## HSM, KMS and internal PKI

This layer has the least code and the longest lead time. For many bank use cases a key generated in software through JCA isn't acceptable; it has to be created and used inside an HSM. So the signing service and the envelope's key management both wait on HSM firmware with FIPS 140-3 validated ML-KEM and ML-DSA, and on equivalent support in any cloud key management service (KMS) the bank uses. I'd ask vendors for dates now and write PQC support into the next contract renewal.

Two details from the JDK affect the interface to an HSM or KMS. Private keys are small: the JDK encodes them in PKCS #8 around the seed, 86 bytes for ML-KEM and 54 bytes for ML-DSA, as the repo's tests pin. The PKCS #8 encoding is selectable through the security properties `jdk.mlkem.pkcs8.encoding` and `jdk.mldsa.pkcs8.encoding`, so key import and export between JCA and a key store is a format question to settle per vendor before the first key moves. Plain `"ML-KEM"` and `"ML-DSA"` without a parameter set give ML-KEM-768 and ML-DSA-65, which is fine for a demo and too implicit for a key ceremony; I'd always pass the `NamedParameterSpec` explicitly.

The internal PKI is the slowest box. Root CAs are trusted for 10 to 25 years, so a post-quantum root planned now is not early. Composite certificates that pair a classical and a post-quantum key are still an IETF draft, and TLS authentication with ML-DSA certificates isn't part of JEP 527. My sequencing is post-quantum keys first for message and code signing, where the bank controls both signer and verifier, and post-quantum TLS certificates after the standards and JSSE support settle.

## Crypto agility as a design property

FN-DSA (FIPS 206) is still a draft, HQC is a selected backup KEM whose standard is pending, and parameter sets can change. So the architecture has to absorb the next algorithm change without a rewrite. I'd build agility from four pieces, each with a clear owner in the code base.

- **Algorithm identifiers in a versioned header:** every stored ciphertext and signature carries a format version and the algorithm identifiers that produced it, so data written today stays readable after the default changes. The repo binds the label `pqc-java hybrid envelope v1` into the key derivation, but `Sealed` has no explicit algorithm field, which is the first thing I'd add.
- **Algorithm policy from configuration:** algorithm names, parameter sets and TLS group lists come from configuration or a policy service, not from string literals spread across services. The research notes list a config-driven policy service as an example still to build in the repo, so I can't point to code for it yet.
- **Providers passed per call:** as in `ArchiveSigner`, no global `Security.addProvider`, so a provider change is a local change.
- **Scoped TLS policy:** JVM-wide `jdk.tls.namedGroups` for single-role services, per-socket `setNamedGroups` where one process faces different kinds of peers.

The header is the piece teams skip, and it's the expensive one to retrofit. Here are the fields I'd put in front of every sealed record or detached signature, as a design proposal:

| Field | Example value | Why it's there |
| --- | --- | --- |
| Format version | `1` | Parsers branch on it before reading anything else |
| KEM or signature identifier | `X25519+ML-KEM-768`, `ML-DSA-65` | Decrypt or verify old data after the default moves |
| KDF and AEAD identifiers | `HKDF-SHA256`, `AES-256-GCM` | The symmetric side can change too |
| Key identifier | key reference in the HSM or KMS | Rotation and re-encryption without guessing |

## Size and latency budgets

Post-quantum keys, encapsulations and signatures are many times larger than the classical ones they replace. Measured in the repo (`make run`, Corretto 25.0.5, Bouncy Castle 1.87):

```text
ML-KEM-768   public key 1206 B, encapsulation 1088 B, shared secret 32 B, match=true
Hybrid       envelope overhead 1148 B, round trip=true
ML-DSA-65    public key 1974 B, signature 3309 B, valid=true
SLH-DSA-128s signature 7856 B, valid=true
```

Public keys above are X.509-encoded; the raw ML-KEM-768 key is 1,184 bytes and the raw ML-DSA-65 key 1,952 bytes. Put next to the classical sizes, the budget looks like this:

| Item | Classical | Post-quantum | Where it hurts |
| --- | --- | --- | --- |
| Signature | Ed25519 64 B, ECDSA P-256 about 72 B, RSA-2048 256 B | ML-DSA-44 2,420 B, ML-DSA-65 3,309 B, ML-DSA-87 4,627 B, SLH-DSA-128s 7,856 B | ISO 8583 fields, JWT in HTTP headers, database columns |
| KEM ciphertext | X25519 share 32 B | ML-KEM-512 768 B, ML-KEM-768 1,088 B, ML-KEM-1024 1,568 B | Per-record envelopes, Kafka message limits |
| Public key | X25519 32 B | ML-KEM-768 1,184 B raw, ML-DSA-65 1,952 B raw | Certificates and certificate chains |

For the architecture, three budgets come out of this table. Message formats: an ML-DSA-65 signature fits comfortably in ISO 20022 XML, and it doesn't fit a fixed-length ISO 8583 card field, which is why card payments will follow the schemes and HSM vendors. Storage and brokers: a kilobyte per sealed record and three kilobytes per signature add up in column widths, index sizes and broker message limits, so check them before a policy change and not after the first rejected message. Handshakes: the client's hybrid key share carries an ML-KEM-768 public key next to the X25519 share, and the server answers with a 1,088-byte encapsulation, so the ClientHello grows by more than a kilobyte. A ClientHello that used to fit in one packet may now need more than one, and older firewalls, load balancers and TLS-inspecting proxies can drop such messages. Path testing belongs in the rollout plan for every link you change.

Latency is the budget I can't fill in with numbers. I haven't run JMH benchmarks in the repo yet, so I won't quote timings. What the research notes support qualitatively: ML-KEM is fast, often faster than ECDH, ML-DSA signing is fine, and SLH-DSA signing is slow. For a payment path with a latency target, I'd benchmark ML-DSA signing on the actual HSM before committing to it, because the HSM, not the JVM, will usually set that number.

## Failure modes by layer

A migration that spans years has long periods where one side of a link is ready and the other isn't. These are the failures I'd design for, all grounded in the repo's tests or research notes:

| Situation | What happens | Mitigation |
| --- | --- | --- |
| Classical-only peer, default group list | Handshake succeeds on `x25519`, no error, no post-quantum protection | Measure the negotiated group per link; pin only where both ends are ready |
| Hybrid-only server, x25519-only client | Handshake fails; the client gets `SSLProtocolException` ("Received fatal alert: unexpected_message") | Roll out clients before servers; pin per peer, not per JVM, on mixed services |
| Tampered ML-KEM encapsulation | No error at decapsulation (implicit rejection); the wrong secret surfaces later as `AEADBadTagException` from AES-GCM | Treat a tag failure as possible tampering, not as a corrupt-data bug |
| Wrong-length encapsulation | `DecapsulateException` | Validate envelope field lengths at the parser |
| HSM without ML-DSA or ML-KEM | Keys would have to live in software, often not acceptable | Signing service boundary; keep classical signing behind it until firmware ships |
| JDK 17 or 21 service | ML-KEM and ML-DSA present since 17.0.21 and 21.0.13, but no KDF API and no hybrid TLS | Move to JDK 25; [Oracle's roadmap](https://blogs.oracle.com/java/post-quantum-cryptography-in-long-term-support-jdk-releases) puts hybrid TLS for 17 and 21 in the first half of 2027 |
| Netty on native OpenSSL or BoringSSL | JSSE settings don't apply | Check the native library's group support per stack |

The second row is pinned by a real TLS 1.3 handshake in `HybridTlsTest`. The test starts a local server with `requireHybrid` and a client that offers only `x25519`, trimmed:

```java
@Test
void hybridOnlyServerRejectsClassicalOnlyClient() {
    // No shared key-exchange group: JSSE aborts with a fatal unexpected_message alert.
    assertThrows(SSLProtocolException.class, () -> handshake(false));
}
```

The first and second rows together give the rollout rule for internal links: upgrade and verify both ends under the default list first, then pin. Pinning a server before its clients are ready turns a missing post-quantum property into an outage.

JDK 11 and 8 estates are further behind: Oracle's roadmap puts ML-KEM, ML-DSA and hybrid TLS there in the second half of 2027. For those, I'd plan a JDK move rather than a crypto change.

## A CI gate built on the inventory

While the migration runs, new RSA and EC keys keep arriving through new services, renewed certificates and copied configuration. A pipeline gate stops that drift. The repo's `CryptoInventory` already does the hard part, classifying what a keystore holds. Trimmed from `CryptoInventory.java` (imports, the private constructor and `scanProviders` removed):

```java
public enum Status { QUANTUM_SAFE, QUANTUM_VULNERABLE, SYMMETRIC, REVIEW }

public record Finding(String location, String algorithm, Status status) {
}

public static Status classify(String algorithm) {
    String a = algorithm.toUpperCase();
    if (a.startsWith("ML-KEM") || a.startsWith("ML-DSA") || a.startsWith("SLH-DSA")) {
        return Status.QUANTUM_SAFE;
    }
    if (VULNERABLE.contains(a)) {
        return Status.QUANTUM_VULNERABLE;
    }
    if (a.startsWith("AES") || a.startsWith("HMAC")) {
        return Status.SYMMETRIC;
    }
    return Status.REVIEW;
}

/** Public keys of certificates and secret keys held in a keystore, one finding per alias. */
public static List<Finding> scanKeyStore(KeyStore keyStore, char[] password) throws GeneralSecurityException {
    List<Finding> findings = new ArrayList<>();
    for (String alias : Collections.list(keyStore.aliases())) {
        Certificate cert = keyStore.getCertificate(alias);
        String algorithm = cert != null
                ? cert.getPublicKey().getAlgorithm()
                : algorithmOf(keyStore.getKey(alias, password));
        findings.add(new Finding(keyStore.getType() + ":" + alias, algorithm, classify(algorithm)));
    }
    return findings;
}
```

The repo's test shows the assertion shape a gate needs. It builds a PKCS12 store with one RSA alias and one ML-DSA alias (using the JDK's keytool, so no key material sits in git) and checks each finding by location:

```java
@Test
void keyStoreScanFlagsRsaAndAcceptsMlDsa() throws Exception {
    Map<String, CryptoInventory.Status> byAlias = CryptoInventory
            .scanKeyStore(TestKeyStores.mixed(dir), TestKeyStores.PASSWORD).stream()
            .collect(Collectors.toMap(CryptoInventory.Finding::location, CryptoInventory.Finding::status));

    assertEquals(QUANTUM_VULNERABLE, byAlias.get("PKCS12:legacy-rsa"));
    assertEquals(QUANTUM_SAFE, byAlias.get("PKCS12:signing-mldsa"));
}
```

The gate I'd build from this is a small step in the build that runs `scanKeyStore` over every keystore and truststore the service packages and compares the findings against a committed baseline keyed by `location`. A new `QUANTUM_VULNERABLE` location fails the build unless the baseline lists it with an expiry date. Existing keys stay in the baseline and show up in the inventory, so the gate blocks growth without blocking the build on day one. `REVIEW` fails too: an algorithm the classifier doesn't know should reach a person, not pass silently. The `location` string is what makes the baseline stable across builds, and the whole gate runs in plain JUnit, so it needs no new build tooling.

The gate covers keystores only. Keys in an HSM, algorithm names in source code and JWT `alg` headers need other scanners (Semgrep or CodeQL rules for hard-coded `Cipher.getInstance` and `KeyPairGenerator.getInstance` calls, HSM key listings). The provider scan in the same class is useful for the inventory and useless as a gate: a stock JVM offers 12 quantum-vulnerable key-pair and KEM services in the repo's run, because providers offer algorithms and applications choose them. All findings feed a Cryptography Bill of Materials (CBOM) in [CycloneDX](https://cyclonedx.org/) format.

![Modern data center aisle with rows of white server cabinets](images/data-center.jpg)

*Photo by [Tony Marinescu](https://unsplash.com/@tonymarinescu) on [Unsplash](https://unsplash.com/photos/fImCPTZ026U)*

## Context in brief: the clock

The rollout order depends on dates outside the architecture, so here they are in brief. NIST's [final IR 8547](https://nvlpubs.nist.gov/nistpubs/ir/2026/NIST.IR.8547.pdf) deprecates quantum-vulnerable public-key algorithms after 2030 and disallows them after 2035. The [EU coordinated roadmap](https://digital-strategy.ec.europa.eu/en/library/coordinated-implementation-roadmap-transition-post-quantum-cryptography) expects high-risk use cases, finance included, to be done by the end of 2030. In Switzerland, according to [EY's summary of FINMA Guidance 05/2026](https://www.ey.com/en_ch/insights/cybersecurity/finma-guidance-on-quantum-computing-risk), banks are expected to have a board-approved roadmap by mid-2027. Harvest now, decrypt later means long-lived data is exposed before any of those dates, which is why the rollout below starts with transport and data at rest.

## A sequenced rollout

![Gantt chart of a bank's post-quantum migration from 2026 to 2035: crypto inventory and CBOM 2026 to mid-2027; quick wins with JDK CPU, hybrid TLS and AES-256 from late 2026 to mid-2027; crypto agility in services 2027 to mid-2029; hybrid KEM for long-lived data and re-encryption mid-2027 to 2030; PQ signatures, PKI and HSM roots 2028 to 2032; retiring RSA and ECC 2031 to 2035. Regulator milestones: FINMA board-approved roadmap mid-2027, MAS plans due June 2027 as a proposal, EU high-risk use cases done by 2030, NIST IR 8547 deprecating RSA and ECC after 2030, and NIST disallowing them with the G7 planning horizon in 2035](diagrams/migration-roadmap.jpg)

*Figure 2: The rollout from 2026 to 2035. Phase lengths are my own estimate for a large estate.*

| Element | Meaning |
| --- | --- |
| Bar | A rollout phase, overlapping with the next |
| Diamond | A regulator or standards milestone |

The order follows the layers, from the cheapest change with the widest coverage to the slowest dependency:

1. Turn on the inventory and the CI gate, so the baseline exists and stops growing before anything else moves.
2. Patch every JDK 25 runtime to the October 2026 CPU or later and move AES-128 to AES-256. Hybrid key exchange is then on for every JSSE connection whose peer supports it.
3. Check the edge: which product terminates TLS, which groups it offers, and whether the path passes a larger ClientHello.
4. Pin `X25519MLKEM768` on internal links, one link at a time, after both ends are upgraded and the path is tested. Clients first, then servers.
5. Add the versioned header and move algorithm names into configuration, before writing any long-lived post-quantum data.
6. Introduce the hybrid envelope for long-lived data at rest and in queues, using a reviewed construction, then re-encrypt the archives that matter most.
7. Move payment and archive signing behind the signing service, on ML-DSA and SLH-DSA, as HSM firmware allows.
8. Plan the post-quantum PKI roots, then retire RSA and ECC as the deprecation dates approach.

Steps 1 to 4 need no application code beyond configuration and a test. Steps 5 to 8 are where the engineering budget goes.

## Trade-offs and where this doesn't fit

The architecture has costs, and some of them change the order.

- **Hybrid-only is an availability trade:** it removes the silent downgrade and adds a hard failure for any peer that isn't ready. Keep it to links with known, tested ends.
- **Envelopes cost size and keys:** a kilobyte per sealed record and two key pairs per recipient. Batch the encapsulation where volume is high.
- **Bouncy Castle is another provider to patch:** it's the only source of SLH-DSA, and 1.87 was itself a security release. Keep it per call and in one class.
- **HSMs set the pace of signatures:** the signing service can be ready years before the keys can move into hardware.
- **No performance numbers yet:** the sizes are measured; the timings aren't. Benchmark on your own HSMs and paths.

Short-lived authentication between internal services is where I'd spend the least effort. Tokens that live for minutes have little value to someone recording traffic, and the JOSE post-quantum algorithm identifiers are, as far as I can tell, still drafts. Put them in the inventory and leave them for later.

## Summary

- Map each layer to its mechanism: hybrid key exchange at the edge and between services, a hybrid envelope for long-lived data, ML-DSA and SLH-DSA behind a signing service, and HSM, KMS and PKI as the slowest dependency.
- Keep the fallback at the edge, pin `X25519MLKEM768` on internal links with known ends, and choose between `jdk.tls.namedGroups` and per-socket `setNamedGroups` by how many kinds of peers a service has.
- Build agility in from the start: algorithm identifiers in a versioned header, algorithms from configuration, providers passed per call.
- Budget for size (3,309-byte ML-DSA-65 signatures, 1,148 bytes of envelope overhead, a ClientHello more than a kilobyte larger) and measure latency before committing a payment path.
- Gate new RSA and EC keys in CI with a baseline, and roll out clients before servers.

I'm curious how others are drawing these boundaries, especially whether signing sits behind a shared service in your estate or still lives inside each application. Let me know in the comments.

**Examples repository:** every example in this article (the Java 25 code, the JUnit tests, the diagrams and the research notes) is in <https://github.com/wallaceespindola/post-quantum-cryptography-java>.

Need more tech insights?<br>
Check out my GitHub, LinkedIn, and Speaker Deck.<br>
Happy coding!

Wallace Espindola, Solution Architect

GitHub: <https://github.com/wallaceespindola/><br>
LinkedIn: <https://www.linkedin.com/in/wallaceespindola/><br>
Speaker Deck: <https://speakerdeck.com/wallacese>

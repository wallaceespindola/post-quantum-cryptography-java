![Dark amber banner with a glowing padlock inside orbiting ellipses over a lattice of points, with the words Tested PQC in Java](banner.png)

# FIPS 203 to tested Java: quantum-safe payments on JDK 25

**TL;DR:** Post-quantum cryptography in Java is now mostly plain JCA: JDK 25 ships ML-KEM, ML-DSA, HKDF and, since the October 2026 update, hybrid TLS. This walkthrough shows six small classes, the design choice behind each one and the JUnit test that pins it.

**Minimum JDK version:** The hybrid TLS parts of this article require JDK 25.0.5 or later. On JDK 25 GA and on 25.0.2, four of the 19 tests fail and the build ends with a failure: two in `HybridTlsTest`, including `currentJdkPrefersTheHybridGroup`, because those builds have no hybrid group, and two in `JdkBehaviorTest`, because they encode ML-KEM and ML-DSA private keys differently.

---

## Introduction

Payment systems rely on key exchange, long-term encryption and signatures, and a quantum computer would break the public-key part of all three. Traffic recorded today can be decrypted later. This article shows what post-quantum cryptography in Java looks like on JDK 25, with tested code.

NIST finalized FIPS 203, 204 and 205 in August 2024, and the Java side is small. JDK 24 added ML-KEM ([JEP 496](https://openjdk.org/jeps/496)) and ML-DSA ([JEP 497](https://openjdk.org/jeps/497)), JDK 25 finalized the Key Derivation Function API ([JEP 510](https://openjdk.org/jeps/510)), with HKDF as the algorithm delivered with it, and hybrid TLS 1.3 key exchange ([JEP 527](https://openjdk.org/jeps/527)) came with JDK 27 and was backported to JDK 25 in the October 2026 Critical Patch Update.

A note on scope: the six classes are general-purpose wrappers, and payments appear as sample data. What is covered is confidentiality against harvest-now-decrypt-later attacks and ML-DSA signatures over bytes. What is not covered: TLS certificates, keys held in an HSM, and how a signature is carried inside an ISO 20022 message.

The code is in the [companion GitHub repository](https://github.com/wallaceespindola/post-quantum-cryptography-java), and the sizes below come from `make run` on Corretto 25.0.5 with Bouncy Castle 1.87. Listings omit the package line and JDK imports; the rest is copied unchanged.

![Component diagram of the six post-quantum cryptography classes in Java and the JDK 25 APIs they call: KEM, KDF, Cipher, Signature, SSLParameters and KeyStore, plus Bouncy Castle for SLH-DSA](diagrams/pqc-classes-apis.png)

*Figure 1. The six classes and the APIs they call. Only `ArchiveSigner` leaves the JDK.*

## Design choices for post-quantum cryptography in Java

Four decisions shape the project:

- Plain JCA first: JDK algorithms are called with no provider argument, so a later provider swap is configuration, not a rewrite.
- Bouncy Castle only for the gap: SLH-DSA, passed per call, never registered globally.
- KEM instead of RSA key wrap: with RSA-OAEP you pick an AES key and wrap it. A KEM produces the secret and an encapsulation to send. Key-wrapping code changes shape.
- Hybrid where it's cheap: the envelope and the TLS group combine X25519 with ML-KEM-768, so an attacker has to break both.

## ML-KEM: post-quantum key exchange in Java

`MlKemKeyExchange` wraps FIPS 203 behind the `javax.crypto.KEM` API from [JEP 452](https://openjdk.org/jeps/452):

```java
/** ML-KEM (FIPS 203) key encapsulation with the JDK's built-in provider (JEP 496, JDK 24+). */
public final class MlKemKeyExchange {

    private static final String ALGORITHM = "ML-KEM";

    private MlKemKeyExchange() {
    }

    /** Key pair for the receiving side, for example a bank's settlement service. */
    public static KeyPair generateKeyPair(NamedParameterSpec params) throws GeneralSecurityException {
        KeyPairGenerator kpg = KeyPairGenerator.getInstance(ALGORITHM);
        kpg.initialize(params);
        return kpg.generateKeyPair();
    }

    /** Sender side: a fresh 32-byte shared secret plus the encapsulation to send to the key owner. */
    public static KEM.Encapsulated encapsulate(PublicKey recipient) throws GeneralSecurityException {
        return KEM.getInstance(ALGORITHM).newEncapsulator(recipient).encapsulate();
    }

    /** Receiver side: recovers the same shared secret from the encapsulation. */
    public static SecretKey decapsulate(PrivateKey own, byte[] encapsulation) throws GeneralSecurityException {
        return KEM.getInstance(ALGORITHM).newDecapsulator(own).decapsulate(encapsulation);
    }
}
```

The parameter set is an argument, so the same code serves ML-KEM-512, 768 and 1024. With ML-KEM-768 the encoded public key is 1,206 bytes (1,184 raw), the encapsulation 1,088 bytes and the shared secret 32 bytes.

ML-KEM uses implicit rejection: for inputs of the correct length, a tampered encapsulation doesn't make `decapsulate` throw, it returns a different secret. The failure only appears at the next authenticated step. A truncated encapsulation does throw, with a `DecapsulateException`.

## The hybrid envelope

`HybridEnvelope` holds most of the decisions. A reader needs both an X25519 and an ML-KEM-768 private key:

```java
/**
 * Hybrid envelope encryption: X25519 (classical) + ML-KEM-768 (post-quantum), both secrets fed into HKDF
 * (JEP 510), then AES-256-GCM. An attacker has to break both key exchanges to read the payload.
 *
 * <p>Teaching combiner. Production should use a reviewed construction such as HPKE with a hybrid KEM, from an
 * external library: JDK 25 has no HPKE cipher.
 *
 * <p>The envelope does not authenticate the sender: anyone with the recipient's public keys can seal. Sign the
 * content with {@link PaymentSigner} when the origin matters.
 */
public final class HybridEnvelope {

    private static final String CIPHER = "AES/GCM/NoPadding";
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final int KEY_BYTES = 32;
    private static final byte[] LABEL = "pqc-java hybrid envelope v1".getBytes(UTF_8);
    private static final SecureRandom RANDOM = new SecureRandom();

    private HybridEnvelope() {
    }

    /** The recipient's two key pairs: one classical, one post-quantum. */
    public record RecipientKeys(KeyPair x25519, KeyPair mlKem) {

        public static RecipientKeys generate() throws GeneralSecurityException {
            KeyPair classical = KeyPairGenerator.getInstance("X25519").generateKeyPair();
            KeyPair pq = MlKemKeyExchange.generateKeyPair(NamedParameterSpec.ML_KEM_768);
            return new RecipientKeys(classical, pq);
        }
    }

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

    public static byte[] open(RecipientKeys keys, Sealed sealed, byte[] aad) throws GeneralSecurityException {
        SecretKey classical = KEM.getInstance("DHKEM").newDecapsulator(keys.x25519().getPrivate())
                .decapsulate(sealed.ecdhEncapsulation());
        SecretKey pq = MlKemKeyExchange.decapsulate(keys.mlKem().getPrivate(), sealed.mlKemEncapsulation());
        SecretKey key = combine(classical, pq, sealed.ecdhEncapsulation(), sealed.mlKemEncapsulation());

        Cipher cipher = Cipher.getInstance(CIPHER);
        cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, sealed.iv()));
        cipher.updateAAD(aad);
        return cipher.doFinal(sealed.ciphertext());
    }

    /** Both shared secrets go into HKDF; both encapsulations are bound into the context info. */
    static SecretKey combine(SecretKey classical, SecretKey pq, byte[] ecdhEnc, byte[] mlKemEnc)
            throws GeneralSecurityException {
        ByteArrayOutputStream info = new ByteArrayOutputStream();
        info.writeBytes(LABEL);
        info.writeBytes(ecdhEnc);
        info.writeBytes(mlKemEnc);
        AlgorithmParameterSpec params = HKDFParameterSpec.ofExtract()
                .addIKM(classical)
                .addIKM(pq)
                .thenExpand(info.toByteArray(), KEY_BYTES);
        return KDF.getInstance("HKDF-SHA256").deriveKey("AES", params);
    }
}
```

The classical half uses the JDK's RFC 9180 `DHKEM`, so both halves share one KEM shape instead of mixing in `KeyAgreement`.

`combine` feeds both secrets into HKDF-SHA256 and writes a label plus both encapsulations into `info`, which ties the key to exactly the bytes that were sent. Any change to either half gives a different key, so one flipped bit ends in an `AEADBadTagException` from GCM.

The `aad` (`payments-v1` in the tests) is authenticated, not encrypted, so a record sealed for one message version can't be opened as another. Every seal derives a fresh key, so a random 12-byte IV is safe. The overhead is 1,148 bytes: 32 for DHKEM, 1,088 for ML-KEM, 12 for the IV and 16 for the tag.

As the Javadoc says, this is a teaching combiner. It binds the encapsulations but, unlike IETF hybrid designs, not the public keys. In production I'd use a reviewed construction such as HPKE with a hybrid KEM. HPKE is not available as a JDK cipher on JDK 25, so that means an external HPKE implementation combined with the hybrid KEM, not a JDK-provided cipher.

The envelope also doesn't authenticate the sender. `HybridEnvelope.seal` needs only the recipient's public keys, so anyone can produce an envelope that `open` accepts. The GCM tag protects integrity in transit, not origin. In a payment flow, combine the envelope with `PaymentSigner` from the next section: the signature is what authenticates the sender, and it should be verified before the decrypted content is trusted. The companion code shows the two classes separately.

## Post-quantum payment signatures in Java with ML-DSA

`PaymentSigner` signs a `pacs.008` credit transfer with the JDK provider only:

```java
/** ML-DSA (FIPS 204) signatures for payment messages such as ISO 20022 pacs.008 (JEP 497, JDK 24+). */
public final class PaymentSigner {

    private static final String ALGORITHM = "ML-DSA";

    private PaymentSigner() {
    }

    public static KeyPair generateKeyPair(NamedParameterSpec params) throws GeneralSecurityException {
        KeyPairGenerator kpg = KeyPairGenerator.getInstance(ALGORITHM);
        kpg.initialize(params);
        return kpg.generateKeyPair();
    }

    public static byte[] sign(PrivateKey key, byte[] message) throws GeneralSecurityException {
        Signature signer = Signature.getInstance(ALGORITHM);
        signer.initSign(key);
        signer.update(message);
        return signer.sign();
    }

    public static boolean verify(PublicKey key, byte[] message, byte[] signature) throws GeneralSecurityException {
        Signature verifier = Signature.getInstance(ALGORITHM);
        verifier.initVerify(key);
        verifier.update(message);
        return verifier.verify(signature);
    }
}
```

It reads like any RSA or ECDSA `Signature` code. The difference is size: an ML-DSA-65 signature is 3,309 bytes and the encoded public key 1,974, against 64 bytes for an Ed25519 signature and 256 for RSA-2048. That fits XML or JSON, not a fixed ISO 8583 field.

## SLH-DSA for archives, with Bouncy Castle per call

Contracts and audit logs are verified for decades. SLH-DSA suits them because it rests on hash functions only. The JDK doesn't ship it:

```java
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.bouncycastle.jcajce.spec.SLHDSAParameterSpec;

/**
 * SLH-DSA (FIPS 205) hash-based signatures for long-term archives: contracts, audit logs, statements.
 * The JDK does not ship SLH-DSA, so this class uses Bouncy Castle, passed per call instead of being
 * registered globally.
 */
public final class ArchiveSigner {

    private static final String ALGORITHM = "SLH-DSA";
    private static final Provider BC = new BouncyCastleProvider();

    private ArchiveSigner() {
    }

    /** SLH-DSA-SHA2-128s: small signatures (7,856 bytes) at the cost of slow signing. */
    public static KeyPair generateKeyPair() throws GeneralSecurityException {
        KeyPairGenerator kpg = KeyPairGenerator.getInstance(ALGORITHM, BC);
        kpg.initialize(SLHDSAParameterSpec.slh_dsa_sha2_128s);
        return kpg.generateKeyPair();
    }

    public static byte[] sign(PrivateKey key, byte[] document) throws GeneralSecurityException {
        Signature signer = Signature.getInstance(ALGORITHM, BC);
        signer.initSign(key);
        signer.update(document);
        return signer.sign();
    }

    public static boolean verify(PublicKey key, byte[] document, byte[] signature) throws GeneralSecurityException {
        Signature verifier = Signature.getInstance(ALGORITHM, BC);
        verifier.initVerify(key);
        verifier.update(document);
        return verifier.verify(signature);
    }
}
```

`BC` is a private provider instance passed to each `getInstance` call. `Security.addProvider` appends Bouncy Castle at the lowest priority, so it mostly fills gaps; the common shortcut `Security.insertProviderAt(bc, 1)` makes it first for every ML-KEM and ML-DSA lookup in the JVM. Passing it per call keeps it inside one class.

![Close-up of a blue circuit board with chips and traces](images/circuit-board.jpg)

*Photo by [Umberto](https://unsplash.com/@umby) on [Unsplash](https://unsplash.com/photos/jXd2FSvcRr8)*

## Post-quantum TLS in Java: pin only where you know both ends

On a current JDK 25 build, TLS needs no code. `HybridTls` checks the default and pins the group where you control both sides:

```java
/**
 * Hybrid TLS 1.3 key exchange (JEP 527). Default in JDK 27 and in JDK 25 from the October 2026 CPU:
 * no code change needed. This class only inspects the defaults and pins the hybrid group for links
 * where both ends are known to support it.
 */
public final class HybridTls {

    public static final String HYBRID_GROUP = "X25519MLKEM768";

    private HybridTls() {
    }

    public static List<String> defaultNamedGroups() throws GeneralSecurityException {
        SSLContext ctx = SSLContext.getInstance("TLSv1.3");
        ctx.init(null, null, null);
        return List.of(ctx.getDefaultSSLParameters().getNamedGroups());
    }

    /** True when this JVM offers the hybrid group first, as JEP 527 does by default. */
    public static boolean hybridPreferred() throws GeneralSecurityException {
        List<String> groups = defaultNamedGroups();
        return !groups.isEmpty() && HYBRID_GROUP.equals(groups.getFirst());
    }

    /** Allow only the hybrid group on this connection: a peer without ML-KEM fails the handshake. */
    public static SSLParameters requireHybrid(SSLParameters params) {
        params.setProtocols(new String[] {"TLSv1.3"});
        params.setNamedGroups(new String[] {HYBRID_GROUP});
        return params;
    }
}
```

On Corretto 25.0.5, `defaultNamedGroups()` lists `X25519MLKEM768` first, then `x25519` and the classical groups. A peer without ML-KEM falls back to `x25519`. That fallback is why I wouldn't call `requireHybrid` everywhere: on a public endpoint, any peer without ML-KEM can't connect.

Between the bank's own services, or with a partner that confirmed support, pinning is reasonable: a downgrade fails loudly. The `jdk.tls.namedGroups` property does it without code, but it is JVM-wide, so use it only on services whose every peer is known. JEP 527 covers key exchange only; certificates stay RSA or ECDSA. JAVAPRO has a separate article on [JEP 527 and hybrid key exchange in JSSE](https://javapro.io/2026/11/10/java-27s-post-quantum-tls-handshake-how-jep-527-brings-hybrid-key-exchange-to-jsse/).

## Crypto inventory of a JVM

Moving a Java system to post-quantum cryptography starts with "what do we use today?". `CryptoInventory` answers part of it from inside the JVM:

```java
/** First step of a migration: find the quantum-vulnerable algorithms a JVM exposes and its keystores hold. */
public final class CryptoInventory {

    public enum Status { QUANTUM_SAFE, QUANTUM_VULNERABLE, SYMMETRIC, REVIEW }

    public record Finding(String location, String algorithm, Status status) {
    }

    private static final Set<String> VULNERABLE = Set.of(
            "RSA", "RSASSA-PSS", "EC", "DSA", "DH", "DIFFIEHELLMAN", "DHKEM",
            "X25519", "X448", "XDH", "ED25519", "ED448", "EDDSA");

    private CryptoInventory() {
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

    /** Key-pair generators and KEMs offered by every installed provider. */
    public static List<Finding> scanProviders() {
        List<Finding> findings = new ArrayList<>();
        for (Provider provider : Security.getProviders()) {
            for (Provider.Service service : provider.getServices()) {
                if (service.getType().equals("KeyPairGenerator") || service.getType().equals("KEM")) {
                    findings.add(new Finding(provider.getName() + "/" + service.getType(),
                            service.getAlgorithm(), classify(service.getAlgorithm())));
                }
            }
        }
        return findings;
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

    private static String algorithmOf(Key key) {
        return key == null ? "UNKNOWN" : key.getAlgorithm();
    }
}
```

`scanProviders` finds 12 quantum-vulnerable services on Corretto 25.0.5, the same 12 as on JDK 25 GA and 21.0.13. The scan lists what the JDK providers offer, not what an application actually uses; it is an inventory, not a usage audit. `scanKeyStore` reports one finding per alias. `REVIEW` is deliberate: an unknown name goes to a person for review.

## Testing post-quantum cryptography in Java

`make test` runs 19 JUnit 6 tests with 99% line coverage against a JaCoCo gate at 80%:

| Property | Test |
|----------|------|
| Same 32-byte secret, 1,088-byte encapsulation | `MlKemKeyExchangeTest.bothSidesDeriveTheSameSecret` |
| Tampered encapsulation: other secret, no exception | `MlKemKeyExchangeTest.tamperedEncapsulation...` |
| Round trip, wrong AAD, tampered ML-KEM half, wrong recipient | `HybridEnvelopeTest` (four tests) |
| ML-DSA-65 3,309 B and SLH-DSA 7,856 B, one flipped bit fails | `SignerTest` (two tests) |
| This JDK offers the hybrid group first | `HybridTlsTest.currentJdkPrefersTheHybridGroup` |
| Hybrid-only server accepts hybrid, rejects x25519-only | `HybridTlsTest` (two handshake tests) |
| Sizes per parameter set, randomized ML-DSA signatures, wrong-length encapsulation throws, encapsulations bound into the key | `JdkBehaviorTest` (four tests) |
| RSA flagged, ML-DSA accepted in a PKCS12 keystore | `CryptoInventoryTest.keyStoreScan...` |

The implicit rejection test keeps anyone from "fixing" the missing exception (one method, trimmed from the class):

```java
    @Test
    void tamperedEncapsulationYieldsADifferentSecretNotAnException() throws Exception {
        KeyPair bank = MlKemKeyExchange.generateKeyPair(NamedParameterSpec.ML_KEM_768);
        KEM.Encapsulated sent = MlKemKeyExchange.encapsulate(bank.getPublic());
        byte[] tampered = sent.encapsulation().clone();
        tampered[0] ^= 1;

        // ML-KEM uses implicit rejection: the failure shows up later, when AES-GCM cannot authenticate.
        SecretKey received = MlKemKeyExchange.decapsulate(bank.getPrivate(), tampered);
        assertFalse(Arrays.equals(sent.key().getEncoded(), received.getEncoded()));
    }
```

The handshake tests run real TLS 1.3 on a local port against a server that allows only `X25519MLKEM768` (helper trimmed from `HybridTlsTest`):

```java
    /** Local TLS 1.3 server that allows only X25519MLKEM768; the client offers hybrid or only x25519. */
    private static void handshake(boolean clientOffersHybrid) throws Exception {
        SSLContext ctx = context(TestKeyStores.rsa(dir));
        try (SSLServerSocket server = (SSLServerSocket) ctx.getServerSocketFactory().createServerSocket(0)) {
            server.setSSLParameters(HybridTls.requireHybrid(server.getSSLParameters()));
            CompletableFuture<Void> accepted = CompletableFuture.runAsync(() -> {
                try (SSLSocket s = (SSLSocket) server.accept()) {
                    s.startHandshake();
                } catch (IOException ignored) {
                    // the client side reports the outcome
                }
            });
            try (SSLSocket client = (SSLSocket) ctx.getSocketFactory().createSocket("localhost", server.getLocalPort())) {
                var params = client.getSSLParameters();
                if (clientOffersHybrid) {
                    HybridTls.requireHybrid(params);
                } else {
                    params.setNamedGroups(new String[] {"x25519"});
                }
                client.setSSLParameters(params);
                client.startHandshake();
            } finally {
                accepted.get(10, TimeUnit.SECONDS);
            }
        }
    }
```

With no shared group, JSSE aborts and the client gets an `SSLProtocolException`, which the test asserts directly. The timeout on `accepted.get` keeps a stuck server from hanging the build.

![Sequence diagram of HybridTlsTest: a server restricted to X25519MLKEM768 completes a handshake with a hybrid client and rejects an x25519-only client](diagrams/hybrid-tls-test-sequence.png)

*Figure 2. Two handshake tests against one hybrid-only server.*

On JDK 25 builds older than the October 2026 update (25.0.5), `currentJdkPrefersTheHybridGroup` and `hybridOnlyServerAcceptsHybridClient` fail, which makes them a canary for stale base images. On JDK 25 GA and 25.0.2, two `JdkBehaviorTest` tests fail as well, because they pin the shorter seed encoding of private keys that later updates use.

`TestKeyStores` runs the JDK's own `keytool` into a JUnit `@TempDir`, so the repo holds no key material. The mixed keystore adds an alias made with `-keyalg ML-DSA-65`, which `keytool` on JDK 25 accepts. `DemoTest` runs the demo end to end.

## Build essentials

The `pom.xml` targets Java 25 with one runtime dependency (trimmed):

```xml
<properties>
    <maven.compiler.release>25</maven.compiler.release>
    <project.build.sourceEncoding>UTF-8</project.build.sourceEncoding>
    <bouncycastle.version>1.87</bouncycastle.version>
    <junit.version>6.1.3</junit.version>
</properties>
<dependencies>
    <!-- Only for SLH-DSA (FIPS 205), which the JDK does not ship. Everything else is plain JCA. -->
    <dependency>
        <groupId>org.bouncycastle</groupId>
        <artifactId>bcprov-jdk18on</artifactId>
        <version>${bouncycastle.version}</version>
    </dependency>
</dependencies>
```

JaCoCo 0.8.16 fails `mvn verify` below 80% line coverage.

## Limits

- **Key storage:** keys live in software. Many bank use cases need an HSM, and HSM support lags the JDK.
- **The combiner:** no public-key binding and no algorithm identifier in the format, which a real format needs to survive the next migration.
- **The inventory:** name-based, no key sizes, one JVM. Code, endpoints and certificates need other tools feeding a CycloneDX CBOM.
- **TLS:** only key exchange is post-quantum, and large hybrid ClientHello messages can trip old middleboxes. Test them before pinning.
- **Older JDKs and speed:** As of the October 2026 updates, JDK [17.0.21](https://www.oracle.com/java/technologies/javase/17-0-21-relnotes.html) and [21.0.13](https://www.oracle.com/java/technologies/javase/21-0-13-relnotes.html) have ML-KEM and ML-DSA, but no KDF API or hybrid TLS. Nothing here is benchmarked; use JMH before quoting numbers.

## Conclusion

On JDK 25, post-quantum cryptography in Java is mostly plain JCA, payments included. Review the code around the calls: the KEM shape, the HKDF info, the AAD, the provider scope and where to pin a TLS group. Most have a test that fails if someone changes them; the provider scope still relies on review.

Which would your team's review catch first: a missing AAD, a globally registered provider or a pinned TLS group on a public endpoint?

## References

- NIST FIPS 203, 204 and 205, [csrc.nist.gov](https://csrc.nist.gov/projects/post-quantum-cryptography)
- JEP 452: Key Encapsulation Mechanism API, [openjdk.org](https://openjdk.org/jeps/452)
- JEP 496: ML-KEM, [openjdk.org](https://openjdk.org/jeps/496)
- JEP 497: ML-DSA, [openjdk.org](https://openjdk.org/jeps/497)
- JEP 510: Key Derivation Function API, [openjdk.org](https://openjdk.org/jeps/510)
- JEP 527: Post-Quantum Hybrid Key Exchange for TLS 1.3, [openjdk.org](https://openjdk.org/jeps/527)
- JDK 25.0.5 release notes (hybrid TLS), [oracle.com](https://www.oracle.com/java/technologies/javase/25-0-5-relnotes.html)
- JDK 21.0.13 release notes (ML-KEM and ML-DSA), [oracle.com](https://www.oracle.com/java/technologies/javase/21-0-13-relnotes.html)
- JDK 17.0.21 release notes (ML-KEM and ML-DSA), [oracle.com](https://www.oracle.com/java/technologies/javase/17-0-21-relnotes.html)
- Bouncy Castle release notes, [bouncycastle.org](https://bouncycastle.org/latest_releases.html)

---

**Examples repository:** every example in this article (the Java 25 code, the JUnit tests, the diagrams and the research notes) is in the [companion GitHub repository](https://github.com/wallaceespindola/post-quantum-cryptography-java).

---

## Author bio

Wallace Espindola is a senior software engineer and solution architect working with Java/Spring Boot, Python/FastAPI and microservices on Kubernetes and OpenShift. He keeps tested examples for each topic he writes about on GitHub.

Reach him on [LinkedIn](https://www.linkedin.com/in/wallaceespindola/) or check out his projects on [GitHub](https://github.com/wallaceespindola/).

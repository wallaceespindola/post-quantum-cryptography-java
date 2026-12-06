---
title: "What I learned building a hybrid post-quantum envelope in Java 25"
platform: Hashnode
author: Wallace Espindola
subtitle: "A build log with plain JCA: a missing import, a KEM that doesn't throw, a TLS exception with the wrong name and an HKDF combiner that needed more input"
description: "Building an X25519 + ML-KEM-768 envelope, hybrid TLS and SLH-DSA in Java 25: the dead ends, the fixes and the JUnit tests that pin each one."
tags: [java, cryptography, security, testing, post-quantum-cryptography]
---

![Abstract layered lattice of light over a dark background, suggesting two keys combined into one](banner.png)

# What I learned building a hybrid post-quantum envelope in Java 25

Wallace Espindola, Solution Architect · [GitHub](https://github.com/wallaceespindola/) · [LinkedIn](https://www.linkedin.com/in/wallaceespindola/)

**TL;DR:** I built a hybrid X25519 plus ML-KEM-768 envelope, a hybrid TLS test and two signers on plain Java 25. Seven things went wrong on the way, from a missing import to a KEM that never throws, and each fix now has a JUnit test behind it.

The goal I set myself was small and concrete. Encrypt a payment record so that an attacker has to break both a classical key exchange and a post-quantum one to read it, using only what Java 25 ships: `KEM` for X25519 and ML-KEM-768, the new `KDF` API for HKDF and `Cipher` for AES-256-GCM. Around that envelope I wanted the rest of what a bank's Java service would touch first: ML-DSA signatures on a `pacs.008` message, SLH-DSA for archives, a check of which TLS key exchange the JVM offers first and a small crypto inventory.

All of it lives in [post-quantum-cryptography-java](https://github.com/wallaceespindola/post-quantum-cryptography-java). On Corretto 25.0.5 (October 2026 CPU) with Bouncy Castle 1.87, `make test` runs 15 JUnit tests at 98% line coverage behind an 80% JaCoCo gate, and `make run` prints the sizes the classes produce.

This is the build log: the first version, what broke, the fix, and which test keeps the fix in place. It isn't an introduction to post-quantum cryptography or a migration plan for a bank, and the envelope is a teaching combiner, not something I'd ship. I come back to that at the end.

## The shape I was aiming for

The envelope follows the same idea as the `X25519MLKEM768` group in TLS 1.3: run two key exchanges, feed both secrets into one key derivation, and encrypt with the result. Here's the flow as the repo implements it:

![Sequence diagram of the hybrid envelope: the bank publishes an X25519 and an ML-KEM-768 public key, the payment gateway encapsulates against both, feeds both secrets and both encapsulations into HKDF-SHA256, encrypts the record with AES-256-GCM and sends both encapsulations, the IV and the ciphertext; the bank decapsulates both and derives the same key](diagrams/hybrid-envelope.png)

If a quantum computer breaks X25519 one day, the ML-KEM half still holds. If ML-KEM turns out weaker than expected, X25519 still holds. That's the argument for hybrid during the transition. The envelope adds 1,148 bytes to the record in the demo output, most of it the 1,088-byte ML-KEM-768 encapsulation.

## Dead end 1: the first version didn't compile

The first version was a single file of research snippets, and its key derivation was a few lines of the JEP 510 builder. This is that earlier version, not the repo code:

```java
// Earlier research version (no longer in the repo)
static SecretKey combine(SecretKey classical, SecretKey pq) throws Exception {
    KDF hkdf = KDF.getInstance("HKDF-SHA256");
    AlgorithmParameterSpec params = HKDFParameterSpec.ofExtract()
            .addIKM(classical).addIKM(pq)
            .thenExpand("pqc-demo hybrid v1".getBytes(StandardCharsets.UTF_8), 32);
    return hkdf.deriveKey("AES", params);
}
```

javac stopped on `AlgorithmParameterSpec`. The chain starts at `HKDFParameterSpec.ofExtract()`, which returns a builder, and `thenExpand(...)` ends it by returning an `AlgorithmParameterSpec`. That type lives in `java.security.spec`, not in `javax.crypto.spec` next to `HKDFParameterSpec`, and my import list only had the second package. It's a boring bug, and it's the first thing you'll hit if you copy the chain into a fresh file without its imports.

The repo version has the import explicitly:

```java
import java.security.spec.AlgorithmParameterSpec;
import java.security.spec.NamedParameterSpec;
import javax.crypto.Cipher;
import javax.crypto.KDF;
import javax.crypto.KEM;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.HKDFParameterSpec;
```

The test that pins it is every test in the build, since `make test` compiles first. That was the main reason I moved the snippets into a Maven project with tests before writing about any of them.

## Dead end 2: ML-KEM doesn't throw on a tampered encapsulation

I flipped a bit in the ML-KEM encapsulation and expected `decapsulate` to throw. My first test said so, and it failed. ML-KEM uses implicit rejection: when the encapsulation doesn't check out, decapsulation still returns a 32-byte secret, just a different one from the sender's. Nothing tells the caller that anything went wrong at that point.

The test in the repo states the real behavior, trimmed to the method:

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

The failure surfaces one layer up. The wrong secret goes into HKDF, HKDF produces the wrong AES key, and AES-GCM refuses to authenticate the ciphertext. `HybridEnvelopeTest` pins that end of it:

```java
@Test
void tamperedPostQuantumHalfBreaksDecryption() throws Exception {
    HybridEnvelope.RecipientKeys keys = HybridEnvelope.RecipientKeys.generate();
    HybridEnvelope.Sealed sealed = seal(keys);
    byte[] pq = sealed.mlKemEncapsulation().clone();
    pq[10] ^= 1;
    HybridEnvelope.Sealed tampered =
            new HybridEnvelope.Sealed(sealed.ecdhEncapsulation(), pq, sealed.iv(), sealed.ciphertext());

    assertThrows(AEADBadTagException.class, () -> HybridEnvelope.open(keys, tampered, AAD));
}
```

If you wrap a KEM, don't build error handling around decapsulation exceptions. The authenticated cipher is your integrity check, so `AEADBadTagException` is the exception your code needs to handle (and log without leaking which half failed).

## Dead end 3: the right failure with the wrong exception name

`HybridTls.requireHybrid` narrows a connection to TLS 1.3 and the single group `X25519MLKEM768`. To prove it, `HybridTlsTest` runs a real handshake on localhost: a server that allows only the hybrid group, and a client that offers either the hybrid group or only `x25519`. I expected the second case to fail with `SSLHandshakeException`, so my first assertion was this (earlier version, not the repo code):

```java
// Earlier version of the assertion (no longer in the repo)
assertThrows(SSLHandshakeException.class, () -> handshake(false));
```

The handshake did fail, which was the point, but JSSE reported it as `SSLProtocolException` with "Received fatal alert: unexpected_message". With no key-exchange group in common, the client received a fatal alert from the server, and JSSE surfaced that under a different subtype from the one I had guessed.

I didn't want the test to depend on which subtype a given JDK build chooses for this path, so the fix asserts the common parent, `SSLException`. Here's the repo version, trimmed to the two tests and the method they share:

```java
@Test
void hybridOnlyServerAcceptsHybridClient() throws Exception {
    assertDoesNotThrow(() -> handshake(true));
}

@Test
void hybridOnlyServerRejectsClassicalOnlyClient() {
    // No shared key-exchange group: JSSE aborts the handshake (an SSLException subtype).
    assertThrows(SSLException.class, () -> handshake(false));
}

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

The trade-off is that `SSLException` is broad. A certificate problem would also pass this assertion. The positive test covers that gap: the same server, keystore and trust setup succeed with a hybrid client, so the only variable left between the two tests is the named group the client offers.

## Dead end 4: a TLS server needs a certificate, and I didn't want one in git

A real handshake needs a server key and certificate. The quick fix is a `.p12` file under `src/test/resources`, and I didn't want that: key material in a repo gets copied, and a test keystore that sits there for years eventually has an expired certificate. The JDK already ships a tool that makes one, so the tests call it.

`TestKeyStores` runs the JDK's own `keytool` through `ProcessBuilder` and loads the result as PKCS12. Trimmed to the parts that matter:

```java
static KeyStore mixed(Path dir) throws Exception {
    Path file = dir.resolve("mixed.p12");
    if (Files.notExists(file)) {
        keytool(file, "legacy-rsa", "RSA", List.of("-keysize", "2048"));
        keytool(file, "signing-mldsa", "ML-DSA-65", List.of());
    }
    return load(file);
}

private static void keytool(Path file, String alias, String keyAlg, List<String> extra) throws Exception {
    List<String> cmd = new ArrayList<>(List.of(
            Path.of(System.getProperty("java.home"), "bin", "keytool").toString(),
            "-genkeypair", "-alias", alias, "-keyalg", keyAlg, "-dname", "CN=localhost",
            "-ext", "SAN=dns:localhost", "-validity", "1", "-storetype", "PKCS12",
            "-keystore", file.toString(), "-storepass", new String(PASSWORD)));
    cmd.addAll(extra);
    Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
    String out = new String(p.getInputStream().readAllBytes());
    if (p.waitFor() != 0) {
        throw new IllegalStateException("keytool failed: " + out);
    }
}
```

Two details made this work. Taking `keytool` from `java.home` means the test uses the same JDK that runs it, so the ML-DSA-65 key pair comes from the same build that has ML-DSA. And the files go into a JUnit `@TempDir`, so nothing outlives the run. The `rsa` keystore serves `HybridTlsTest`, and the `mixed` one feeds `CryptoInventoryTest.keyStoreScanFlagsRsaAndAcceptsMlDsa`, which expects `PKCS12:legacy-rsa` to be flagged quantum-vulnerable and `PKCS12:signing-mldsa` to be classified quantum-safe.

Note the TLS server certificate is still RSA. That's on purpose for now, and it's in the list at the end.

![Monitor showing colourful source code in a dark editor](images/java-monitor.jpg)

*Photo by [Ilya Pavlov](https://unsplash.com/@ilyapavlov) on [Unsplash](https://unsplash.com/photos/OqtafYT5kTw)*

## Dead end 5: the coverage gate failed at 70%

The `pom.xml` binds JaCoCo's `check` goal to `verify` with a bundle rule: line coverage at least 0.80. The first full `make test` with every class in place failed that gate at 70%. The tests were green. The gap was `Demo`, the main class that runs every example once and prints the sizes. It had no test, and it's a long method, so it pulled the total down on its own.

I had two options: exclude `Demo` from coverage or run it. Excluding it hides a class that every reader of the repo runs first, so I added a smoke test:

```java
class DemoTest {

    @Test
    void demoRunsEndToEnd() {
        assertDoesNotThrow(() -> Demo.main(new String[0]));
    }
}
```

That brought line coverage to 98%. I know what it doesn't prove: it asserts nothing about the printed sizes, it only proves the whole chain runs on this JDK without an exception. The sizes themselves are pinned elsewhere (`MlKemKeyExchangeTest` checks the 1,088-byte encapsulation and 32-byte secret, `SignerTest` the 3,309-byte ML-DSA-65 and 7,856-byte SLH-DSA signatures). As a rule of thumb, a smoke test on the entry point is cheap insurance in a repo where the main class is also the documentation.

## Dead end 6: SLH-DSA isn't in the JDK

Java 25 ships ML-KEM (JEP 496) and ML-DSA (JEP 497), but not SLH-DSA, the hash-based signature I wanted for long-term archives. `KeyPairGenerator.getInstance("SLH-DSA")` has no JDK provider to land on, so `ArchiveSigner` uses Bouncy Castle 1.87.

The usual move is `Security.addProvider(new BouncyCastleProvider())` in a static block. I didn't do that. A global registration changes provider lookup for the whole JVM, and in this repo it would also change what `CryptoInventory.scanProviders()` reports, since that method walks every installed provider. I wanted the JDK to stay the default for ML-KEM and ML-DSA and the inventory to describe the JDK alone. So the provider is a constant and goes into each call:

```java
private static final String ALGORITHM = "SLH-DSA";
private static final Provider BC = new BouncyCastleProvider();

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
```

`SignerTest.slhDsaSignsAndDetectsTampering` pins it: the signature is 7,856 bytes, it verifies, and it stops verifying after one flipped bit. Bouncy Castle is also the only dependency outside the test scope in the `pom.xml`, with a comment saying it's there only for SLH-DSA.

## Dead end 7: the combiner didn't bind the encapsulations

Go back to the earlier `combine` in dead end 1 and look at its inputs. Two shared secrets and a fixed label. The derived AES key depended on the secrets and nothing else, so nothing in the key said which encapsulations had produced them. A hybrid combiner should commit to what was actually sent, and reviewed hybrid designs put the ciphertexts (and often the public keys) into the KDF input for exactly that reason.

The repo version adds both encapsulations to the HKDF `info`, after the label:

```java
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
```

Now the key is a function of the exact bytes on the wire as well as the two secrets, and `seal` and `open` both call `combine` with the same four inputs, so they can't drift apart. The `LABEL` constant (`"pqc-java hybrid envelope v1"`) also gives the derivation a version, so a future v2 combiner can't produce the same key from the same inputs.

This is a teaching combiner that shows the JDK APIs fitting together. The class Javadoc says so, and the production answer is a reviewed construction such as HPKE with a hybrid KEM, not a combiner you designed yourself. `roundTrip`, `wrongAadIsRejected` and `otherRecipientCannotOpen` in `HybridEnvelopeTest` pin the behavior of this one, and they'd pin a replacement just as well.

## What still isn't covered

These are the edges of the repo:

- **The binding has no dedicated test:** `tamperedPostQuantumHalfBreaksDecryption` would fail decryption with or without the encapsulations in `info`, because implicit rejection already changes the ML-KEM secret. A test that isolates the binding needs a case where the secrets match and only the bytes differ.
- **Public keys aren't bound:** the HKDF `info` carries the label and both encapsulations, not the recipient's public keys.
- **Hybrid TLS covers key exchange only:** JEP 527 doesn't bring ML-DSA certificates to JSSE authentication, and the test server's certificate is RSA.
- **No HSM:** every key here is generated in software JCA, which many bank use cases won't accept.
- **No performance numbers:** the repo measures sizes, not speed. I won't quote timings until there's a JMH benchmark behind them.
- **JDK 17 and 21:** everything above needs Java 25 (and the October 2026 CPU for the hybrid TLS default). Older LTS estates need Bouncy Castle for now.

## Wrapping up

Most of the seven dead ends weren't about cryptography at all. They were about where Java puts a type, which exception a layer chooses, how a test gets a certificate and what a coverage gate counts. The two that were about cryptography are the ones I'd keep: ML-KEM fails silently and leaves the alarm to AES-GCM, and a combiner has to bind what was sent, which is why the production answer is HPKE with a hybrid KEM rather than my teaching version.

If you've wired ML-KEM into a Java service already, did implicit rejection catch you out too, or did your error handling already lean on the AEAD tag? I'd like to hear in the comments.

**Examples repository:** every example in this article (the Java 25 code, the JUnit tests, the diagrams and the research notes) is in <https://github.com/wallaceespindola/post-quantum-cryptography-java>.

Need more tech insights?<br>
Check out my GitHub, LinkedIn, and Speaker Deck.<br>
Happy coding!

Wallace Espindola, Solution Architect

GitHub: <https://github.com/wallaceespindola/><br>
LinkedIn: <https://www.linkedin.com/in/wallaceespindola/><br>
Speaker Deck: <https://speakerdeck.com/wallacese>

---
title: "Post-quantum Java 25: ML-KEM, ML-DSA and hybrid TLS in JCA"
published: false
description: "The JCA calls behind ML-KEM, ML-DSA, a hybrid X25519 + ML-KEM envelope and hybrid TLS 1.3 on Java 25, with JUnit tests and measured key and signature sizes."
tags: java, security, cryptography, tutorial
---

![Abstract banner for post-quantum cryptography in Java 25](banner.png)

**TL;DR:** Java 25 ships ML-KEM, ML-DSA, HKDF and, since the October 2026 CPU, hybrid post-quantum TLS 1.3 in the JDK itself. This article walks through the plain JCA calls, the bytes they produce and the tests that pin them, all runnable with `make test` and `make run`.

Most Java services in a bank use RSA or elliptic curves somewhere: TLS between services, signed payment messages, encrypted records in a database. A large enough quantum computer breaks all of those, and none exists today. The problem is the data. Traffic and backups recorded now can be decrypted later, which is why "harvest now, decrypt later" keeps showing up in regulator guidance on quantum risk.

The good news is that the platform caught up. JDK 24 added ML-KEM and ML-DSA (the NIST standards FIPS 203 and FIPS 204), JDK 25 finalized the KDF API, and hybrid TLS key exchange landed in JDK 27 and was backported to JDK 25 with the October 2026 CPU. For most of it you don't need a new library. You need to know which `getInstance` strings to call and what comes back.

Everything below lives in [post-quantum-cryptography-java on GitHub](https://github.com/wallaceespindola/post-quantum-cryptography-java). This article covers the hands-on part: the JCA calls that matter, the sizes they produce and the tests that keep them honest. It doesn't cover migration planning, HSMs or regulator timelines.

## Run it first

You need Java 25 and Maven. I ran everything on Corretto 25.0.5 (the October 2026 CPU) with Bouncy Castle 1.87, which the repo only uses for SLH-DSA:

```bash
git clone https://github.com/wallaceespindola/post-quantum-cryptography-java.git
cd post-quantum-cryptography-java
make test   # 19 JUnit tests, JaCoCo coverage gate at 80%
make run    # prints every key and signature size
```

On my machine `make test` reports 99% line coverage, and `make run` prints this (after a first line with the JDK version):

```text
ML-KEM-768   public key 1206 B, encapsulation 1088 B, shared secret 32 B, match=true
Hybrid       envelope overhead 1148 B, round trip=true
ML-DSA-65    public key 1974 B, signature 3309 B, valid=true
SLH-DSA-128s signature 7856 B, valid=true
TLS groups   [X25519MLKEM768, x25519, secp256r1, secp384r1, secp521r1, x448, ffdhe2048, ffdhe3072, ffdhe4096, ffdhe6144, ffdhe8192]
Hybrid first true
Inventory    12 quantum-vulnerable key-pair/KEM services in this JVM
```

The patch level matters for the TLS lines. On a JDK 25 build from before the October 2026 CPU, `X25519MLKEM768` isn't in the list, and the test `currentJdkPrefersTheHybridGroup` fails with a message that names the JDK you need. That's on purpose: I'd rather have a red build than a silent fallback to classical key exchange.

## What the JDK already gives you

What you get without adding a dependency:

- **`javax.crypto.KEM`** ([JEP 452](https://openjdk.org/jeps/452), JDK 21): the generic key encapsulation API. ML-KEM and DHKEM both plug into it.
- **ML-KEM** ([JEP 496](https://openjdk.org/jeps/496), JDK 24): `KeyPairGenerator` and `KEM` with the name `"ML-KEM"`.
- **ML-DSA** ([JEP 497](https://openjdk.org/jeps/497), JDK 24): `KeyPairGenerator` and `Signature` with the name `"ML-DSA"`.
- **KDF API with HKDF** ([JEP 510](https://openjdk.org/jeps/510), final in JDK 25): `KDF.getInstance("HKDF-SHA256")`.
- **Hybrid TLS 1.3 key exchange** ([JEP 527](https://openjdk.org/jeps/527), JDK 27, backported to JDK 25 with the October 2026 CPU): `X25519MLKEM768` is first in the default named groups.

Two things are missing. SLH-DSA (the hash-based signature standard, FIPS 205) isn't in the JDK, so the repo's `ArchiveSigner` uses Bouncy Castle for it. And JEP 527 covers key exchange only, so ML-DSA certificates for TLS authentication aren't part of it. If you're still on JDK 17 or 21, the October 2026 CPU (17.0.21 and 21.0.13) added ML-KEM and ML-DSA there too, but not the KDF API or hybrid TLS, which [Oracle's roadmap](https://blogs.oracle.com/java/post-quantum-cryptography-in-long-term-support-jdk-releases) puts in the first half of 2027. The code here needs Java 25.

## ML-KEM: you get a shared secret, not a ciphertext

If you've used RSA to wrap a key, ML-KEM will feel odd at first. You don't encrypt a key you chose. The sender calls `encapsulate()` on the recipient's public key and gets two things back: a fresh 32-byte secret and an encapsulation to send over the wire. The recipient runs `decapsulate()` on that encapsulation and gets the same secret.

The three calls, trimmed from `MlKemKeyExchange.java` (Javadoc removed, `ALGORITHM` is `"ML-KEM"`):

```java
public static KeyPair generateKeyPair(NamedParameterSpec params) throws GeneralSecurityException {
    KeyPairGenerator kpg = KeyPairGenerator.getInstance(ALGORITHM);
    kpg.initialize(params);
    return kpg.generateKeyPair();
}

public static KEM.Encapsulated encapsulate(PublicKey recipient) throws GeneralSecurityException {
    return KEM.getInstance(ALGORITHM).newEncapsulator(recipient).encapsulate();
}

public static SecretKey decapsulate(PrivateKey own, byte[] encapsulation) throws GeneralSecurityException {
    return KEM.getInstance(ALGORITHM).newDecapsulator(own).decapsulate(encapsulation);
}
```

You pick the parameter set with `NamedParameterSpec.ML_KEM_768`. With ML-KEM-768 the encapsulation is 1,088 bytes and the secret is 32 bytes. The public key is 1,184 bytes raw, and `getEncoded()` returns 1,206 because the X.509 encoding adds a header. Keep that difference in mind when you size a database column.

The behavior worth knowing early is what happens with a corrupted encapsulation. ML-KEM uses implicit rejection: `decapsulate()` doesn't throw, it hands you a different secret. This test from `MlKemKeyExchangeTest` pins it (trimmed to the interesting lines):

```java
byte[] tampered = sent.encapsulation().clone();
tampered[0] ^= 1;

// ML-KEM uses implicit rejection: the failure shows up later, when AES-GCM cannot authenticate.
SecretKey received = MlKemKeyExchange.decapsulate(bank.getPrivate(), tampered);
assertFalse(Arrays.equals(sent.key().getEncoded(), received.getEncoded()));
```

So if you're expecting a try/catch around decapsulation to tell you about tampering, it won't. The secret must always feed an authenticated cipher, which is exactly what the next section does.

## Hybrid envelope: X25519 and ML-KEM feeding one key

ML-KEM is new, and new algorithms sometimes get broken by ordinary cryptanalysis. During the transition the usual answer is hybrid: run a classical key exchange and a post-quantum one, combine both secrets, and an attacker has to break both. A quantum computer would break X25519, but ML-KEM still holds. If a flaw shows up in ML-KEM, X25519 still holds.

`HybridEnvelope` does this for a payment record at rest or in a queue. Here's the flow:

![Sequence diagram of the hybrid envelope: the payment gateway encapsulates against the bank settlement service's X25519 and ML-KEM-768 public keys, combines both secrets with HKDF-SHA256 into an AES key, encrypts the record with AES-256-GCM, and the settlement service decapsulates both and derives the same key](diagrams/hybrid-envelope.png)

The `seal` method and the combiner, trimmed from `HybridEnvelope.java`:

```java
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

A few details carry the design. `KEM.getInstance("DHKEM")` gives you X25519 through the same KEM API as ML-KEM, so both halves have the same shape: encapsulate, get a secret and bytes to send. The HKDF builder from JEP 510 takes both secrets as input keying material, and the `info` parameter binds both encapsulations and a version label into the derived key. Change any of them and you get a different AES-256 key. The AAD (`"payments-v1"` in the tests) is authenticated but not encrypted.

The cost on the wire is 1,148 bytes per message: 32 for the X25519 encapsulation, 1,088 for ML-KEM, a 12-byte IV and the 16-byte GCM tag. That's fine for a payment record and worth knowing before you put it on a Kafka topic with tight message limits.

`HybridEnvelopeTest` checks four things: a round trip works, a wrong AAD is rejected, a tampered ML-KEM half breaks decryption, and another recipient can't open the envelope. The last three all end in `AEADBadTagException`. That's where the implicit rejection from the previous section finally surfaces.

This is a teaching combiner, and the class says so in its Javadoc. For production, use a reviewed construction such as HPKE with a hybrid KEM. Inventing your own combiner is a hard no.

![Bright server room with rows of network cabinets under overhead cable trays](images/server-room.jpg)

*Photo by [Taylor Vick](https://unsplash.com/@tvick) on [Unsplash](https://unsplash.com/photos/aWslrFhs1w4)*

## ML-DSA: signing a payment message

Signatures are the other half of the problem. Once RSA and ECDSA private keys can be derived from public keys, anyone can forge a payment instruction. ML-DSA (FIPS 204) uses the plain `Signature` API you already know. Trimmed from `PaymentSigner.java`, where `ALGORITHM` is `"ML-DSA"`:

```java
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
```

If you've written ECDSA code, the only change is the algorithm name and `NamedParameterSpec.ML_DSA_65` at key generation. The demo signs a small ISO 20022 pacs.008 fragment with it.

The code is easy, and the sizes are where your planning goes. An ML-DSA-65 signature is 3,309 bytes, and the encoded public key is 1,974 bytes (1,952 raw). For comparison, ECDSA P-256 is about 72 bytes in DER and RSA-2048 256 bytes. A signature column sized for ECDSA, a JWT that travels in an HTTP header or a message broker with a strict size limit will all notice.

For documents that must stay verifiable for decades (contracts, audit logs), the repo's `ArchiveSigner` uses SLH-DSA-SHA2-128s from Bouncy Castle. Its signatures are 7,856 bytes and signing is slow, but its security rests only on hash functions.

## Hybrid TLS: mostly a JDK upgrade

This is the cheapest win in the whole repo, because you don't write any code for it. JEP 527 puts `X25519MLKEM768` first in the default named groups, so a Java client on a current JDK 25 build already offers a hybrid key share in its ClientHello. If the server supports it, the session keys are protected against harvest now, decrypt later. Authentication is still classical. If not, the handshake falls back to x25519 like before.

![Sequence diagram of a TLS 1.3 handshake from a Java client on JDK 25 with the October 2026 CPU or JDK 27: the ClientHello carries an X25519MLKEM768 key share of about 1.2 KB plus a 32-byte x25519 share; a server that supports the hybrid group answers with a hybrid key share and both secrets form the session keys, while a classical-only server answers with x25519 and the session stays recordable for later decryption](diagrams/hybrid-tls-handshake.png)

`HybridTls.java` only inspects the defaults and, where you control both ends, pins the hybrid group:

```java
public static List<String> defaultNamedGroups() throws GeneralSecurityException {
    SSLContext ctx = SSLContext.getInstance("TLSv1.3");
    ctx.init(null, null, null);
    return List.of(ctx.getDefaultSSLParameters().getNamedGroups());
}

/** Allow only the hybrid group on this connection: a peer without ML-KEM fails the handshake. */
public static SSLParameters requireHybrid(SSLParameters params) {
    params.setProtocols(new String[] {"TLSv1.3"});
    params.setNamedGroups(new String[] {HYBRID_GROUP});
    return params;
}
```

`defaultNamedGroups()` is the one-liner I'd add to a health check or a startup log: it tells you which key exchange your JVM offers first. `requireHybrid()` is for internal links, say between a payment gateway and a settlement service, where you know both sides run a current JDK. You can get the same effect for the whole JVM with a system property:

```bash
java -Djdk.tls.namedGroups=X25519MLKEM768,x25519 -jar settlement-service.jar
```

That one keeps x25519 as a fallback. Leave it out and peers without ML-KEM can't connect at all.

`HybridTlsTest` doesn't trust the API alone, it runs a real local TLS 1.3 handshake. A server that allows only `X25519MLKEM768` accepts a client that offers it, and rejects a client that offers only x25519. In the rejection case JSSE throws `SSLProtocolException`, which is a subtype of `SSLException`, so the test asserts on `SSLException`.

## Gotchas worth knowing before you ship

- **Tampering doesn't throw at decapsulation.** Implicit rejection means the error shows up as `AEADBadTagException` in AES-GCM. Log and alert on that, not on the KEM call.
- **Bigger ClientHello.** The hybrid key share adds about 1.2 KB. Old middleboxes can drop large ClientHello messages, so test your firewalls, load balancers and TLS-inspecting proxies before you pin anything.
- **KEM isn't RSA encryption.** Code that wraps a chosen key with RSA changes shape: you get the key from `encapsulate()`, you don't pass one in.
- **Your stack may not use JSSE.** Spring Boot on embedded Tomcat inherits the JDK defaults through JSSE. Netty with a native OpenSSL or BoringSSL transport depends on the native library instead, so verify per service.
- **Patch level, not major version.** "We're on Java 25" doesn't tell you much. Check `Runtime.version()` and the named groups, or let a test like `currentJdkPrefersTheHybridGroup` do it.
- **Software keys aren't HSM keys.** Keys generated in software JCA aren't acceptable for many bank use cases, and HSM support for PQC lags behind the JDK.
- **No performance numbers here.** I haven't benchmarked these calls yet. Measure with JMH on your own hardware before you quote any.

## Recap

- ML-KEM in the JDK is three calls: generate, `encapsulate()`, `decapsulate()`. You get a 32-byte secret and send a 1,088-byte encapsulation.
- For data at rest or in queues, combine X25519 and ML-KEM-768 with HKDF (JEP 510) and encrypt with AES-256-GCM. Use a reviewed construction like HPKE in production.
- ML-DSA is the same `Signature` API as ECDSA, with 3,309-byte signatures you have to plan storage and headers for.
- Hybrid TLS 1.3 is on by default in JDK 25 from the October 2026 CPU. Check the named groups, and pin `X25519MLKEM768` only on links where you control both ends.

## Try it yourself

Clone [the repo](https://github.com/wallaceespindola/post-quantum-cryptography-java), run `make test` and `make run`, and compare your output with the one above. If `Hybrid first` prints `false`, you've found your first action item: a JDK patch. Then run `HybridTls.defaultNamedGroups()` inside one of your own services and see what it reports in your real environment.

Which JDK build are your production services on today, and have you checked what key exchange they offer first? I'd like to hear in the comments.

**Examples repository:** every example in this article (the Java 25 code, the JUnit tests, the diagrams and the research notes) is in <https://github.com/wallaceespindola/post-quantum-cryptography-java>.

Need more tech insights?<br>
Check out my GitHub, LinkedIn, and Speaker Deck.<br>
Happy coding!

Wallace Espindola, Solution Architect

GitHub: <https://github.com/wallaceespindola/><br>
LinkedIn: <https://www.linkedin.com/in/wallaceespindola/><br>
Speaker Deck: <https://speakerdeck.com/wallacese>

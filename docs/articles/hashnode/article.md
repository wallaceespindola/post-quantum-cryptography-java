---
title: "Post-quantum cryptography in Java 25, explained with tests"
platform: Hashnode
author: Wallace Espindola
subtitle: "What ML-KEM, ML-DSA, SLH-DSA and hybrid TLS do in the JDK, which parameter set to pick and the behavior that surprises people"
description: "A tested guide to post-quantum cryptography in Java 25: ML-KEM, ML-DSA, SLH-DSA, hybrid encryption and hybrid TLS, with sizes and JDK support."
tags: [java, cryptography, security, testing, post-quantum-cryptography]
---

![Dark green banner with a padlock inside orbiting ellipses over a lattice of points, with the words Explained with tests](banner.png)

# Post-quantum cryptography in Java 25, explained with tests

Wallace Espindola, Solution Architect · [GitHub](https://github.com/wallaceespindola/) · [LinkedIn](https://www.linkedin.com/in/wallaceespindola/)

**TL;DR:** Java 25 ships two of the three NIST post-quantum standards, plus the key derivation API and hybrid TLS that make them usable. This guide explains what each piece replaces, which parameter set to pick and how the JDK behaves, with a test behind each behavior.

A Java service usually meets public-key cryptography in three places: agreeing on a key with someone, proving who signed something and setting up TLS. All three rest on RSA or elliptic curves today, and a large enough quantum computer running Shor's algorithm would break both. No such machine exists yet. Recorded traffic and long-lived signatures are the reason to move before it does.

Reading the specifications tells you what the new algorithms are. It doesn't tell you what `decapsulate` does with a corrupted input or why two signatures over the same bytes differ. So I wrote the examples and pinned the answers with tests, in [post-quantum-cryptography-java](https://github.com/wallaceespindola/post-quantum-cryptography-java). All results below come from Corretto 25.0.5 (the October 2026 update) and Bouncy Castle 1.87.

This article explains how post-quantum cryptography works in Java. It isn't a migration plan, and I have no performance numbers to offer.

## What replaces what

NIST published three standards in [August 2024](https://csrc.nist.gov/projects/post-quantum-cryptography), and they split along the two jobs public-key cryptography does:

| Job | Today | Post-quantum | In Java 25 |
| --- | --- | --- | --- |
| Agree on a secret key | RSA key transport, ECDH, X25519 | ML-KEM (FIPS 203) | `KEM`, built in |
| Sign and verify | RSA, ECDSA, Ed25519 | ML-DSA (FIPS 204) | `Signature`, built in |
| Sign for decades | RSA, ECDSA | SLH-DSA (FIPS 205) | Bouncy Castle |
| Encrypt data | AES-256-GCM | No change | `Cipher` |
| Hash, MAC, derive keys | SHA-2, HMAC, HKDF | No change | `MessageDigest`, `Mac`, `KDF` |

The last two rows matter as much as the first three. Symmetric encryption and hashing survive: Grover's algorithm only reduces their margin, which is why AES-256 is the recommended size. You keep your AES-GCM code and change how the key gets there.

ML-KEM and ML-DSA both rest on problems over structured lattices. SLH-DSA rests only on hash functions. That difference is the reason to have two signature standards, since a breakthrough against lattices wouldn't touch SLH-DSA.

## Which JDK has what

The major version alone doesn't answer this question any more, because Oracle is backporting the work. This is the state in December 2026, from [Oracle's LTS roadmap](https://blogs.oracle.com/java/post-quantum-cryptography-in-long-term-support-jdk-releases) and the JDK builds I ran:

| Capability | JDK 25 | JDK 21 and 17 | JDK 11 and 8 |
| --- | --- | --- | --- |
| ML-KEM and ML-DSA | Yes | Since 21.0.13 and 17.0.21 | Planned, second half of 2027 |
| KDF API with HKDF | Yes | No | No |
| Hybrid TLS 1.3 | Since 25.0.5 | Planned, first half of 2027 | Planned, second half of 2027 |
| SLH-DSA | No | No | No |

Java 25 is the only LTS with everything the examples need. On 17 or 21 you can sign with ML-DSA today, but you'd have to bring your own HKDF and you won't get post-quantum TLS.

## ML-KEM: how a KEM differs from encryption

A key encapsulation mechanism (KEM) has three operations. The receiver generates a key pair. The sender calls *encapsulate* with the public key and gets a random secret plus a blob to send. The receiver calls *decapsulate* with the private key and that blob, and ends up with the same secret.

Nobody chooses the secret. With RSA you could generate an AES key and encrypt it for three recipients. With a KEM, each recipient gets a different secret, so sending one message to several people means using each secret to wrap a shared data key. Plan for that if your code encrypts to groups.

Java models this with `javax.crypto.KEM` ([JEP 452](https://openjdk.org/jeps/452)), and ML-KEM plugs in as a provider algorithm ([JEP 496](https://openjdk.org/jeps/496)). There are three parameter sets:

| Parameter set | NIST category | Public key (raw) | Encapsulation | Secret |
| --- | --- | --- | --- | --- |
| ML-KEM-512 | 1 | 800 B | 768 B | 32 B |
| ML-KEM-768 | 3 | 1,184 B | 1,088 B | 32 B |
| ML-KEM-1024 | 5 | 1,568 B | 1,568 B | 32 B |

Pick ML-KEM-768 unless a policy tells you otherwise. [NIST IR 8547](https://nvlpubs.nist.gov/nistpubs/ir/2026/NIST.IR.8547.pdf) recommends it as the default, and it's also what the JDK generates when you ask for plain `"ML-KEM"`. The secret is 32 bytes at every level, so the rest of your code doesn't change with the set.

### Two kinds of bad input, two results

This is the behavior I'd want every reviewer to know. An encapsulation with the wrong length is rejected right away, as the repo pins:

```java
@Test
void wrongLengthEncapsulationThrows() throws Exception {
    KeyPair bank = MlKemKeyExchange.generateKeyPair(NamedParameterSpec.ML_KEM_768);
    assertThrows(DecapsulateException.class,
            () -> MlKemKeyExchange.decapsulate(bank.getPrivate(), new byte[1087]));
}
```

An encapsulation with the right length and wrong content isn't. This second test flips one bit:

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

The standard asks for this. Telling an attacker "that ciphertext was invalid" leaks information they can use to recover the key, one query at a time. Implicit rejection returns a pseudorandom secret instead, and the caller can't tell the difference. The practical rule: a KEM secret proves nothing until an authenticated cipher has used it.

## Hybrid encryption: two secrets, one key

ML-KEM is young compared with X25519. During the transition, the cautious design runs both and mixes the results, so the data stays safe as long as either one holds. This diagram shows the version in the repo, which encrypts a payment record:

![Sequence diagram of the hybrid envelope: the bank publishes an X25519 and an ML-KEM-768 public key, the payment gateway encapsulates against both, feeds both secrets and both encapsulations into HKDF-SHA256, encrypts the record with AES-256-GCM and sends both encapsulations, the IV and the ciphertext; the bank decapsulates both and derives the same key](diagrams/hybrid-envelope.png)

The mixing step is where the design lives. It uses the KDF API that became final in Java 25 ([JEP 510](https://openjdk.org/jeps/510)):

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

HKDF works in two phases. *Extract* condenses both secrets into one strong key, and *expand* turns that into the AES key for a given context. The context here holds a version label and both encapsulations, which ties the key to the exact bytes that were sent.

My earlier research version left the encapsulations out. A tampering test can't reveal that gap, because a modified ML-KEM encapsulation already changes the secret, and decryption fails either way. The test that isolates it keeps both secrets fixed and changes only the bytes (trimmed to the ML-KEM half):

```java
SecretKey classical = new SecretKeySpec(new byte[32], "Generic");
SecretKey pq = new SecretKeySpec(new byte[32], "Generic");
byte[] key = HybridEnvelope.combine(classical, pq, new byte[32], new byte[1088]).getEncoded();

byte[] otherMlKem = new byte[1088];
otherMlKem[0] = 1;

assertFalse(Arrays.equals(key,
        HybridEnvelope.combine(classical, pq, new byte[32], otherMlKem).getEncoded()));
```

Use this combiner to learn the APIs, not to protect real data. It doesn't bind the recipient's public keys, for one. A reviewed construction such as HPKE with a hybrid KEM is the production answer.

![Monitor showing colorful source code in a dark editor](images/java-monitor.jpg)

*Photo by [Ilya Pavlov](https://unsplash.com/@ilyapavlov) on [Unsplash](https://unsplash.com/photos/OqtafYT5kTw)*

## ML-DSA: the same API, different habits

ML-DSA arrives through the `Signature` class ([JEP 497](https://openjdk.org/jeps/497)), so existing signing code keeps its structure. The sizes are what change:

| Algorithm | NIST category | Public key (raw) | Signature |
| --- | --- | --- | --- |
| Ed25519 | Not quantum-safe | 32 B | 64 B |
| RSA-2048 | Not quantum-safe | About 270 B | 256 B |
| ML-DSA-44 | 2 | 1,312 B | 2,420 B |
| ML-DSA-65 | 3 | 1,952 B | 3,309 B |
| ML-DSA-87 | 5 | 2,592 B | 4,627 B |
| SLH-DSA-SHA2-128s | 1 | 32 B | 7,856 B |

I use ML-DSA-65 in the examples, and the JDK agrees: it's the default for plain `"ML-DSA"`.

Two habits from older algorithms need to go. The first is comparing signatures. The JDK mixes fresh randomness into each ML-DSA signature, so signing the same message twice gives different bytes, and both verify. A test or a deduplication job that compares signature bytes will break. Ed25519 and classic RSA signatures are deterministic, which is how that habit forms.

The second is judging a key by its size. On 25.0.5, an encoded ML-DSA private key is 54 bytes for every parameter set, and an ML-KEM one is 86. The JDK stores the short seed the key was generated from and expands it when needed. It's compact, but older builds may not read it. Oracle's [21.0.13 release notes](https://www.oracle.com/java/technologies/javase/21-0-13-relnotes.html) describe the `jdk.mlkem.pkcs8.encoding` and `jdk.mldsa.pkcs8.encoding` properties that control the format. Check them before you move a keystore between JDK versions.

## SLH-DSA: the conservative option

Some signatures must outlive the people who made them: contracts, audit logs, archived statements. For those I'd accept a larger signature in return for a simpler security argument. SLH-DSA needs only a secure hash function.

No JDK ships it, so the repo uses Bouncy Castle. The provider goes into each call instead of `Security.addProvider`:

```java
private static final String ALGORITHM = "SLH-DSA";
private static final Provider BC = new BouncyCastleProvider();

/** SLH-DSA-SHA2-128s: small signatures (7,856 bytes) at the cost of slow signing. */
public static KeyPair generateKeyPair() throws GeneralSecurityException {
    KeyPairGenerator kpg = KeyPairGenerator.getInstance(ALGORITHM, BC);
    kpg.initialize(SLHDSAParameterSpec.slh_dsa_sha2_128s);
    return kpg.generateKeyPair();
}
```

Bouncy Castle also implements ML-KEM and ML-DSA. Registering it globally would put two implementations of each in the same JVM, and provider order would decide which one your code gets.

The "s" in 128s stands for small. There's an "f" variant that signs faster and produces larger signatures. Either way, SLH-DSA suits documents signed once and verified rarely, not API traffic.

## Hybrid TLS: on by default, so check it

[JEP 527](https://openjdk.org/jeps/527) applies the same two-secret idea to TLS 1.3. The group is called `X25519MLKEM768`, and JDK 25.0.5 offers it first with no code change. A server that doesn't know it picks `x25519`, and the connection works as before.

That fallback is silent, so the useful skill is finding out what a connection negotiated. Run the service with handshake debugging:

```bash
java -Djavax.net.debug=ssl:handshake -jar settlement-service.jar
```

Then look for the `ServerHello` message, which holds the server's choice. On my local handshake test it contained this (trimmed):

```text
"ServerHello": {
    "key_share (51)": {
        "named group": X25519MLKEM768
```

If it says `x25519`, the session has no post-quantum protection. The `ClientHello` isn't enough, because it only lists what your side offered.

What this protects is confidentiality. The server still proves its identity with an RSA or ECDSA certificate, since JEP 527 covers key exchange only. That's acceptable for now: forging a certificate needs a quantum computer during the handshake, while decrypting a recording can wait for one.

For links where you own both ends, `HybridTls.requireHybrid` in the repo allows only the hybrid group. A client that offers only `x25519` then fails with an `SSLProtocolException` and the alert `unexpected_message`, not the `SSLHandshakeException` I expected. Catch `SSLException` if you handle it.

## What Java 25 doesn't give you yet

- **Post-quantum certificates in TLS:** `keytool` can create an ML-DSA key pair, but JSSE authentication with it isn't part of JEP 527.
- **Hardware keys:** everything here runs in software. Many banks require an HSM, and support there depends on the vendor's firmware.
- **A ready-made hybrid envelope:** the JDK has the parts (`KEM`, `KDF`, `Cipher`), and the reviewed way to join them comes from elsewhere.
- **Performance answers:** I haven't benchmarked any of this. Measure with JMH on your own hardware.

## A short path to learn it

1. Clone the repo and run `make test`. It needs Java 25.0.5 or later, and the 19 tests take a few seconds.
2. Read `JdkBehaviorTest` first. It pins the sizes, the length check, the random signatures and the key binding.
3. Change a parameter set and watch which assertions fail.
4. Run `make run` to print the sizes and the TLS groups your own JVM offers.
5. Turn on handshake debugging in one of your services and find out what it negotiates.

## Wrapping up

Post-quantum cryptography in Java 25 is mostly familiar APIs with new behavior behind them. ML-KEM hands you a secret you didn't choose and stays quiet when the input was tampered with. ML-DSA signs the same message differently each time. Hybrid TLS switches itself on, and falls back without telling you. None of this is difficult once you've seen it, and a small test is the cheapest way to see it.

Which of these would have caught your code out: the silent decapsulation, the changing signatures or the TLS fallback? I'd like to hear in the comments.

**Examples repository:** every example in this article (the Java 25 code, the JUnit tests, the diagrams and the research notes) is in <https://github.com/wallaceespindola/post-quantum-cryptography-java>.

Need more tech insights?<br>
Check out my GitHub, LinkedIn, and Speaker Deck.<br>
Happy coding!

Wallace Espindola, Solution Architect

GitHub: <https://github.com/wallaceespindola/><br>
LinkedIn: <https://www.linkedin.com/in/wallaceespindola/><br>
Speaker Deck: <https://speakerdeck.com/wallacese>

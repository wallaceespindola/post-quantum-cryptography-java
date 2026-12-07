---
title: "Your JVM went post-quantum in October. Your bank's data didn't."
platform: HackerNoon
author: Wallace Espindola
description: "A JDK 25 patch made hybrid post-quantum TLS the default with no code change. That fixes the easy part. Stored data, signatures, PKI and HSMs are still exposed."
tldr: "After the October 2026 patch, JDK 25 offers hybrid post-quantum TLS first without a code change. That's good news and an easy way to feel safe too early: captured data, data at rest, long-lived signatures, PKI and HSMs are where a bank is still exposed."
tags: [post-quantum-cryptography, java, cybersecurity, cryptography, fintech, banking, tls, software-architecture]
category: Cybersecurity
original: yes
---

![Abstract dark magenta background with a padlock circled by glowing orbits and the words Nobody noticed](banner.png)

<!-- markdownlint-disable-next-line MD026 -->
# Your JVM went post-quantum in October. Your bank's data didn't.

Wallace Espindola, Solution Architect · [GitHub](https://github.com/wallaceespindola/) · [LinkedIn](https://www.linkedin.com/in/wallaceespindola/)

**TL;DR:** After the October 2026 patch, JDK 25 offers hybrid post-quantum TLS first without a code change. That's good news and an easy way to feel safe too early: captured data, data at rest, long-lived signatures, PKI and HSMs are where a bank is still exposed.

I was building the examples for my [post-quantum-cryptography-java](https://github.com/wallaceespindola/post-quantum-cryptography-java) repo, a set of Java 25 classes and tests about post-quantum cryptography for banks. I had just updated my machine to Corretto 25.0.5, the October 2026 Critical Patch Update, and I ran `make run` to print the sizes the articles would quote. Somewhere in the middle of the output was this (trimmed to the two TLS lines):

```text
TLS groups   [X25519MLKEM768, x25519, secp256r1, secp384r1, secp521r1, x448, ffdhe2048, ffdhe3072, ffdhe4096, ffdhe6144, ffdhe8192]
Hybrid first true
```

The first named group my JVM now offers in a TLS 1.3 handshake is `X25519MLKEM768`, a hybrid of classical X25519 and the post-quantum ML-KEM-768. I hadn't changed a line of code or a single flag. The patch did it. [JEP 527](https://openjdk.org/jeps/527) shipped hybrid key exchange in JDK 27 in September, and the October update brought it back to JDK 25, [as Oracle had announced](https://inside.java/2026/08/07/post-quantum-cryptography-in-long-term-support-jdk-releases/), with the hybrid group first in the default list.

My first reaction was relief. My second was a worry I still have. This is an opinion piece built on the repo's code and its measured output, not on an incident at a real bank, and the opinion is simple: TLS was the easy part, it happened quietly, and I think the quiet is the risk.

## The code that printed it is three lines

Here's the method behind the first line of that output, from `HybridTls.java` in the repo:

```java
    public static List<String> defaultNamedGroups() throws GeneralSecurityException {
        SSLContext ctx = SSLContext.getInstance("TLSv1.3");
        ctx.init(null, null, null);
        return List.of(ctx.getDefaultSSLParameters().getNamedGroups());
    }
```

There's no post-quantum API in it. It asks JSSE, the JDK's TLS stack, what it would offer by default, and the answer changed under me between two patch levels. Every Spring Boot service on embedded Tomcat that uses JSSE inherits the same list. (Netty with a native OpenSSL or BoringSSL transport follows the native library instead, so check your own stack.)

That's a big deal for one specific threat. Harvest now, decrypt later is the idea that someone records encrypted traffic today and decrypts it once a cryptographically relevant quantum computer exists. A TLS session negotiated with `X25519MLKEM768` stays protected even if X25519 falls, because the session key also depends on ML-KEM. For traffic between two up-to-date JVMs, that recording just lost its future value.

I'm glad it happened this way. This one shipped in a patch that banks apply anyway, and nobody had to write a ticket for it.

## Why I don't trust the good news

The part that makes it nice is the same part that worries me. Nobody filed a ticket, so nobody owns it, and nobody can say which links are actually covered. I can already picture the slide: "JDK patched, TLS hybrid by default, quantum-safe." It's the kind of sentence that closes a risk item on a steering committee without anyone checking what sits behind it.

Here is what the patch did not touch.

**Traffic someone already recorded.** A hybrid handshake protects sessions from today on. Anything captured last year with plain X25519 or RSA key exchange is still sitting on someone's disk, and no JDK update reaches it. That's the uncomfortable part of the timeline below: the capture already happened, so the clock started before the fix.

![Flow from today, where an attacker records encrypted bank traffic and backups, through years of cheap storage, to the day a quantum computer exists and KYC files, mortgage records and trade data are decrypted, with Mosca's inequality noting that if data lifetime plus migration time exceeds the time to a quantum computer, the data is already at risk](diagrams/hndl-timeline.png)

Mosca's inequality is the plainest way I know to reason about it. If the years data must stay secret (X) plus the years your migration takes (Y) are more than the years until a quantum computer can break it (Z), you're already late. Nobody knows Z, but take a 25-year mortgage file, a 7-year migration and a quantum computer in 2035, nine years from now. Twenty-five plus seven is a lot more than nine.

**Data at rest.** TLS protects the wire. The KYC records, mortgage files and trade data a bank keeps for 5 to 30 years sit in databases, backups and message queues, often with keys wrapped under RSA or derived with ECDH. A stolen backup is the same harvest, only easier, and the JVM's default TLS groups don't change a byte of it. The repo shows one way to deal with it, a hybrid envelope that feeds an X25519 secret and an ML-KEM-768 secret into HKDF before AES-256-GCM. It costs 1,148 bytes of overhead per record in my run, which is fine for a payment record and something to plan for in a table with a billion rows.

**Long-lived signatures.** JEP 527 covers key exchange only. Certificates in a JSSE handshake are still RSA or ECDSA, and so are the signatures on payment messages, contracts, audit logs and mobile app updates. A signature that must be trusted for ten years has to survive a quantum computer that might arrive in less. That's the "trust now, forge later" side of the problem, and it's the expensive one.

![Red padlock resting on a black computer keyboard](images/padlock-keyboard.jpg)

*Photo by [FlyD](https://unsplash.com/@flyd2069) on [Unsplash](https://unsplash.com/photos/mT7lXZPjk7U)*

## The sizes are where the cost shows up

Swapping a signature algorithm isn't a config flag, because the bytes don't fit where the old ones did. ML-DSA-65 and SLH-DSA are measured in the repo on JDK 25 and Bouncy Castle 1.87; the others are the standard sizes:

![Bar chart of signature sizes in bytes, ML-DSA-65 and SLH-DSA measured on JDK 25 and Bouncy Castle 1.87, the others standard sizes: Ed25519 64, ECDSA P-256 72, RSA-2048 256, ML-DSA-44 2,420, ML-DSA-65 3,309, ML-DSA-87 4,627, SLH-DSA-SHA2-128s 7,856](diagrams/signature-sizes.png)

An ML-DSA-65 signature on a `pacs.008` credit transfer came out at 3,309 bytes, against 64 for Ed25519 and about 72 for ECDSA P-256. The public key is 1,974 bytes encoded. SLH-DSA, the conservative hash-based option I'd pick for archives that must stay verifiable for decades, produced 7,856 bytes. That's roughly 50 times an Ed25519 or ECDSA signature for ML-DSA-65 and over 100 times for SLH-DSA.

An ISO 20022 XML message can carry 3 KB without much drama. A fixed-length ISO 8583 card message field can't. Certificate chains grow by several kilobytes, JWTs in HTTP headers hit header limits and database columns sized for 256-byte RSA signatures overflow. None of that is a Java problem, so a Java patch won't fix it.

Then there's the hardware. Bank keys for PKI roots, card issuing and payment signing often live in HSMs, and HSMs lag software. You can generate an ML-DSA key in a few lines of JCA, but for many bank use cases a key made in software isn't acceptable. Until the HSM firmware supports ML-KEM and ML-DSA, with FIPS 140-3 validation, the signing side waits on a vendor, a procurement cycle and a key ceremony. Root CAs and card issuer keys that live 10 to 25 years are the ones I'd start planning for first.

The repo also has a small inventory class that scans the JVM's security providers. On my machine the JVM still offers 12 quantum-vulnerable key-pair and KEM algorithms after the patch, as it should. What matters is which ones your code and keystores actually use.

## Where my view doesn't fit

I'm arguing against complacency. The patch itself is fine, and in some cases the quiet win is most of the story.

- **The hybrid group needs both ends:** the JVM offers `X25519MLKEM768` first, but if the peer doesn't support it, the handshake falls back to a classical group such as x25519. The repo's `HybridTlsTest` shows the strict version: a server that allows only the hybrid group accepts a hybrid client and rejects an x25519-only client with an `SSLProtocolException`. Pinning like that is right for a bank-to-bank link where you control both sides, and a self-inflicted outage anywhere else.
- **Middleboxes can break it:** the hybrid key share makes the ClientHello bigger (the ML-KEM-768 public key alone is 1,184 bytes raw), and older firewalls, load balancers or TLS-inspecting proxies may drop it. Test for it on your own network path before you rely on it.
- **Short-lived data matters less:** a JWT between two microservices that expires in minutes has little value to someone decrypting it in 2035. If your system mostly moves short-lived tokens over TLS between patched JVMs, the October update covers a large part of your exposure, and I'd spend the effort elsewhere.
- **Older JDKs didn't get it yet:** estates on JDK 17 or 21 need Bouncy Castle for the algorithms, or have to wait for backports that, according to Oracle's roadmap, arrive in 2027. For them, the scene that opened this article hasn't happened at all.

## What I'd do with the free win

So take the patch and keep going. In order:

1. Check what your JVMs actually offer after every patch cycle, with the three-line method above or a log line at startup. Don't assume the default.
2. Find the links where both sides support the hybrid group, and pin it only where you control both ends.
3. Build a crypto inventory beyond TLS: keystores, HSM key lists, certificate chains, JWT `alg` headers and the `Cipher.getInstance` calls in your code.
4. Rank data by how long it must stay secret and start with the long-lived data at rest, since that's where harvest now, decrypt later already applies.
5. Measure the signature sizes against your own message formats, columns and header limits before anyone promises a date.
6. Ask your HSM and core-banking vendors when ML-KEM and ML-DSA arrive, with FIPS 140-3 validation, and get it in writing.

## Wrapping up

My JVM went post-quantum in a routine patch with no code change, and I think that's the best migration news Java has had in years. It also covers the smallest part of a bank's problem: live traffic between two updated endpoints. Recorded traffic, stored data, signatures that must last a decade, PKI roots and HSMs are still where they were before the patch, and a quiet default makes it easy to forget that. Treat the patch as the first item on the list.

When your team patched to the October update, did anyone check what changed in the TLS defaults, or did it go through like any other CPU? Let me know in the comments.

**Examples repository:** every example in this article (the Java 25 code, the JUnit tests, the diagrams and the research notes) is in <https://github.com/wallaceespindola/post-quantum-cryptography-java>.

Need more tech insights?<br>
Check out my GitHub, LinkedIn, and Speaker Deck.<br>
Happy coding!

Wallace Espindola, Solution Architect

GitHub: <https://github.com/wallaceespindola/><br>
LinkedIn: <https://www.linkedin.com/in/wallaceespindola/><br>
Speaker Deck: <https://speakerdeck.com/wallacese>

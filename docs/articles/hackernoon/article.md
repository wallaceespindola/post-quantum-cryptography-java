---
title: "Your JVM went post-quantum. Your bank's data didn't."
platform: HackerNoon
author: Wallace Espindola
description: "A routine JDK 25 patch made hybrid post-quantum TLS the default. That's the easy part. Recorded traffic, stored data, signatures, PKI and HSMs are still exposed."
tldr: "A routine October 2026 patch made JDK 25 offer hybrid post-quantum TLS first, with zero code changes. Nice. It covers live traffic between patched endpoints and little else: recorded traffic, stored data, long-lived signatures, PKI and HSMs are still on your plate."
tags: [post-quantum-cryptography, java, cybersecurity, cryptography, fintech, banking, tls, software-architecture]
category: Cybersecurity
original: yes
---

![Abstract dark magenta background with a padlock circled by glowing orbits and the words Nobody noticed](banner.png)

<!-- markdownlint-disable-next-line MD026 -->
# Your JVM went post-quantum. Your bank's data didn't.

Wallace Espindola, Solution Architect · [GitHub](https://github.com/wallaceespindola/) · [LinkedIn](https://www.linkedin.com/in/wallaceespindola/)

**TL;DR:** A routine October 2026 patch made JDK 25 offer hybrid post-quantum TLS first, with zero code changes. Nice. It covers live traffic between patched endpoints and little else: recorded traffic, stored data, long-lived signatures, PKI and HSMs are still on your plate.

I was building the examples for my [post-quantum-cryptography-java](https://github.com/wallaceespindola/post-quantum-cryptography-java) repo, a bunch of Java 25 classes and tests about post-quantum crypto for banks. I'd just bumped my machine to Corretto 25.0.5, the October 2026 Critical Patch Update. I ran `make run` to grab some numbers for an article.

Buried in the output, trimmed to the two lines that matter:

```text
TLS groups   [X25519MLKEM768, x25519, secp256r1, secp384r1, secp521r1, x448, ffdhe2048, ffdhe3072, ffdhe4096, ffdhe6144, ffdhe8192]
Hybrid first true
```

That first entry is `X25519MLKEM768`: classical X25519 glued to the post-quantum ML-KEM-768. It's now the first thing my JVM offers, by default, in a TLS 1.3 handshake.

No code change, no flag. I ran an update the way I'd update a browser. [JEP 527](https://openjdk.org/jeps/527) shipped hybrid key exchange in JDK 27 in September, and the October update brought it back to JDK 25, [as Oracle had announced](https://blogs.oracle.com/java/post-quantum-cryptography-in-long-term-support-jdk-releases).

My first reaction was relief. The second one stuck around longer. TLS was the easy part, it happened quietly, and quiet wins get oversold in status meetings.

To be clear, this is an opinion piece built on the repo's code and its measured output. No bank got hacked in the making of this article.

## Three lines of code, zero lines of migration

Here's the method that printed that first line, straight from `HybridTls.java`:

```java
    public static List<String> defaultNamedGroups() throws GeneralSecurityException {
        SSLContext ctx = SSLContext.getInstance("TLSv1.3");
        ctx.init(null, null, null);
        return List.of(ctx.getDefaultSSLParameters().getNamedGroups());
    }
```

Spot the post-quantum API. You can't, because there isn't one. It just asks JSSE, the JDK's TLS stack, what it would offer by default. The answer changed under my feet between two patch levels.

Every Spring Boot service on embedded Tomcat that uses JSSE inherits that same list. (Running Netty with native OpenSSL or BoringSSL? Then the native library decides, so go check your own stack.)

Why care? Harvest now, decrypt later. Someone records your encrypted traffic today, parks it on cheap storage and decrypts it once a cryptographically relevant quantum computer shows up. A session negotiated with `X25519MLKEM768` stays safe even if X25519 falls, because the session key also depends on ML-KEM.

> For traffic between two up-to-date JVMs, that recording just became a very large, very boring file.

And it shipped in a patch banks apply anyway, so nobody wrote a ticket or planned a migration sprint. Honestly, it's the best migration news Java has had in years.

## The scoreboard nobody puts on the slide

Here's my problem with it. Nobody filed a ticket, so nobody owns it, and nobody can tell you which links are actually covered.

I can already picture the steering committee slide: "JDK patched. TLS hybrid by default. Quantum-safe." Risk item closed, everyone goes to lunch.

So here's the real scoreboard:

![Diagram of what the October 2026 JDK 25 patch covered: new TLS 1.3 sessions between patched JSSE endpoints are covered, while traffic recorded before the patch, data at rest in databases, backups and queues, RSA and ECDSA signatures and certificates, PKI roots and HSM keys, and TLS on JDK 17 and 21 are not covered](diagrams/patch-scoreboard.png)

One green box. Five red ones. Let's walk the red ones.

**Traffic someone already recorded.** A hybrid handshake protects sessions from today on. Anything captured last year with plain X25519 or RSA key exchange is still sitting on someone's disk, and no JDK update can reach into it. The clock started before the fix:

![Flow from today, where an attacker records encrypted bank traffic and backups, through years of cheap storage, to the day a quantum computer exists and KYC files, mortgage records and trade data are decrypted, with Mosca's inequality noting that if data lifetime plus migration time exceeds the time to a quantum computer, the data is already at risk](diagrams/hndl-timeline.png)

Mosca's inequality is the cleanest way to think about it. X is how many years the data must stay secret, Y is how many years your migration takes, and Z is how many years until a quantum computer can break it. If X + Y > Z, you're already late.

Nobody knows Z. So plug in a 25-year mortgage file, a 7-year migration and, purely for argument's sake, a quantum computer nine years out. Thirty-two is not less than nine. Math is rude like that.

**Data at rest.** TLS protects the wire, not the warehouse. KYC records, mortgage files and trade data that banks keep for years, often decades, live in databases, backups and message queues. Their keys are often wrapped under RSA or derived with ECDH.

A stolen backup is the same harvest with fewer steps. The JVM's default TLS groups don't change a single byte of it.

The repo has one way to deal with this: a hybrid envelope that feeds an X25519 secret and an ML-KEM-768 secret into HKDF, then encrypts with AES-256-GCM. It costs 1,148 bytes of overhead per record in my run. That's nothing for a payment record and a real line item for a table with a billion rows.

**Long-lived signatures.** JEP 527 covers key exchange only. The certificates in a JSSE handshake are still RSA or ECDSA. So are the signatures on payment messages, contracts, audit logs and mobile app updates.

A signature that must be trusted for ten years has to survive a quantum computer that might arrive sooner. That's "trust now, forge later", and it's the expensive half of the problem.

![Red padlock resting on a black computer keyboard](images/padlock-keyboard.jpg)

*Photo by [FlyD](https://unsplash.com/@flyd2069) on [Unsplash](https://unsplash.com/photos/mT7lXZPjk7U)*

## Your signatures are going to need a bigger column

Swapping a signature algorithm is not a config flag, because the new bytes don't fit where the old ones lived. ML-DSA-65 and SLH-DSA below are measured in the repo on JDK 25 and Bouncy Castle 1.87. The others are the standard sizes.

![Bar chart of signature sizes in bytes, ML-DSA-65 and SLH-DSA measured on JDK 25 and Bouncy Castle 1.87, the others standard sizes: Ed25519 64, ECDSA P-256 72, RSA-2048 256, ML-DSA-44 2,420, ML-DSA-65 3,309, ML-DSA-87 4,627, SLH-DSA-SHA2-128s 7,856](diagrams/signature-sizes.png)

An ML-DSA-65 signature on a `pacs.008` credit transfer came out at 3,309 bytes. Ed25519 is 64. ECDSA P-256 is about 72. The ML-DSA public key is 1,974 bytes encoded.

SLH-DSA, the conservative hash-based option I'd pick for archives that must verify for decades, produced 7,856 bytes. That's roughly 50 times an Ed25519 or ECDSA signature for ML-DSA-65, and over 100 times for SLH-DSA.

Where does that hurt?

- An ISO 20022 XML message carries 3 KB without drama. A fixed-length ISO 8583 card message field does not.
- Certificate chains grow by several kilobytes.
- JWTs in HTTP headers start bumping into header limits.
- Database columns sized for a 256-byte RSA signature overflow.

None of that is a Java problem, so no Java patch will fix it.

Then there's the hardware. Bank keys for PKI roots, card issuing and payment signing often live in HSMs, and HSMs move at HSM speed. You can generate an ML-DSA key in a few lines of JCA. For many bank use cases, a key born in software is a non-starter.

Until the HSM firmware supports ML-KEM and ML-DSA with FIPS 140-3 validation, the signing side waits on a vendor, a procurement cycle and a key ceremony. Root CAs and card issuer keys that live 10 to 25 years are where I'd start planning.

One more data point from the repo: a small inventory class scans the JVM's security providers. After the patch, my JVM still offers 12 quantum-vulnerable key-pair and KEM algorithms, as it should. What matters is which ones your code and keystores actually use.

## When the patch really is enough

My beef is with complacency. The patch itself is fine, and in some setups the quiet win is most of the story. Here's my honest cheat sheet:

| Your situation | Does the October patch cover you? | What I'd do |
|---|---|---|
| Short-lived tokens between patched JVMs | Mostly yes | A JWT that expires in minutes isn't worth recording for a decryption years from now. Spend the effort elsewhere. |
| Bank-to-bank link, you control both ends | Only if both ends speak the hybrid group | Pin `X25519MLKEM768`. The repo's `HybridTlsTest` shows a hybrid-only server accepting a hybrid client and rejecting an x25519-only one with an `SSLProtocolException`. |
| Public endpoint, unknown clients | Partly, peers without hybrid support fall back to classical groups like x25519 | Don't pin. Pinning here is a self-inflicted outage. |
| Old firewalls, load balancers or TLS-inspecting proxies in the path | Maybe not | The hybrid key share makes the ClientHello bigger (the ML-KEM-768 public key alone is 1,184 bytes raw). Test your real network path. |
| Estate still on JDK 17 or 21 | Not for TLS | The October update gave you ML-KEM and ML-DSA (17.0.21 and 21.0.13), but hybrid TLS is on [Oracle's roadmap](https://blogs.oracle.com/java/post-quantum-cryptography-in-long-term-support-jdk-releases) for the first half of 2027. Move to 25 and you get it today. Until then, my opening scene hasn't happened for you. |

## The boring checklist that actually matters

Take the free win, then do the unglamorous part. In order:

1. **Check what your JVMs offer after every patch cycle.** Use the three-line method above or a log line at startup. Defaults move between patch levels, so log them.
2. **Find the links where both sides speak hybrid**, and pin the group only where you own both ends.
3. **Build a crypto inventory beyond TLS:** keystores, HSM key lists, certificate chains, JWT `alg` headers and every `Cipher.getInstance` in your code.
4. **Rank data by how long it must stay secret.** Start with long-lived data at rest, because harvest now, decrypt later already applies there.
5. **Measure signature sizes against your own formats**, columns and header limits before anyone promises a date.
6. **Ask your HSM and core-banking vendors** when ML-KEM and ML-DSA arrive with FIPS 140-3 validation. Get it in writing.

## Wrapping up

My JVM went post-quantum in a routine patch, no code change, no ticket. That's genuinely great.

It also covers the smallest slice of a bank's problem: live traffic between two updated endpoints. Recorded traffic, stored data, decade-long signatures, PKI roots and HSMs are exactly where they were before the patch. A quiet default makes that very easy to forget. So treat the patch as item one on the list and keep going.

When your team rolled out the October update, did anyone actually look at what changed in the TLS defaults, or did it ship like any other CPU?

**Examples repository:** every example in this article (the Java 25 code, the JUnit tests, the diagrams and the research notes) is in <https://github.com/wallaceespindola/post-quantum-cryptography-java>.

Need more tech insights?<br>
Check out my GitHub, LinkedIn, and Speaker Deck.<br>
Happy coding!

Wallace Espindola, Solution Architect

GitHub: <https://github.com/wallaceespindola/><br>
LinkedIn: <https://www.linkedin.com/in/wallaceespindola/><br>
Speaker Deck: <https://speakerdeck.com/wallacese>

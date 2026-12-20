---
title: "Is your JVM post-quantum yet? Two questions to ask after every patch"
platform: Substack
newsletter: Code & Coffee
author: Wallace Espindola
description: "The October 2026 CPU quietly made hybrid post-quantum key exchange the TLS default on JDK 25. A two-minute check after every JDK patch tells you whether your services actually got it."
tags: [java, post-quantum-cryptography, tls, security, jdk-25]
---

<!--
Posting notes, not part of the body.
Suggested subject line: Your JVM changed its first TLS offer in October
Preview text (subtitle): JDK 25 now offers hybrid post-quantum TLS by default. A two-minute check tells you whether your services actually use it.
-->

![Abstract banner for the Code & Coffee issue on checking which TLS key exchange a JVM offers first](banner.png)

# Is your JVM post-quantum yet? Two questions to ask after every patch

**TL;DR:** After every JDK patch, ask your JVM which TLS key exchange it offers first and run a small crypto inventory. Since the October 2026 CPU, JDK 25 offers hybrid post-quantum `X25519MLKEM768` first, but only if nothing in your setup quietly overrides it.

Hey folks,

Most Java teams treat a JDK update as a chore: bump the base image, run the pipeline, check that nothing broke, move on. That's fine for most patches. The October 2026 Critical Patch Update (CPU) was different, and I suspect a lot of teams applied it without noticing what changed.

With that update, JDK 25 started offering a hybrid post-quantum key exchange in TLS 1.3 by default. The feature is [JEP 527](https://openjdk.org/jeps/527): it shipped in JDK 27 and was backported to JDK 25 in the October CPU. No code change, no flag. Your service just starts proposing `X25519MLKEM768` as its first choice when it opens a TLS connection.

I'm glad it's on by default. But a default only helps where it's actually in effect, and "we upgraded" isn't the same as "we checked". This issue is the coffee-length version: one habit, what it looks like in code, where it doesn't pay off and what to try on Monday. The examples are in the [companion repo](https://github.com/wallaceespindola/post-quantum-cryptography-java).

## Why bother checking at all

The short reason is harvest now, decrypt later. Someone records encrypted traffic today and keeps it until a quantum computer big enough to break RSA and elliptic curves exists. Nobody knows when that will be, and I won't guess a year. But the traffic you send today doesn't need to wait for that machine to be recorded.

The usual way to reason about it is Mosca's inequality: if the years your data must stay secret plus the years your migration takes are more than the years until such a computer exists, you're already late. For a bank, a mortgage file that must stay confidential for 25 years makes that sum uncomfortable very quickly. Short-lived data matters much less.

The hybrid group helps exactly here. `X25519MLKEM768` combines classical X25519 with ML-KEM-768, the key encapsulation mechanism standardized as [FIPS 203](https://csrc.nist.gov/projects/post-quantum-cryptography). An attacker has to break both to recover the session keys. So a recorded session negotiated with the hybrid group is protected against that later decryption as long as ML-KEM holds, while a session that fell back to plain `x25519` is not.

Here's the handshake in one picture:

![Sequence diagram of a TLS 1.3 handshake between a JDK 25 client and a server. The client sends a ClientHello with two key shares, X25519MLKEM768 of about 1.2 KB and x25519 of 32 bytes. If the server supports X25519MLKEM768, it answers with the hybrid key share and both sides derive quantum-safe session keys. If the server is classical-only, it answers with x25519 and the session works as before but can be recorded today and decrypted once a cryptographically relevant quantum computer exists.](diagrams/hybrid-tls-handshake.png)

Keep the bottom branch in mind. The connection there works the way it always did, and no log line or alert tells you it fell back.

## The habit: two questions after every patch

The habit is small. After every JDK patch, before you call the upgrade done, ask each service's JVM two things:

1. Which key exchange group do you offer first?
2. Which quantum-vulnerable algorithms do you still expose?

The first answer tells you whether the hybrid default is really active. The second gives you a running list of what's left to migrate. Neither needs a security team or a tool purchase.

The answer can change without anyone touching your code, so once isn't enough. Oracle ships a [Critical Patch Update](https://www.oracle.com/security-alerts/) four times a year (January, April, July and October), and October showed that a CPU can change a security default, not only fix bugs. Base images get rebuilt, vendors repackage builds and a platform team can change a JVM option in a shared Helm chart. Each of those can move your first offer in either direction. A single check after October only covers October. Checking after each patch keeps the answer current, and it costs about as much as reading the changelog.

There's also a quieter benefit. I suspect most teams can't say off the top of their head which key exchange their services use. After a couple of patch cycles with this habit, you can, and you have the output to show for it. I'd bring that output to the first post-quantum meeting before any timeline.

## What it looks like

The first question is three lines of plain JSSE. Here's the method from `HybridTls` in the repo, as is:

```java
public static List<String> defaultNamedGroups() throws GeneralSecurityException {
    SSLContext ctx = SSLContext.getInstance("TLSv1.3");
    ctx.init(null, null, null);
    return List.of(ctx.getDefaultSSLParameters().getNamedGroups());
}
```

And the yes-or-no version you'd put in a check:

```java
/** True when this JVM offers the hybrid group first, as JEP 527 does by default. */
public static boolean hybridPreferred() throws GeneralSecurityException {
    List<String> groups = defaultNamedGroups();
    return !groups.isEmpty() && HYBRID_GROUP.equals(groups.getFirst());
}
```

On Corretto 25.0.5 (the October 2026 CPU), `make run` in the repo prints this:

```text
TLS groups   [X25519MLKEM768, x25519, secp256r1, secp384r1, secp521r1, x448, ffdhe2048, ffdhe3072, ffdhe4096, ffdhe6144, ffdhe8192]
Hybrid first true
```

I'd ask the running JVM instead of reading the release notes, because the default is only the default. If someone added `-Djdk.tls.namedGroups=x25519,secp256r1` to a startup script years ago to fix some handshake problem, that property still wins after the upgrade, and the hybrid group never shows up. The same goes for a base image that's older than you think.

The second question is a small crypto inventory. This is the provider scan from `CryptoInventory`, trimmed to the loop:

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

`classify` puts each algorithm in one of four buckets: quantum-safe (ML-KEM, ML-DSA, SLH-DSA), quantum-vulnerable (RSA, EC, X25519, Ed25519 and friends), symmetric, or "review". On the same JDK, the demo reports 12 quantum-vulnerable key-pair and KEM services. You don't have to fix that number today. Those algorithms are still needed, and X25519 is half of the hybrid group itself. Treat it as a baseline, and when it changes between patches, find out why.

The same class has a `scanKeyStore` method that does the same thing for the aliases in a keystore, which is where it gets more interesting. A provider list shows what the JVM *can* do, while a keystore shows what your service actually signs and authenticates with, and that's usually RSA or EC today.

![Laptop on a desk next to a mug of coffee](images/coffee-laptop.jpg)

*Photo by [Alex Knight](https://unsplash.com/@agk42) on [Unsplash](https://unsplash.com/photos/j4uuKnN43_M)*

## Where it doesn't pay off

The habit won't cover everything you need to know.

JEP 527 only covers key exchange. It protects the session keys but doesn't touch certificates or signatures, so your server certificates are still RSA or EC, and that's a separate (slower) migration.

- **The peer decides too:** your JVM can offer the hybrid group first, but if the server on the other end doesn't support it, you get `x25519` and a working connection. The check only covers what you offer. To see what you get, you need the handshake logs or a capture on the actual link.
- **Not every stack uses JSSE:** Spring Boot on embedded Tomcat goes through JSSE by default, so it inherits the default. If you run Netty with a native OpenSSL or BoringSSL transport, the native library decides, and you have to check that stack separately.
- **Older JDKs won't show it:** on JDK 17 and 21 you won't see the hybrid group yet. The October update gave them ML-KEM and ML-DSA, but [Oracle's roadmap](https://blogs.oracle.com/java/post-quantum-cryptography-in-long-term-support-jdk-releases) puts hybrid TLS there in the first half of 2027. The repo is compiled for Java 25, so its classes won't load on those JDKs. Paste the same JSSE calls into `jshell` there instead: `SSLContext.getInstance("TLSv1.3")`, `init(null, null, null)` and `getDefaultSSLParameters().getNamedGroups()`. On 17 and 21 the list has no `X25519MLKEM768` yet.

Short-lived data gets little out of any of this. A JWT that expires in minutes isn't worth recording for a decryption years from now, so put your attention on the links that carry long-lived data first.

One more thing to watch when the answer is `true`: the hybrid key share makes the ClientHello bigger (about 1.2 KB extra, as the diagram shows). Old firewalls, load balancers and TLS-inspecting proxies can choke on that. If a connection that used to work starts failing right after a patch, look there before you blame the JDK.

## Try this on Monday

You don't need a project for this. One service and a coffee are enough:

1. Pick one service that talks to something holding long-lived data (a core system, a clearing link, an archive).
2. Check which JDK build it really runs, from the running process or the image, not from the `pom.xml`.
3. Run the check in that environment: on JDK 25, `HybridTls.defaultNamedGroups()` and `hybridPreferred()` from a test in the service or a small `jshell` session. On 17 or 21, paste the three JSSE lines into `jshell` instead, since the repo classes need Java 25.
4. If the answer is `false` on a current JDK 25, search startup scripts, Helm values and Dockerfiles for `jdk.tls.namedGroups`.
5. Run `CryptoInventory.scanProviders()` and `scanKeyStore(...)` once and save the output next to the release notes, so the next patch has something to compare against.

Then make it stick: add the `hybridPreferred()` assertion to a smoke test that runs inside the built image, so the next patch that breaks it fails the build instead of passing silently. If your organization already does the annual cipher-suite review that [PCI DSS](https://www.pcisecuritystandards.org/) requirement 12.3.3 asks for, these outputs are useful evidence for it too.

## Wrapping up

October's patch changed the JVM's first TLS offer without asking anyone, and I'm happy it did. The risk is assuming it's on everywhere. Two questions after each patch (what do you offer first, and what are you still exposing) turn that assumption into something you can see, and the second one gives you the start of a migration list for the parts the default doesn't cover.

My question for you: does your team check anything about crypto after a JDK patch, or does the upgrade end when the pipeline goes green? Hit reply or drop a comment.

**Examples repository:** every example in this article (the Java 25 code, the JUnit tests, the diagrams and the research notes) is in <https://github.com/wallaceespindola/post-quantum-cryptography-java>.

Need more tech insights?<br>
Check out my GitHub, LinkedIn, and Speaker Deck.<br>
Happy coding!

Wallace Espindola, Solution Architect

GitHub: <https://github.com/wallaceespindola/><br>
LinkedIn: <https://www.linkedin.com/in/wallaceespindola/><br>
Speaker Deck: <https://speakerdeck.com/wallacese>

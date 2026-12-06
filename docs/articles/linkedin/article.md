---
author: Wallace Espindola
email: wallace.espindola@gmail.com
linkedin: https://www.linkedin.com/in/wallaceespindola/
github: https://github.com/wallaceespindola/
description: A solution architect's comparison of post-quantum options for a bank's Java estate, from hybrid TLS by default to application-level envelopes, JDK vs Bouncy Castle, ML-DSA vs SLH-DSA and HSM timing.
---

# Hybrid or pure post-quantum? The choices I'd make for a bank's Java estate

![Banner reading Hybrid by design: a padlock at the centre of crossing orbital rings on a dark blue lattice grid](banner.png)

**TL;DR:** On a patched JDK 25, hybrid TLS is already on, so the real design work sits elsewhere: data at rest, signatures, older JDKs, HSMs and the PKI. Here's how I'd compare the options for a bank's Java estate, and which ones I'd pick.

A bank's Java estate is rarely one thing. There is an API gateway facing the mobile app, a core banking platform that holds customer data for decades, a payments hub that signs ISO 20022 messages, an archive that must stay verifiable for decades and an internal PKI backed by HSMs. Since the October 2026 critical patch update, the JDK 25 under most of those services offers a post-quantum key exchange in TLS 1.3 by default.

The questions an architect gets now are more specific. Is the TLS default enough, or do we need hybrid encryption at the application level? The rest follow from that: whether JDK 17 and 21 services wait for Oracle or move to Bouncy Castle, which signature algorithm goes where, and when to pin the hybrid group or leave the default alone. Below I compare the options and say which ones I'd choose. Every snippet comes from a tested repo: [post-quantum-cryptography-java on GitHub](https://github.com/wallaceespindola/post-quantum-cryptography-java).

![Bank architecture with post-quantum touchpoints: the mobile banking app uses ML-DSA code signing and hybrid TLS to the API gateway, core banking uses a hybrid envelope for PII, the payments hub signs ISO 20022 messages with ML-DSA towards clearing and SWIFT, the archive uses SLH-DSA and AES-256, and the internal PKI and HSM provide post-quantum roots under FIPS 140-3](diagrams/bank-pqc-touchpoints.png)

## The criteria I compare on

I score every option against the same five questions:

- **Data lifetime:** how long the protected data must stay confidential or verifiable. A session token lasts minutes, a mortgage file decades.
- **Who controls both ends:** a public endpoint talks to clients you don't control, an internal link has two ends you own.
- **Size budget:** whether the payload, field or header can absorb kilobytes instead of bytes.
- **Runtime reach:** which JDK versions and providers the service actually runs on.
- **Key custody:** whether the private key may live in software, or has to stay in an HSM.

## Hybrid TLS by default vs an application-level hybrid envelope

[JEP 527](https://openjdk.org/jeps/527) puts `X25519MLKEM768` first in the default TLS 1.3 named groups. On Corretto 25.0.5 the repo's demo prints `[X25519MLKEM768, x25519, secp256r1, ...]`. No code change, and the protection applies whenever the peer also supports the hybrid group. That covers data in transit, which is what harvest now, decrypt later targets first.

It doesn't cover data that outlives the session. A KYC record encrypted at rest, a message sitting on a queue or a backup copied to another site never touches the TLS layer that protected it on the way in. For those, the repo has a hybrid envelope: X25519 and ML-KEM-768 each produce a shared secret, and both go into HKDF ([JEP 510](https://openjdk.org/jeps/510)) before AES-256-GCM. Here's the combiner, as it is in `HybridEnvelope.java`:

```java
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

Both secrets feed the extract step, so an attacker has to break both key exchanges. Both encapsulations are bound into the expand info, so neither can be swapped without changing the key. The cost is size: the measured envelope overhead is 1,148 bytes per record, most of it the 1,088-byte ML-KEM-768 encapsulation. The class comment says it plainly too: this is a teaching combiner, and production should use a reviewed construction such as HPKE with a hybrid KEM.

So the split is simple. TLS by default for anything in transit. An envelope only where data lives long at rest or crosses intermediaries you don't trust.

## JDK built-in vs Bouncy Castle

On JDK 25 the platform has what most services need: ML-KEM ([JEP 496](https://openjdk.org/jeps/496)), ML-DSA ([JEP 497](https://openjdk.org/jeps/497)), the KDF API and hybrid TLS. The built-in route means no extra dependency and patches arriving with the regular JDK update cycle.

JDK 17 and 21 are a different story. According to [Oracle's roadmap on inside.java](https://inside.java/2026/08/07/post-quantum-cryptography-in-long-term-support-jdk-releases/), post-quantum support for those releases is planned for the first half of 2027 (dates still to confirm on Oracle's own pages). Until then, [Bouncy Castle](https://bouncycastle.org/latest_releases.html) is the practical option: it has offered ML-KEM, ML-DSA and SLH-DSA since version 1.79. It also ships SLH-DSA, which the JDK lacks; the repo signs with it through Bouncy Castle 1.87.

The trade-off is ownership. Bouncy Castle is another provider to patch and track (1.87 was a security release), and it gives you no TLS default for free. I'd treat it as a bridge for older runtimes and the home for SLH-DSA, not as a reason to keep JDK 17 services alive longer.

![Close-up of the locking wheel on a steel bank vault door](images/vault-door.jpg)

*Photo by [Jason Dent](https://unsplash.com/@jdent) on [Unsplash](https://unsplash.com/photos/3wPJxh-piRw)*

## ML-DSA vs SLH-DSA

These two solve different problems, and the measured sizes show why.

![Bar chart of signature sizes in bytes measured on JDK 25 and Bouncy Castle 1.87: Ed25519 64, ECDSA P-256 72, RSA-2048 256, ML-DSA-44 2420, ML-DSA-65 3309, ML-DSA-87 4627 and SLH-DSA-SHA2-128s 7856](diagrams/signature-sizes.png)

- **ML-DSA-65:** 3,309-byte signatures and a 1,974-byte encoded public key. Lattice-based and built into the JDK. Signing speed is fine; size is the cost. It fits ISO 20022 payloads such as `pacs.008`, where a few kilobytes more don't break anything.
- **SLH-DSA-SHA2-128s:** 7,856-byte signatures and slow signing. Its security rests only on hash functions, which makes it the conservative choice. That's what I want for contracts and audit logs that must stay verifiable for decades, signed rarely and verified occasionally.

Both are far larger than the 64 bytes of Ed25519 or the 256 bytes of RSA-2048. Neither fits a fixed-length ISO 8583 card message field, which is why card payments will follow the schemes and HSM vendors rather than a bank's own choice. I haven't run JMH benchmarks yet, so I don't put speed numbers on any of this.

## When to pin X25519MLKEM768

The default list keeps `x25519` as a fallback, which is right for public endpoints: a client without ML-KEM still connects. On an internal link, where you control both ends, a silent fallback is a downgrade nobody notices. There I'd allow only the hybrid group. This is `HybridTls.requireHybrid` from the repo:

```java
public static SSLParameters requireHybrid(SSLParameters params) {
    params.setProtocols(new String[] {"TLSv1.3"});
    params.setNamedGroups(new String[] {HYBRID_GROUP});
    return params;
}
```

`HybridTlsTest` runs a real local TLS 1.3 handshake to check it. A server that allows only `X25519MLKEM768` accepts a hybrid client and rejects an x25519-only client, with JSSE throwing an `SSLProtocolException`. Before pinning, test the network path: the hybrid key share makes the ClientHello larger, and older firewalls or TLS-inspecting proxies can drop it.

## HSM and PKI timing

This is the slow part, and it sets the pace for everything with a signature. JEP 527 covers key exchange only. ML-DSA certificates for TLS authentication are not part of it, and composite certificates that pair a classical and a post-quantum key are still an IETF draft.

For many bank use cases, a key generated in software JCA isn't acceptable anyway. It has to live in an HSM, so the question becomes whether your HSM firmware supports ML-KEM and ML-DSA with FIPS 140-3 validation. I'd ask the HSM and core-banking vendors now and put post-quantum clauses in the next contract renewal. Root CAs live 10 to 25 years, so a post-quantum root planned today is not early.

## Crypto agility starts in the data format

Whatever you pick now, you'll change it again. FN-DSA is still a draft, HQC is a backup KEM in progress, and parameter sets will move. Ciphertext and signatures you store today have to stay readable after that change.

So every stored ciphertext and signature should carry an algorithm identifier and a format version in its header, and the algorithm name should come from configuration, not from a string in the code. The repo binds a versioned label (`pqc-java hybrid envelope v1`) into the key derivation, but its `Sealed` record doesn't carry an explicit algorithm ID. That's the first thing I'd add before using the pattern for real.

## The choices I'd make

- **Patch JDK 25 to the October 2026 CPU or later everywhere.** Hybrid TLS by default is the cheapest win available.
- **Pin `X25519MLKEM768` on internal service-to-service links** after testing the path, and keep the default list on public endpoints.
- **Use a reviewed hybrid construction (HPKE with a hybrid KEM) for long-lived data at rest,** with the repo's envelope as the model of what it has to do.
- **ML-DSA-65 for payment messages and code signing, SLH-DSA for archives and audit logs.**
- **Bouncy Castle on JDK 17 and 21** only as a bridge, with an upgrade to 25 as the plan.
- **Algorithm IDs in every stored format** before any of the above ships.

## Where it stops

This approach has limits. The repo is a set of tested examples, not a production library, and its combiner is for teaching. I don't have performance numbers beyond sizes. Hybrid TLS protects only when both peers support the group, and it does nothing for data already captured. Card payments, HSM firmware and PKI roots depend on vendors and schemes more than on your code, so the architecture can be ready long before the ecosystem is.

## Summary

For a bank on a patched JDK 25, transport is mostly handled. The decisions that need an architect are data at rest, which signature goes where, how older JDKs bridge the gap and when the HSMs and PKI can follow. Score each case on data lifetime, control of both ends, size budget, runtime and key custody, and the choice usually becomes clear.

Which of these is the hardest call in your estate right now: the older JDKs, the HSMs or the PKI? Let me know your thoughts in the comments.

---

**Examples repository:** every example in this article (the Java 25 code, the JUnit tests, the diagrams and the research notes) is in <https://github.com/wallaceespindola/post-quantum-cryptography-java>.

Need more tech insights?<br>
Check out my GitHub, LinkedIn, and Speaker Deck.<br>
Happy coding!

Wallace Espindola, Solution Architect

GitHub: <https://github.com/wallaceespindola/><br>
LinkedIn: <https://www.linkedin.com/in/wallaceespindola/><br>
Speaker Deck: <https://speakerdeck.com/wallacese>

**#postquantumcryptography #java #softwarearchitecture #cybersecurity #fintech #banking**

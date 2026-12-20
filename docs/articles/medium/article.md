<!--
Medium metadata
Tags: Post Quantum Cryptography, Cybersecurity, Banking, Java, Software Architecture
Meta description: Harvest now, decrypt later turns long bank data retention into a quantum risk today. Mosca's inequality, the free JDK step and where the hard work sits.
-->

# Is your bank already late for a computer that doesn't exist?

*Harvest now, decrypt later turns long data retention into a quantum risk today. Why 2035 is closer than it looks, and where the work sits*

![Abstract futuristic banner with layered geometric shapes suggesting encrypted data held over a long span of time](banner.png)

*By [Wallace Espindola](https://www.linkedin.com/in/wallaceespindola/), Solution Architect | [wallace.espindola@gmail.com](mailto:wallace.espindola@gmail.com) | [GitHub](https://github.com/wallaceespindola/)*

---

**TL;DR:** A bank keeps mortgage and KYC records for decades, so traffic recorded today can be read whenever a large enough quantum computer shows up. The cheap first fix already ships in current JDK 25 builds. The expensive part is signatures, PKI, HSMs and archives.

A customer signs a 25-year mortgage this month. The application, the income statements, the identity documents and the property valuation travel between a broker, a bank's API gateway, a credit bureau and a document archive. Every hop is protected by TLS, and most of those TLS sessions agree on their keys with elliptic-curve Diffie-Hellman. The file then sits in the bank's systems, and in its backups, for the life of the loan and some years after.

None of that is unusual. It is how retail banking works, and it is mostly done well. The uncomfortable part is a question nobody in that flow has to answer today: who else kept a copy of those encrypted bytes, and what will they be able to do with them in ten years?

That question is the whole of "harvest now, decrypt later", and I think the financial industry still files it in the wrong drawer. It gets treated as a future technology risk, something to plan for when quantum computers get closer. I see it as a data-retention problem that banks already have, because the data they are obliged to keep outlives the cryptography protecting it in transit.

This is an opinion piece. I'll explain why I think the timeline is tighter than "2035" suggests, what the cheap first step is (it is already in the JDK), where I think the hard work really is, and what I don't believe. The code and tests behind the few technical claims are in [post-quantum-cryptography-java](https://github.com/wallaceespindola/post-quantum-cryptography-java), along with the research notes I used.

## The attack that doesn't need the future to start

Harvest now, decrypt later (HNDL) is a simple idea. An adversary records encrypted traffic, or steals encrypted backups, and stores it. Storage is cheap and there is no deadline. Once a cryptographically relevant quantum computer (CRQC) exists, Shor's algorithm breaks the RSA and elliptic-curve math that protected the key exchange, and the recorded sessions open up.

Two points about this are easy to lose. First, no CRQC exists as of 2026, and nobody can break RSA with a quantum computer today. Anyone telling you otherwise is selling something. Second, that fact doesn't help much, because the recording happens now and the decryption can happen whenever the machine arrives. The attacker's timeline starts today, and yours starts when you notice.

A quantum computer doesn't break everything. Symmetric encryption and hashes survive. Grover's algorithm gives a quadratic speed-up against them, which is why AES-256 is the recommendation, but AES-256, SHA-256 and HMAC are considered safe. The exposure is in public-key cryptography: RSA, ECDH, ECDSA, EdDSA and classic Diffie-Hellman. That's the part that agrees on keys and signs things, which in a bank means nearly every connection and every trust decision.

There is a second, slower threat next to HNDL that I'd call "trust now, forge later". Once RSA or ECDSA private keys can be derived from public keys, signatures can be forged. Payment instructions, code-signing certificates for mobile banking apps and ATMs, internal root CAs and archived contracts all rely on signatures that someone expects to stay trustworthy for a long time. HNDL is about confidentiality and it is already in progress. Forgery is about integrity and it only bites once the machine exists, but the keys and roots involved live for decades, so the planning horizon is the same.

## Mosca's inequality with a bank's own numbers

The tool I find most useful here is Mosca's inequality. It has three numbers:

- **X:** how many years the data must stay confidential
- **Y:** how many years your migration to post-quantum cryptography will take
- **Z:** how many years until a CRQC exists

If X + Y is greater than Z, the data is already at risk, because data captured during the migration years is still protected by the old algorithms, and it has to stay secret long after the machine arrives.

![Harvest now, decrypt later timeline: an attacker records encrypted bank traffic and backups today, stores them for years on cheap disks, decrypts KYC files, mortgage records and trade data once a CRQC exists at an unknown date, with Mosca's inequality noting that X years of secrecy plus Y years of migration greater than Z years until a CRQC means the data is already at risk](diagrams/hndl-timeline.png)

X is what makes the inequality uncomfortable for banks. Other industries can argue about whether their data matters in ten years, but banks don't get that choice, because retention is set for them. KYC records typically have to be kept for years after the customer relationship ends, mortgage files typically live as long as the loan and then some, and payment messages carry audit retention that typically runs well past their settlement. A long-standing customer's identity file can easily outlive two or three generations of the IT systems that hold it.

Y is the number people underestimate. A large bank's cryptography isn't in one place. It's in the JVMs, the load balancers, the HSMs, the card schemes, the core-banking vendor, the mobile app, the partner links, the archive formats and the internal PKI. My own rule of thumb is that a realistic migration for a large bank is 5 to 10 years, and I don't think that's pessimistic. Public-key cryptography has never been replaced across a whole bank at once, and every one of those places has its own owner and release cycle.

Then Z, which nobody knows. I'll come back to it, because it's the number everyone wants to argue about. For now, take a deliberately generous case: a CRQC in 2035, nine years from now. Plug in a 25-year mortgage file and a 7-year migration. That gives 25 + 7 = 32, against 9. It isn't close. Even if you halve the retention and assume a fast migration, the inequality holds for any data a bank is required to keep for more than a few years.

I find it helpful to read the inequality backwards. Instead of telling you when to start, it points at the data that was already lost the moment it crossed the network under classical key exchange, if anyone was listening. You can't fix that retroactively. Re-encrypting an archive protects the copy you hold, not the copy someone recorded in transit last year.

## Why "2035" feels far and isn't

Most of the dates in this space cluster around 2030 and 2035, and I understand why 2035 feels comfortable. It's three budget cycles away, maybe four. It's beyond the tenure of most people who would have to sign off on the work.

The dates themselves: [NIST IR 8547](https://nvlpubs.nist.gov/nistpubs/ir/2026/NIST.IR.8547.pdf), finalized in October 2026, deprecates quantum-vulnerable public-key algorithms after 2030 and disallows them after 2035, as summarized by the [CSA](https://labs.cloudsecurityalliance.org/research/csa-research-note-nist-ir8547-pqc-transition-20261030-csa-st/). Check the primary text before you quote those dates in a policy. The [G7 Cyber Expert Group's January 2026 roadmap](https://home.treasury.gov/system/files/136/G7-CEG-Quantum-Roadmap.pdf) for the financial sector is non-binding and, as legal summaries describe it, works with a 2035 planning horizon. The EU's [coordinated roadmap](https://digital-strategy.ec.europa.eu/en/library/coordinated-implementation-roadmap-transition-post-quantum-cryptography) from June 2025 asks member states to start by the end of 2026, to cover high-risk use cases (finance among them) by the end of 2030, and to migrate as much as feasible by 2035.

So 2035 is the end of the road. The deprecation date is 2030, and the EU expects high-risk use cases done by then. Some supervisors want plans much sooner. According to [EY's summary of FINMA Guidance 05/2026](https://www.ey.com/en_ch/insights/cybersecurity/finma-guidance-on-quantum-computing-risk), the Swiss supervisor recommends a board-approved post-quantum roadmap by mid-2027, and its own survey of 60 institutions found that only 8% had one. In Singapore, MAS [has proposed](https://www.allenandgledhill.com/sg/publication/articles/34901/mas-consults-on-circular-on-quantum-safe-migration-and-timelines-for-financial-sector) that domestic systemically important banks and critical infrastructure owners submit migration plans by 30 June 2027 (it is a proposal, not a rule yet). And PCI DSS v4.0.1 requirement 12.3.3 has required an annual review of the cipher suites and protocols in use since 31 March 2025, which is a crypto inventory by another name.

Put Y back into the picture. If the migration takes 5 to 10 years and the 2030 deprecation is the date that matters for new systems, a bank that starts in earnest in 2027 is already cutting it fine. A bank that waits for 2035 to feel close will find the runway already gone.

Then there is Z itself. I don't predict a date, and I'd be wary of anyone who does. What I think is worth showing is the trend in published resource estimates for breaking RSA-2048:

- In 2019, Gidney and Ekerå estimated about 8 hours with around 20 million noisy qubits.
- In May 2025, [Gidney's updated estimate](https://arxiv.org/abs/2505.15917) put it at under a week with under 1 million noisy qubits.
- In February 2026, a preprint from Iceberg Quantum claimed under 100,000 physical qubits using qLDPC codes (a preprint, not peer reviewed).
- In October 2026, Alice & Bob [published a vendor estimate](https://thequantuminsider.com/2026/10/29/alice-bob-22593-qubits-break-rsa-2048/) of 22,593 cat qubits and about 3.14 days.

These estimates use different hardware assumptions and aren't directly comparable, and two of them are a preprint and a vendor claim. I wouldn't put any one of them in a board deck as a fact. The direction is the point: on comparable assumptions, the published counts went from about 20 million to under a million in six years, and newer claims go lower still. That doesn't tell me when a machine arrives. It tells me that a plan built on "Z is comfortably large" is a bet I wouldn't want to defend.

![Rows of numbered metal safe deposit boxes in a bank vault](images/deposit-boxes.jpg)

*Photo by [Tim Evans](https://unsplash.com/@tjevans) on [Unsplash](https://unsplash.com/photos/Uf-c4u1usFQ)*

## The cheap first step is already in your JDK

Now for the good news. For a Java estate, the first and most valuable HNDL fix costs almost nothing.

[JEP 527](https://openjdk.org/jeps/527) adds hybrid post-quantum key exchange to TLS 1.3. It landed in JDK 27 and was backported to JDK 25 with the October 2026 Critical Patch Update. On a current JDK 25 build, the hybrid group `X25519MLKEM768` (classical X25519 combined with ML-KEM-768 from FIPS 203) is the first named group the JVM offers in a TLS 1.3 handshake. You don't change any code. You patch the runtime.

The companion repo has a small class that asks the JVM what it offers. This is the method that does it:

```java
public static List<String> defaultNamedGroups() throws GeneralSecurityException {
    SSLContext ctx = SSLContext.getInstance("TLSv1.3");
    ctx.init(null, null, null);
    return List.of(ctx.getDefaultSSLParameters().getNamedGroups());
}
```

On Corretto 25.0.5 the first entry it returns is `X25519MLKEM768`, ahead of `x25519` and the NIST curves. A test in the repo goes one step further and runs a real local TLS 1.3 handshake: a server that allows only the hybrid group accepts a hybrid client and rejects a client that offers only x25519.

Why hybrid and not pure ML-KEM? Because ML-KEM is young as a deployed standard, and hybrid means an attacker has to break both halves. If a flaw turns up in ML-KEM, X25519 still holds against today's computers. If a CRQC turns up, ML-KEM still holds against it. During a transition, that's the right trade.

This is the first step I'd take in any bank running Java, this quarter. Recorded TLS traffic is exactly what HNDL targets, and every connection that negotiates the hybrid group stops adding to an attacker's archive. It also costs nothing beyond the patching you should be doing anyway.

The coverage is narrower than it sounds, and this is where the good news gets oversold:

- **Both ends have to support it.** The hybrid group is only negotiated when the peer offers it too. A partner, a clearing house or a vendor appliance on an old TLS stack will quietly fall back to classical x25519, and the connection will work, which is exactly why nobody will notice.
- **It only covers JSSE.** Services whose TLS is terminated by something else (a load balancer, a sidecar, a native OpenSSL or BoringSSL transport) depend on that component, not on the JVM.
- **It's key exchange only.** JEP 527 doesn't touch certificates. The server still proves its identity with RSA or ECDSA, which matters for the forgery problem, not for HNDL.
- **Older JDKs wait.** JDK 21.0.13 and 17.0.21 received the ML-KEM and ML-DSA algorithms in the same October update, but not hybrid TLS. [Oracle's LTS roadmap](https://blogs.oracle.com/java/post-quantum-cryptography-in-long-term-support-jdk-releases) plans that for the first half of 2027, and the second half for 11 and 8. To get the default today, move to JDK 25.
- **Old middleboxes can choke.** The hybrid key share makes the ClientHello bigger. Firewalls, load balancers and TLS-inspecting proxies that expect small handshakes are worth testing before you assume anything.

So the step is cheap, but it isn't done until someone checks which connections actually negotiate the hybrid group, and that takes monitoring and an inventory.

## Where the hard part really is

The hard part is everything that isn't a short-lived session key, and I see four areas.

### Signatures don't fit where banks put them

Post-quantum signatures are big. In the repo, an ML-DSA-65 signature (FIPS 204) on an ISO 20022 `pacs.008` credit transfer comes out at 3,309 bytes. An ECDSA P-256 signature is about 72 bytes, and RSA-2048 is 256. An ML-DSA-65 public key is 1,952 bytes raw.

In an XML or JSON payment message, an extra 3 KB is annoying but survivable. In an ISO 8583 card message with fixed-length fields, it simply doesn't fit. Certificate chains grow by several kilobytes, TLS handshakes may span more than one packet, and every place that stores a signature (database columns, Kafka message limits, JWTs in HTTP headers) needs checking. All of it is plumbing, and plumbing in a bank is slow because every field belongs to a standard, a scheme or a counterparty.

### PKI and roots live for decades

Internal root CAs, EMV issuer hierarchies and HSM master keys commonly live 10 to 25 years. A root you issue in 2027 with ECDSA may still be anchoring trust when forging it becomes possible. Post-quantum and composite certificate formats are still being worked out in the IETF LAMPS working group, ML-DSA certificates aren't part of JSSE's TLS authentication yet, and FN-DSA (the compact lattice signature, FIPS 206) is still a draft. So the PKI work is a planning problem today: decide how you will roll roots, how long current ones should live, and how relying systems will accept a new algorithm without a flag day.

### HSMs lag software

The JDK can generate ML-KEM and ML-DSA keys today. For many banking use cases that's irrelevant, because keys generated in software JCA aren't acceptable. They have to live in an HSM, ideally one with FIPS 140-3 validation of its ML-KEM and ML-DSA implementations. HSM firmware, cloud KMS offerings, payment schemes and core-banking vendors all move on their own schedules. A bank can be completely ready in its own code and still blocked on a vendor. That's why PQC clauses belong in vendor contracts and renewal conversations now, not in 2030.

### Archives have to be re-encrypted and re-signed

Data at rest is the other half of HNDL. A stolen encrypted backup is just as harvestable as recorded traffic if its keys were wrapped with RSA. Long-lived archives need re-encryption under keys established in a post-quantum-safe way, with AES-256 underneath. Archived contracts and audit logs that must stay verifiable for decades need signatures that will outlast a CRQC. For those, I lean toward SLH-DSA (FIPS 205), the conservative hash-based scheme, because its security rests on hash functions rather than lattices. The cost is size and speed: the repo's SLH-DSA-128s signature is 7,856 bytes, and it isn't in the JDK, so it runs through Bouncy Castle. For an archive signed once and verified rarely, that's a trade I'd accept.

Crypto agility ties these four together. Every system that hard-codes `"RSA"` or `"SHA256withECDSA"` in source, or stores ciphertext without an algorithm identifier, turns a configuration change into a code change and a data migration. I'd argue the most useful architectural work a bank can do in the next year is to keep algorithm choice in configuration and policy, and to make every stored ciphertext and signature say which algorithm produced it.

## What I think, and what I don't

I've stated a lot of opinions, so here they are in one place, with the limits.

HNDL is a present-tense risk for any bank holding data with long retention, and Mosca's inequality makes that hard to argue with once you put the bank's own retention numbers into it. The cheap TLS step should be taken immediately, because it's nearly free and it reduces the one exposure that is accumulating right now. The first real deliverable of a post-quantum program is an inventory: what cryptography runs where, who owns it, how long the data behind it lives. PCI DSS already asks for most of that every year.

The signature and PKI work, in my view, is the long pole, and its schedule is set by vendors and standards bodies as much as by the bank. That's an argument for starting the conversations early, not for waiting.

Now what I don't think. I don't think anyone can tell you the year a CRQC arrives, and I don't trust plans that depend on one. Quantum computers don't break all encryption, and AES-256 and SHA-2 are fine. I don't think quantum key distribution replaces post-quantum cryptography. NSA, NCSC, ANSSI and BSI all favor PQC, and QKD needs special hardware and doesn't authenticate anything. FN-DSA isn't ready for production while FIPS 206 is a draft. And I don't think a bank should write its own hybrid combiner for production. The repo has a teaching version of a hybrid envelope (X25519 plus ML-KEM-768 fed through HKDF into AES-256-GCM), and its own notes say to use a reviewed construction such as HPKE with a hybrid KEM instead.

There's one more thing I don't know, and I'd rather say it than paper over it. I haven't benchmarked these algorithms under load. I expect ML-KEM to be fast and ML-DSA signing to cope with payment volumes, but I won't put numbers on either until there's a JMH benchmark in the repo to back them.

## Wrapping up

The quantum computer that breaks RSA doesn't exist yet, and it may not for years. The data it would read is being created and transmitted today. Here is where I land:

- Harvest now, decrypt later is a data-retention problem, and banks own some of the longest retention periods of any industry.
- Mosca's inequality, with a bank's real numbers for KYC and mortgage files, says much of that data is already at risk.
- 2035 is the end of the transition, not the start; NIST deprecates quantum-vulnerable algorithms after 2030, and some supervisors want plans by 2027.
- The first fix is cheap: patch JDK 25 to the October 2026 CPU or later, and check which connections actually negotiate `X25519MLKEM768`.
- The hard work is signatures, PKI, HSMs and archives, and much of its schedule sits with vendors and standards bodies.
- Crypto agility is the architectural habit that makes all of it manageable.

I'd like to hear where your organization stands: do you know how long your longest-lived customer data has to stay confidential, and is that number in anyone's risk register? Let me know in the comments.

---

**Examples repository:** every example in this article (the Java 25 code, the JUnit tests, the diagrams and the research notes) is in <https://github.com/wallaceespindola/post-quantum-cryptography-java>.

Need more tech insights?<br>
Check out my GitHub, LinkedIn, and Speaker Deck.<br>
Happy coding!

Wallace Espindola, Solution Architect

GitHub: <https://github.com/wallaceespindola/><br>
LinkedIn: <https://www.linkedin.com/in/wallaceespindola/><br>
Speaker Deck: <https://speakerdeck.com/wallacese>

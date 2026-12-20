<!--
DZone submission metadata
TL;DR: A proposed governance model for moving a bank's Java estate off RSA and ECC: crypto inventory and CBOM, named owners, CI gates, regulator dates and what to measure.
Article type: Analysis
Summary (meta description): How to govern a post-quantum migration in a bank: crypto inventory, CBOM, ownership, CI gates, regulator timeline, metrics and trade-offs, with tested Java 25 code.
Primary zone: Security. Additional zones: Java, Software Design and Architecture, DevOps.
Tags: post-quantum-cryptography, java, security, banking, governance, tls
-->

# Post-quantum migration in banks: governing the exit from RSA

![Dark abstract banner with a padlock at the center of atom-like orbits over a dotted lattice grid, with the words Govern the migration](banner.jpg)

**TL;DR:** A proposed governance model for moving a bank's Java estate off RSA and ECC: crypto inventory and CBOM, named owners, CI gates, regulator dates and what to measure.

Most banks already know that RSA and elliptic-curve cryptography (ECC) have an expiry date. NIST published the first three post-quantum standards in August 2024 ([FIPS 203, 204 and 205](https://csrc.nist.gov/projects/post-quantum-cryptography)), and since the October 2026 Critical Patch Update, JDK 25 offers the hybrid TLS group `X25519MLKEM768` first by default. The algorithms are settled. What's left is that a bank's cryptography is spread over hundreds of services, keystores, hardware security modules (HSMs), vendor products and partner links, and nobody owns all of it.

That makes the post-quantum migration a governance problem before it is a coding problem. Someone has to find the cryptography, decide what moves first, stop new RSA keys from showing up while the old ones are being replaced, and report progress to a board and, increasingly, to a supervisor. The code is the smaller piece.

This article covers that governance side: inventory and Cryptography Bill of Materials (CBOM), roles, gates in the delivery pipeline, the regulator timeline, what to measure and the trade-offs. It's a proposal, built on the facts and the tested Java 25 examples in the [companion repository](https://github.com/wallaceespindola/post-quantum-cryptography-java). I don't have results from a live bank rollout, and I won't invent any.

## The model in one paragraph

Every system that uses cryptography gets a named **crypto owner** who keeps its entry in a central inventory current. The inventory is exported as a CBOM and classified by how long the protected data must stay confidential or trustworthy. A small **crypto governance board** (security architecture, the PKI and HSM team, risk) sets the policy: which algorithms are allowed, which are deprecated, and when. The delivery pipeline enforces that policy with gates, the strictest being "no new RSA or ECC key without an approved exception". Progress is measured with a handful of signals that come from the inventory and from production logs, and reported against the dates the supervisors have set.

## Why this needs governance now

The usual objection is that no quantum computer can break RSA today, which is true. A cryptographically relevant quantum computer (CRQC) doesn't exist as of 2026. Two things still make the timeline urgent for a bank.

The first is **harvest now, decrypt later**. An attacker who records a TLS session between a bank and a clearing house today, or copies an encrypted database backup, can decrypt it once a CRQC exists. Mosca's inequality puts this in planning terms: if X (how long the data must stay confidential) plus Y (how long the migration takes) is greater than Z (years until a CRQC), the data is already at risk. A 25-year mortgage file, a 7-year migration and a CRQC in, say, 2035 gives 25 + 7 > 9. Nobody knows Z, but resource estimates keep falling. Craig Gidney's [May 2025 estimate](https://arxiv.org/abs/2505.15917) put RSA-2048 at under a million noisy qubits in under a week, down from about 20 million in his 2019 work with Ekerå.

The second is **trust now, forge later**. Root CAs, HSM master keys, code-signing keys for mobile apps and ATMs, and signatures on archived contracts are expected to stay trustworthy for 10 to 25 years. Once RSA and ECDSA keys can be derived from public keys, those signatures can be forged.

Both problems point at long-lived data and long-lived keys, and both are spread across the whole estate. That's why the first deliverable is an inventory, not a library upgrade.

## Where post-quantum cryptography lands in a bank

Before talking about process, it helps to see the touchpoints. The figure below maps the places a typical bank's Java services use public-key cryptography and what each one moves to.

![Architecture diagram of post-quantum touchpoints in a bank: a mobile banking app with ML-DSA code signing connects over TLS to an API gateway using hybrid TLS 1.3; the gateway calls core banking, which uses a hybrid envelope for PII and feeds a payments hub signing ISO 20022 messages with ML-DSA and an archive and audit log store using SLH-DSA and AES-256; an internal PKI and HSM with PQ roots and FIPS 140-3 supplies certificates and keys to the gateway and payments hub; the payments hub sends signed messages to clearing, RTGS and SWIFT over hybrid TLS with PQ signatures](diagrams/bank-pqc-touchpoints.jpg)

*Figure 1: Where post-quantum cryptography lands in a bank's Java services.*

| Color | Meaning |
| --- | --- |
| Red | Long-lived data at rest: highest harvest-now-decrypt-later exposure |
| Amber | Signatures, PKI and external links: depend on HSMs, vendors and partners |
| Blue | Covered mostly by configuration and platform upgrades |

The colors already suggest an ordering. The blue boxes move with a JDK update and some configuration. The red boxes hold data that must stay confidential or verifiable for decades, so they carry the most risk. The amber boxes depend on parties outside the team: HSM vendors, the PKI team, clearing houses and SWIFT. Governance has to cover all three, with different owners and different clocks.

## Step one: a crypto inventory you can trust

An inventory that lives in a spreadsheet goes stale the week after the audit. I'd treat it the way most banks already treat software dependencies: generated from the systems themselves, stored centrally and exported in a standard format. For cryptography, that format is the CBOM in [CycloneDX](https://cyclonedx.org/), which lists algorithms, keys, certificates and protocols per component.

A real inventory has many sources: keystores, TLS endpoints, JWT `alg` headers, `Cipher.getInstance` calls in source code (Semgrep or CodeQL rules), HSM key lists, certificate chains and vendor questionnaires. The JVM itself is the easiest place to start, because the Java Cryptography Architecture (JCA) can tell you what every installed provider offers and what every keystore holds.

Here's the scanner from the repo, trimmed (imports and the private constructor removed):

```java
public final class CryptoInventory {

    public enum Status { QUANTUM_SAFE, QUANTUM_VULNERABLE, SYMMETRIC, REVIEW }

    public record Finding(String location, String algorithm, Status status) {
    }

    private static final Set<String> VULNERABLE = Set.of(
            "RSA", "RSASSA-PSS", "EC", "DSA", "DH", "DIFFIEHELLMAN", "DHKEM",
            "X25519", "X448", "XDH", "ED25519", "ED448", "EDDSA");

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

Three design choices matter for governance, more than for the code itself.

The `REVIEW` status is deliberate. Anything the classifier doesn't recognize goes to a human instead of being silently marked safe. In an inventory, a false "safe" is far more expensive than a false alarm.

The `location` field (`provider/type` or `keystore-type:alias`) is what makes ownership possible. A finding without a location is only a count. With one, you can assign it to whoever owns that keystore.

`SYMMETRIC` is its own bucket because AES and HMAC aren't broken by Shor's algorithm. Grover's algorithm only shrinks the margin, so AES-128 should move to AES-256, but that's a parameter change, not a migration. Keeping it apart stops symmetric keys from inflating the "vulnerable" count.

The repo's JUnit tests pin this behavior: the provider scan finds both `RSA` (vulnerable) and `ML-KEM` (safe), and a PKCS12 keystore with a `legacy-rsa` alias and a `signing-mldsa` alias gets one finding of each status. Running `make run` on Corretto 25.0.5 (JDK providers only, since Bouncy Castle is passed per call and never registered) prints this summary line, among others:

```text
Inventory    12 quantum-vulnerable key-pair/KEM services in this JVM
```

Twelve vulnerable services in a stock JVM is normal and says little. Providers offer algorithms, and applications choose them. The provider scan tells you what *could* be used, and the keystore scan tells you what *is* deployed. For the CBOM, the keystore findings and the source-code scan carry the weight.

### Classify by data lifetime, not by algorithm

A flat list of "RSA found in 400 places" doesn't help anyone decide what to do on Monday. The classification step adds two attributes to every finding: how long the protected data or signature must stay trustworthy, and whether the system is exposed to recorded traffic or stolen backups. That's Mosca's inequality applied per data class.

The ordering I'd propose follows from it:

1. **Long-lived confidentiality first:** customer PII and KYC records at rest (5 to 30 years), interbank and clearing links whose traffic can be recorded today.
2. **Long-lived signatures and roots next:** internal PKI roots, ISO 20022 payment message signing, archive and audit log signatures, code signing for apps and ATMs.
3. **Short-lived authentication last:** JWT and OAuth tokens between microservices that live for minutes have little value to a harvest-now attacker.

## Roles and responsibilities

Cryptography falls between teams in most banks. The application team picks a cipher, the platform team owns the JDK, the PKI team owns the certificates, the HSM team owns the keys, and risk owns the report to the board. Without explicit roles, every finding turns into "I thought the platform team handled that".

The proposal uses five roles. The RACI matrix (Responsible, Accountable, Consulted, Informed) maps them to the main activities:

| Activity | Board / risk | Governance board | Crypto owner | Platform team | PKI and HSM team |
| --- | --- | --- | --- | --- | --- |
| Approve the migration roadmap | A | R | I | C | C |
| Set the algorithm policy | I | R/A | C | C | C |
| Keep the system's CBOM entry current | | I | R/A | C | |
| Classify data lifetime and exposure | C | A | R | | |
| Roll out JDK updates and TLS defaults | | I | C | R/A | |
| Issue PQ and hybrid certificates, HSM keys | | A | C | | R |
| Grant exceptions to the policy | I | R/A | C | | C |
| Report progress to the supervisor | R/A | C | I | I | I |

Look at the crypto owner column. It's the only role responsible for the inventory entry and the data classification of a specific system. That's on purpose: the people who know that a column holds mortgage documents, or that a queue carries payment instructions, are the system owners, not the security team. The governance board is accountable for the policy and the exceptions, which keeps one place where "yes, this system can keep RSA until 2029" gets decided and recorded.

The board sits at the top for a reason that has little to do with engineering. Swiss supervisors, according to [EY's summary of FINMA Guidance 05/2026](https://www.ey.com/en_ch/insights/cybersecurity/finma-guidance-on-quantum-computing-risk), recommend a board-approved post-quantum roadmap by mid-2027. FINMA's own survey of 60 institutions, cited in the same summary, found that only 8% had one. Whatever your jurisdiction, a roadmap that the board has never seen is unlikely to survive a budget cycle.

![Modern data center aisle with rows of white server cabinets](images/data-center.jpg)

*Photo by [Tony Marinescu](https://unsplash.com/@tonymarinescu) on [Unsplash](https://unsplash.com/photos/fImCPTZ026U)*

## Gates in the delivery pipeline

An inventory tells you where you are. Gates keep you from sliding back while the migration runs for years. The idea is the same as a dependency vulnerability gate: cheap checks on every change, with a documented way out.

These are the gates I'd propose, from cheapest to most involved:

- **No new RSA or ECC key without an exception:** a build or deployment check runs the keystore scan on every keystore and truststore shipped with a service. A new `QUANTUM_VULNERABLE` alias fails the build unless the service has an approved exception with an end date. Existing keys are tracked by the inventory, not blocked.
- **No hard-coded algorithm names in new code:** a Semgrep or CodeQL rule flags new `Cipher.getInstance("RSA/...")`, `KeyPairGenerator.getInstance("EC")` and similar calls outside an approved crypto module. This is the crypto agility gate. Algorithms come from configuration or a policy service, so the next change doesn't need a code change.
- **Minimum JDK build:** the platform image must be JDK 25 with the October 2026 CPU or later, so hybrid TLS is on by default. This is the cheapest gate and covers the most traffic.
- **Version tag on ciphertexts and signatures:** new formats carry an algorithm identifier in a header, so data encrypted or signed today stays readable after the algorithm changes.
- **Hybrid-only on known links:** for internal links where both ends are under the bank's control and known to support it, the connection allows only the hybrid group.

The last gate needs the most care, because it trades availability for assurance. Here's the method from the repo that does it:

```java
public static final String HYBRID_GROUP = "X25519MLKEM768";

/** Allow only the hybrid group on this connection: a peer without ML-KEM fails the handshake. */
public static SSLParameters requireHybrid(SSLParameters params) {
    params.setProtocols(new String[] {"TLSv1.3"});
    params.setNamedGroups(new String[] {HYBRID_GROUP});
    return params;
}
```

The code is a few lines, and the policy decision behind it is much larger. `HybridTlsTest` in the repo runs a real local TLS 1.3 handshake against a server configured with `requireHybrid`. A client offering `X25519MLKEM768` connects, and a client offering only `x25519` is rejected with an `SSLException` (JSSE throws `SSLProtocolException`). That rejection is exactly what you want on a settlement link and exactly what you don't want on a public API with unknown clients.

So the governance rule is a question of scope. Hybrid preferred is the default everywhere, and it needs no change on a current JDK 25 build. Running `make run` shows the default order:

```text
TLS groups   [X25519MLKEM768, x25519, secp256r1, secp384r1, secp521r1, x448, ffdhe2048, ffdhe3072, ffdhe4096, ffdhe6144, ffdhe8192]
Hybrid first true
```

Hybrid required is an explicit, per-link decision, recorded in the inventory, with both ends tested. For a whole service, a similar restriction can be set at JVM level:

```bash
java -Djdk.tls.namedGroups=X25519MLKEM768,x25519 -jar settlement-service.jar
```

That example keeps `x25519` as a fallback. Dropping it makes the whole service hybrid-only, which belongs in the same exception and approval flow as any other policy change. One caveat for Spring Boot estates: services on embedded Tomcat or Netty with the JDK provider inherit this through JSSE, but Netty with a native OpenSSL or BoringSSL transport depends on the native library instead. Check each stack before you count it as covered.

### Exceptions need an end date

Every gate above needs a way out, or teams route around it. The exception process is the part that makes the gates credible. An exception should name the system, the finding, the reason (vendor without PQC support, HSM firmware not yet validated, partner not ready), a compensating control and an end date. The governance board reviews expiring exceptions on a fixed cadence.

Without the end date, the exceptions pile up as permanent waivers and the migration stalls. The number of open exceptions, and their age, is one of the signals I'd report.

## The regulator timeline

Dates differ by jurisdiction and some are still proposals, so the roadmap has to track several clocks at once. The figure below lays out a bank program against the milestones I'd plan around.

![Gantt chart of a bank's post-quantum migration from 2026 to 2035: crypto inventory and CBOM 2026 to mid-2027; quick wins with JDK CPU, hybrid TLS and AES-256 from late 2026 to mid-2027; crypto agility in services 2027 to mid-2029; hybrid KEM for long-lived data and re-encryption mid-2027 to 2030; PQ signatures, PKI and HSM roots 2028 to 2032; retiring RSA and ECC 2031 to 2035. Regulator milestones: FINMA board-approved roadmap mid-2027, MAS plans due June 2027 as a proposal, EU high-risk use cases done by 2030, NIST IR 8547 deprecating RSA and ECC after 2030, and NIST disallowing them with the G7 planning horizon in 2035](diagrams/migration-roadmap.jpg)

*Figure 2: A bank program from 2026 to 2035 against regulator milestones. The phase lengths are my own estimate for a large estate.*

| Element | Meaning |
| --- | --- |
| Bar | A program phase, overlapping with the next |
| Diamond | A regulator or standards milestone |

The milestones, with their status:

- **NIST IR 8547:** the final version, published in October 2026, deprecates quantum-vulnerable public-key algorithms after 2030 and disallows them after 2035, as summarized in the [CSA research note](https://labs.cloudsecurityalliance.org/research/csa-research-note-nist-ir8547-pqc-transition-20261030-csa-st/). Read the [primary text](https://nvlpubs.nist.gov/nistpubs/ir/2026/NIST.IR.8547.pdf) before you put those dates into a policy.
- **EU coordinated roadmap (June 2025):** in the [published roadmap](https://digital-strategy.ec.europa.eu/en/library/coordinated-implementation-roadmap-transition-post-quantum-cryptography), member states start by the end of 2026, high-risk use cases (finance included) are done by the end of 2030, and as much as feasible by 2035.
- **G7 Cyber Expert Group:** a [coordinated, non-binding roadmap](https://home.treasury.gov/system/files/136/G7-CEG-Quantum-Roadmap.pdf) for the financial sector in January 2026. Legal summaries describe 2035 as its planning horizon.
- **FINMA (Switzerland):** Guidance 05/2026 of 9 July 2026, which, according to EY and [CMS](https://cms.law/en/che/legal-updates/finma-guidance-warns-swiss-financial-institutions-should-prepare-for-post-quantum-cyber-risks), recommends a board-approved roadmap by mid-2027.
- **MAS (Singapore):** a proposal, [summarized by Allen & Gledhill](https://www.allenandgledhill.com/sg/publication/articles/34901/mas-consults-on-circular-on-quantum-safe-migration-and-timelines-for-financial-sector), that domestic systemically important banks and critical infrastructure owners submit migration plans by 30 June 2027. It's a proposal, not a rule.
- **HKMA (Hong Kong):** a [practitioner guide (PACT)](https://www.hkma.gov.hk/media/eng/key-functions/banking/fintech-knowledge-hub/quantum-preparedness/PACT_Practitioner_Guide.pdf) and, according to secondary reports, a quantum preparedness index for the banking sector published in July 2026.
- **PCI DSS v4.0.1 requirement 12.3.3:** an annual review of the cipher suites and protocols in use, mandatory since 31 March 2025. If you process cards, you already owe an auditor part of the inventory.
- **UK FCA:** a blog post, ["Act now to be resilient in a quantum future"](https://www.fca.org.uk/news/blogs/act-now-be-resilient-quantum-future), with no formal deadline.

A common reading is "banks have until 2035". I'd push back on that. 2035 is a planning horizon. NIST deprecates after 2030, the Swiss recommendation is a roadmap by mid-2027, and harvest now, decrypt later makes long-lived data urgent today. A program that plans for 2035 and starts in 2033 won't make it.

## What to measure

A migration that runs for nine years needs signals that move every quarter, or it turns into a status slide nobody reads. These are the signals I'd propose. None needs new tooling beyond the inventory and the logs you already have.

| Signal | Question it answers | Warning sign |
| --- | --- | --- |
| Systems with a current CBOM entry | Do we know where our cryptography is? | Coverage flat for two quarters |
| Quantum-vulnerable findings by data-lifetime class | Is the risk going down where it matters? | Long-lived class not shrinking |
| `REVIEW` findings older than 30 days | Is the classifier hiding unknowns? | Growing backlog |
| JVMs on JDK 25 October 2026 CPU or later | Is the cheapest fix deployed? | Old builds in production |
| TLS sessions negotiating `X25519MLKEM768` | Is hybrid key exchange actually used? | Low share on internal links |
| Open exceptions and their age | Are waivers temporary? | Exceptions renewed without a plan |
| Vendors and HSMs with a PQC commitment | Is the critical path outside our control moving? | No dates from key vendors |

The TLS signal is the one I'd watch most closely, because it measures the migration in production rather than on paper. A JDK update only offers the hybrid group. The share actually negotiated depends on the peers, the load balancers and any TLS-inspecting proxy in between. Old middleboxes can drop the larger ClientHello that carries the hybrid key share, so a low share on a link that should be hybrid is a finding worth chasing.

## Trade-offs and where it doesn't pay off

This model has costs, and some of them are big enough to change the plan.

- **Inventory effort:** a full CBOM across a bank takes months and needs every system owner to take part. Start with the long-lived data classes instead of trying to cover everything at once.
- **Gate friction:** the "no new RSA key" gate will fail builds for teams that depend on partners still on RSA. Without a fast exception path, teams will turn the gate off. Measure exception turnaround time, not just exception count.
- **Hybrid-only breaks things:** as the handshake test shows, a hybrid-only endpoint rejects peers that don't support ML-KEM. Keep it to links where both ends are known and tested.
- **Size growth:** an ML-DSA-65 signature is 3,309 bytes against 256 bytes for RSA-2048, and an ML-DSA-65 public key encoded as X.509 is 1,974 bytes. That fits ISO 20022 XML, but database columns, Kafka message limits, HTTP header limits and fixed-length ISO 8583 card fields can break. Test sizes before you change a signing policy.
- **HSMs lag software:** many bank use cases don't accept keys generated in software JCA. The PKI phase waits on HSM firmware with FIPS 140-3 validated ML-KEM and ML-DSA. Put PQC clauses in vendor contracts early, because that clock isn't yours.
- **Older JDKs:** JDK 17.0.21 and 21.0.13 got ML-KEM and ML-DSA with the October 2026 CPU, but not hybrid TLS. Oracle's [roadmap for PQC in LTS releases](https://blogs.oracle.com/java/post-quantum-cryptography-in-long-term-support-jdk-releases) puts that in the first half of 2027, so services that need the TLS default now should move to JDK 25.
- **Unfinished standards:** FN-DSA (FIPS 206) is still a draft, so it shouldn't appear in a production algorithm policy yet.

There's also a case where the heavy process doesn't pay off: short-lived authentication between internal services. Tokens that live for minutes have little value to a harvest-now attacker, and the JOSE post-quantum algorithm identifiers are, as far as I can tell, still drafts. Inventory them, but don't build gates around them before the long-lived data is covered.

## Summary

- The post-quantum migration in a bank is mainly a governance problem: the algorithms are standardized and JDK 25 ships them, but the cryptography is spread across systems nobody owns end to end.
- Start with an inventory generated from the systems themselves, exported as a CBOM and classified by data lifetime. The JCA scanner in the repo covers the JVM part and sends unknowns to a human.
- Give every system a named crypto owner and keep policy and exceptions with one governance board, accountable to the board of directors.
- Use pipeline gates to stop new RSA and ECC keys, with an exception path that always has an end date. Make hybrid TLS the default and hybrid-only an explicit decision per link.
- Plan against the regulator dates (mid-2027 for FINMA, 2030 for NIST deprecation and the EU's high-risk use cases, 2035 as the horizon) and measure what moves each quarter, starting with hybrid sessions negotiated in production.

All of this is a proposal, and the measured numbers come from the repo, not from a bank. How is your organization assigning ownership of cryptography today? I'm curious whether others have a named owner per system or still treat it as the security team's problem. Let me know in the comments.

**Examples repository:** every example in this article (the Java 25 code, the JUnit tests, the diagrams and the research notes) is in <https://github.com/wallaceespindola/post-quantum-cryptography-java>.

Need more tech insights?<br>
Check out my GitHub, LinkedIn, and Speaker Deck.<br>
Happy coding!

Wallace Espindola, Solution Architect

GitHub: <https://github.com/wallaceespindola/><br>
LinkedIn: <https://www.linkedin.com/in/wallaceespindola/><br>
Speaker Deck: <https://speakerdeck.com/wallacese>

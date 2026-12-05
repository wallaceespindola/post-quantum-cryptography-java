import javax.crypto.*;
import javax.crypto.spec.*;
import javax.net.ssl.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.spec.AlgorithmParameterSpec;
import java.security.spec.NamedParameterSpec;
import java.util.Arrays;
import java.util.HexFormat;

// Run: java PqcExamples.java   (JDK 25+)
public class PqcExamples {

    // 1. ML-KEM key encapsulation (FIPS 203, JEP 496, JDK 24+)
    static void mlKem() throws Exception {
        KeyPairGenerator kpg = KeyPairGenerator.getInstance("ML-KEM");
        kpg.initialize(NamedParameterSpec.ML_KEM_768);
        KeyPair bankKeys = kpg.generateKeyPair();

        // Sender (e.g. payment gateway) encapsulates against the bank's public key
        KEM.Encapsulator enc = KEM.getInstance("ML-KEM").newEncapsulator(bankKeys.getPublic());
        KEM.Encapsulated sealed = enc.encapsulate();
        byte[] ciphertext = sealed.encapsulation();      // 1088 bytes for ML-KEM-768, sent over the wire

        // Bank decapsulates with its private key
        KEM.Decapsulator dec = KEM.getInstance("ML-KEM").newDecapsulator(bankKeys.getPrivate());
        SecretKey bankSide = dec.decapsulate(ciphertext);

        assert Arrays.equals(sealed.key().getEncoded(), bankSide.getEncoded());
        System.out.printf("ML-KEM-768: pk=%d B, ct=%d B, shared=%d B%n",
                bankKeys.getPublic().getEncoded().length, ciphertext.length, bankSide.getEncoded().length);
    }

    // 2. Hybrid envelope: X25519 + ML-KEM-768 -> HKDF (JEP 510, JDK 25) -> AES-256-GCM
    static void hybridEnvelope() throws Exception {
        String record = "{\"iban\":\"BE71096123456769\",\"amount\":\"125000.00\",\"currency\":\"EUR\"}";

        KeyPair recipientX = KeyPairGenerator.getInstance("X25519").generateKeyPair();
        KeyPairGenerator mlkemGen = KeyPairGenerator.getInstance("ML-KEM");
        mlkemGen.initialize(NamedParameterSpec.ML_KEM_768);
        KeyPair recipientK = mlkemGen.generateKeyPair();

        // Sender: classical ECDH via DHKEM + post-quantum ML-KEM
        KEM.Encapsulated ecdh = KEM.getInstance("DHKEM").newEncapsulator(recipientX.getPublic()).encapsulate();
        KEM.Encapsulated pq = KEM.getInstance("ML-KEM").newEncapsulator(recipientK.getPublic()).encapsulate();
        SecretKey senderKey = combine(ecdh.key(), pq.key());

        byte[] iv = new byte[12];
        SecureRandom.getInstanceStrong().nextBytes(iv);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, senderKey, new GCMParameterSpec(128, iv));
        c.updateAAD("payments-v1".getBytes(StandardCharsets.UTF_8));
        byte[] ct = c.doFinal(record.getBytes(StandardCharsets.UTF_8));

        // Recipient: decapsulate both, derive same key, decrypt
        SecretKey k1 = KEM.getInstance("DHKEM").newDecapsulator(recipientX.getPrivate()).decapsulate(ecdh.encapsulation());
        SecretKey k2 = KEM.getInstance("ML-KEM").newDecapsulator(recipientK.getPrivate()).decapsulate(pq.encapsulation());
        Cipher d = Cipher.getInstance("AES/GCM/NoPadding");
        d.init(Cipher.DECRYPT_MODE, combine(k1, k2), new GCMParameterSpec(128, iv));
        d.updateAAD("payments-v1".getBytes(StandardCharsets.UTF_8));
        String back = new String(d.doFinal(ct), StandardCharsets.UTF_8);

        assert back.equals(record);
        System.out.println("Hybrid X25519+ML-KEM-768 envelope round-trip OK, ct=" + ct.length + " B");
    }

    // Both secrets feed HKDF: attacker must break X25519 AND ML-KEM
    static SecretKey combine(SecretKey classical, SecretKey pq) throws Exception {
        KDF hkdf = KDF.getInstance("HKDF-SHA256");
        AlgorithmParameterSpec params = HKDFParameterSpec.ofExtract()
                .addIKM(classical).addIKM(pq)
                .thenExpand("pqc-demo hybrid v1".getBytes(StandardCharsets.UTF_8), 32);
        return hkdf.deriveKey("AES", params);
    }

    // 3. ML-DSA signature over a payment instruction (FIPS 204, JEP 497, JDK 24+)
    static void mlDsa() throws Exception {
        KeyPairGenerator kpg = KeyPairGenerator.getInstance("ML-DSA");
        kpg.initialize(NamedParameterSpec.ML_DSA_65);
        KeyPair signer = kpg.generateKeyPair();

        byte[] pacs008 = "<FIToFICstmrCdtTrf><GrpHdr><MsgId>TX-2026-0001</MsgId></GrpHdr></FIToFICstmrCdtTrf>"
                .getBytes(StandardCharsets.UTF_8);

        Signature s = Signature.getInstance("ML-DSA");
        s.initSign(signer.getPrivate());
        s.update(pacs008);
        byte[] sig = s.sign();

        Signature v = Signature.getInstance("ML-DSA");
        v.initVerify(signer.getPublic());
        v.update(pacs008);
        assert v.verify(sig);

        pacs008[pacs008.length - 30] ^= 1; // tamper one bit
        v.initVerify(signer.getPublic());
        v.update(pacs008);
        assert !v.verify(sig);
        System.out.printf("ML-DSA-65: pk=%d B, sig=%d B, tamper detected%n",
                signer.getPublic().getEncoded().length, sig.length);
    }

    // 4. Hybrid TLS 1.3 named groups (JEP 527: default in JDK 27; check what this JDK offers)
    static void tlsGroups() throws Exception {
        SSLContext ctx = SSLContext.getInstance("TLSv1.3");
        ctx.init(null, null, null);
        SSLParameters p = ctx.getDefaultSSLParameters();
        String[] groups = p.getNamedGroups();
        System.out.println("Default TLS named groups: " + String.join(", ", groups));
        System.out.println("X25519MLKEM768 available: " + Arrays.asList(groups).contains("X25519MLKEM768"));
    }

    // 5. Tiny crypto inventory: what quantum-vulnerable algorithms does this JVM still expose?
    static void inventory() {
        for (Provider prov : Security.getProviders()) {
            for (Provider.Service svc : prov.getServices()) {
                String a = svc.getAlgorithm();
                if (svc.getType().equals("KeyPairGenerator") || svc.getType().equals("KEM")) {
                    boolean pq = a.startsWith("ML-") || a.startsWith("SLH-");
                    System.out.printf("  %-8s %-16s %-14s %s%n", prov.getName(), svc.getType(), a,
                            pq ? "PQ-safe" : (a.matches("RSA|EC|DSA|DH|DiffieHellman|X25519|X448|XDH|Ed25519|Ed448|EdDSA|RSASSA-PSS|DHKEM") ? "QUANTUM-VULNERABLE" : ""));
                }
            }
        }
    }

    public static void main(String[] args) throws Exception {
        System.out.println(System.getProperty("java.vendor") + " " + Runtime.version());
        mlKem();
        hybridEnvelope();
        mlDsa();
        tlsGroups();
        inventory();
    }
}

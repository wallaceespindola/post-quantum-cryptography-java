package com.wallaceespindola.pqc;

import java.security.GeneralSecurityException;
import java.security.Key;
import java.security.KeyStore;
import java.security.Provider;
import java.security.Security;
import java.security.cert.Certificate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/** First step of a migration: find the quantum-vulnerable algorithms a JVM exposes and its keystores hold. */
public final class CryptoInventory {

    public enum Status { QUANTUM_SAFE, QUANTUM_VULNERABLE, SYMMETRIC, REVIEW }

    public record Finding(String location, String algorithm, Status status) {
    }

    private static final Set<String> VULNERABLE = Set.of(
            "RSA", "RSASSA-PSS", "EC", "DSA", "DH", "DIFFIEHELLMAN", "DHKEM",
            "X25519", "X448", "XDH", "ED25519", "ED448", "EDDSA");

    private CryptoInventory() {
    }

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

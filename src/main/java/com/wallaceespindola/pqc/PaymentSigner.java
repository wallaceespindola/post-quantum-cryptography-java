package com.wallaceespindola.pqc;

import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.NamedParameterSpec;

/** ML-DSA (FIPS 204) signatures for payment messages such as ISO 20022 pacs.008 (JEP 497, JDK 24+). */
public final class PaymentSigner {

    private static final String ALGORITHM = "ML-DSA";

    private PaymentSigner() {
    }

    public static KeyPair generateKeyPair(NamedParameterSpec params) throws GeneralSecurityException {
        KeyPairGenerator kpg = KeyPairGenerator.getInstance(ALGORITHM);
        kpg.initialize(params);
        return kpg.generateKeyPair();
    }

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
}

package com.wallaceespindola.pqc;

import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.Provider;
import java.security.PublicKey;
import java.security.Signature;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.bouncycastle.jcajce.spec.SLHDSAParameterSpec;

/**
 * SLH-DSA (FIPS 205) hash-based signatures for long-term archives: contracts, audit logs, statements.
 * The JDK does not ship SLH-DSA, so this class uses Bouncy Castle, passed per call instead of being
 * registered globally.
 */
public final class ArchiveSigner {

    private static final String ALGORITHM = "SLH-DSA";
    private static final Provider BC = new BouncyCastleProvider();

    private ArchiveSigner() {
    }

    /** SLH-DSA-SHA2-128s: small signatures (7,856 bytes) at the cost of slow signing. */
    public static KeyPair generateKeyPair() throws GeneralSecurityException {
        KeyPairGenerator kpg = KeyPairGenerator.getInstance(ALGORITHM, BC);
        kpg.initialize(SLHDSAParameterSpec.slh_dsa_sha2_128s);
        return kpg.generateKeyPair();
    }

    public static byte[] sign(PrivateKey key, byte[] document) throws GeneralSecurityException {
        Signature signer = Signature.getInstance(ALGORITHM, BC);
        signer.initSign(key);
        signer.update(document);
        return signer.sign();
    }

    public static boolean verify(PublicKey key, byte[] document, byte[] signature) throws GeneralSecurityException {
        Signature verifier = Signature.getInstance(ALGORITHM, BC);
        verifier.initVerify(key);
        verifier.update(document);
        return verifier.verify(signature);
    }
}

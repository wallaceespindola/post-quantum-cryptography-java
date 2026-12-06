package com.wallaceespindola.pqc;

import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.spec.NamedParameterSpec;
import javax.crypto.KEM;
import javax.crypto.SecretKey;

/** ML-KEM (FIPS 203) key encapsulation with the JDK's built-in provider (JEP 496, JDK 24+). */
public final class MlKemKeyExchange {

    private static final String ALGORITHM = "ML-KEM";

    private MlKemKeyExchange() {
    }

    /** Key pair for the receiving side, for example a bank's settlement service. */
    public static KeyPair generateKeyPair(NamedParameterSpec params) throws GeneralSecurityException {
        KeyPairGenerator kpg = KeyPairGenerator.getInstance(ALGORITHM);
        kpg.initialize(params);
        return kpg.generateKeyPair();
    }

    /** Sender side: a fresh 32-byte shared secret plus the encapsulation to send to the key owner. */
    public static KEM.Encapsulated encapsulate(PublicKey recipient) throws GeneralSecurityException {
        return KEM.getInstance(ALGORITHM).newEncapsulator(recipient).encapsulate();
    }

    /** Receiver side: recovers the same shared secret from the encapsulation. */
    public static SecretKey decapsulate(PrivateKey own, byte[] encapsulation) throws GeneralSecurityException {
        return KEM.getInstance(ALGORITHM).newDecapsulator(own).decapsulate(encapsulation);
    }
}

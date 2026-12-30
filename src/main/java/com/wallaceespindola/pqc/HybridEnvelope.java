package com.wallaceespindola.pqc;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.ByteArrayOutputStream;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.spec.AlgorithmParameterSpec;
import java.security.spec.NamedParameterSpec;
import javax.crypto.Cipher;
import javax.crypto.KDF;
import javax.crypto.KEM;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.HKDFParameterSpec;

/**
 * Hybrid envelope encryption: X25519 (classical) + ML-KEM-768 (post-quantum), both secrets fed into HKDF
 * (JEP 510), then AES-256-GCM. An attacker has to break both key exchanges to read the payload.
 *
 * <p>Teaching combiner. Production should use a reviewed construction such as HPKE with a hybrid KEM, from an
 * external library: JDK 25 has no HPKE cipher.
 *
 * <p>The envelope does not authenticate the sender: anyone with the recipient's public keys can seal. Sign the
 * content with {@link PaymentSigner} when the origin matters.
 */
public final class HybridEnvelope {

    private static final String CIPHER = "AES/GCM/NoPadding";
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final int KEY_BYTES = 32;
    private static final byte[] LABEL = "pqc-java hybrid envelope v1".getBytes(UTF_8);
    private static final SecureRandom RANDOM = new SecureRandom();

    private HybridEnvelope() {
    }

    /** The recipient's two key pairs: one classical, one post-quantum. */
    public record RecipientKeys(KeyPair x25519, KeyPair mlKem) {

        public static RecipientKeys generate() throws GeneralSecurityException {
            KeyPair classical = KeyPairGenerator.getInstance("X25519").generateKeyPair();
            KeyPair pq = MlKemKeyExchange.generateKeyPair(NamedParameterSpec.ML_KEM_768);
            return new RecipientKeys(classical, pq);
        }
    }

    /** Everything the recipient needs to decrypt, except its private keys. */
    public record Sealed(byte[] ecdhEncapsulation, byte[] mlKemEncapsulation, byte[] iv, byte[] ciphertext) {
    }

    public static Sealed seal(PublicKey x25519, PublicKey mlKem, byte[] plaintext, byte[] aad)
            throws GeneralSecurityException {
        KEM.Encapsulated ecdh = KEM.getInstance("DHKEM").newEncapsulator(x25519).encapsulate();
        KEM.Encapsulated pq = MlKemKeyExchange.encapsulate(mlKem);
        SecretKey key = combine(ecdh.key(), pq.key(), ecdh.encapsulation(), pq.encapsulation());

        byte[] iv = new byte[IV_BYTES];
        RANDOM.nextBytes(iv);
        Cipher cipher = Cipher.getInstance(CIPHER);
        cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
        cipher.updateAAD(aad);
        return new Sealed(ecdh.encapsulation(), pq.encapsulation(), iv, cipher.doFinal(plaintext));
    }

    public static byte[] open(RecipientKeys keys, Sealed sealed, byte[] aad) throws GeneralSecurityException {
        SecretKey classical = KEM.getInstance("DHKEM").newDecapsulator(keys.x25519().getPrivate())
                .decapsulate(sealed.ecdhEncapsulation());
        SecretKey pq = MlKemKeyExchange.decapsulate(keys.mlKem().getPrivate(), sealed.mlKemEncapsulation());
        SecretKey key = combine(classical, pq, sealed.ecdhEncapsulation(), sealed.mlKemEncapsulation());

        Cipher cipher = Cipher.getInstance(CIPHER);
        cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, sealed.iv()));
        cipher.updateAAD(aad);
        return cipher.doFinal(sealed.ciphertext());
    }

    /** Both shared secrets go into HKDF; both encapsulations are bound into the context info. */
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
}

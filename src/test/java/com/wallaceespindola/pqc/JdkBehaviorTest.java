package com.wallaceespindola.pqc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.security.KeyPair;
import java.security.spec.NamedParameterSpec;
import java.util.Arrays;
import java.util.Map;
import javax.crypto.DecapsulateException;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;

/** Pins how the JDK's ML-KEM and ML-DSA behave: sizes per parameter set, errors, randomness and key binding. */
class JdkBehaviorTest {

    @Test
    void mlKemSizesPerParameterSet() throws Exception {
        Map<NamedParameterSpec, Integer> encapsulationBytes = Map.of(
                NamedParameterSpec.ML_KEM_512, 768,
                NamedParameterSpec.ML_KEM_768, 1088,
                NamedParameterSpec.ML_KEM_1024, 1568);
        for (var expected : encapsulationBytes.entrySet()) {
            KeyPair keys = MlKemKeyExchange.generateKeyPair(expected.getKey());
            var sent = MlKemKeyExchange.encapsulate(keys.getPublic());
            assertEquals(expected.getValue(), sent.encapsulation().length);
            assertEquals(32, sent.key().getEncoded().length);
            assertEquals(86, keys.getPrivate().getEncoded().length); // PKCS #8 around the 64-byte seed
        }
    }

    @Test
    void mlDsaSizesPerParameterSetAndRandomizedSignatures() throws Exception {
        Map<NamedParameterSpec, Integer> signatureBytes = Map.of(
                NamedParameterSpec.ML_DSA_44, 2420,
                NamedParameterSpec.ML_DSA_65, 3309,
                NamedParameterSpec.ML_DSA_87, 4627);
        byte[] message = "pacs.008".getBytes();
        for (var expected : signatureBytes.entrySet()) {
            KeyPair keys = PaymentSigner.generateKeyPair(expected.getKey());
            byte[] first = PaymentSigner.sign(keys.getPrivate(), message);
            byte[] second = PaymentSigner.sign(keys.getPrivate(), message);
            assertEquals(expected.getValue(), first.length);
            assertFalse(Arrays.equals(first, second));
            assertEquals(54, keys.getPrivate().getEncoded().length); // PKCS #8 around the 32-byte seed
        }
    }

    @Test
    void wrongLengthEncapsulationThrows() throws Exception {
        KeyPair bank = MlKemKeyExchange.generateKeyPair(NamedParameterSpec.ML_KEM_768);
        assertThrows(DecapsulateException.class,
                () -> MlKemKeyExchange.decapsulate(bank.getPrivate(), new byte[1087]));
    }

    @Test
    void combinerBindsTheEncapsulations() throws Exception {
        SecretKey classical = new SecretKeySpec(new byte[32], "Generic");
        SecretKey pq = new SecretKeySpec(new byte[32], "Generic");
        byte[] key = HybridEnvelope.combine(classical, pq, new byte[32], new byte[1088]).getEncoded();

        byte[] otherEcdh = new byte[32];
        otherEcdh[0] = 1;
        byte[] otherMlKem = new byte[1088];
        otherMlKem[0] = 1;
        assertFalse(Arrays.equals(key,
                HybridEnvelope.combine(classical, pq, otherEcdh, new byte[1088]).getEncoded()));
        assertFalse(Arrays.equals(key,
                HybridEnvelope.combine(classical, pq, new byte[32], otherMlKem).getEncoded()));
    }
}

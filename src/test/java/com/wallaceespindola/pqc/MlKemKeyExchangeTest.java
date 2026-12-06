package com.wallaceespindola.pqc;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.security.KeyPair;
import java.security.spec.NamedParameterSpec;
import java.util.Arrays;
import javax.crypto.KEM;
import javax.crypto.SecretKey;
import org.junit.jupiter.api.Test;

class MlKemKeyExchangeTest {

    @Test
    void bothSidesDeriveTheSameSecret() throws Exception {
        KeyPair bank = MlKemKeyExchange.generateKeyPair(NamedParameterSpec.ML_KEM_768);
        KEM.Encapsulated sent = MlKemKeyExchange.encapsulate(bank.getPublic());
        SecretKey received = MlKemKeyExchange.decapsulate(bank.getPrivate(), sent.encapsulation());

        assertArrayEquals(sent.key().getEncoded(), received.getEncoded());
        assertEquals(32, received.getEncoded().length);
        assertEquals(1088, sent.encapsulation().length);
    }

    @Test
    void tamperedEncapsulationYieldsADifferentSecretNotAnException() throws Exception {
        KeyPair bank = MlKemKeyExchange.generateKeyPair(NamedParameterSpec.ML_KEM_768);
        KEM.Encapsulated sent = MlKemKeyExchange.encapsulate(bank.getPublic());
        byte[] tampered = sent.encapsulation().clone();
        tampered[0] ^= 1;

        // ML-KEM uses implicit rejection: the failure shows up later, when AES-GCM cannot authenticate.
        SecretKey received = MlKemKeyExchange.decapsulate(bank.getPrivate(), tampered);
        assertFalse(Arrays.equals(sent.key().getEncoded(), received.getEncoded()));
    }
}

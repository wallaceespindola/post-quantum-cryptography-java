package com.wallaceespindola.pqc;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import javax.crypto.AEADBadTagException;
import org.junit.jupiter.api.Test;

class HybridEnvelopeTest {

    private static final byte[] RECORD =
            "{\"iban\":\"BE71096123456769\",\"amount\":\"125000.00\",\"currency\":\"EUR\"}".getBytes(UTF_8);
    private static final byte[] AAD = "payments-v1".getBytes(UTF_8);

    @Test
    void roundTrip() throws Exception {
        HybridEnvelope.RecipientKeys keys = HybridEnvelope.RecipientKeys.generate();
        HybridEnvelope.Sealed sealed = seal(keys);

        assertArrayEquals(RECORD, HybridEnvelope.open(keys, sealed, AAD));
    }

    @Test
    void wrongAadIsRejected() throws Exception {
        HybridEnvelope.RecipientKeys keys = HybridEnvelope.RecipientKeys.generate();
        HybridEnvelope.Sealed sealed = seal(keys);

        assertThrows(AEADBadTagException.class,
                () -> HybridEnvelope.open(keys, sealed, "payments-v2".getBytes(UTF_8)));
    }

    @Test
    void tamperedPostQuantumHalfBreaksDecryption() throws Exception {
        HybridEnvelope.RecipientKeys keys = HybridEnvelope.RecipientKeys.generate();
        HybridEnvelope.Sealed sealed = seal(keys);
        byte[] pq = sealed.mlKemEncapsulation().clone();
        pq[10] ^= 1;
        HybridEnvelope.Sealed tampered =
                new HybridEnvelope.Sealed(sealed.ecdhEncapsulation(), pq, sealed.iv(), sealed.ciphertext());

        assertThrows(AEADBadTagException.class, () -> HybridEnvelope.open(keys, tampered, AAD));
    }

    @Test
    void otherRecipientCannotOpen() throws Exception {
        HybridEnvelope.Sealed sealed = seal(HybridEnvelope.RecipientKeys.generate());
        HybridEnvelope.RecipientKeys stranger = HybridEnvelope.RecipientKeys.generate();

        assertThrows(AEADBadTagException.class, () -> HybridEnvelope.open(stranger, sealed, AAD));
    }

    private static HybridEnvelope.Sealed seal(HybridEnvelope.RecipientKeys keys) throws Exception {
        return HybridEnvelope.seal(keys.x25519().getPublic(), keys.mlKem().getPublic(), RECORD, AAD);
    }
}

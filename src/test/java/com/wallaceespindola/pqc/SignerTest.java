package com.wallaceespindola.pqc;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.security.KeyPair;
import java.security.spec.NamedParameterSpec;
import org.junit.jupiter.api.Test;

class SignerTest {

    private static final byte[] PACS_008 =
            "<FIToFICstmrCdtTrf><GrpHdr><MsgId>TX-2026-0001</MsgId></GrpHdr></FIToFICstmrCdtTrf>".getBytes(UTF_8);

    @Test
    void mlDsaSignsAndDetectsTampering() throws Exception {
        KeyPair signer = PaymentSigner.generateKeyPair(NamedParameterSpec.ML_DSA_65);
        byte[] signature = PaymentSigner.sign(signer.getPrivate(), PACS_008);

        assertEquals(3309, signature.length);
        assertTrue(PaymentSigner.verify(signer.getPublic(), PACS_008, signature));
        assertFalse(PaymentSigner.verify(signer.getPublic(), flipOneBit(PACS_008), signature));
    }

    @Test
    void slhDsaSignsAndDetectsTampering() throws Exception {
        KeyPair archive = ArchiveSigner.generateKeyPair();
        byte[] signature = ArchiveSigner.sign(archive.getPrivate(), PACS_008);

        assertEquals(7856, signature.length);
        assertTrue(ArchiveSigner.verify(archive.getPublic(), PACS_008, signature));
        assertFalse(ArchiveSigner.verify(archive.getPublic(), flipOneBit(PACS_008), signature));
    }

    private static byte[] flipOneBit(byte[] message) {
        byte[] copy = message.clone();
        copy[copy.length / 2] ^= 1;
        return copy;
    }
}

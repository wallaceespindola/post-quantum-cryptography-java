package com.wallaceespindola.pqc;

import static com.wallaceespindola.pqc.CryptoInventory.Status.QUANTUM_SAFE;
import static com.wallaceespindola.pqc.CryptoInventory.Status.QUANTUM_VULNERABLE;
import static com.wallaceespindola.pqc.CryptoInventory.Status.REVIEW;
import static com.wallaceespindola.pqc.CryptoInventory.Status.SYMMETRIC;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CryptoInventoryTest {

    @TempDir
    Path dir;

    @Test
    void classifiesCommonAlgorithms() {
        assertEquals(QUANTUM_VULNERABLE, CryptoInventory.classify("RSA"));
        assertEquals(QUANTUM_VULNERABLE, CryptoInventory.classify("EC"));
        assertEquals(QUANTUM_VULNERABLE, CryptoInventory.classify("X25519"));
        assertEquals(QUANTUM_SAFE, CryptoInventory.classify("ML-KEM-768"));
        assertEquals(QUANTUM_SAFE, CryptoInventory.classify("ML-DSA"));
        assertEquals(QUANTUM_SAFE, CryptoInventory.classify("SLH-DSA"));
        assertEquals(SYMMETRIC, CryptoInventory.classify("AES"));
        assertEquals(REVIEW, CryptoInventory.classify("SomethingElse"));
    }

    @Test
    void providerScanFindsBothClassicalAndPostQuantum() {
        List<CryptoInventory.Finding> findings = CryptoInventory.scanProviders();

        assertTrue(findings.stream().anyMatch(f -> f.algorithm().equals("RSA") && f.status() == QUANTUM_VULNERABLE));
        assertTrue(findings.stream().anyMatch(f -> f.algorithm().equals("ML-KEM") && f.status() == QUANTUM_SAFE));
    }

    @Test
    void keyStoreScanFlagsRsaAndAcceptsMlDsa() throws Exception {
        Map<String, CryptoInventory.Status> byAlias = CryptoInventory
                .scanKeyStore(TestKeyStores.mixed(dir), TestKeyStores.PASSWORD).stream()
                .collect(Collectors.toMap(CryptoInventory.Finding::location, CryptoInventory.Finding::status));

        assertEquals(QUANTUM_VULNERABLE, byAlias.get("PKCS12:legacy-rsa"));
        assertEquals(QUANTUM_SAFE, byAlias.get("PKCS12:signing-mldsa"));
    }
}

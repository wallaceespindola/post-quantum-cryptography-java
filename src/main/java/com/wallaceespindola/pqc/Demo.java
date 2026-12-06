package com.wallaceespindola.pqc;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.security.KeyPair;
import java.security.spec.NamedParameterSpec;
import javax.crypto.KEM;
import javax.crypto.SecretKey;

/** Runs every example once and prints the sizes the articles quote. */
public final class Demo {

    private Demo() {
    }

    public static void main(String[] args) throws Exception {
        System.out.println("JDK " + Runtime.version() + " (" + System.getProperty("java.vendor") + ")");

        KeyPair bank = MlKemKeyExchange.generateKeyPair(NamedParameterSpec.ML_KEM_768);
        KEM.Encapsulated sent = MlKemKeyExchange.encapsulate(bank.getPublic());
        SecretKey received = MlKemKeyExchange.decapsulate(bank.getPrivate(), sent.encapsulation());
        System.out.printf("ML-KEM-768   public key %d B, encapsulation %d B, shared secret %d B, match=%b%n",
                bank.getPublic().getEncoded().length, sent.encapsulation().length, received.getEncoded().length,
                java.util.Arrays.equals(sent.key().getEncoded(), received.getEncoded()));

        byte[] record = "{\"iban\":\"BE71096123456769\",\"amount\":\"125000.00\",\"currency\":\"EUR\"}".getBytes(UTF_8);
        byte[] aad = "payments-v1".getBytes(UTF_8);
        HybridEnvelope.RecipientKeys keys = HybridEnvelope.RecipientKeys.generate();
        HybridEnvelope.Sealed sealed = HybridEnvelope.seal(
                keys.x25519().getPublic(), keys.mlKem().getPublic(), record, aad);
        System.out.printf("Hybrid       envelope overhead %d B, round trip=%b%n",
                sealed.ecdhEncapsulation().length + sealed.mlKemEncapsulation().length + sealed.iv().length
                        + sealed.ciphertext().length - record.length,
                java.util.Arrays.equals(record, HybridEnvelope.open(keys, sealed, aad)));

        byte[] pacs008 = "<FIToFICstmrCdtTrf><GrpHdr><MsgId>TX-2026-0001</MsgId></GrpHdr></FIToFICstmrCdtTrf>"
                .getBytes(UTF_8);
        KeyPair signer = PaymentSigner.generateKeyPair(NamedParameterSpec.ML_DSA_65);
        byte[] sig = PaymentSigner.sign(signer.getPrivate(), pacs008);
        System.out.printf("ML-DSA-65    public key %d B, signature %d B, valid=%b%n",
                signer.getPublic().getEncoded().length, sig.length,
                PaymentSigner.verify(signer.getPublic(), pacs008, sig));

        KeyPair archive = ArchiveSigner.generateKeyPair();
        byte[] archiveSig = ArchiveSigner.sign(archive.getPrivate(), pacs008);
        System.out.printf("SLH-DSA-128s signature %d B, valid=%b%n", archiveSig.length,
                ArchiveSigner.verify(archive.getPublic(), pacs008, archiveSig));

        System.out.println("TLS groups   " + HybridTls.defaultNamedGroups());
        System.out.println("Hybrid first " + HybridTls.hybridPreferred());

        long vulnerable = CryptoInventory.scanProviders().stream()
                .filter(f -> f.status() == CryptoInventory.Status.QUANTUM_VULNERABLE).count();
        System.out.println("Inventory    " + vulnerable + " quantum-vulnerable key-pair/KEM services in this JVM");
    }
}

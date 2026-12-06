package com.wallaceespindola.pqc;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.List;

/** Builds PKCS12 keystores with the JDK's keytool, so tests need no checked-in key material. */
final class TestKeyStores {

    static final char[] PASSWORD = "changeit".toCharArray();

    private TestKeyStores() {
    }

    static KeyStore rsa(Path dir) throws Exception {
        Path file = dir.resolve("rsa.p12");
        if (Files.notExists(file)) {
            keytool(file, "server", "RSA", List.of("-keysize", "2048"));
        }
        return load(file);
    }

    static KeyStore mixed(Path dir) throws Exception {
        Path file = dir.resolve("mixed.p12");
        if (Files.notExists(file)) {
            keytool(file, "legacy-rsa", "RSA", List.of("-keysize", "2048"));
            keytool(file, "signing-mldsa", "ML-DSA-65", List.of());
        }
        return load(file);
    }

    private static void keytool(Path file, String alias, String keyAlg, List<String> extra) throws Exception {
        List<String> cmd = new ArrayList<>(List.of(
                Path.of(System.getProperty("java.home"), "bin", "keytool").toString(),
                "-genkeypair", "-alias", alias, "-keyalg", keyAlg, "-dname", "CN=localhost",
                "-ext", "SAN=dns:localhost", "-validity", "1", "-storetype", "PKCS12",
                "-keystore", file.toString(), "-storepass", new String(PASSWORD)));
        cmd.addAll(extra);
        Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        String out = new String(p.getInputStream().readAllBytes());
        if (p.waitFor() != 0) {
            throw new IllegalStateException("keytool failed: " + out);
        }
    }

    private static KeyStore load(Path file) throws Exception {
        KeyStore ks = KeyStore.getInstance("PKCS12");
        try (var in = Files.newInputStream(file)) {
            ks.load(in, PASSWORD);
        }
        return ks;
    }
}

package com.wallaceespindola.pqc;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.security.KeyStore;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLProtocolException;
import javax.net.ssl.SSLServerSocket;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManagerFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class HybridTlsTest {

    @TempDir
    static Path dir;

    @Test
    void currentJdkPrefersTheHybridGroup() throws Exception {
        assertTrue(HybridTls.hybridPreferred(), "needs JDK 27, or JDK 25 from the October 2026 CPU");
    }

    @Test
    void hybridOnlyServerAcceptsHybridClient() throws Exception {
        assertDoesNotThrow(() -> handshake(true));
    }

    @Test
    void hybridOnlyServerRejectsClassicalOnlyClient() {
        // No shared key-exchange group: JSSE aborts with a fatal unexpected_message alert.
        assertThrows(SSLProtocolException.class, () -> handshake(false));
    }

    /** Local TLS 1.3 server that allows only X25519MLKEM768; the client offers hybrid or only x25519. */
    private static void handshake(boolean clientOffersHybrid) throws Exception {
        SSLContext ctx = context(TestKeyStores.rsa(dir));
        try (SSLServerSocket server = (SSLServerSocket) ctx.getServerSocketFactory().createServerSocket(0)) {
            server.setSSLParameters(HybridTls.requireHybrid(server.getSSLParameters()));
            CompletableFuture<Void> accepted = CompletableFuture.runAsync(() -> {
                try (SSLSocket s = (SSLSocket) server.accept()) {
                    s.startHandshake();
                } catch (IOException ignored) {
                    // the client side reports the outcome
                }
            });
            try (SSLSocket client = (SSLSocket) ctx.getSocketFactory().createSocket("localhost", server.getLocalPort())) {
                var params = client.getSSLParameters();
                if (clientOffersHybrid) {
                    HybridTls.requireHybrid(params);
                } else {
                    params.setNamedGroups(new String[] {"x25519"});
                }
                client.setSSLParameters(params);
                client.startHandshake();
            } finally {
                accepted.get(10, TimeUnit.SECONDS);
            }
        }
    }

    private static SSLContext context(KeyStore ks) throws Exception {
        KeyManagerFactory kmf = KeyManagerFactory.getInstance("PKIX");
        kmf.init(ks, TestKeyStores.PASSWORD);
        TrustManagerFactory tmf = TrustManagerFactory.getInstance("PKIX");
        tmf.init(ks);
        SSLContext ctx = SSLContext.getInstance("TLSv1.3");
        ctx.init(kmf.getKeyManagers(), tmf.getTrustManagers(), null);
        return ctx;
    }
}

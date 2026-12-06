package com.wallaceespindola.pqc;

import java.security.GeneralSecurityException;
import java.util.List;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;

/**
 * Hybrid TLS 1.3 key exchange (JEP 527). Default in JDK 27 and in JDK 25 from the October 2026 CPU:
 * no code change needed. This class only inspects the defaults and pins the hybrid group for links
 * where both ends are known to support it.
 */
public final class HybridTls {

    public static final String HYBRID_GROUP = "X25519MLKEM768";

    private HybridTls() {
    }

    public static List<String> defaultNamedGroups() throws GeneralSecurityException {
        SSLContext ctx = SSLContext.getInstance("TLSv1.3");
        ctx.init(null, null, null);
        return List.of(ctx.getDefaultSSLParameters().getNamedGroups());
    }

    /** True when this JVM offers the hybrid group first, as JEP 527 does by default. */
    public static boolean hybridPreferred() throws GeneralSecurityException {
        List<String> groups = defaultNamedGroups();
        return !groups.isEmpty() && HYBRID_GROUP.equals(groups.getFirst());
    }

    /** Allow only the hybrid group on this connection: a peer without ML-KEM fails the handshake. */
    public static SSLParameters requireHybrid(SSLParameters params) {
        params.setProtocols(new String[] {"TLSv1.3"});
        params.setNamedGroups(new String[] {HYBRID_GROUP});
        return params;
    }
}

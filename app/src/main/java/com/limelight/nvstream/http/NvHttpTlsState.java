package com.limelight.nvstream.http;

import java.security.GeneralSecurityException;
import java.security.Provider;
import java.security.SecureRandom;
import org.conscrypt.Conscrypt;

import javax.net.ssl.KeyManager;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509KeyManager;
import javax.net.ssl.X509TrustManager;

import okhttp3.OkHttpClient;

/**
 * Owns mutual-TLS sessions for one host transport and one pinned certificate.
 *
 * <p>Session resumption is enabled only by an authenticated host capability.
 * Older hosts require a fresh SSLContext for each request. Certificate changes
 * invalidate both the capability and cached sessions before further use.</p>
 */
final class NvHttpTlsState {
    // Keep the provider local to GameStream. In particular, do not replace Android's
    // trust store or the providers used by pairing and the rest of the app.
    private static final Provider HYBRID_PROVIDER = loadProvider();

    private static Provider loadProvider() {
        try {
            return Conscrypt.isAvailable() ? Conscrypt.newProvider() : null;
        } catch (LinkageError unavailableNativeLibrary) {
            // Host-side JVM tests and ABIs without the native library use platform TLS.
            return null;
        }
    }

    private SSLSocketFactory socketFactory;
    private boolean sessionReuseEnabled;

    synchronized OkHttpClient apply(
            OkHttpClient client,
            X509KeyManager keyManager,
            X509TrustManager trustManager) {
        if (socketFactory == null || !sessionReuseEnabled) {
            try {
                SSLContext context = HYBRID_PROVIDER == null
                        ? SSLContext.getInstance("TLS")
                        : SSLContext.getInstance("TLS", HYBRID_PROVIDER);
                context.init(new KeyManager[] {keyManager},
                        new TrustManager[] {trustManager}, new SecureRandom());
                SSLSocketFactory factory = context.getSocketFactory();
                if (HYBRID_PROVIDER != null) {
                    // Negotiate classical fallback inside the same authenticated handshake.
                    Conscrypt.setNamedGroups(factory,
                            new String[]{"X25519MLKEM768", "X25519", "P-256", "P-384"});
                }
                socketFactory = factory;
            } catch (GeneralSecurityException error) {
                throw new IllegalStateException("Unable to initialize host TLS", error);
            }
        }
        return client.newBuilder()
                .sslSocketFactory(socketFactory, trustManager)
                .build();
    }

    synchronized void invalidate() {
        socketFactory = null;
        sessionReuseEnabled = false;
    }

    synchronized void setSessionReuseEnabled(String advertisedVersion) {
        sessionReuseEnabled = "1".equals(advertisedVersion);
    }
}

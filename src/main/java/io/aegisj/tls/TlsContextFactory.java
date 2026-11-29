package io.aegisj.tls;

import io.aegisj.config.ProxyConfig;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLServerSocket;
import java.io.IOException;
import java.io.InputStream;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;

public final class TlsContextFactory {
    private static final String[] ENABLED_PROTOCOLS = {"TLSv1.3", "TLSv1.2"};

    private TlsContextFactory() {
    }

    public static ServerSocket createServerSocket(ProxyConfig config) throws IOException {
        if (!config.tlsEnabled()) {
            return new ServerSocket(config.proxyPort());
        }

        Path keystorePath = Path.of(config.tlsKeystorePath());
        if (!Files.exists(keystorePath)) {
            throw new IOException("TLS keystore not found at: " + keystorePath.toAbsolutePath());
        }
        String password = config.tlsKeystorePassword();
        if (password == null || password.isBlank()) {
            throw new IOException("TLS keystore password missing (set AEGIS_TLS_PASSWORD or tls.keystore.password)");
        }

        try {
            char[] passwordChars = password.toCharArray();
            KeyStore keyStore = KeyStore.getInstance("PKCS12");
            try (InputStream in = Files.newInputStream(keystorePath)) {
                keyStore.load(in, passwordChars);
            }

            KeyManagerFactory kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
            kmf.init(keyStore, passwordChars);

            SSLContext sslContext = SSLContext.getInstance("TLSv1.3");
            sslContext.init(kmf.getKeyManagers(), null, null);

            SSLServerSocket sslSocket = (SSLServerSocket) sslContext
                    .getServerSocketFactory()
                    .createServerSocket(config.proxyPort());
            sslSocket.setEnabledProtocols(ENABLED_PROTOCOLS);
            return sslSocket;
        } catch (GeneralSecurityException e) {
            throw new IOException("Failed to initialize TLS context", e);
        }
    }
}
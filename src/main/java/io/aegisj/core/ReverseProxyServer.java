package io.aegisj.core;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.logging.Logger;

import io.aegisj.config.ProxyConfig;
import io.aegisj.http.HttpRequest;
import io.aegisj.http.HttpRequestParser;

public final class ReverseProxyServer {
    private static final Logger LOGGER = Logger.getLogger(ReverseProxyServer.class.getName());

    private final ProxyConfig config;

    public ReverseProxyServer(ProxyConfig config) {
        this.config = config;
    }

    public void start() throws IOException {
        try (ServerSocket serverSocket = new ServerSocket(config.proxyPort());
             ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {

            LOGGER.info(() -> "AegisJ listening on port %d -> upstream %s:%d"
                    .formatted(config.proxyPort(), config.upstreamHost(), config.upstreamPort()));

            while (!Thread.currentThread().isInterrupted()) {
                Socket clientSocket = serverSocket.accept();
                executor.submit(() -> handleClient(clientSocket));
            }
        }
    }

    private void handleClient(Socket clientSocket) {
        try (clientSocket) {
            processClient(clientSocket);
        } catch (IOException _) {
            // Client socket closed or failed during cleanup
        }
    }

    private void processClient(Socket clientSocket) {
        try {
            clientSocket.setSoTimeout(config.socketTimeoutMs());
            InputStream clientIn = new BufferedInputStream(clientSocket.getInputStream());
            OutputStream clientOut = clientSocket.getOutputStream();

            HttpRequest request = HttpRequestParser.parse(clientIn);
            LOGGER.info(() -> "[AegisJ] %s %s".formatted(request.method(), request.target()));

            forwardToUpstream(request, clientOut);
        } catch (IllegalArgumentException _) {
            writeErrorResponse(clientSocket, 400, "Bad Request");
        } catch (IOException _) {
            writeErrorResponse(clientSocket, 502, "Bad Gateway");
        }
    }

    private void forwardToUpstream(HttpRequest request, OutputStream clientOut) throws IOException {
        try (Socket upstream = new Socket()) {
            upstream.connect(
                    new InetSocketAddress(config.upstreamHost(), config.upstreamPort()),
                    config.socketTimeoutMs()
            );
            upstream.setSoTimeout(config.socketTimeoutMs());

            String hostHeader = config.upstreamHost() + ":" + config.upstreamPort();
            OutputStream upstreamOut = upstream.getOutputStream();
            upstreamOut.write(request.toWireBytes(hostHeader));
            upstreamOut.flush();

            upstream.getInputStream().transferTo(clientOut);
            clientOut.flush();
        }
    }

    private static void writeErrorResponse(Socket socket, int status, String reason) {
        try {
            if (!socket.isClosed()) {
                String body = status + " " + reason + "\n";
                String response = "HTTP/1.1 " + status + " " + reason + "\r\n"
                        + "Content-Type: text/plain\r\n"
                        + "Content-Length: " + body.length() + "\r\n"
                        + "Connection: close\r\n\r\n"
                        + body;
                socket.getOutputStream().write(response.getBytes(StandardCharsets.ISO_8859_1));
                socket.getOutputStream().flush();
            }
        } catch (IOException _) {
            // Client already closed connection
        }
    }
}
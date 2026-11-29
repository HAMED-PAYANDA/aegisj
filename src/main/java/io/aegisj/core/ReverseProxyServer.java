package io.aegisj.core;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.logging.Logger;

import io.aegisj.config.ProxyConfig;
import io.aegisj.http.HttpRequest;
import io.aegisj.http.HttpRequestParser;
import io.aegisj.ratelimit.RateLimitDecision;
import io.aegisj.ratelimit.TokenBucketRateLimiter;
import io.aegisj.routing.LoadBalancer;
import io.aegisj.routing.UpstreamNode;

public final class ReverseProxyServer {
    private static final Logger LOGGER = Logger.getLogger(ReverseProxyServer.class.getName());

    private final ProxyConfig config;
    private final TokenBucketRateLimiter rateLimiter;
    private final LoadBalancer loadBalancer;

    public ReverseProxyServer(
            ProxyConfig config,
            TokenBucketRateLimiter rateLimiter,
            LoadBalancer loadBalancer
    ) {
        this.config = Objects.requireNonNull(config, "config must not be null");
        this.rateLimiter = Objects.requireNonNull(rateLimiter, "rateLimiter must not be null");
        this.loadBalancer = Objects.requireNonNull(loadBalancer, "loadBalancer must not be null");
    }

    public void start() throws IOException {
        try (ServerSocket serverSocket = new ServerSocket(config.proxyPort());
             ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {

            LOGGER.info(() -> "AegisJ listening on port %d | strategy=%s | upstreams=%s | rateLimit=%d burst, %d/s"
                    .formatted(
                            config.proxyPort(),
                            config.loadBalancingStrategy(),
                            config.upstreams().stream().map(UpstreamNode::hostHeader).toList(),
                            config.rateLimitCapacity(),
                            config.rateLimitRefillPerSecond()
                    ));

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
            String clientIp = clientSocket.getInetAddress().getHostAddress();

            RateLimitDecision decision = rateLimiter.tryConsume(clientIp);
            if (!decision.allowed()) {
                LOGGER.warning(() -> "[AegisJ] 429 RATE_LIMITED client=%s retryAfter=%ds"
                        .formatted(clientIp, decision.retryAfterSeconds()));
                String extraHeaders = "Retry-After: " + decision.retryAfterSeconds() + "\r\n"
                        + "X-RateLimit-Remaining: 0\r\n";
                writeResponse(clientSocket, 429, "Too Many Requests", extraHeaders);
                return;
            }

            InputStream clientIn = new BufferedInputStream(clientSocket.getInputStream());
            OutputStream clientOut = clientSocket.getOutputStream();

            HttpRequest request = HttpRequestParser.parse(clientIn);
            String routingKey = request.headers().getOrDefault("x-routing-key", request.target());
            UpstreamNode target = loadBalancer.select(routingKey);

            LOGGER.info(() -> "[AegisJ] %s %s %s -> %s (tokensLeft=%d)"
                    .formatted(clientIp, request.method(), request.target(),
                            target.hostHeader(), decision.remainingTokens()));

            forwardToUpstream(request, target, clientOut);
        } catch (IllegalArgumentException _) {
            writeResponse(clientSocket, 400, "Bad Request", "");
        } catch (IOException _) {
            writeResponse(clientSocket, 502, "Bad Gateway", "");
        }
    }

    private void forwardToUpstream(
            HttpRequest request,
            UpstreamNode target,
            OutputStream clientOut
    ) throws IOException {
        try (Socket upstream = new Socket()) {
            upstream.connect(
                    new InetSocketAddress(target.host(), target.port()),
                    config.socketTimeoutMs()
            );
            upstream.setSoTimeout(config.socketTimeoutMs());

            OutputStream upstreamOut = upstream.getOutputStream();
            upstreamOut.write(request.toWireBytes(target.hostHeader()));
            upstreamOut.flush();

            upstream.getInputStream().transferTo(clientOut);
            clientOut.flush();
        }
    }

    private static void writeResponse(Socket socket, int status, String reason, String extraHeaders) {
        try {
            if (!socket.isClosed()) {
                String body = status + " " + reason + "\n";
                String response = "HTTP/1.1 " + status + " " + reason + "\r\n"
                        + "Content-Type: text/plain\r\n"
                        + "Content-Length: " + body.length() + "\r\n"
                        + extraHeaders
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
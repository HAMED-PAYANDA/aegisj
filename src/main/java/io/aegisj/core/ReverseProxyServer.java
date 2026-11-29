package io.aegisj.core;

import io.aegisj.config.ProxyConfig;
import io.aegisj.http.HttpRequest;
import io.aegisj.http.HttpRequestParser;
import io.aegisj.ratelimit.RateLimitDecision;
import io.aegisj.ratelimit.TokenBucketRateLimiter;
import io.aegisj.resilience.UpstreamHealthMonitor;
import io.aegisj.routing.LoadBalancer;
import io.aegisj.routing.UpstreamNode;
import io.aegisj.telemetry.TelemetryRegistry;
import io.aegisj.tls.TlsContextFactory;
import io.aegisj.waf.WafDecision;
import io.aegisj.waf.WafEngine;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.logging.Logger;

public final class ReverseProxyServer {
    private static final Logger LOGGER = Logger.getLogger(ReverseProxyServer.class.getName());

    private final ProxyConfig config;
    private final TokenBucketRateLimiter rateLimiter;
    private final WafEngine wafEngine;
    private final LoadBalancer loadBalancer;
    private final UpstreamHealthMonitor healthMonitor;
    private final TelemetryRegistry telemetry;

    public ReverseProxyServer(
            ProxyConfig config,
            TokenBucketRateLimiter rateLimiter,
            WafEngine wafEngine,
            LoadBalancer loadBalancer,
            UpstreamHealthMonitor healthMonitor,
            TelemetryRegistry telemetry
    ) {
        this.config = Objects.requireNonNull(config, "config must not be null");
        this.rateLimiter = Objects.requireNonNull(rateLimiter, "rateLimiter must not be null");
        this.wafEngine = Objects.requireNonNull(wafEngine, "wafEngine must not be null");
        this.loadBalancer = Objects.requireNonNull(loadBalancer, "loadBalancer must not be null");
        this.healthMonitor = Objects.requireNonNull(healthMonitor, "healthMonitor must not be null");
        this.telemetry = Objects.requireNonNull(telemetry, "telemetry must not be null");
    }

    public void start() throws IOException {
        try (ServerSocket serverSocket = TlsContextFactory.createServerSocket(config);
             ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {

            String scheme = config.tlsEnabled() ? "HTTPS" : "HTTP";
            LOGGER.info(() -> "AegisJ (%s) listening on port %d | strategy=%s | waf=%s | upstreams=%s"
                    .formatted(
                            scheme,
                            config.proxyPort(),
                            config.loadBalancingStrategy(),
                            config.wafEnabled(),
                            config.upstreams().stream().map(UpstreamNode::hostHeader).toList()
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
        long startNanos = System.nanoTime();
        String clientIp = clientSocket.getInetAddress().getHostAddress();
        HttpRequest request = null;
        UpstreamNode selectedUpstream = null;

        try {
            clientSocket.setSoTimeout(config.socketTimeoutMs());

            RateLimitDecision rateDecision = rateLimiter.tryConsume(clientIp);
            if (!rateDecision.allowed()) {
                handleRateLimited(clientSocket, clientIp, rateDecision, startNanos);
                return;
            }

            InputStream clientIn = new BufferedInputStream(clientSocket.getInputStream());
            OutputStream clientOut = clientSocket.getOutputStream();

            request = HttpRequestParser.parse(clientIn);

            if (isBlockedByWaf(clientSocket, clientIp, request, startNanos)) {
                return;
            }

            String routingKey = request.headers().getOrDefault("x-routing-key", request.target());
            Optional<UpstreamNode> targetOpt = healthMonitor.selectHealthyNode(loadBalancer, routingKey);
            if (targetOpt.isEmpty()) {
                HttpRequest req = request;
                LOGGER.warning(() -> "[AegisJ] 503 CIRCUIT_OPEN client=%s target=%s".formatted(clientIp, req.target()));
                writeResponse(clientSocket, 503, "Service Unavailable", "");
                telemetry.recordCircuitOpen(clientIp, req.method(), req.target(), elapsedSince(startNanos));
                return;
            }

            selectedUpstream = targetOpt.get();
            UpstreamNode target = selectedUpstream;
            HttpRequest req = request;
            LOGGER.info(() -> "[AegisJ] %s %s %s -> %s (tokensLeft=%d)"
                    .formatted(clientIp, req.method(), req.target(),
                            target.hostHeader(), rateDecision.remainingTokens()));

            forwardToUpstream(req, target, clientOut);
            healthMonitor.recordSuccess(target);
            telemetry.recordForwarded(clientIp, req.method(), req.target(), target.hostHeader(), elapsedSince(startNanos));
        } catch (IllegalArgumentException _) {
            writeResponse(clientSocket, 400, "Bad Request", "");
            telemetry.recordBadRequest(clientIp, elapsedSince(startNanos));
        } catch (IOException _) {
            if (selectedUpstream != null) {
                healthMonitor.recordFailure(selectedUpstream);
            }
            writeResponse(clientSocket, 502, "Bad Gateway", "");
            String method = (request != null) ? request.method() : "-";
            String targetPath = (request != null) ? request.target() : "-";
            String detail = (selectedUpstream != null) ? selectedUpstream.hostHeader() : "io-error";
            telemetry.recordBadGateway(clientIp, method, targetPath, detail, elapsedSince(startNanos));
        }
    }

    private void handleRateLimited(
            Socket clientSocket,
            String clientIp,
            RateLimitDecision rateDecision,
            long startNanos
    ) {
        LOGGER.warning(() -> "[AegisJ] 429 RATE_LIMITED client=%s retryAfter=%ds"
                .formatted(clientIp, rateDecision.retryAfterSeconds()));
        String extraHeaders = "Retry-After: " + rateDecision.retryAfterSeconds() + "\r\n"
                + "X-RateLimit-Remaining: 0\r\n";
        writeResponse(clientSocket, 429, "Too Many Requests", extraHeaders);
        telemetry.recordRateLimited(clientIp, rateDecision.retryAfterSeconds(), elapsedSince(startNanos));
    }

    private boolean isBlockedByWaf(
            Socket clientSocket,
            String clientIp,
            HttpRequest request,
            long startNanos
    ) {
        if (!config.wafEnabled()) {
            return false;
        }
        WafDecision wafDecision = wafEngine.inspect(request);
        if (!wafDecision.blocked()) {
            return false;
        }
        LOGGER.warning(() -> "[AegisJ] 403 WAF_BLOCKED client=%s rule=%s reason=\"%s\" target=%s"
                .formatted(clientIp, wafDecision.ruleId(), wafDecision.reason(), request.target()));
        String extraHeaders = "X-Aegis-WAF-Rule: " + wafDecision.ruleId() + "\r\n";
        writeResponse(clientSocket, 403, "Forbidden", extraHeaders);
        telemetry.recordWafBlocked(clientIp, request.method(), request.target(),
                wafDecision.ruleId(), elapsedSince(startNanos));
        return true;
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

    private static long elapsedSince(long startNanos) {
        return System.nanoTime() - startNanos;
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
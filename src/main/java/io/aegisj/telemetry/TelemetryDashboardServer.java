package io.aegisj.telemetry;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Logger;

public final class TelemetryDashboardServer implements AutoCloseable {
    private static final Logger LOGGER = Logger.getLogger(TelemetryDashboardServer.class.getName());
    private static final String HEADER_CONTENT_TYPE = "Content-Type";
    private static final String METHOD_GET = "GET";

    private static final String DASHBOARD_HTML = """
            <!DOCTYPE html>
            <html lang="en">
            <head>
              <meta charset="UTF-8" />
              <meta name="viewport" content="width=device-width, initial-scale=1.0" />
              <title>AegisJ Live Telemetry</title>
              <style>
                :root { --bg:#0d1117; --card:#161b22; --border:#30363d; --text:#e6edf3; --muted:#8b949e; }
                * { box-sizing:border-box; font-family:-apple-system,BlinkMacSystemFont,"Segoe UI",sans-serif; }
                body { margin:0; padding:24px; background:var(--bg); color:var(--text); }
                header { display:flex; justify-content:space-between; align-items:center; margin-bottom:20px; }
                h1 { margin:0; font-size:1.5rem; letter-spacing:0.4px; }
                .pill { padding:4px 10px; border-radius:999px; font-size:0.8rem; font-weight:600; background:#1f6feb33; color:#58a6ff; }
                .grid { display:grid; grid-template-columns:repeat(auto-fit,minmax(160px,1fr)); gap:12px; margin-bottom:20px; }
                .card { background:var(--card); border:1px solid var(--border); border-radius:10px; padding:16px; }
                .label { font-size:0.8rem; color:var(--muted); margin-bottom:6px; }
                .value { font-size:1.8rem; font-weight:700; }
                .ok { color:#3fb950; } .warn { color:#d29922; } .danger { color:#f85149; } .info { color:#58a6ff; }
                .section { background:var(--card); border:1px solid var(--border); border-radius:10px; padding:16px; margin-bottom:20px; }
                .upstreams { display:flex; flex-wrap:wrap; gap:10px; margin-top:10px; }
                .node { padding:8px 12px; border-radius:8px; border:1px solid var(--border); font-family:monospace; font-size:0.9rem; }
                table { width:100%; border-collapse:collapse; margin-top:10px; font-size:0.85rem; }
                th, td { text-align:left; padding:8px 10px; border-bottom:1px solid var(--border); font-family:monospace; }
                th { color:var(--muted); font-family:inherit; }
              </style>
            </head>
            <body>
              <header>
                <h1>AegisJ // Layer-7 Security Gateway Telemetry</h1>
                <span id="stream-status" class="pill">Connecting SSE...</span>
              </header>
              <div class="grid">
                <div class="card"><div class="label">Total Requests</div><div id="m-total" class="value info">0</div></div>
                <div class="card"><div class="label">Forwarded (2xx)</div><div id="m-forwarded" class="value ok">0</div></div>
                <div class="card"><div class="label">WAF Blocked (403)</div><div id="m-waf" class="value danger">0</div></div>
                <div class="card"><div class="label">Rate Limited (429)</div><div id="m-rate" class="value warn">0</div></div>
                <div class="card"><div class="label">Circuit Open (503)</div><div id="m-circuit" class="value danger">0</div></div>
                <div class="card"><div class="label">Avg Latency</div><div id="m-latency" class="value info">0 ms</div></div>
              </div>
              <div class="section">
                <div class="label">Upstream Circuit Breakers</div>
                <div id="upstreams" class="upstreams"></div>
              </div>
              <div class="section">
                <div class="label">Live Traffic &amp; Security Feed (Latest 50)</div>
                <table>
                  <thead>
                    <tr><th>Time (UTC)</th><th>Status</th><th>Action</th><th>Client</th><th>Request</th><th>Detail</th><th>Latency</th></tr>
                  </thead>
                  <tbody id="events-body"></tbody>
                </table>
              </div>
              <script>
                function esc(s) {
                  return String(s).replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/>/g,'&gt;').replace(/"/g,'&quot;');
                }
                function stateClass(state) {
                  if (state === 'CLOSED') return 'ok';
                  if (state === 'HALF_OPEN') return 'warn';
                  return 'danger';
                }
                function actionClass(action) {
                  if (action === 'FORWARDED') return 'ok';
                  if (action === 'RATE_LIMITED') return 'warn';
                  return 'danger';
                }
                function render(data) {
                  document.getElementById('m-total').textContent = data.totalRequests;
                  document.getElementById('m-forwarded').textContent = data.forwarded;
                  document.getElementById('m-waf').textContent = data.wafBlocked;
                  document.getElementById('m-rate').textContent = data.rateLimited;
                  document.getElementById('m-circuit').textContent = data.circuitOpen;
                  document.getElementById('m-latency').textContent = data.avgLatencyMs + ' ms';

                  const upstreamsEl = document.getElementById('upstreams');
                  const entries = Object.entries(data.upstreams || {});
                  upstreamsEl.innerHTML = entries.map(([host, state]) =>
                    `<div class="node">${esc(host)} :: <strong class="${stateClass(state)}">${esc(state)}</strong></div>`
                  ).join('');

                  const tbody = document.getElementById('events-body');
                  tbody.innerHTML = (data.recentEvents || []).map(ev =>
                    `<tr>
                      <td>${esc(ev.timestamp.slice(11, 23))}</td>
                      <td class="${actionClass(ev.action)}">${ev.status}</td>
                      <td class="${actionClass(ev.action)}">${esc(ev.action)}</td>
                      <td>${esc(ev.clientIp)}</td>
                      <td>${esc(ev.method)} ${esc(ev.target)}</td>
                      <td>${esc(ev.detail)}</td>
                      <td>${ev.latencyMs} ms</td>
                    </tr>`
                  ).join('');
                }
                const source = new EventSource('/events');
                const pill = document.getElementById('stream-status');
                source.onopen = () => { pill.textContent = 'LIVE SSE'; };
                source.onerror = () => { pill.textContent = 'Reconnecting...'; };
                source.onmessage = (e) => { render(JSON.parse(e.data)); };
              </script>
            </body>
            </html>
            """;

    private final int port;
    private final TelemetryRegistry registry;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private HttpServer server;
    private ExecutorService executor;

    public TelemetryDashboardServer(int port, TelemetryRegistry registry) {
        this.port = port;
        this.registry = Objects.requireNonNull(registry, "registry must not be null");
    }

    public void start() throws IOException {
        if (!running.compareAndSet(false, true)) {
            return;
        }
        server = HttpServer.create(new InetSocketAddress(port), 0);
        executor = Executors.newVirtualThreadPerTaskExecutor();
        server.setExecutor(executor);

        server.createContext("/", this::handleDashboard);
        server.createContext("/metrics", this::handleMetrics);
        server.createContext("/events", this::handleSse);
        server.start();

        LOGGER.info(() -> "AegisJ Telemetry Dashboard listening on http://localhost:%d/ (SSE: /events, JSON: /metrics)"
                .formatted(port));
    }

    private void handleDashboard(HttpExchange exchange) throws IOException {
        if (!METHOD_GET.equalsIgnoreCase(exchange.getRequestMethod())) {
            sendPlain(exchange, 405, "Method Not Allowed");
            return;
        }
        byte[] body = DASHBOARD_HTML.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set(HEADER_CONTENT_TYPE, "text/html; charset=utf-8");
        exchange.sendResponseHeaders(200, body.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
        }
    }

    private void handleMetrics(HttpExchange exchange) throws IOException {
        if (!METHOD_GET.equalsIgnoreCase(exchange.getRequestMethod())) {
            sendPlain(exchange, 405, "Method Not Allowed");
            return;
        }
        byte[] body = registry.snapshotJson().getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set(HEADER_CONTENT_TYPE, "application/json; charset=utf-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(200, body.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
        }
    }

    private void handleSse(HttpExchange exchange) throws IOException {
        if (!METHOD_GET.equalsIgnoreCase(exchange.getRequestMethod())) {
            sendPlain(exchange, 405, "Method Not Allowed");
            return;
        }
        exchange.getResponseHeaders().set(HEADER_CONTENT_TYPE, "text/event-stream; charset=utf-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-cache");
        exchange.getResponseHeaders().set("Connection", "keep-alive");
        exchange.sendResponseHeaders(200, 0);

        BlockingQueue<String> queue = registry.subscribe();
        try (OutputStream out = exchange.getResponseBody()) {
            writeSseFrame(out, registry.snapshotJson());
            while (running.get() && !Thread.currentThread().isInterrupted()) {
                queue.poll(1, TimeUnit.SECONDS);
                queue.clear();
                writeSseFrame(out, registry.snapshotJson());
            }
        } catch (InterruptedException _) {
            Thread.currentThread().interrupt();
        } catch (IOException _) {
            // Browser client disconnected from SSE stream
        } finally {
            registry.unsubscribe(queue);
        }
    }

    private static void writeSseFrame(OutputStream out, String jsonPayload) throws IOException {
        String frame = "data: " + jsonPayload + "\n\n";
        out.write(frame.getBytes(StandardCharsets.UTF_8));
        out.flush();
    }

    private static void sendPlain(HttpExchange exchange, int status, String message) throws IOException {
        byte[] body = message.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set(HEADER_CONTENT_TYPE, "text/plain; charset=utf-8");
        exchange.sendResponseHeaders(status, body.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
        }
    }

    @Override
    public void close() {
        running.set(false);
        if (server != null) {
            server.stop(0);
        }
        if (executor != null) {
            executor.shutdownNow();
        }
    }
}
package io.aegisj;

import io.aegisj.config.ProxyConfig;
import io.aegisj.core.ReverseProxyServer;
import io.aegisj.ratelimit.TokenBucketRateLimiter;
import io.aegisj.resilience.UpstreamHealthMonitor;
import io.aegisj.routing.ConsistentHashLoadBalancer;
import io.aegisj.routing.LoadBalancer;
import io.aegisj.routing.RoundRobinLoadBalancer;
import io.aegisj.telemetry.TelemetryDashboardServer;
import io.aegisj.telemetry.TelemetryRegistry;
import io.aegisj.waf.WafEngine;

import java.nio.file.Files;
import java.nio.file.Path;

public final class AegisMain {
    public static void main(String[] args) throws Exception {
        Path configPath = (args.length > 0) ? Path.of(args[0]) : Path.of("config/aegis.properties");
        ProxyConfig config = Files.exists(configPath)
                ? ProxyConfig.load(configPath)
                : ProxyConfig.defaults();

        TokenBucketRateLimiter rateLimiter = new TokenBucketRateLimiter(
                config.rateLimitCapacity(),
                config.rateLimitRefillPerSecond()
        );
        WafEngine wafEngine = new WafEngine();
        LoadBalancer loadBalancer = switch (config.loadBalancingStrategy()) {
            case ROUND_ROBIN -> new RoundRobinLoadBalancer(config.upstreams());
            case CONSISTENT_HASH -> new ConsistentHashLoadBalancer(config.upstreams());
        };

        try (UpstreamHealthMonitor healthMonitor = new UpstreamHealthMonitor(
                config.upstreams(),
                config.circuitFailureThreshold(),
                config.circuitOpenDurationMs(),
                config.healthCheckIntervalMs()
        )) {
            TelemetryRegistry telemetry = new TelemetryRegistry(healthMonitor::snapshotStates);
            healthMonitor.startActiveChecks();

            if (config.telemetryEnabled()) {
                try (TelemetryDashboardServer dashboard = new TelemetryDashboardServer(
                        config.telemetryPort(), telemetry)) {
                    dashboard.start();
                    new ReverseProxyServer(config, rateLimiter, wafEngine, loadBalancer, healthMonitor, telemetry).start();
                }
            } else {
                new ReverseProxyServer(config, rateLimiter, wafEngine, loadBalancer, healthMonitor, telemetry).start();
            }
        }
    }
}
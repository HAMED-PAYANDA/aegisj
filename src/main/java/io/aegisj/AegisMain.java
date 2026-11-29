package io.aegisj;

import java.nio.file.Files;
import java.nio.file.Path;

import io.aegisj.config.ProxyConfig;
import io.aegisj.core.ReverseProxyServer;
import io.aegisj.ratelimit.TokenBucketRateLimiter;
import io.aegisj.resilience.UpstreamHealthMonitor;
import io.aegisj.routing.ConsistentHashLoadBalancer;
import io.aegisj.routing.LoadBalancer;
import io.aegisj.routing.RoundRobinLoadBalancer;
import io.aegisj.waf.WafEngine;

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
            healthMonitor.startActiveChecks();
            new ReverseProxyServer(config, rateLimiter, wafEngine, loadBalancer, healthMonitor).start();
        }
    }
}
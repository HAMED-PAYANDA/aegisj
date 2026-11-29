package io.aegisj.routing;

import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

public final class RoundRobinLoadBalancer implements LoadBalancer {
    private final List<UpstreamNode> nodes;
    private final AtomicLong counter = new AtomicLong();

    public RoundRobinLoadBalancer(List<UpstreamNode> nodes) {
        if (nodes == null || nodes.isEmpty()) {
            throw new IllegalArgumentException("At least one upstream node is required");
        }
        this.nodes = List.copyOf(nodes);
    }

    @Override
    public UpstreamNode select(String routingKey) {
        int slot = Math.floorMod(counter.getAndIncrement(), nodes.size());
        return nodes.get(slot);
    }

    @Override
    public List<UpstreamNode> nodes() {
        return nodes;
    }
}
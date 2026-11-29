package io.aegisj.routing;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;

public final class ConsistentHashLoadBalancer implements LoadBalancer {
    public static final int DEFAULT_VIRTUAL_NODES = 150;

    private final List<UpstreamNode> nodes;
    private final NavigableMap<Long, UpstreamNode> ring;

    public ConsistentHashLoadBalancer(List<UpstreamNode> nodes) {
        this(nodes, DEFAULT_VIRTUAL_NODES);
    }

    public ConsistentHashLoadBalancer(List<UpstreamNode> nodes, int virtualNodesPerBackend) {
        if (nodes == null || nodes.isEmpty()) {
            throw new IllegalArgumentException("At least one upstream node is required");
        }
        if (virtualNodesPerBackend <= 0) {
            throw new IllegalArgumentException("virtualNodesPerBackend must be positive");
        }

        this.nodes = List.copyOf(nodes);
        TreeMap<Long, UpstreamNode> populatedRing = new TreeMap<>();
        for (UpstreamNode node : this.nodes) {
            for (int i = 0; i < virtualNodesPerBackend; i++) {
                long hash = sha256Long(node.hostHeader() + "#" + i);
                populatedRing.put(hash, node);
            }
        }
        this.ring = Collections.unmodifiableNavigableMap(populatedRing);
    }

    @Override
    public UpstreamNode select(String routingKey) {
        String key = (routingKey == null || routingKey.isEmpty()) ? "/" : routingKey;
        long hash = sha256Long(key);
        Map.Entry<Long, UpstreamNode> entry = ring.ceilingEntry(hash);
        return (entry != null) ? entry.getValue() : ring.firstEntry().getValue();
    }

    @Override
    public List<UpstreamNode> nodes() {
        return nodes;
    }

    private static long sha256Long(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            return ByteBuffer.wrap(bytes).getLong();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", e);
        }
    }
}
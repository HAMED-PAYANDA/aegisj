package io.aegisj.routing;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;

class LoadBalancerTest {
    private static final List<UpstreamNode> THREE_NODES = List.of(
            new UpstreamNode("127.0.0.1", 9001),
            new UpstreamNode("127.0.0.1", 9002),
            new UpstreamNode("127.0.0.1", 9003)
    );

    @Test
    void roundRobinCyclesEvenlyAcrossUpstreams() {
        LoadBalancer lb = new RoundRobinLoadBalancer(THREE_NODES);

        assertEquals(9001, lb.select("/a").port());
        assertEquals(9002, lb.select("/a").port());
        assertEquals(9003, lb.select("/a").port());
        assertEquals(9001, lb.select("/a").port());
    }

    @Test
    void consistentHashRoutesSameKeyDeterministically() {
        LoadBalancer lb = new ConsistentHashLoadBalancer(THREE_NODES);

        UpstreamNode first = lb.select("/api/v1/users/42");
        for (int i = 0; i < 20; i++) {
            assertEquals(first, lb.select("/api/v1/users/42"));
        }
    }

    @Test
    void consistentHashDistributesKeysAcrossAllBackends() {
        LoadBalancer lb = new ConsistentHashLoadBalancer(THREE_NODES);
        Map<UpstreamNode, Integer> counts = new HashMap<>();

        int totalKeys = 300;
        for (int i = 0; i < totalKeys; i++) {
            UpstreamNode chosen = lb.select("/resource/" + i);
            counts.merge(chosen, 1, Integer::sum);
        }

        assertEquals(3, counts.size());
        for (UpstreamNode node : THREE_NODES) {
            int hits = counts.getOrDefault(node, 0);
            assertTrue(hits >= 60, "Expected balanced traffic for " + node + ", got " + hits);
        }
    }

    @Test
    void rejectsEmptyUpstreamList() {
        List<UpstreamNode> empty = List.of();
        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> new ConsistentHashLoadBalancer(empty));

        assertTrue(ex.getMessage().contains("At least one upstream node"));
    }
}
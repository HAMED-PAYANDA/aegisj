package io.aegisj.routing;

import java.util.List;

public interface LoadBalancer {
    UpstreamNode select(String routingKey);

    List<UpstreamNode> nodes();
}
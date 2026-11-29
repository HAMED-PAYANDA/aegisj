package io.aegisj.waf;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;

import io.aegisj.http.HttpRequest;

class WafEngineTest {
    private static final String HTTP_1_1 = "HTTP/1.1";
    private final WafEngine waf = new WafEngine();

    @Test
    void allowsLegitimateApiTraffic() {
        HttpRequest req = new HttpRequest(
                "GET",
                "/api/v1/orders?page=2&sort=asc",
                HTTP_1_1,
                Map.of("host", "localhost:8080", "user-agent", "curl/8.7"),
                new byte[0]
        );

        WafDecision decision = waf.inspect(req);
        assertFalse(decision.blocked());
    }

    @Test
    void blocksDoubleEncodedPathTraversal() {
        HttpRequest req = new HttpRequest(
                "GET",
                "/static/%252e%252e%252fetc/passwd",
                HTTP_1_1,
                Map.of("host", "localhost:8080"),
                new byte[0]
        );

        WafDecision decision = waf.inspect(req);
        assertTrue(decision.blocked());
        assertEquals("WAF-001", decision.ruleId());
    }

    @Test
    void blocksSqlInjectionInQueryString() {
        HttpRequest req = new HttpRequest(
                "GET",
                "/users?id=1%20UNION%20SELECT%20password%20FROM%20accounts",
                HTTP_1_1,
                Map.of("host", "localhost:8080"),
                new byte[0]
        );

        WafDecision decision = waf.inspect(req);
        assertTrue(decision.blocked());
        assertEquals("WAF-002", decision.ruleId());
    }

    @Test
    void blocksXssPayloadInRequestBody() {
        byte[] payload = "{\"bio\":\"<script>alert(1)</script>\"}".getBytes(StandardCharsets.UTF_8);
        HttpRequest req = new HttpRequest(
                "POST",
                "/profile",
                HTTP_1_1,
                Map.of("host", "localhost:8080"),
                payload
        );

        WafDecision decision = waf.inspect(req);
        assertTrue(decision.blocked());
        assertEquals("WAF-003", decision.ruleId());
    }

    @Test
    void blocksMaliciousHeaderPayload() {
        HttpRequest req = new HttpRequest(
                "GET",
                "/home",
                HTTP_1_1,
                Map.of("host", "localhost:8080", "user-agent", "Mozilla ' OR 1=1--"),
                new byte[0]
        );

        WafDecision decision = waf.inspect(req);
        assertTrue(decision.blocked());
        assertEquals("WAF-002", decision.ruleId());
    }
}
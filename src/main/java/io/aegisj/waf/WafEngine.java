package io.aegisj.waf;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Pattern;

import io.aegisj.http.HttpRequest;

public final class WafEngine {
    private static final int MAX_DECODE_PASSES = 3;
    private static final List<String> INSPECTED_HEADERS = List.of("user-agent", "referer", "cookie");

    private record WafRule(String id, String reason, Pattern pattern) {
    }

    private static final List<WafRule> DEFAULT_RULES = List.of(
            new WafRule(
                    "WAF-001",
                    "Path traversal attempt",
                    Pattern.compile("(?i)(?:\\.\\./|/etc/passwd|/proc/self|win\\.ini)")
            ),
            new WafRule(
                    "WAF-002",
                    "SQL injection signature",
                    Pattern.compile("(?i)(?:union\\s{1,10}select|or\\s{1,10}1=1|drop\\s{1,10}table|insert\\s{1,10}into|sleep\\s{0,5}\\(|'--|;\\s{0,5}--)")
            ),
            new WafRule(
                    "WAF-003",
                    "Cross-site scripting (XSS) payload",
                    Pattern.compile("(?i)(?:<script\\b|javascript:|onerror\\s{0,5}=|onload\\s{0,5}=|<iframe\\b)")
            )
    );

    public WafDecision inspect(HttpRequest request) {
        WafDecision targetCheck = evaluateValue(canonicalize(request.target()));
        if (targetCheck.blocked()) {
            return targetCheck;
        }

        for (String headerName : INSPECTED_HEADERS) {
            String value = request.headers().get(headerName);
            if (value != null && !value.isEmpty()) {
                WafDecision headerCheck = evaluateValue(canonicalize(value));
                if (headerCheck.blocked()) {
                    return headerCheck;
                }
            }
        }

        byte[] body = request.body();
        if (body.length > 0) {
            String bodyText = new String(body, StandardCharsets.UTF_8);
            WafDecision bodyCheck = evaluateValue(canonicalize(bodyText));
            if (bodyCheck.blocked()) {
                return bodyCheck;
            }
        }

        return WafDecision.allow();
    }

    static String canonicalize(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        String current = raw;
        for (int i = 0; i < MAX_DECODE_PASSES; i++) {
            String decoded = decodeOnce(current);
            if (decoded.equals(current)) {
                break;
            }
            current = decoded;
        }
        return current.replace('\\', '/').replace("\0", "");
    }

    private static String decodeOnce(String value) {
        try {
            return URLDecoder.decode(value, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException _) {
            return value;
        }
    }

    private static WafDecision evaluateValue(String normalized) {
        for (WafRule rule : DEFAULT_RULES) {
            if (rule.pattern().matcher(normalized).find()) {
                return WafDecision.block(rule.id(), rule.reason());
            }
        }
        return WafDecision.allow();
    }
}
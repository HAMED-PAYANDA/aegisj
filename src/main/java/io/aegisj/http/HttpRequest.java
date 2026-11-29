package io.aegisj.http;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

public record HttpRequest(
        String method,
        String target,
        String version,
        Map<String, String> headers,
        byte[] body
) {
    public HttpRequest {
        headers = Collections.unmodifiableMap(new LinkedHashMap<>(headers));
        body = (body == null) ? new byte[0] : body.clone();
    }

    @Override
    public byte[] body() {
        return body.clone();
    }

    public byte[] toWireBytes(String upstreamHostHeader) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        StringBuilder sb = new StringBuilder();
        sb.append(method).append(' ').append(target).append(' ').append(version).append("\r\n");

        for (Map.Entry<String, String> entry : headers.entrySet()) {
            String key = entry.getKey();
            if ("host".equals(key) || "connection".equals(key)) {
                continue;
            }
            sb.append(key).append(": ").append(entry.getValue()).append("\r\n");
        }

        sb.append("host: ").append(upstreamHostHeader).append("\r\n");
        sb.append("connection: close\r\n");
        sb.append("x-forwarded-by: AegisJ\r\n");
        sb.append("\r\n");

        try {
            out.write(sb.toString().getBytes(StandardCharsets.ISO_8859_1));
            if (body.length > 0) {
                out.write(body);
            }
        } catch (IOException e) {
            throw new IllegalStateException("Unexpected stream error", e);
        }
        return out.toByteArray();
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        return o instanceof HttpRequest(
                var otherMethod,
                var otherTarget,
                var otherVersion,
                var otherHeaders,
                var otherBody)
                && Objects.equals(method, otherMethod)
                && Objects.equals(target, otherTarget)
                && Objects.equals(version, otherVersion)
                && Objects.equals(headers, otherHeaders)
                && Arrays.equals(body, otherBody);
    }

    @Override
    public int hashCode() {
        int result = Objects.hash(method, target, version, headers);
        return 31 * result + Arrays.hashCode(body);
    }

    @Override
    public String toString() {
        return "HttpRequest[method=%s, target=%s, version=%s, headers=%s, bodyBytes=%d]"
                .formatted(method, target, version, headers, body.length);
    }
}
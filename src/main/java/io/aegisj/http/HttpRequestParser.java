package io.aegisj.http;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

public final class HttpRequestParser {
    private static final int MAX_LINE_BYTES = 8_192;
    private static final int MAX_HEADERS = 100;
    private static final int MAX_BODY_BYTES = 1_048_576; // 1 MiB

    private HttpRequestParser() {
    }

    public static HttpRequest parse(InputStream in) throws IOException {
        String requestLine = readLine(in, MAX_LINE_BYTES);
        if (requestLine == null || requestLine.isBlank()) {
            throw new IllegalArgumentException("Empty HTTP request");
        }

        String[] parts = requestLine.split(" ");
        if (parts.length != 3 || !parts[2].startsWith("HTTP/")) {
            throw new IllegalArgumentException("Malformed request line: " + requestLine);
        }

        Map<String, String> headers = new LinkedHashMap<>();
        String line;
        while ((line = readLine(in, MAX_LINE_BYTES)) != null && !line.isEmpty()) {
            if (headers.size() >= MAX_HEADERS) {
                throw new IllegalArgumentException("Too many HTTP headers");
            }
            int colon = line.indexOf(':');
            if (colon <= 0) {
                throw new IllegalArgumentException("Malformed header: " + line);
            }
            String name = line.substring(0, colon).trim().toLowerCase(Locale.ROOT);
            String value = line.substring(colon + 1).trim();
            headers.put(name, value);
        }

        byte[] body = new byte[0];
        if (headers.containsKey("content-length")) {
            int contentLength = parseContentLength(headers.get("content-length"));
            body = in.readNBytes(contentLength);
            if (body.length < contentLength) {
                throw new IOException("Unexpected EOF while reading request body");
            }
        }

        return new HttpRequest(parts[0], parts[1], parts[2], headers, body);
    }

    private static int parseContentLength(String raw) {
        try {
            int length = Integer.parseInt(raw);
            if (length < 0 || length > MAX_BODY_BYTES) {
                throw new IllegalArgumentException("Invalid Content-Length: " + length);
            }
            return length;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Non-numeric Content-Length: " + raw, e);
        }
    }

    private static String readLine(InputStream in, int maxBytes) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        int b;
        boolean sawByte = false;
        while ((b = in.read()) != -1) {
            sawByte = true;
            if (b == '\n') {
                break;
            }
            if (b != '\r') {
                if (buffer.size() >= maxBytes) {
                    throw new IllegalArgumentException("HTTP line exceeds max length");
                }
                buffer.write(b);
            }
        }
        return sawByte ? buffer.toString(StandardCharsets.ISO_8859_1) : null;
    }
}
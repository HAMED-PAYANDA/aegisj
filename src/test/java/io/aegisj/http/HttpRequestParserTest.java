package io.aegisj.http;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;

class HttpRequestParserTest {

    @Test
    void parsesValidGetRequest() throws IOException {
        String raw = "GET /api/status HTTP/1.1\r\nHost: localhost:8080\r\nUser-Agent: curl/8.0\r\n\r\n";
        HttpRequest req = HttpRequestParser.parse(
                new ByteArrayInputStream(raw.getBytes(StandardCharsets.ISO_8859_1)));

        assertEquals("GET", req.method());
        assertEquals("/api/status", req.target());
        assertEquals("HTTP/1.1", req.version());
        assertEquals("localhost:8080", req.headers().get("host"));
    }

    @Test
    void parsesPostRequestWithBody() throws IOException {
        String raw = "POST /submit HTTP/1.1\r\nHost: localhost\r\nContent-Length: 11\r\n\r\nhello world";
        HttpRequest req = HttpRequestParser.parse(
                new ByteArrayInputStream(raw.getBytes(StandardCharsets.ISO_8859_1)));

        assertEquals("POST", req.method());
        assertEquals("hello world", new String(req.body(), StandardCharsets.UTF_8));
    }

    @Test
    void rejectsMalformedRequestLine() {
        String raw = "INVALID_LINE\r\n\r\n";
        ByteArrayInputStream input = new ByteArrayInputStream(
                raw.getBytes(StandardCharsets.ISO_8859_1));

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> HttpRequestParser.parse(input));

        assertTrue(ex.getMessage().contains("Malformed request line"));
    }
}
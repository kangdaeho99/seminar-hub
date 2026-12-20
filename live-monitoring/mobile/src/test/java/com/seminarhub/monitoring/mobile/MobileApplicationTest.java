package com.seminarhub.monitoring.mobile;

import static java.net.http.HttpResponse.BodyHandlers.ofLines;
import static java.net.http.HttpResponse.BodyHandlers.ofString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import com.seminarhub.monitoring.MonitoringApplication;
import com.seminarhub.monitoring.protocol.MonitoringMessage;
import com.seminarhub.monitoring.protocol.ViewerSignal;
import java.io.DataOutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.time.Duration;
import java.util.Iterator;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
@Timeout(25)
class MobileApplicationTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static MonitoringApplication netty;

    @LocalServerPort
    private int port;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();

    @DynamicPropertySource
    static void tcpPort(DynamicPropertyRegistry properties) throws InterruptedException {
        netty = MonitoringApplication.start(0);
        properties.add("monitoring.tcp.port", netty::port);
    }

    @AfterAll
    static void stopServer() {
        if (netty != null) {
            netty.close();
        }
    }

    @AfterEach
    void stopClient() {
        http.shutdownNow();
    }

    @Test
    void sharesOneSubscriptionAcrossSeminarsAndDistinguishesEmptyFromDisconnected() throws Exception {
        try (var first = events(7); var second = events(8)) {
            var seven = first.iterator();
            var eight = second.iterator();
            awaitViewers(seven, 7, 0);
            awaitViewers(eight, 8, 0);
            assertViewers(7, 0);
            assertEquals(1, netty.counts().connections());
            assertEquals(1, netty.counts().frames());

            try (var publisher = new Socket()) {
                publisher.connect(new InetSocketAddress("127.0.0.1", netty.port()), 2_000);
                var out = new DataOutputStream(publisher.getOutputStream());
                report(out, 7, 42);
                report(out, 8, 42);
                report(out, 8, 43);
                awaitViewers(seven, 7, 1);
                awaitViewers(eight, 8, 2);
                assertViewers(7, 1);
                assertViewers(8, 2);
                assertViewers(9, 0);
                try (var additional = events(7)) {
                    var sameSeminar = additional.iterator();
                    awaitViewers(sameSeminar, 7, 1);
                    report(out, 7, 42);
                    report(out, 7, 43);
                    awaitViewers(seven, 7, 2);
                    awaitViewers(sameSeminar, 7, 2);
                    assertViewers(7, 2);
                }
                assertEquals(6, netty.counts().frames()); // One subscription and five signals.
            }

            netty.close();
            awaitViewers(seven, 7, null);
            assertViewers(7, null);
        }
    }

    @Test
    void rejectsNonPositiveSeminarIds() throws Exception {
        assertEquals(400, http.send(request(0, "viewers"), ofString()).statusCode());
        assertEquals(400, http.send(request(-1, "events"), ofString()).statusCode());
    }

    private HttpRequest request(long seminarId, String resource) {
        var uri = URI.create("http://127.0.0.1:" + port + "/api/seminars/" + seminarId + "/" + resource);
        return HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(5)).build();
    }

    private Stream<String> events(long seminarId) throws Exception {
        var response = http.send(request(seminarId, "events"), ofLines());
        assertEquals(200, response.statusCode());
        assertTrue(response.headers().firstValue("Content-Type").orElse("").startsWith("text/event-stream"));
        return response.body();
    }

    private void assertViewers(long seminarId, Integer count) throws Exception {
        var response = http.send(request(seminarId, "viewers"), ofString());
        assertEquals(count == null ? 503 : 200, response.statusCode());
        assertEquals(expected(seminarId, count), JSON.readTree(response.body()));
    }

    private static void awaitViewers(Iterator<String> lines, long seminarId, Integer count) {
        var expected = expected(seminarId, count);
        assertTimeoutPreemptively(Duration.ofSeconds(5), () -> {
            String event = "";
            String data = "";
            while (lines.hasNext()) {
                String line = lines.next();
                if (line.startsWith("event:")) {
                    event = line.substring(6).strip();
                } else if (line.startsWith("data:")) {
                    data = line.substring(5).strip();
                } else if (line.isEmpty()) {
                    if ("viewers".equals(event)) {
                        var actual = JSON.readTree(data);
                        assertEquals(seminarId, actual.path("seminarId").asLong());
                        if (expected.equals(actual)) {
                            return;
                        }
                    }
                    event = "";
                    data = "";
                }
            }
            fail("SSE closed before " + expected);
        }, () -> "Waiting for viewers event " + expected);
    }

    private static JsonNode expected(long seminarId, Integer count) {
        return JSON.readTree("""
            {"seminarId":%d,"available":%s,"viewerCount":%s}
            """.formatted(seminarId, count != null, count));
    }

    private static void report(DataOutputStream out, long seminarId, long memberId) throws Exception {
        var message = MonitoringMessage.newBuilder()
            .setSignal(ViewerSignal.newBuilder().setSeminarId(seminarId).setMemberId(memberId)).build();
        out.writeInt(message.getSerializedSize());
        message.writeTo(out);
    }
}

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
import io.netty.channel.Channel;
import java.io.DataOutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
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

    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();
    private static final MonitoringApplication MONITORING_APPLICATION = new MonitoringApplication();
    private static int tcpServerPort;

    @LocalServerPort
    private int port;
    private final HttpClient httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();

    @DynamicPropertySource
    static void tcpPort(DynamicPropertyRegistry dynamicPropertyRegistry) throws InterruptedException {
        Channel channelServer = MONITORING_APPLICATION.bind(0);
        tcpServerPort = ((InetSocketAddress) channelServer.localAddress()).getPort();
        dynamicPropertyRegistry.add("monitoring.tcp.port", () -> tcpServerPort);
    }

    @AfterAll
    static void stopServer() {
        MONITORING_APPLICATION.close();
    }

    @AfterEach
    void stopClient() {
        httpClient.shutdownNow();
    }

    @Test
    void streamsCountsBySeminarAndDistinguishesEmptyFromDisconnected() throws Exception {
        try (Stream<String> streamFirst = events(7); Stream<String> streamSecond = events(8)) {
            Iterator<String> iteratorSeminar7 = streamFirst.iterator();
            Iterator<String> iteratorSeminar8 = streamSecond.iterator();
            awaitViewers(iteratorSeminar7, 7, 0);
            awaitViewers(iteratorSeminar8, 8, 0);
            assertViewers(7, 0);

            try (Socket socketPublisher = new Socket()) {
                socketPublisher.connect(new InetSocketAddress("127.0.0.1", tcpServerPort), 2_000);
                DataOutputStream dataOutputStream = new DataOutputStream(socketPublisher.getOutputStream());
                report(dataOutputStream, 7, 42);
                report(dataOutputStream, 8, 42);
                report(dataOutputStream, 8, 43);
                awaitViewers(iteratorSeminar7, 7, 1);
                awaitViewers(iteratorSeminar8, 8, 2);
                assertViewers(7, 1);
                assertViewers(8, 2);
                assertViewers(9, 0);
                try (Stream<String> streamAdditional = events(7)) {
                    Iterator<String> iteratorSameSeminar = streamAdditional.iterator();
                    awaitViewers(iteratorSameSeminar, 7, 1);
                    report(dataOutputStream, 7, 42);
                    report(dataOutputStream, 7, 43);
                    awaitViewers(iteratorSeminar7, 7, 2);
                    awaitViewers(iteratorSameSeminar, 7, 2);
                    assertViewers(7, 2);

                    MONITORING_APPLICATION.close();
                    awaitViewers(iteratorSeminar7, 7, null);
                    awaitViewers(iteratorSameSeminar, 7, null);
                    awaitViewers(iteratorSeminar8, 8, null);
                    assertViewers(7, null);
                }
            }
        }
    }

    @Test
    void rejectsNonPositiveSeminarIds() throws Exception {
        assertEquals(400, httpClient.send(request(0, "viewers"), ofString()).statusCode());
        assertEquals(400, httpClient.send(request(-1, "events"), ofString()).statusCode());
    }

    private HttpRequest request(long seminarId, String resource) {
        URI uri = URI.create("http://127.0.0.1:" + port + "/api/seminars/" + seminarId + "/" + resource);
        return HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(5)).build();
    }

    private Stream<String> events(long seminarId) throws Exception {
        HttpResponse<Stream<String>> httpResponse = httpClient.send(request(seminarId, "events"), ofLines());
        assertEquals(200, httpResponse.statusCode());
        assertTrue(httpResponse.headers().firstValue("Content-Type").orElse("").startsWith("text/event-stream"));
        return httpResponse.body();
    }

    private void assertViewers(long seminarId, Integer count) throws Exception {
        HttpResponse<String> httpResponse = httpClient.send(request(seminarId, "viewers"), ofString());
        assertEquals(count == null ? 503 : 200, httpResponse.statusCode());
        assertEquals(expected(seminarId, count), JSON_MAPPER.readTree(httpResponse.body()));
    }

    private static void awaitViewers(Iterator<String> iteratorLines, long seminarId, Integer count) {
        JsonNode jsonNodeExpected = expected(seminarId, count);
        assertTimeoutPreemptively(Duration.ofSeconds(5), () -> {
            String event = "";
            String data = "";
            while (iteratorLines.hasNext()) {
                String line = iteratorLines.next();
                if (line.startsWith("event:")) {
                    event = line.substring(6).strip();
                } else if (line.startsWith("data:")) {
                    data = line.substring(5).strip();
                } else if (line.isEmpty()) {
                    if ("viewers".equals(event)) {
                        JsonNode jsonNodeActual = JSON_MAPPER.readTree(data);
                        assertEquals(seminarId, jsonNodeActual.path("seminarId").asLong());
                        if (jsonNodeExpected.equals(jsonNodeActual)) {
                            return;
                        }
                    }
                    event = "";
                    data = "";
                }
            }
            fail("SSE closed before " + jsonNodeExpected);
        }, () -> "Waiting for viewers event " + jsonNodeExpected);
    }

    private static JsonNode expected(long seminarId, Integer count) {
        return JSON_MAPPER.readTree("""
            {"seminarId":%d,"available":%s,"viewerCount":%s}
            """.formatted(seminarId, count != null, count));
    }

    private static void report(DataOutputStream dataOutputStream, long seminarId, long memberId) throws Exception {
        MonitoringMessage monitoringMessage = MonitoringMessage.newBuilder()
            .setViewerSignal(ViewerSignal.newBuilder().setSeminarId(seminarId).setMemberId(memberId)).build();
        dataOutputStream.writeInt(monitoringMessage.getSerializedSize());
        monitoringMessage.writeTo(dataOutputStream);
    }
}

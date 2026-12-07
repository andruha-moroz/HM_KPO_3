package vb;

import com.google.gson.*;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.net.*;
import java.net.http.*;
import java.time.Duration;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class SubmissionFlowTest {
    @TempDir Path data;
    HttpServer store, analyze, gateway;
    HttpClient client = Remote.client();
    String base(HttpServer server) { return "http://127.0.0.1:" + server.getAddress().getPort(); }

    @BeforeEach void start() throws Exception {
        store = StoreApp.start(0, data.resolve("store"));
        analyze = AnalyzeApp.start(0, data.resolve("analysis"), base(store));
        gateway = GatewayApp.start(0, data.resolve("gateway"), base(store), base(analyze));
    }
    @AfterEach void stop() {
        for (var server : new HttpServer[]{gateway, analyze, store}) if (server != null) server.stop(0);
    }
    HttpResponse<byte[]> request(String path, byte[] zip) throws Exception {
        var builder = HttpRequest.newBuilder(URI.create(base(gateway) + path)).timeout(Duration.ofSeconds(12));
        if (zip == null) builder.GET();
        else builder.header("Content-Type","application/zip").POST(HttpRequest.BodyPublishers.ofByteArray(zip));
        return client.send(builder.build(), HttpResponse.BodyHandlers.ofByteArray());
    }
    JsonObject body(HttpResponse<byte[]> response) {
        return JsonParser.parseString(new String(response.body(), StandardCharsets.UTF_8)).getAsJsonObject();
    }
    byte[] example(String name) throws Exception {
        return Files.readAllBytes(Path.of("../examples", name + ".zip"));
    }
    HttpResponse<byte[]> submit(byte[] data) throws Exception { return request("/submissions?student=Anna&assignment=hw3", data); }

    @Test void archivesReportsAndSummarySurviveRestart() throws Exception {
        byte[] source = example("passed");
        var response = submit(source);
        assertEquals(201, response.statusCode());
        var report = body(response);
        assertTrue(report.get("success").getAsBoolean());
        String id = report.getAsJsonObject("submission").get("id").getAsString();
        assertEquals("FAILED", body(submit(example("readme-only"))).get("status").getAsString());
        int port = analyze.getAddress().getPort();
        analyze.stop(0);
        analyze = AnalyzeApp.start(port, data.resolve("analysis"), base(store));
        assertEquals(report, body(request("/reports/" + id, null)));
        assertArrayEquals(source, request("/artifacts/" + id, null).body());
        var summary = body(request("/assignments/hw3/reports", null));
        assertEquals(2, summary.get("total").getAsInt());
        assertEquals(1, summary.get("passed").getAsInt());
        assertEquals(1, summary.get("failed").getAsInt());
        assertEquals(0, body(request("/assignments/else/reports", null)).get("total").getAsInt());
    }

    @Test void retriesSavedSubmissionAfterOutage() throws Exception {
        int port = analyze.getAddress().getPort();
        analyze.stop(0);
        analyze = null;
        var failure = submit(example("passed"));
        assertEquals(503, failure.statusCode());
        var problem = body(failure);
        assertTrue(problem.get("error").getAsString().contains("Analyze"));
        String retry = problem.get("retry").getAsString();
        analyze = AnalyzeApp.start(port, data.resolve("analysis"), base(store));
        assertEquals(1, body(request("/assignments/hw3/reports", null)).getAsJsonArray("pending").size());
        var report = body(request(retry, new byte[0]));
        assertTrue(report.get("success").getAsBoolean());
        assertEquals(report, body(request(retry, new byte[0])));
        var summary = body(request("/assignments/hw3/reports", null));
        assertEquals(1, summary.get("total").getAsInt());
        assertEquals(0, summary.getAsJsonArray("pending").size());
    }

    @Test void storeFailureIsVisibleAndDoesNotRegisterSubmission() throws Exception {
        store.stop(0);
        store = null;
        var result = submit(example("passed"));
        assertEquals(503,result.statusCode());
        assertTrue(body(result).get("error").getAsString().contains("Store"));
        assertEquals(0, body(request("/assignments/hw3/reports",null)).get("total").getAsInt());
    }

    @Test void rejectsBadRequestsAndReportsBrokenZip() throws Exception {
        assertEquals(400, submit(new byte[0]).statusCode());
        assertEquals(413, submit(new byte[Api.MAX_FILE + 1]).statusCode());
        assertEquals(400, request("/submissions?assignment=hw3",example("passed")).statusCode());
        assertEquals(405, request("/submissions",null).statusCode());
        assertEquals(400, request("/reports/bad",null).statusCode());
        assertEquals(404, request("/reports/" + UUID.randomUUID(),null).statusCode());
        var broken = body(submit(new byte[]{1,2,3}));
        assertFalse(broken.get("success").getAsBoolean());
        assertEquals("ZIP", broken.getAsJsonArray("checks").get(0).getAsJsonObject().get("name").getAsString());
    }
    @Test void servesStudentAndTeacherInterface() throws Exception {
        assertTrue(new String(request("/",null).body(), StandardCharsets.UTF_8).contains("Ведомость"));
        assertEquals(200,request("/app.js",null).statusCode());
        assertEquals(200,request("/style.css",null).statusCode());
        assertEquals("UP",body(request("/health",null)).get("status").getAsString());
    }
}

package vb;

import com.sun.net.httpserver.*;
import vb.Models.Submission;
import java.io.IOException;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;

public final class GatewayApp {
    private final FilesDb submissions;
    private final Remote store;
    private final Remote analyze;

    private GatewayApp(FilesDb submissions, Remote store, Remote analyze) {
        this.submissions = submissions;
        this.store = store;
        this.analyze = analyze;
    }
    public static HttpServer start(int port, Path dir, String storeUrl, String analyzeUrl) throws IOException {
        var container = new ServiceContainer();
        var metadata = new FilesDb(dir);
        container.register(FilesDb.class, () -> metadata);
        container.register(java.net.http.HttpClient.class, Remote::client);
        container.register(GatewayApp.class, () -> new GatewayApp(container.resolve(FilesDb.class),
                new Remote(container.resolve(java.net.http.HttpClient.class), storeUrl, "Store"),
                new Remote(container.resolve(java.net.http.HttpClient.class), analyzeUrl, "Analyze")));
        return Api.serve(port, container.resolve(GatewayApp.class)::route);
    }
    private void route(HttpExchange x) throws IOException {
        String path = x.getRequestURI().getPath();
        if (path.equals("/") || path.equals("/app.js") || path.equals("/style.css")) {
            Api.method(x, "GET");
            String file = path.equals("/") ? "/index.html" : path;
            String type = path.equals("/") ? "text/html" : path.endsWith(".js") ? "text/javascript" : "text/css";
            try (var resource = GatewayApp.class.getResourceAsStream("/web" + file)) {
                Api.send(x, 200, type + "; charset=utf-8", Objects.requireNonNull(resource).readAllBytes());
            }
            return;
        }
        if (path.equals("/submissions")) {
            Api.method(x, "POST");
            upload(x);
            return;
        }
        String[] parts = path.split("/");
        if (parts.length == 4 && parts[1].equals("submissions") && parts[3].equals("retry")) {
            Api.method(x, "POST");
            String id = Api.id(parts[2]);
            analyze(x, id, submissions.get(id), 200);
        } else if (parts.length == 3 && parts[1].equals("artifacts")) {
            Api.method(x, "GET");
            Api.send(x, 200, "application/zip", store.request("GET", "/artifacts/" + Api.id(parts[2]), null));
        } else if (parts.length == 3 && parts[1].equals("reports")) {
            Api.method(x, "GET");
            Api.send(x, 200, "application/json", analyze.request("GET", "/reports/" + Api.id(parts[2]), null));
        } else if (parts.length == 4 && parts[1].equals("assignments") && parts[3].equals("reports")) {
            Api.method(x, "GET");
            assignment(parts[2]);
            summary(x, parts[2], path);
        } else throw Api.missing();
    }

    private void summary(HttpExchange x, String assignment, String path) throws IOException {
        var summary = com.google.gson.JsonParser.parseString(new String(analyze.request("GET", path, null),
                StandardCharsets.UTF_8)).getAsJsonObject();
        var completed = new HashSet<String>();
        for (var entry : summary.getAsJsonArray("reports")) {
            completed.add(entry.getAsJsonObject().getAsJsonObject("submission").get("id").getAsString());
        }
        var pending = new ArrayList<Submission>();
        for (String id : submissions.ids()) {
            if (completed.contains(id)) continue;
            var submission = Api.JSON.fromJson(new String(submissions.get(id), StandardCharsets.UTF_8), Submission.class);
            if (assignment.equals(submission.assignment())) pending.add(submission);
        }
        summary.add("pending", Api.JSON.toJsonTree(pending));
        summary.addProperty("total", completed.size() + pending.size());
        Api.json(x, 200, summary);
    }

    private void upload(HttpExchange x) throws IOException {
        String contentType = x.getRequestHeaders().getFirst("Content-Type");
        if (!"application/zip".equalsIgnoreCase(contentType))
            throw new Api.Problem(415, "Передайте ZIP с Content-Type: application/zip");
        var fields = Api.query(x.getRequestURI());
        String student = fields.getOrDefault("student", "").strip();
        if (student.isEmpty() || student.length() > 100) throw new Api.Problem(400, "Имя студента: от 1 до 100 символов");
        String assignment = assignment(fields.getOrDefault("assignment", ""));
        byte[] file = Api.read(x.getRequestBody(), Api.MAX_FILE);
        if (file.length == 0) throw new Api.Problem(400, "Файл пуст");
        String id = UUID.randomUUID().toString();
        byte[] metadata = Api.JSON.toJson(new Submission(id, student, assignment, Instant.now().toString()))
                .getBytes(StandardCharsets.UTF_8);
        store.request("PUT", "/artifacts/" + id, file);
        submissions.put(id, metadata);
        analyze(x, id, metadata, 201);
    }

    private void analyze(HttpExchange x, String id, byte[] metadata, int status) throws IOException {
        byte[] report;
        try { report = analyze.request("PUT", "/reports/" + id, metadata); }
        catch (Api.Problem e) {
            Api.json(x, e.status, Map.of("error", e.getMessage(), "submissionId", id, "retry", "/submissions/" + id + "/retry"));
            return;
        }
        Api.send(x, status, "application/json", report);
    }

    private static String assignment(String id) {
        if (!id.matches("[A-Za-z0-9_-]{1,64}")) throw new Api.Problem(400, "Код задания: 1–64 символа A–Z, a–z, 0–9, _ или -");
        return id;
    }
    public static void main(String[] args) throws IOException {
        start(Api.port(8080), Path.of(Api.env("DATA_DIR","data/gateway")), Api.env("STORE_URL","http://localhost:8081"),
                Api.env("ANALYZE_URL","http://localhost:8082"));
    }
}

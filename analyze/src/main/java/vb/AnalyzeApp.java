package vb;

import com.sun.net.httpserver.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import vb.Models.*;

public final class AnalyzeApp {
    public static HttpServer start(int port, Path dir, String storeUrl) throws IOException {
        var reports = new FilesDb(dir);
        var store = new Remote(Remote.client(), storeUrl, "Store");
        var inspector = new ProjectInspector();
        return Api.serve(port, x -> {
            String[] path = x.getRequestURI().getPath().split("/");
            if (path.length == 3 && path[1].equals("reports")) {
                String id = Api.id(path[2]);
                if (x.getRequestMethod().equals("GET")) {
                    Api.send(x, 200, "application/json", reports.get(id));
                    return;
                }
                Api.method(x, "PUT");
                if (!reports.contains(id)) {
                    Submission submission;
                    try {
                        submission = Api.JSON.fromJson(new String(Api.read(x.getRequestBody(), 4096), StandardCharsets.UTF_8), Submission.class);
                    } catch (com.google.gson.JsonParseException e) { throw new Api.Problem(400, "Неверный JSON"); }
                    if (submission == null || !id.equals(submission.id()) || submission.assignment() == null ||
                            submission.student() == null || submission.submittedAt() == null)
                        throw new Api.Problem(400, "Некорректная сдача");
                    var result = inspector.inspect(submission, store.request("GET", "/artifacts/" + id, null));
                    reports.put(id, Api.JSON.toJson(result).getBytes(StandardCharsets.UTF_8));
                }
                Api.send(x, 200, "application/json", reports.get(id));
            } else if (path.length == 4 && path[1].equals("assignments") && path[3].equals("reports")) {
                Api.method(x, "GET");
                var list = new ArrayList<Report>();
                for (String id : reports.ids()) {
                    var r = Api.JSON.fromJson(new String(reports.get(id), StandardCharsets.UTF_8), Report.class);
                    if (path[2].equals(r.submission().assignment())) list.add(r);
                }
                list.sort(java.util.Comparator.comparing(r -> r.submission().submittedAt()));
                long passed = list.stream().filter(Report::success).count();
                Api.json(x, 200, java.util.Map.of("assignment", path[2], "total", list.size(), "passed", passed,
                        "failed", list.size() - passed, "reports", list));
            } else throw Api.missing();
        });
    }
    public static void main(String[] args) throws IOException {
        start(Api.port(8082), Path.of(Api.env("DATA_DIR", "data/analyze")), Api.env("STORE_URL","http://localhost:8081"));
    }
}

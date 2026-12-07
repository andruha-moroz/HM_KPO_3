package vb;

import com.google.gson.Gson;
import com.sun.net.httpserver.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

public final class Api {
    public static final Gson JSON = new Gson();
    public static final int MAX_FILE = 5 * 1024 * 1024;
    private Api() {}

    public static final class Problem extends RuntimeException {
        public final int status;
        public Problem(int status, String message) { super(message); this.status = status; }
    }

    public interface Route { void handle(HttpExchange exchange) throws IOException; }

    public static HttpServer serve(int port, Route route) throws IOException {
        var server = HttpServer.create(new InetSocketAddress(port), 32);
        var pool = new ThreadPoolExecutor(4, 8, 30, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(32), new ThreadPoolExecutor.CallerRunsPolicy());
        pool.allowCoreThreadTimeOut(true);
        server.setExecutor(pool);
        server.createContext("/", exchange -> {
            try {
                if (exchange.getRequestURI().getPath().equals("/health") && exchange.getRequestMethod().equals("GET"))
                    json(exchange, 200, Map.of("status", "UP"));
                else route.handle(exchange);
            } catch (Problem e) {
                json(exchange, e.status, Map.of("error", e.getMessage()));
            } catch (Exception e) {
                System.err.println("Request failed: " + e);
                json(exchange, 500, Map.of("error", "Внутренняя ошибка сервиса"));
            } finally { exchange.close(); }
        });
        server.start();
        return server;
    }

    public static byte[] read(InputStream input, int limit) throws IOException {
        try (input) {
            byte[] body = input.readNBytes(limit + 1);
            if (body.length > limit) throw new Problem(413, "Превышен допустимый размер данных");
            return body;
        }
    }

    public static void json(HttpExchange x, int status, Object value) throws IOException {
        send(x, status, "application/json; charset=utf-8", JSON.toJson(value).getBytes(StandardCharsets.UTF_8));
    }

    public static void send(HttpExchange x, int status, String type, byte[] body) throws IOException {
        x.getResponseHeaders().set("Content-Type", type);
        x.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        x.sendResponseHeaders(status, body.length);
        try (var out = x.getResponseBody()) { out.write(body); }
    }

    public static void method(HttpExchange x, String expected) {
        if (!x.getRequestMethod().equals(expected)) {
            x.getResponseHeaders().set("Allow", expected);
            throw new Problem(405, "Ожидается метод " + expected);
        }
    }
    public static String id(String raw) {
        try {
            var id = UUID.fromString(raw).toString();
            if (id.equals(raw)) return id;
        } catch (IllegalArgumentException ignored) {}
        throw new Problem(400, "Некорректный UUID");
    }
    public static Map<String,String> query(URI uri) {
        var values = new HashMap<String,String>();
        if (uri.getRawQuery() != null) {
            for (String part : uri.getRawQuery().split("&")) {
                String[] pair = part.split("=", 2);
                if (pair.length == 2) {
                    try { values.put(pair[0], URLDecoder.decode(pair[1], StandardCharsets.UTF_8)); }
                    catch (IllegalArgumentException e) { throw new Problem(400, "Некорректная кодировка параметра"); }
                }
            }
        }
        return values;
    }
    public static String env(String name, String fallback) { return System.getenv().getOrDefault(name, fallback); }
    public static int port(int fallback) { return Integer.parseInt(env("PORT", Integer.toString(fallback))); }
    public static Problem missing() { return new Problem(404, "Ресурс не найден"); }
}

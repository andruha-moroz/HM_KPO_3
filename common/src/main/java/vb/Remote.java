package vb;

import java.io.IOException;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;

public final class Remote {
    private final HttpClient client;
    private final String base;
    private final String service;

    public Remote(HttpClient client, String base, String service) {
        this.client = client;
        this.base = base;
        this.service = service;
    }
    public byte[] request(String method, String path, byte[] data) {
        var publisher = data == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofByteArray(data);
        var req = HttpRequest.newBuilder(URI.create(base + path)).timeout(Duration.ofSeconds(8))
                .method(method, publisher).build();
        try {
            var response = client.send(req, HttpResponse.BodyHandlers.ofByteArray());
            int status = response.statusCode();
            if (status == 404) throw Api.missing();
            if (status < 200 || status >= 300) throw new Api.Problem(status >= 500 ? 503 : status, service + ": HTTP " + status);
            return response.body();
        } catch (HttpTimeoutException e) {
            throw new Api.Problem(504, service + ": истекло время ожидания");
        } catch (IOException e) {
            throw new Api.Problem(503, service + " недоступен");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new Api.Problem(503, service + ": запрос прерван");
        }
    }
    public static HttpClient client() {
        return HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    }
}

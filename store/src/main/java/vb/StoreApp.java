package vb;

import com.sun.net.httpserver.*;
import java.io.IOException;
import java.nio.file.Path;

public final class StoreApp {
    public static HttpServer start(int port, Path dir) throws IOException {
        FilesDb artifacts = new FilesDb(dir);
        return Api.serve(port, x -> {
            String[] path = x.getRequestURI().getPath().split("/");
            if (path.length != 3 || !path[1].equals("artifacts")) throw Api.missing();
            String id = Api.id(path[2]);
            if (x.getRequestMethod().equals("PUT")) {
                artifacts.put(id, Api.read(x.getRequestBody(), Api.MAX_FILE));
                Api.json(x, 201, java.util.Map.of("artifactId", id));
            } else {
                Api.method(x, "GET");
                Api.send(x, 200, "application/zip", artifacts.get(id));
            }
        });
    }
    public static void main(String[] args) throws IOException {
        start(Api.port(8081), Path.of(Api.env("DATA_DIR", "data/store")));
    }
}

package vb;

import java.io.IOException;
import java.nio.file.*;
import java.util.List;

// Каждый экземпляр работает только с каталогом своего сервиса.
public final class FilesDb {
    private final Path directory;

    public FilesDb(Path directory) throws IOException {
        this.directory = Files.createDirectories(directory);
    }
    private Path path(String id) { return directory.resolve(Api.id(id)); }

    public void put(String id, byte[] bytes) throws IOException {
        Path target = path(id);
        Path temporary = Files.createTempFile(directory, ".writing-", ".tmp");
        try {
            Files.write(temporary, bytes);
            Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally { Files.deleteIfExists(temporary); }
    }
    public byte[] get(String id) throws IOException {
        try { return Files.readAllBytes(path(id)); }
        catch (NoSuchFileException e) { throw Api.missing(); }
    }
    public boolean contains(String id) { return Files.isRegularFile(path(id)); }
    public List<String> ids() throws IOException {
        try (var stream = Files.list(directory)) {
            return stream.map(p -> p.getFileName().toString()).filter(n -> !n.startsWith(".")).sorted().toList();
        }
    }
}

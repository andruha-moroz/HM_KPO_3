package vb;

import vb.Models.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.Pattern;
import java.util.zip.*;

public final class ProjectInspector {
    private static final int MAX_ENTRIES = 500;
    private static final int MAX_EXPANDED = 16 * 1024 * 1024;
    private static final Pattern MAIN = Pattern.compile("\\bstatic\\s+void\\s+main\\s*\\(\\s*String\\s*(?:\\[\\s*]|\\.\\.\\.)");
    private static final Set<String> BUILD_FILES = Set.of("build.gradle", "build.gradle.kts", "pom.xml");

    public Report inspect(Submission submission, byte[] bytes) throws IOException {
        var checks = new ArrayList<Check>();
        Path temporary = Files.createTempFile("vyshbuild-", ".zip");
        try {
            Files.write(temporary, bytes);
            try (var zip = new ZipFile(temporary.toFile())) {
                inspectEntries(zip, checks);
            } catch (ZipException | EOFException e) {
                checks.add(new Check("ZIP", false, "Архив повреждён или имеет другой формат"));
            }
        } finally { Files.deleteIfExists(temporary); }
        boolean ok = checks.stream().allMatch(Check::passed);
        return new Report(submission, ok ? "PASSED" : "FAILED", ok, List.copyOf(checks));
    }

    private void inspectEntries(ZipFile zip, List<Check> checks) throws IOException {
        if (zip.size() > MAX_ENTRIES) {
            checks.add(new Check("Лимиты", false, "В архиве более 500 записей"));
            return;
        }
        int remaining = MAX_EXPANDED;
        boolean main = false;
        boolean source = false;
        boolean build = false;
        var entries = zip.entries();
        while (entries.hasMoreElements()) {
            var entry = entries.nextElement();
            if (entry.isDirectory()) continue;
            if (entry.getSize() < 0 || entry.getSize() > remaining) {
                checks.add(new Check("Лимиты", false, "Распакованный проект превышает 16 МиБ"));
                return;
            }
            byte[] data;
            try (var stream = zip.getInputStream(entry)) { data = stream.readNBytes((int)entry.getSize() + 1); }
            var checksum = new CRC32();
            checksum.update(data);
            if (data.length != entry.getSize() || checksum.getValue() != entry.getCrc()) throw new ZipException("CRC");
            remaining -= data.length;
            String name = entry.getName();
            if (data.length == 0) continue;
            build |= BUILD_FILES.contains(name.substring(name.lastIndexOf('/') + 1));
            if (name.endsWith(".java")) {
                source = true;
                main |= MAIN.matcher(new String(data, StandardCharsets.UTF_8)).find();
            }
        }
        checks.add(new Check("ZIP", true, "Прочитано записей: " + zip.size()));
        checks.add(new Check("Система сборки", build, "Ищем непустой build.gradle, build.gradle.kts или pom.xml"));
        checks.add(new Check("Исходники", source, "Ищем непустой файл .java"));
        checks.add(new Check("Точка входа", main, "Ищем сигнатуру static void main(String[] …) или String..."));
    }
}

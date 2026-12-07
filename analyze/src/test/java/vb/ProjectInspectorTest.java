package vb;

import org.junit.jupiter.api.Test;
import vb.Models.Submission;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class ProjectInspectorTest {
    private final ProjectInspector inspector = new ProjectInspector();
    private final Submission submission = new Submission("example", "Ann", "hw3", "2026-01-01T00:00:00Z");

    @Test void rejectsTooManyEntries() throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(bytes)) {
            for (int i = 0; i < 501; i++) {
                zip.putNextEntry(new ZipEntry("empty/" + i));
                zip.closeEntry();
            }
        }
        var result = inspector.inspect(submission, bytes.toByteArray());
        assertFalse(result.success());
        assertEquals("Лимиты", result.checks().get(0).name());
    }

    @Test void rejectsLargeExpandedContentsEvenWhenZipFitsUploadLimit() throws IOException {
        var bytes = new ByteArrayOutputStream();
        byte[] chunk = new byte[64 * 1024];
        try (var zip = new ZipOutputStream(bytes)) {
            zip.putNextEntry(new ZipEntry("source.java"));
            for (int i = 0; i <= 256; i++) zip.write(chunk);
            zip.closeEntry();
        }
        assertTrue(bytes.size() < Api.MAX_FILE);
        var result = inspector.inspect(submission, bytes.toByteArray());
        assertFalse(result.success());
        assertTrue(result.checks().get(0).detail().contains("16 МиБ"));
    }
}

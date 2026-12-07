package vb;
import java.util.List;

public final class Models {
    private Models() {}
    public record Submission(String id, String student, String assignment, String submittedAt) {}
    public record Check(String name, boolean passed, String detail) {}
    public record Report(Submission submission, String status, boolean success, List<Check> checks) {}
}

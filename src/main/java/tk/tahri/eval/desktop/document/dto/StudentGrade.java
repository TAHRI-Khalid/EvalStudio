package tk.tahri.eval.desktop.document.dto;

public record StudentGrade(
        String assessmentId,
        String enrollmentId,
        String matriculation,
        String firstName,
        String lastName,
        Double score,
        long correctedQuestions,
        long totalQuestions,
        int correctedPages,
        int totalPages,
        boolean fullyCorrected
) {
    public String fullName() {
        return ((firstName != null ? firstName : "") + " " + (lastName != null ? lastName : "")).trim();
    }
}

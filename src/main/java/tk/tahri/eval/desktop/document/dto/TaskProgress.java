package tk.tahri.eval.desktop.document.dto;

public record TaskProgress(
        String stageTitle,
        int currentStep,
        int totalSteps,
        double progressRatio,
        String currentDetail,
        long elapsedMillis,
        Long estimatedRemainingMillis,
        int successCount,
        int warningCount
) {
    public int percentage() {
        return Math.clamp(Math.round(progressRatio * 100.0), 0, 100);
    }

    public String formattedElapsed() {
        return formatMillis(elapsedMillis);
    }

    public String formattedEta() {
        if (estimatedRemainingMillis == null || estimatedRemainingMillis <= 0) {
            return "--:--";
        }
        return formatMillis(estimatedRemainingMillis);
    }

    private static String formatMillis(long millis) {
        long seconds = (millis / 1000) % 60;
        long minutes = millis / 60_000;
        return String.format("%02d:%02d", minutes, seconds);
    }
}

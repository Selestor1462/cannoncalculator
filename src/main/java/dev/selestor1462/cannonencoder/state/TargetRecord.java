package dev.selestor1462.cannonencoder.state;

import dev.selestor1462.cannonencoder.calc.ftl.FtlCalculationResult;

public record TargetRecord(
    double destX,
    double destZ,
    CannonMode mode,
    int row,
    int col,
    double distance,
    long timestamp,
    String label,
    FtlCalculationResult ftlSolution
) {
    public TargetRecord(double destX, double destZ, CannonMode mode, int row, int col, double distance, long timestamp) {
        this(destX, destZ, mode, row, col, distance, timestamp, "");
    }

    public static TargetRecord pig(long destX, long destZ, int row, int col, double distance) {
        return new TargetRecord(destX, destZ, CannonMode.PIG_CANNON, row, col, distance, System.currentTimeMillis(), "");
    }

    public TargetRecord(double destX, double destZ, CannonMode mode, int row, int col, double distance, long timestamp, String label) {
        this(destX, destZ, mode, row, col, distance, timestamp, label, null);
    }

    public TargetRecord withLabel(String newLabel) {
        return new TargetRecord(destX, destZ, mode, row, col, distance, timestamp,
            newLabel != null ? newLabel.trim() : "", ftlSolution);
    }

    public TargetRecord withFtlSolution(FtlCalculationResult solution) {
        return new TargetRecord(destX, destZ, mode, row, col, solution.distance(), timestamp, label, solution);
    }

    public String destXText() {
        return coordinateText(destX);
    }

    public String destZText() {
        return coordinateText(destZ);
    }

    private static String coordinateText(double value) {
        String text = Double.toString(value);
        return text.endsWith(".0") ? text.substring(0, text.length() - 2) : text;
    }

    public String displayLabel() {
        if (label != null && !label.isBlank()) {
            return label;
        }
        return String.format(
            java.util.Locale.ROOT,
            "[%s] X=%s, Z=%s (%.0fb, L%d C%d)",
            mode == CannonMode.FTL_PEARL_CANNON ? "FTL" : "Pig",
            destXText(),
            destZText(),
            distance,
            row,
            col + 1
        );
    }
}

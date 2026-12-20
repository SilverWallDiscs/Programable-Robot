package dev.silverwall.programmablerobot.flow.compiler;

/** Strict path policy for reusable Flow modules. Paths are relative to the robot workspace root. */
public final class FlowModulePath {
    private FlowModulePath() {}

    public static String normalize(String rawPath) {
        if (rawPath == null || rawPath.isBlank() || rawPath.length() > 128
                || rawPath.startsWith("/") || rawPath.contains("\\")
                || rawPath.contains(":") || !rawPath.endsWith(".rflow")
                || !rawPath.matches("[A-Za-z0-9 _./-]+")) {
            throw new IllegalArgumentException("Module path must be a relative .rflow file under modules/.");
        }

        String[] segments = rawPath.split("/", -1);
        if (segments.length < 2 || !"modules".equals(segments[0])) {
            throw new IllegalArgumentException("Modules must be stored under modules/ in the robot workspace.");
        }
        for (String segment : segments) {
            if (segment.isBlank() || segment.equals(".") || segment.equals("..")
                    || !segment.matches("[A-Za-z0-9 _.-]+")) {
                throw new IllegalArgumentException("Module path contains an unsafe directory or file segment.");
            }
        }
        return rawPath;
    }
}

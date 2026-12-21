package dev.silverwall.programmablerobot.block;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Bounded computer-owned filesystem for RobOS desktop files.
 *
 * Paths exposed to the UI always use the dedicated {@code desktop/} namespace.
 * Robot workspaces ({@code @UUID/...}) and bundled help resources never enter
 * this store.
 */
public final class ComputerDesktopFileSystem {
    public static final String ROOT = "desktop";
    public static final int MAX_FILES = 32;
    public static final int MAX_DIRECTORIES = 16;
    public static final int MAX_FILE_CHARACTERS = 32_768;
    public static final int MAX_TOTAL_FILE_CHARACTERS = 131_072;
    public static final int MAX_PATH_CHARACTERS = 96;
    public static final int MAX_COMPONENT_CHARACTERS = 40;

    private final LinkedHashMap<String, String> files = new LinkedHashMap<>();
    private final LinkedHashSet<String> directories = new LinkedHashSet<>();

    public ComputerDesktopFileSystem() {
        directories.add("");
    }

    public synchronized boolean createFile(String virtualPath) {
        final String path;
        try {
            path = normalizeVirtualPath(virtualPath);
        } catch (IllegalArgumentException exception) {
            return false;
        }
        if (path.isEmpty() || files.containsKey(path) || directories.contains(path)
                || files.size() >= MAX_FILES || !directories.contains(parent(path))) {
            return false;
        }
        files.put(path, "");
        return true;
    }

    public synchronized boolean createDirectory(String virtualPath) {
        final String path;
        try {
            path = normalizeVirtualPath(virtualPath);
        } catch (IllegalArgumentException exception) {
            return false;
        }
        if (path.isEmpty() || files.containsKey(path) || directories.contains(path)
                || directories.size() - 1 >= MAX_DIRECTORIES
                || !directories.contains(parent(path))) {
            return false;
        }
        directories.add(path);
        return true;
    }

    public synchronized String readFile(String virtualPath) {
        final String path;
        try {
            path = normalizeVirtualPath(virtualPath);
        } catch (IllegalArgumentException exception) {
            return null;
        }
        return files.get(path);
    }

    public synchronized boolean saveFile(String virtualPath, String content) {
        final String path;
        try {
            path = normalizeVirtualPath(virtualPath);
        } catch (IllegalArgumentException exception) {
            return false;
        }
        if (content == null || content.length() > MAX_FILE_CHARACTERS || !files.containsKey(path)) {
            return false;
        }
        int total = totalCharacters() - files.get(path).length() + content.length();
        if (total > MAX_TOTAL_FILE_CHARACTERS) return false;
        files.put(path, content);
        return true;
    }

    public synchronized boolean deletePath(String virtualPath) {
        final String path;
        try {
            path = normalizeVirtualPath(virtualPath);
        } catch (IllegalArgumentException exception) {
            return false;
        }
        if (path.isEmpty()) return false;
        if (files.remove(path) != null) return true;
        if (!directories.contains(path)) return false;

        String prefix = path + "/";
        files.keySet().removeIf(candidate -> candidate.startsWith(prefix));
        directories.removeIf(candidate -> candidate.equals(path) || candidate.startsWith(prefix));
        return true;
    }

    /**
     * Moves or renames a file/folder to a complete destination path.
     * The destination parent must already exist and folder moves cannot target
     * the source folder or any of its descendants.
     */
    public synchronized boolean movePath(String sourceVirtualPath, String targetVirtualPath) {
        final String source;
        final String target;
        try {
            source = normalizeVirtualPath(sourceVirtualPath);
            target = normalizeVirtualPath(targetVirtualPath);
        } catch (IllegalArgumentException exception) {
            return false;
        }
        if (source.isEmpty() || target.isEmpty() || source.equals(target)
                || !directories.contains(parent(target))
                || files.containsKey(target) || directories.contains(target)) {
            return false;
        }

        boolean sourceIsFile = files.containsKey(source);
        boolean sourceIsDirectory = directories.contains(source);
        if (!sourceIsFile && !sourceIsDirectory) return false;
        String sourcePrefix = source + "/";
        if (sourceIsDirectory && target.startsWith(sourcePrefix)) return false;

        LinkedHashMap<String, String> movedFiles = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : files.entrySet()) {
            String oldPath = entry.getKey();
            if (oldPath.equals(source)) {
                movedFiles.put(target, entry.getValue());
            } else if (sourceIsDirectory && oldPath.startsWith(sourcePrefix)) {
                movedFiles.put(target + oldPath.substring(source.length()), entry.getValue());
            }
        }

        LinkedHashSet<String> movedDirectories = new LinkedHashSet<>();
        if (sourceIsDirectory) {
            for (String oldPath : directories) {
                if (oldPath.equals(source)) {
                    movedDirectories.add(target);
                } else if (oldPath.startsWith(sourcePrefix)) {
                    movedDirectories.add(target + oldPath.substring(source.length()));
                }
            }
        }

        if (movedFiles.isEmpty() && movedDirectories.isEmpty()) return false;
        if (movedFiles.keySet().stream().anyMatch(path -> path.length() + ROOT.length() + 1
                > MAX_PATH_CHARACTERS)) return false;
        if (movedDirectories.stream().anyMatch(path -> path.length() + ROOT.length() + 1
                > MAX_PATH_CHARACTERS)) return false;

        LinkedHashMap<String, String> nextFiles = new LinkedHashMap<>(files);
        LinkedHashSet<String> nextDirectories = new LinkedHashSet<>(directories);
        if (sourceIsFile) {
            nextFiles.remove(source);
        } else {
            nextFiles.keySet().removeIf(path -> path.equals(source) || path.startsWith(sourcePrefix));
            nextDirectories.removeIf(path -> path.equals(source) || path.startsWith(sourcePrefix));
        }

        for (String path : movedFiles.keySet()) {
            if (nextFiles.containsKey(path) || nextDirectories.contains(path)) return false;
        }
        for (String path : movedDirectories) {
            if (nextFiles.containsKey(path) || nextDirectories.contains(path)) return false;
        }

        nextFiles.putAll(movedFiles);
        nextDirectories.addAll(movedDirectories);
        if (nextFiles.size() > MAX_FILES || nextDirectories.size() - 1 > MAX_DIRECTORIES) return false;
        files.clear();
        files.putAll(nextFiles);
        directories.clear();
        directories.addAll(nextDirectories);
        return true;
    }

    public synchronized boolean contains(String virtualPath) {
        final String path;
        try {
            path = normalizeVirtualPath(virtualPath);
        } catch (IllegalArgumentException exception) {
            return false;
        }
        return files.containsKey(path) || directories.contains(path);
    }

    public synchronized boolean isDirectory(String virtualPath) {
        if (ROOT.equals(virtualPath)) return true;
        try {
            return directories.contains(normalizeVirtualPath(virtualPath));
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    public synchronized Map<String, String> filesSnapshot() {
        return new LinkedHashMap<>(files);
    }

    public synchronized Set<String> directoriesSnapshot() {
        LinkedHashSet<String> snapshot = new LinkedHashSet<>(directories);
        snapshot.remove("");
        return snapshot;
    }

    /** Restores bounded snapshots, ignoring malformed or over-limit entries. */
    public synchronized void restore(Map<String, String> savedFiles, Set<String> savedDirectories) {
        files.clear();
        directories.clear();
        directories.add("");

        if (savedDirectories != null) {
            List<String> orderedDirectories = new ArrayList<>(savedDirectories);
            orderedDirectories.sort(Comparator.comparingInt(ComputerDesktopFileSystem::depth)
                    .thenComparing(String.CASE_INSENSITIVE_ORDER));
            for (String candidate : orderedDirectories) {
                final String path;
                try {
                    path = normalizeRelativePath(candidate);
                } catch (IllegalArgumentException exception) {
                    continue;
                }
                if (path.isEmpty() || directories.contains(path)
                        || directories.size() - 1 >= MAX_DIRECTORIES
                        || !directories.contains(parent(path)) || files.containsKey(path)) {
                    continue;
                }
                directories.add(path);
            }
        }

        if (savedFiles != null) {
            List<Map.Entry<String, String>> orderedFiles = new ArrayList<>(savedFiles.entrySet());
            orderedFiles.sort(Map.Entry.comparingByKey(String.CASE_INSENSITIVE_ORDER));
            for (Map.Entry<String, String> entry : orderedFiles) {
                if (files.size() >= MAX_FILES || entry.getValue() == null
                        || entry.getValue().length() > MAX_FILE_CHARACTERS) continue;
                final String path;
                try {
                    path = normalizeRelativePath(entry.getKey());
                } catch (IllegalArgumentException exception) {
                    continue;
                }
                if (path.isEmpty() || files.containsKey(path) || directories.contains(path)
                        || !directories.contains(parent(path))) continue;
                if (totalCharacters() + entry.getValue().length() > MAX_TOTAL_FILE_CHARACTERS) continue;
                files.put(path, entry.getValue());
            }
        }
    }

    /** Flat explorer entries consumed by the RobOS desktop tree parser. */
    public synchronized String explorerEntries() {
        StringBuilder result = new StringBuilder("D|desktop\n");
        directories.stream().filter(path -> !path.isEmpty())
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .forEach(path -> result.append("D|desktop/").append(path).append('\n'));
        files.keySet().stream().sorted(String.CASE_INSENSITIVE_ORDER)
                .forEach(path -> result.append("F|desktop/").append(path).append('\n'));
        return result.toString();
    }

    private int totalCharacters() {
        int total = 0;
        for (String content : files.values()) total += content.length();
        return total;
    }

    private static String normalizeVirtualPath(String virtualPath) {
        if (virtualPath == null || !virtualPath.startsWith(ROOT + "/")) {
            throw new IllegalArgumentException("Desktop paths must stay inside desktop/.");
        }
        return normalizeRelativePath(virtualPath.substring(ROOT.length() + 1));
    }

    private static String normalizeRelativePath(String rawPath) {
        if (rawPath == null || rawPath.isBlank() || rawPath.length() + ROOT.length() + 1
                > MAX_PATH_CHARACTERS || rawPath.startsWith("/") || rawPath.contains("\\")
                || rawPath.contains(":") || rawPath.contains("|")) {
            throw new IllegalArgumentException("Invalid desktop path.");
        }
        String[] components = rawPath.split("/", -1);
        for (String component : components) {
            if (component.isBlank() || component.equals(".") || component.equals("..")
                    || component.length() > MAX_COMPONENT_CHARACTERS
                    || !component.matches("[A-Za-z0-9 _.-]{1,40}")) {
                throw new IllegalArgumentException("Invalid desktop path component.");
            }
        }
        return String.join("/", components);
    }

    private static String parent(String path) {
        int slash = path.lastIndexOf('/');
        return slash < 0 ? "" : path.substring(0, slash);
    }

    private static int depth(String path) {
        int depth = 0;
        for (int i = 0; i < path.length(); i++) if (path.charAt(i) == '/') depth++;
        return depth;
    }
}

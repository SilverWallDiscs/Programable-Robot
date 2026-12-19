package dev.silverwall.programmablerobot.flow.model;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;

/** Visual group of workflow nodes, including their persistent membership. */
public record Frame(String id, String title, int x, int y, int width, int height,
                    int colorArgb, List<String> nodeIds) {
    public Frame {
        if (id == null || id.isBlank()) throw new IllegalArgumentException("Frame id cannot be blank");
        title = title == null ? "" : title;
        if (width < 1 || height < 1) throw new IllegalArgumentException("Frame dimensions must be positive");
        Collection<String> source = nodeIds == null ? List.of() : nodeIds;
        LinkedHashSet<String> unique = new LinkedHashSet<>();
        for (String nodeId : source) {
            if (nodeId == null || nodeId.isBlank()) throw new IllegalArgumentException("Frame node id cannot be blank");
            unique.add(nodeId);
        }
        nodeIds = List.copyOf(unique);
    }

    /** Backward-compatible constructor for old frames with no member list. */
    public Frame(String id, String title, int x, int y, int width, int height, int colorArgb) {
        this(id, title, x, y, width, height, colorArgb, List.of());
    }

    public Frame withNodeIds(Collection<String> replacement) {
        return new Frame(id, title, x, y, width, height, colorArgb,
                replacement == null ? List.of() : List.copyOf(replacement));
    }

    public Frame withoutNode(String nodeId) {
        return withNodeIds(nodeIds.stream().filter(existing -> !existing.equals(nodeId)).toList());
    }
}

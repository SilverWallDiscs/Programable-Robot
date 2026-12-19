package dev.silverwall.programmablerobot.flow.model;

public record Frame(String id, String title, int x, int y, int width, int height, int colorArgb) {
    public Frame {
        if (id == null || id.isBlank()) throw new IllegalArgumentException("Frame id cannot be blank");
        title = title == null ? "" : title;
        if (width < 1 || height < 1) throw new IllegalArgumentException("Frame dimensions must be positive");
    }
}

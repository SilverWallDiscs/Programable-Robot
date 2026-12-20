package dev.silverwall.programmablerobot.flow.model;

public record Comment(String id, int x, int y, int width, int height, String text, int colorArgb) {
    public Comment {
        if (id == null || id.isBlank()) throw new IllegalArgumentException("Comment id cannot be blank");
        if (width < 1 || height < 1) throw new IllegalArgumentException("Comment dimensions must be positive");
        text = text == null ? "" : text;
    }
}

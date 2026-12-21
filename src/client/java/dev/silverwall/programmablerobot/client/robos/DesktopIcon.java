package dev.silverwall.programmablerobot.client.robos;

/** A movable shortcut on the RobOS desktop. */
final class DesktopIcon {
    enum Type { ROBOT, COMPUTER, FILES, DESKTOP_FILE, DESKTOP_FOLDER, TASK_MANAGER, TERMINAL, SYSTEM, HELP, SETTINGS, MINESWEEPER, SNAKE }

    final String id;
    final String label;
    final Type type;
    final String root;
    final String color;
    int x, y;

    DesktopIcon(String id, String label, Type type, String root, String color, int x, int y) {
        this.id = id;
        this.label = label;
        this.type = type;
        this.root = root;
        this.color = color;
        this.x = x;
        this.y = y;
    }
}

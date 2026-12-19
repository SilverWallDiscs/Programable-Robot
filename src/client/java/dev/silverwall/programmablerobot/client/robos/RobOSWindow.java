package dev.silverwall.programmablerobot.client.robos;

/** Mutable state for a window managed by the RobOS desktop. */
final class RobOSWindow {
    enum Type { WORKSPACE, EDITOR, FLOW, LOGS, FILE_VIEWER, TERMINAL, SYSTEM, HUB }

    final String id;
    final Type type;
    final String title;
    final String robotRoot;
    int x, y, width, height, z;
    boolean minimized;
    boolean maximized;
    int restoreX, restoreY, restoreWidth, restoreHeight;
    String robotName = "Robot";
    String currentDirectory = "";
    String selectedFile = "";
    String filePath = "";
    String content = "";
    String editorCode = "";
    String lastSentCode = "";
    String status = "READY";
    int autoSaveTicks;
    int scrollLine;
    RobOSFlowGraph flowGraph;
    String selectedFlowNodeId;
    String connectingFlowNodeId;
    String draggingFlowNodeId;
    int flowDragOffsetX, flowDragOffsetY;
    double flowZoom = 1.0D;
    double flowPanX;
    double flowPanY;
    boolean flowDirty;

    RobOSWindow(String id, Type type, String title, int x, int y, int width, int height,
                int z, String robotRoot) {
        this.id = id;
        this.type = type;
        this.title = title;
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        this.z = z;
        this.robotRoot = robotRoot;
    }
}

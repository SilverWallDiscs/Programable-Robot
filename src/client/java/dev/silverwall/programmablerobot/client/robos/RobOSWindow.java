package dev.silverwall.programmablerobot.client.robos;

import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Deque;

/** Mutable state for a window managed by the RobOS desktop. */
final class RobOSWindow {
    enum Type { WORKSPACE, EDITOR, FLOW, LOGS, FILE_VIEWER, TERMINAL, SYSTEM, HUB, TASK_MANAGER, SETTINGS, DOCUMENTATION, MINESWEEPER, SNAKE }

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
    String connectingFlowPortId;
    final Set<String> selectedFlowNodeIds = new LinkedHashSet<>();
    final Deque<String> flowUndo = new ArrayDeque<>();
    final Deque<String> flowRedo = new ArrayDeque<>();
    boolean flowPaletteOpen;
    String flowPaletteSearch = "";
    FlowNodeCategory flowPaletteCategory = FlowNodeCategory.TRIGGER;
    int flowPaletteScroll;
    int flowInspectorScroll;
    String draggingFlowNodeId;
    int flowDragOffsetX, flowDragOffsetY;
    double flowZoom = 1.0D;
    double flowPanX;
    double flowPanY;
    boolean flowDirty;

    // Live server-authoritative RobOS Flow debugger state.
    String flowTraceState = "IDLE";
    String activeFlowNodeId = "";
    String previousFlowNodeId = "";
    String failedFlowNodeId = "";
    int flowTraceLine;
    String flowTraceMessage = "";
    String flowTraceSuggestion = "";
    final Set<String> flowBreakpoints = new LinkedHashSet<>();
    String flowWatchData = "";
    String flowHistoryData = "";

    // Local desktop games: no server files, packets or robot runtime workers.
    RobOSMinesweeper minesweeper;
    RobOSSnake snake;

    // Offline RobOS documentation browser state.
    String docsPageId = "overview";
    String docsSearchQuery = "";
    boolean docsSearchFocused;
    int docsSearchSelection;
    int docsContentScroll;
    int docsSidebarScroll;
    int docsSidebarMaxScroll;
    int docsTocScroll;
    int docsPageContentHeight;
    final List<DocumentationBrowser.HitTarget> docsHitTargets = new ArrayList<>();
    final List<String> docsHistory = new ArrayList<>();
    int docsHistoryCursor = -1;
    final Map<String, Integer> docsHeadingOffsets = new LinkedHashMap<>();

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

package dev.silverwall.programmablerobot.client.robos;

import dev.silverwall.programmablerobot.client.ProgrammableRobotClient;
import dev.silverwall.programmablerobot.robos.RobOSFlowZoom;
import dev.silverwall.programmablerobot.robos.RobOSWindowGeometry;
import dev.silverwall.programmablerobot.python.RobotMainProgramPolicy;
import dev.silverwall.programmablerobot.python.RobOSCodeEditor;
import dev.silverwall.programmablerobot.mixin.client.RobOSMultiLineEditBoxAccessor;
import dev.silverwall.programmablerobot.mixin.client.RobOSMultilineTextFieldAccessor;
import dev.silverwall.programmablerobot.flow.templates.FlowTemplateCatalog;
import dev.silverwall.programmablerobot.flow.runtime.FlowDebugProfile;
import dev.silverwall.programmablerobot.network.ComputerActionPayload;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.silverwall.programmablerobot.flow.model.Comment;
import dev.silverwall.programmablerobot.flow.model.Connection;
import dev.silverwall.programmablerobot.flow.model.FlowDataType;
import dev.silverwall.programmablerobot.flow.model.Frame;
import dev.silverwall.programmablerobot.flow.model.Port;
import dev.silverwall.programmablerobot.flow.model.PortDirection;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeType;
import dev.silverwall.programmablerobot.flow.registry.FlowParameterDefinition;
import dev.silverwall.programmablerobot.flow.registry.FlowParameterType;
import dev.silverwall.programmablerobot.flow.validation.FlowDiagnostic;
import dev.silverwall.programmablerobot.flow.validation.FlowValidationResult;
import dev.silverwall.programmablerobot.flow.validation.FlowValidator;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.components.MultilineTextField;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import com.mojang.blaze3d.platform.InputConstants;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.LinkedHashSet;

/**
 * RobOS desktop. Desktop icons are draggable and applications live in their own
 * managed windows. File reads/writes remain server-authoritative.
 */
public final class RobOSScreen extends Screen {
    private record RobotInfo(String root, String name, String color, boolean running,
                             boolean charging, int battery, String lastEvent, String lastOutcome) {}
    private record TaskRobotInfo(String root, String name, String color, int battery,
                                  boolean charging, boolean remote, String state, String programFile,
                                  String defaultEntry, long runtimeMillis, int queuePosition,
                                  String activeNode, String recentLog, String lastError,
                                  String lastEvent, String lastOutcome, String upgrades) {}
    private record FleetGroupInfo(String name, List<String> members) {}
    private record FleetRoleInfo(String name, int minimumBattery, List<String> requiredUpgrades,
                                  boolean requireIdle) {}
    private record FileInfo(String path, String name, boolean directory) {}
    private record Point(int x, int y) {}

    private static final int TITLE_HEIGHT = 22;
    private static final int TASKBAR_HEIGHT = 28;
    private static final int ICON_WIDTH = 76;
    private static final int ICON_HEIGHT = 78;

    private final BlockPos computerPos;
    private final List<RobotInfo> robots = new ArrayList<>();
    private final List<FileInfo> desktopEntries = new ArrayList<>();
    private final List<TaskRobotInfo> taskManagerRobots = new ArrayList<>();
    private final List<FleetGroupInfo> fleetGroups = new ArrayList<>();
    private final List<FleetRoleInfo> fleetRoles = new ArrayList<>();
    private final Set<String> fleetSelectedRobotRoots = new LinkedHashSet<>();
    private boolean fleetManagerMode;
    private String fleetSelectedGroup = "";
    private String fleetSelectedRole = "";
    private int fleetGroupScroll;
    private int fleetRoleScroll;
    private int taskWorkersActive;
    private int taskWorkerCapacity = 2;
    private int taskQueuedRuns;
    private int taskQueueCapacity = 32;
    private int taskManagerRefreshTicks;
    private final List<RobOSWindow> windows = new ArrayList<>();
    private final List<DesktopIcon> icons = new ArrayList<>();
    private final Map<String, Point> iconPositions = new HashMap<>();

    private String status;
    private String entriesText;
    private String pendingOpenFile;
    private String pendingRobotRoot;
    private String pendingPythonExportPath;
    private String pendingPythonExportContent;
    private String pendingPythonExportRoot;
    private String pendingPythonImportSourcePath;
    private String pendingPythonImportRoot;
    private String pendingFlowImportTargetPath;
    private String pendingFlowImportContent;
    private String pendingFlowImportRoot;
    private String pendingTemplatePath;
    private String pendingTemplateContent;
    private String pendingTemplateRoot;
    private String selectedFlowTemplateId;
    private String selectedIconId;
    private String focusedWindowId;
    private int nextWindowId = 1;
    private int zCounter = 1;
    private int bootTicks;
    private int dragOffsetX, dragOffsetY;
    private String draggingWindowId;
    private String resizingWindowId;
    private int resizeEdges;
    private double resizeStartMouseX, resizeStartMouseY;
    private RobOSWindowGeometry.Bounds resizeStartBounds;
    private String draggingIconId;
    private String draggingFileWindowId;
    private String draggingFilePath;
    private String draggingFlowNodeWindowId;
    private double dragMouseX, dragMouseY;
    private int flowLastDragWorldX, flowLastDragWorldY;
    private boolean flowSelecting;
    private static String flowClipboard = "";
    private String flowSelectionWindowId;
    private int flowSelectionStartX, flowSelectionStartY;
    private int flowSelectionCurrentX, flowSelectionCurrentY;
    private boolean startMenuOpen;

    private boolean contextMenuOpen;
    private String contextMenuTitle = "ROBOS";
    private final List<String> contextMenuLabels = new ArrayList<>();
    private final List<String> contextMenuActions = new ArrayList<>();
    private int contextMenuX, contextMenuY, contextMenuWidth, contextMenuHeight;
    private int contextMenuAnchorX, contextMenuAnchorY;
    private String contextMenuWindowId;
    private String contextMenuRobotRoot;
    private String contextMenuDirectory = "";
    private String contextMenuPath;
    private boolean contextMenuTargetDirectory;
    private String contextMenuFlowNodeId;
    private String contextMenuFlowCommentId;
    private String contextMenuFlowFrameId;
    private String contextMenuDesktopIconId;

    private String lastWorkspaceRobotRoot;

    private boolean nameDialogOpen;
    private String nameDialogType;
    private String nameDialogRobotRoot;
    private String nameDialogDirectory;
    private String nameDialogSourcePath;
    private MultiLineEditBox nameDialogWidget;
    private String nameDialogInitialValue = "";
    private String nameDialogFlowWindowId;
    private String nameDialogFlowNodeId;
    private String nameDialogFlowParameterId;

    private String panningFlowWindowId;
    private double flowPanStartMouseX, flowPanStartMouseY;
    private double flowPanStartX, flowPanStartY;
    private String flowWireCandidateWindowId;
    private String draggingFlowWireWindowId;

    private MultiLineEditBox docsSearchWidget;
    private String docsSearchWidgetWindowId;
    private int docsSearchWidgetX;
    private int docsSearchWidgetY;
    private int docsSearchWidgetWidth;

    private MultiLineEditBox editorWidget;
    private String editorWidgetWindowId;
    private String lastEditorValue = "";
    private String pythonTokenCacheCode;
    private List<RobOSCodeEditor.Token> pythonTokenCache = List.of();
    private String pythonVisualLayoutCode;
    private int pythonVisualLayoutWidth = -1;
    private List<int[]> pythonVisualLines = List.of();
    private String editorCompletionPrefix = "";
    private int editorCompletionSelection;
    private boolean editorCompletionSelectionActive;

    public RobOSScreen(BlockPos computerPos, String status, String entries) {
        super(Component.literal("RobOS — Programmable Robot"));
        RobOSClientSettings.load();
        this.computerPos = computerPos;
        this.status = status == null ? "SYSTEM READY" : status;
        this.entriesText = entries == null ? "" : entries;
        parseEntries();
        rebuildDesktopIcons();
    }

    public boolean belongsTo(BlockPos pos) {
        return computerPos.equals(pos);
    }

    public boolean matchesPendingOpen(BlockPos pos, String file) {
        return computerPos.equals(pos) && pendingOpenFile != null && pendingOpenFile.equals(file);
    }

    public void acceptInitialData(String file, String content, String newStatus, String newEntries) {
        acceptServerUpdate(file, content, newStatus, newEntries);
    }

    public void acceptExplorerUpdate(String newEntries) {
        if (newEntries == null || newEntries.equals(entriesText)) return;
        entriesText = newEntries;
        parseEntries();
        rebuildDesktopIcons();
    }

    public void acceptRobotStatus(String newStatus) {
        if (newStatus != null && !newStatus.isBlank()) status = newStatus;
    }

    /** Replaces the bounded server snapshot shown by the Task Manager app. */
    public void acceptTaskManagerSnapshot(String snapshot) {
        if (snapshot == null || snapshot.isBlank() || snapshot.length() > 32_768) return;
        try {
            JsonElement parsed = JsonParser.parseString(snapshot);
            if (!parsed.isJsonObject()) return;
            JsonObject root = parsed.getAsJsonObject();
            taskWorkersActive = Math.max(0, jsonInt(root, "activeWorkers", 0));
            taskWorkerCapacity = Math.max(1, jsonInt(root, "workerCapacity", 2));
            taskQueuedRuns = Math.max(0, jsonInt(root, "queuedRuns", 0));
            taskQueueCapacity = Math.max(1, jsonInt(root, "queueCapacity", 32));

            fleetGroups.clear();
            JsonArray groupEntries = root.has("groups") && root.get("groups").isJsonArray()
                    ? root.getAsJsonArray("groups") : new JsonArray();
            for (JsonElement element : groupEntries) {
                if (!element.isJsonObject() || fleetGroups.size() >= 16) continue;
                JsonObject group = element.getAsJsonObject();
                List<String> members = new ArrayList<>();
                JsonArray ids = group.has("robots") && group.get("robots").isJsonArray()
                        ? group.getAsJsonArray("robots") : new JsonArray();
                for (JsonElement id : ids) {
                    if (id.isJsonPrimitive() && id.getAsJsonPrimitive().isString()
                            && id.getAsString().length() <= 36) members.add(id.getAsString());
                }
                fleetGroups.add(new FleetGroupInfo(jsonString(group, "name", "Group"), List.copyOf(members)));
            }

            fleetRoles.clear();
            JsonArray roleEntries = root.has("roles") && root.get("roles").isJsonArray()
                    ? root.getAsJsonArray("roles") : new JsonArray();
            for (JsonElement element : roleEntries) {
                if (!element.isJsonObject() || fleetRoles.size() >= 16) continue;
                JsonObject role = element.getAsJsonObject();
                List<String> required = new ArrayList<>();
                JsonArray upgrades = role.has("requiredUpgrades") && role.get("requiredUpgrades").isJsonArray()
                        ? role.getAsJsonArray("requiredUpgrades") : new JsonArray();
                for (JsonElement upgrade : upgrades) {
                    if (upgrade.isJsonPrimitive() && upgrade.getAsJsonPrimitive().isString()) {
                        required.add(upgrade.getAsString());
                    }
                }
                fleetRoles.add(new FleetRoleInfo(jsonString(role, "name", "Role"),
                        Math.max(0, Math.min(100, jsonInt(role, "minimumBattery", 0))),
                        List.copyOf(required), jsonBoolean(role, "requireIdle", true)));
            }

            taskManagerRobots.clear();
            JsonArray entries = root.has("robots") && root.get("robots").isJsonArray()
                    ? root.getAsJsonArray("robots") : new JsonArray();
            for (JsonElement element : entries) {
                if (!element.isJsonObject() || taskManagerRobots.size() >= 24) continue;
                JsonObject entry = element.getAsJsonObject();
                String robotRoot = jsonString(entry, "root", "");
                if (!robotRoot.startsWith("@") || robotRoot.length() > 40) continue;
                taskManagerRobots.add(new TaskRobotInfo(
                        robotRoot,
                        jsonString(entry, "name", "Robot"),
                        jsonString(entry, "color", "light_blue"),
                        Math.max(0, Math.min(100, jsonInt(entry, "battery", 100))),
                        jsonBoolean(entry, "charging", false),
                        jsonBoolean(entry, "remote", false),
                        jsonString(entry, "state", "IDLE"),
                        jsonString(entry, "programFile", "main.py"),
                        jsonString(entry, "defaultEntry", "main.py"),
                        Math.max(0L, jsonLong(entry, "runtimeMillis", 0L)),
                        Math.max(0, jsonInt(entry, "queuePosition", 0)),
                        jsonString(entry, "activeNode", ""),
                        jsonString(entry, "recentLog", ""),
                        jsonString(entry, "lastError", ""),
                        jsonString(entry, "lastEvent", ""),
                        jsonString(entry, "lastOutcome", ""),
                        jsonString(entry, "upgrades", "")
                ));
            }
            taskManagerRobots.sort(Comparator.comparing(TaskRobotInfo::name,
                    String.CASE_INSENSITIVE_ORDER));
            if (!fleetGroups.isEmpty() && fleetGroups.stream().noneMatch(g -> g.name().equals(fleetSelectedGroup))) {
                fleetSelectedGroup = "";
            }
            if (!fleetRoles.isEmpty() && fleetRoles.stream().noneMatch(r -> r.name().equals(fleetSelectedRole))) {
                fleetSelectedRole = "";
            }
        } catch (RuntimeException ignored) {
            // Ignore malformed or stale monitoring data without interrupting the desktop.
        }
    }

    private static String jsonString(JsonObject object, String key, String fallback) {
        if (object == null || !object.has(key) || object.get(key).isJsonNull()) return fallback;
        try {
            String value = object.get(key).getAsString();
            return value.substring(0, Math.min(value.length(), 180));
        } catch (RuntimeException ignored) {
            return fallback;
        }
    }

    private static int jsonInt(JsonObject object, String key, int fallback) {
        try { return object.get(key).getAsInt(); }
        catch (RuntimeException ignored) { return fallback; }
    }

    private static long jsonLong(JsonObject object, String key, long fallback) {
        try { return object.get(key).getAsLong(); }
        catch (RuntimeException ignored) { return fallback; }
    }

    private static boolean jsonBoolean(JsonObject object, String key, boolean fallback) {
        try { return object.get(key).getAsBoolean(); }
        catch (RuntimeException ignored) { return fallback; }
    }

    private void requestTaskManagerSnapshot(boolean force) {
        ClientPlayNetworking.send(new ComputerActionPayload(
                computerPos, "task_snapshot", "", force ? "force" : ""));
    }

    public void acceptDiagnostic(String file, int line, String message, int revision) {
        for (RobOSWindow window : windows) {
            if (window.type == RobOSWindow.Type.EDITOR && window.filePath.equals(file)) {
                window.status = line > 0
                        ? "ERROR · LINE " + line + ": " + message
                        : (message == null || message.isBlank() ? "PYTHON OK" : message);
                break;
            }
        }
    }

    /** Applies a server trace event to the exact visual workflow that produced it. */
    public void acceptFlowTrace(String file, String activeNodeId, String previousNodeId,
                                String state, int line, String message, String suggestion,
                                String breakpoints, String watches, String history) {
        if (file == null || state == null) return;
        for (RobOSWindow window : windows) {
            if (window.type != RobOSWindow.Type.FLOW || !file.equals(window.filePath)) continue;

            String normalizedState = state.toUpperCase(java.util.Locale.ROOT);
            window.flowTraceState = normalizedState;
            window.flowTraceLine = Math.max(0, line);
            window.flowTraceMessage = message == null ? "" : message;
            window.flowTraceSuggestion = suggestion == null ? "" : suggestion;
            window.previousFlowNodeId = previousNodeId == null ? "" : previousNodeId;
            window.flowWatchData = watches == null ? "" : watches;
            window.flowHistoryData = history == null ? "" : history;

            if (normalizedState.equals("PROFILE")) {
                window.flowBreakpoints.clear();
                for (String id : FlowDebugProfile.parseBreakpointList(breakpoints)) {
                    window.flowBreakpoints.add(id);
                }
                window.status = window.flowBreakpoints.isEmpty()
                        ? "DEBUG PROFILE LOADED · NO BREAKPOINTS"
                        : "DEBUG PROFILE LOADED · " + window.flowBreakpoints.size() + " BREAKPOINTS";
                continue;
            }

            switch (normalizedState) {
                case "RUNNING" -> {
                    if (activeNodeId == null || activeNodeId.isBlank()) {
                        window.activeFlowNodeId = "";
                        window.previousFlowNodeId = "";
                        window.failedFlowNodeId = "";
                        window.flowTraceMessage = "";
                        window.flowTraceSuggestion = "";
                        window.flowTraceLine = 0;
                    } else {
                        window.activeFlowNodeId = activeNodeId;
                        window.failedFlowNodeId = "";
                        window.status = "RUNNING · " + activeNodeId;
                    }
                }
                case "PAUSE PENDING" -> {
                    if (activeNodeId != null && !activeNodeId.isBlank()) {
                        window.activeFlowNodeId = activeNodeId;
                    }
                    window.status = "PAUSE REQUESTED · WAITING FOR NEXT NODE";
                }
                case "PAUSED" -> {
                    if (activeNodeId != null && !activeNodeId.isBlank()) {
                        window.activeFlowNodeId = activeNodeId;
                    }
                    window.failedFlowNodeId = "";
                    window.status = "PAUSED · " + window.activeFlowNodeId;
                    centerFlowNode(window, window.activeFlowNodeId);
                }
                case "STEPPING" -> window.status = "STEPPING FROM " + window.activeFlowNodeId;
                case "FAILED" -> {
                    window.activeFlowNodeId = "";
                    window.failedFlowNodeId = activeNodeId == null ? "" : activeNodeId;
                    window.status = "FLOW FAILED · NODE " + window.failedFlowNodeId;
                    centerFlowNode(window, window.failedFlowNodeId);
                }
                case "FINISHED" -> {
                    window.activeFlowNodeId = "";
                    window.failedFlowNodeId = "";
                    window.status = "FLOW FINISHED";
                }
                case "STOPPED" -> {
                    window.activeFlowNodeId = "";
                    window.failedFlowNodeId = "";
                    window.status = "FLOW STOPPED";
                }
                default -> window.status = normalizedState;
            }
        }
    }

    private void centerFlowNode(RobOSWindow window, String nodeId) {
        if (nodeId == null || nodeId.isBlank() || window.flowGraph == null) return;
        RobOSFlowGraph.Node node = window.flowGraph.find(nodeId);
        if (node == null) return;
        int[] bounds = flowCanvasBounds(window);
        double zoom = Math.max(RobOSFlowZoom.MIN_ZOOM, window.flowZoom);
        window.selectedFlowNodeId = nodeId;
        window.selectedFlowNodeIds.clear();
        window.selectedFlowNodeIds.add(nodeId);
        window.flowPanX = (bounds[2] / 2.0D) / zoom
                - (node.x + RobOSFlowGraph.NODE_WIDTH / 2.0D);
        window.flowPanY = (bounds[3] / 2.0D) / zoom
                - (node.y + RobOSFlowGraph.NODE_HEIGHT / 2.0D);
    }

    /**
     * Receives responses to open/save/run/stop requests without leaving the OS.
     */
    public void acceptServerUpdate(String file, String content, String newStatus, String newEntries) {
        if (!belongsTo(computerPos)) return;
        if (newEntries != null && !newEntries.equals(entriesText)) {
            entriesText = newEntries;
            parseEntries();
            rebuildDesktopIcons();
        }
        if (newStatus != null && !newStatus.isBlank()) status = newStatus;

        if (pendingPythonExportPath != null && pendingPythonExportPath.equals(file)) {
            String root = pendingPythonExportRoot;
            String exported = pendingPythonExportContent;
            pendingPythonExportPath = null;
            pendingPythonExportContent = null;
            pendingPythonExportRoot = null;
            ClientPlayNetworking.send(new ComputerActionPayload(computerPos, "save", file, exported));
            openLoadedFile(root, file, exported, "EXPORTED FROM ROBOS FLOW");
            return;
        }

        if (pendingPythonImportSourcePath != null && pendingPythonImportSourcePath.equals(file)) {
            String root = pendingPythonImportRoot;
            pendingPythonImportSourcePath = null;
            pendingPythonImportRoot = null;
            pendingOpenFile = null;
            pendingRobotRoot = null;
            try {
                RobOSFlowGraph imported = RobOSFlowGraph.importPythonExport(content == null ? "" : content);
                String sourceRelative = relativeToRobot(root, file);
                String stem = sourceRelative.substring(0, sourceRelative.length() - 3);
                String targetRelative = stem + ".imported.rflow";
                int suffix = 2;
                while (robotFileExists(root, targetRelative)) {
                    targetRelative = stem + ".imported-" + suffix++ + ".rflow";
                }
                String targetPath = root + "/" + targetRelative;
                if (targetPath.length() > 128) {
                    throw new IllegalArgumentException("Imported workflow path is too long");
                }
                pendingFlowImportTargetPath = targetPath;
                pendingFlowImportContent = imported.serialize();
                pendingFlowImportRoot = root;
                pendingOpenFile = targetPath;
                pendingRobotRoot = root;
                status = "CREATING IMPORTED WORKFLOW...";
                ClientPlayNetworking.send(new ComputerActionPayload(computerPos, "create_file", targetPath, ""));
            } catch (RuntimeException exception) {
                status = "IMPORT FAILED: " + shorten(exception.getMessage(), 110);
            }
            return;
        }

        if (pendingFlowImportTargetPath != null && pendingFlowImportTargetPath.equals(file)) {
            String root = pendingFlowImportRoot;
            String imported = pendingFlowImportContent;
            pendingFlowImportTargetPath = null;
            pendingFlowImportContent = null;
            pendingFlowImportRoot = null;
            pendingOpenFile = null;
            pendingRobotRoot = null;
            ClientPlayNetworking.send(new ComputerActionPayload(computerPos, "save", file, imported));
            openLoadedFile(root, file, imported, "IMPORTED FROM PYTHON · GRAPH RESTORED");
            return;
        }

        if (pendingTemplatePath != null && pendingTemplatePath.equals(file)) {
            String root = pendingTemplateRoot;
            String template = pendingTemplateContent;
            pendingTemplatePath = null;
            pendingTemplateContent = null;
            pendingTemplateRoot = null;
            pendingOpenFile = null;
            pendingRobotRoot = null;
            ClientPlayNetworking.send(new ComputerActionPayload(computerPos, "save", file, template));
            openLoadedFile(root, file, template, "CREATED FROM ROBOS FLOW TEMPLATE");
            return;
        }

        if (pendingOpenFile != null && pendingOpenFile.equals(file)) {
            String root = pendingRobotRoot;
            pendingOpenFile = null;
            pendingRobotRoot = null;
            if (newStatus != null && newStatus.contains("FAILED")) {
                status = newStatus;
                return;
            }
            openLoadedFile(root, file, content == null ? "" : content, newStatus);
            return;
        }

        if (file != null && newStatus != null && newStatus.startsWith("DESKTOP SAVE FAILED")) {
            for (RobOSWindow window : windows) {
                if (window.filePath.equals(file)) window.status = newStatus;
            }
            return;
        }

        for (RobOSWindow window : windows) {
            if (window.type == RobOSWindow.Type.FLOW && window.robotRoot != null &&
                    file != null && file.startsWith(window.robotRoot + "/") &&
                    newStatus != null && !newStatus.isBlank()) {
                window.status = newStatus;
            }
            if (!window.filePath.equals(file)) continue;
            if (window.type == RobOSWindow.Type.EDITOR) {
                String local = editorWidget != null && window.id.equals(editorWidgetWindowId)
                        ? editorWidget.getValue() : window.editorCode;
                if (local.equals(window.lastSentCode) || local.equals(content)) {
                    window.editorCode = content == null ? "" : content;
                    window.lastSentCode = window.editorCode;
                    if (editorWidget != null && window.id.equals(editorWidgetWindowId)
                            && !editorWidget.getValue().equals(window.editorCode)) {
                        editorWidget.setValue(window.editorCode);
                    }
                    window.status = newStatus == null ? "SAVED" : newStatus;
                } else {
                    window.status = "LOCAL CHANGES";
                }
            } else if (window.type == RobOSWindow.Type.FLOW) {
                window.content = content == null ? "" : content;
                if (window.flowDirty) {
                    // A run/save acknowledgement clears the dirty flag only when the server
                    // returns the exact graph currently shown. Rejections keep local edits.
                    try {
                        window.flowDirty = window.flowGraph == null ||
                                !window.content.equals(window.flowGraph.serialize());
                    } catch (RuntimeException ignored) {
                        window.flowDirty = true;
                    }
                }
                if (!window.flowDirty) {
                    window.flowGraph = RobOSFlowGraph.parse(window.content);
                    window.flowDirty = window.flowGraph.migratedFromV1();
                }
                window.status = window.flowDirty
                        ? (newStatus == null ? "LOCAL CHANGES" : newStatus)
                        : (newStatus == null ? "SAVED" : newStatus);
            } else {
                window.content = content == null ? "" : content;
                window.status = newStatus == null ? window.status : newStatus;
            }
        }
    }

    public void acceptLogUpdate(String file, String content, String newStatus, String newEntries) {
        acceptServerUpdate(file, content, newStatus, newEntries);
    }

    private void parseEntries() {
        robots.clear();
        desktopEntries.clear();
        for (String line : entriesText.split("\\R")) {
            String[] parts = line.split("\\|", -1);
            if (parts.length < 2 || !(parts[0].equals("D") || parts[0].equals("F"))) continue;
            String path = parts[1];
            if (path.startsWith("desktop/")) {
                String relative = path.substring("desktop/".length());
                if (!relative.isBlank()) {
                    desktopEntries.add(new FileInfo(path, relative.substring(relative.lastIndexOf('/') + 1),
                            parts[0].equals("D")));
                }
                continue;
            }
            if (!parts[0].equals("D") || !path.startsWith("@")) continue;
            String root = path;
            if (root.indexOf('/') >= 0) continue;
            String name = parts.length > 2 && !parts[2].isBlank() ? parts[2] : "Unknown Robot";
            String color = parts.length > 3 ? parts[3] : "light_blue";
            boolean running = parts.length > 4 && (parts[4].equals("1") || parts[4].equalsIgnoreCase("true"));
            int battery = 100;
            if (parts.length > 5) {
                try { battery = Math.max(0, Math.min(100, Integer.parseInt(parts[5]))); }
                catch (NumberFormatException ignored) { battery = 100; }
            }
            boolean charging = parts.length > 6 && (parts[6].equals("1") || parts[6].equalsIgnoreCase("true"));
            String lastEvent = parts.length > 7 ? parts[7] : "";
            String lastOutcome = parts.length > 8 ? parts[8] : "";
            robots.add(new RobotInfo(root, name, color, running, charging, battery, lastEvent, lastOutcome));
        }
        robots.sort(Comparator.comparing(RobotInfo::name, String.CASE_INSENSITIVE_ORDER));
        desktopEntries.sort(Comparator.comparing(FileInfo::path, String.CASE_INSENSITIVE_ORDER));
    }

    private void rebuildDesktopIcons() {
        Map<String, Point> old = new HashMap<>(iconPositions);
        icons.clear();
        int columns = Math.max(1, Math.min(8, (width - 24) / 88));
        DesktopIcon.Type[] appTypes = {
                DesktopIcon.Type.COMPUTER, DesktopIcon.Type.FILES, DesktopIcon.Type.TASK_MANAGER,
                DesktopIcon.Type.TERMINAL, DesktopIcon.Type.SYSTEM, DesktopIcon.Type.HELP,
                DesktopIcon.Type.SETTINGS, DesktopIcon.Type.MINESWEEPER, DesktopIcon.Type.SNAKE
        };
        String[] appIds = {"computer", "my-files", "task-manager", "terminal", "system", "help",
                "settings", "minesweeper", "snake"};
        String[] appNames = {"Robot Hub", "My Files", "Task Manager", "Terminal", "System Info",
                "Documentation", "Settings", "Minesweeper", "Snake"};
        String[] appColors = {"cyan", "amber", "blue", "green", "purple", "amber",
                "blue", "green", "cyan"};
        for (int i = 0; i < appTypes.length; i++) {
            int x = 12 + (i % columns) * 88;
            int y = 38 + (i / columns) * 86;
            addIcon(appIds[i], appNames[i], appTypes[i], null, appColors[i], x, y, old);
        }
        int slot = appTypes.length;
        for (RobotInfo robot : robots) {
            int x = 12 + (slot % columns) * 88;
            int y = 38 + (slot / columns) * 86;
            addIcon(robot.root(), robot.name(), DesktopIcon.Type.ROBOT,
                    robot.root(), robot.color(), x, y, old);
            slot++;
        }
        for (FileInfo entry : desktopEntries) {
            String relative = entry.path().substring("desktop/".length());
            if (relative.indexOf('/') >= 0) continue;
            int x = 12 + (slot % columns) * 88;
            int y = 38 + (slot / columns) * 86;
            addIcon(entry.path(), entry.name(),
                    entry.directory() ? DesktopIcon.Type.DESKTOP_FOLDER : DesktopIcon.Type.DESKTOP_FILE,
                    entry.path(), entry.directory() ? "amber" : "cyan", x, y, old);
            slot++;
        }
    }

    private void addIcon(String id, String label, DesktopIcon.Type type, String root,
                         String color, int x, int y, Map<String, Point> old) {
        Point point = old.get(id);
        int safeX = Math.max(0, Math.min(width - ICON_WIDTH, point == null ? x : point.x()));
        int safeY = Math.max(28, Math.min(desktopBottom() - ICON_HEIGHT,
                point == null ? y : point.y()));
        icons.add(new DesktopIcon(id, label, type, root, color, safeX, safeY));
    }

    private double uiCoordinateScale() {
        double guiScale = Math.max(1.0D, Minecraft.getInstance().getWindow().getGuiScale());
        double baseScale = guiScale >= 3.0D ? guiScale / 1.08D : guiScale;
        return baseScale / RobOSClientSettings.uiScale();
    }

    private MouseButtonEvent toUiEvent(MouseButtonEvent event) {
        double scale = uiCoordinateScale();
        return new MouseButtonEvent(event.x() * scale, event.y() * scale, event.buttonInfo());
    }

    @Override
    protected void init() {
        double scale = uiCoordinateScale();
        width = Math.max(1, (int) Math.round(Minecraft.getInstance().getWindow().getGuiScaledWidth() * scale));
        height = Math.max(1, (int) Math.round(Minecraft.getInstance().getWindow().getGuiScaledHeight() * scale));
        for (RobOSWindow window : windows) {
            if (window.maximized) {
                window.x = 6; window.y = 29;
                window.width = Math.max(1, width - 12);
                window.height = Math.max(1, height - TASKBAR_HEIGHT - 35);
                var restore = RobOSWindowGeometry.keepReachable(
                        new RobOSWindowGeometry.Bounds(window.restoreX, window.restoreY,
                                Math.max(1, window.restoreWidth), Math.max(1, window.restoreHeight)),
                        width, height, TASKBAR_HEIGHT, 80, TITLE_HEIGHT);
                window.restoreX = restore.x(); window.restoreY = restore.y();
                window.restoreWidth = restore.width(); window.restoreHeight = restore.height();
            } else {
                applyWindowBounds(window, RobOSWindowGeometry.keepReachable(
                        new RobOSWindowGeometry.Bounds(window.x, window.y, window.width, window.height),
                        width, height, TASKBAR_HEIGHT, 80, TITLE_HEIGHT));
            }
        }
        rebuildDesktopIcons();
        refreshEditorWidget();
    }

    @Override
    public void tick() {
        super.tick();
        if (bootTicks < 32) bootTicks++;

        // Fixed 20 Hz client updates; background game windows keep running, minimized
        // and closed windows do not consume any update work.
        for (RobOSWindow gameWindow : windows) {
            if (gameWindow.minimized) continue;
            if (gameWindow.minesweeper != null) gameWindow.minesweeper.tick();
            if (gameWindow.snake != null) gameWindow.snake.tick();
        }

        boolean taskManagerOpen = windows.stream().anyMatch(
                window -> window.type == RobOSWindow.Type.TASK_MANAGER && !window.minimized);
        if (taskManagerOpen && ++taskManagerRefreshTicks >= 20) {
            taskManagerRefreshTicks = 0;
            requestTaskManagerSnapshot(false);
        } else if (!taskManagerOpen) {
            taskManagerRefreshTicks = 0;
        }

        RobOSWindow active = focusedWindow();
        if (active == null) return;
        if (active.type == RobOSWindow.Type.FLOW) {
            if (active.flowDirty && ++active.autoSaveTicks >= 40) {
                active.autoSaveTicks = 0;
                saveFlowWindow(active);
            }
            return;
        }
        if (active.type != RobOSWindow.Type.EDITOR || editorWidget == null
                || !active.id.equals(editorWidgetWindowId)) return;

        String value = editorWidget.getValue();
        if (!value.equals(lastEditorValue)) {
            lastEditorValue = value;
            active.editorCode = value;
            active.status = "UNSAVED CHANGES";
            active.autoSaveTicks = 0;
        } else if (!value.equals(active.lastSentCode) && ++active.autoSaveTicks >= 20) {
            active.autoSaveTicks = 0;
            active.lastSentCode = value;
            active.editorCode = value;
            active.status = "SAVING...";
            sendAction("save", active, value);
        }
    }

    private boolean isBooting() {
        return bootTicks < 32;
    }

    private void clearForeignWidgetsForDocumentation() {
        RobOSWindow active = focusedWindow();
        if (active == null || active.type != RobOSWindow.Type.DOCUMENTATION || nameDialogOpen) return;
        if (editorWidget != null && editorWidgetWindowId != null) {
            RobOSWindow editor = findWindow(editorWidgetWindowId);
            if (editor != null) editor.editorCode = editorWidget.getValue();
        }
        // RobOS windows are drawn by RobOSScreen; native Screen widgets use absolute
        // screen coordinates, so a stale editor widget would float above the moved window.
        if (docsSearchWidget != null) {
            syncDocumentationSearchWidget();
            docsSearchWidget = null;
            docsSearchWidgetWindowId = null;
            docsSearchWidgetX = 0;
            docsSearchWidgetY = 0;
            docsSearchWidgetWidth = 0;
        }
        clearWidgets();
        setFocused(null);
        editorWidget = null;
        editorWidgetWindowId = null;
        nameDialogWidget = null;
    }

    private void clearDocumentationSearchWidget() {
        if (docsSearchWidget == null) return;
        RobOSWindow owner = findWindow(docsSearchWidgetWindowId);
        if (owner != null) DocumentationBrowser.updateSearchQuery(owner, docsSearchWidget.getValue());
        docsSearchWidget.setFocused(false);
        docsSearchWidget = null;
        docsSearchWidgetWindowId = null;
        docsSearchWidgetX = 0;
        docsSearchWidgetY = 0;
        docsSearchWidgetWidth = 0;
        clearWidgets();
        setFocused(null);
    }

    /**
     * The browser is custom-drawn, but text input must be a real Screen child.
     * Keep this widget visually transparent; DocumentationBrowser paints the visible text
     * and caret while Minecraft routes keyboard, selection, clipboard and IME input to it.
     */
    private void ensureDocumentationSearchWidget(RobOSWindow window) {
        if (window == null || window.type != RobOSWindow.Type.DOCUMENTATION
                || !window.docsSearchFocused || nameDialogOpen || contextMenuOpen) return;

        DocumentationBrowserLayout.Rect search =
                DocumentationBrowserLayout.calculate(window).search();
        int targetX = search.left() + 24;
        int targetY = search.top() + 3;
        int targetWidth = Math.max(24, search.width() - 68);
        boolean rebuild = docsSearchWidget == null
                || !window.id.equals(docsSearchWidgetWindowId)
                || docsSearchWidgetWidth != targetWidth;

        if (rebuild) {
            if (docsSearchWidget != null) clearDocumentationSearchWidget();
            docsSearchWidget = MultiLineEditBox.builder()
                    .setX(targetX)
                    .setY(targetY)
                    .setTextColor(0x00000000)
                    .setTextShadow(false)
                    .setCursorColor(0x00000000)
                    .setShowBackground(false)
                    .setShowDecorations(false)
                    .build(font, targetWidth, 17, Component.literal("Search documentation"));
            docsSearchWidget.setCharacterLimit(80);
            docsSearchWidget.setLineLimit(1);
            docsSearchWidget.setValue(window.docsSearchQuery);
            docsSearchWidget.setValueListener(value ->
                    DocumentationBrowser.updateSearchQuery(window, value));
            docsSearchWidgetWindowId = window.id;
            docsSearchWidgetWidth = targetWidth;
            addRenderableWidget(docsSearchWidget);
        }

        docsSearchWidgetX = targetX;
        docsSearchWidgetY = targetY;
        docsSearchWidget.setX(targetX);
        docsSearchWidget.setY(targetY);
        if (!docsSearchWidget.getValue().equals(window.docsSearchQuery)) {
            docsSearchWidget.setValue(window.docsSearchQuery);
        }
        docsSearchWidget.setFocused(true);
        setFocused(docsSearchWidget);
    }

    private void syncDocumentationSearchWidget() {
        if (docsSearchWidget == null) return;
        RobOSWindow owner = findWindow(docsSearchWidgetWindowId);
        if (owner != null) DocumentationBrowser.updateSearchQuery(owner, docsSearchWidget.getValue());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        graphics.pose().pushMatrix();
        graphics.pose().scale((float) (1.0D / uiCoordinateScale()), (float) (1.0D / uiCoordinateScale()));
        if (isBooting()) {
            drawBootScreen(graphics);
            graphics.pose().popMatrix();
            return;
        }
        RobOSWindow activeInputWindow = focusedWindow();
        if (activeInputWindow != null && activeInputWindow.type == RobOSWindow.Type.DOCUMENTATION
                && activeInputWindow.docsSearchFocused) {
            ensureDocumentationSearchWidget(activeInputWindow);
        }
        drawDesktop(graphics);
        List<RobOSWindow> visible = windows.stream()
                .filter(w -> !w.minimized)
                .sorted(Comparator.comparingInt(w -> w.z))
                .toList();
        for (RobOSWindow window : visible) {
            drawWindow(graphics, window);
            if (window.type == RobOSWindow.Type.EDITOR && window.id.equals(editorWidgetWindowId)
                    && isPythonFile(window.filePath)) {
                drawPythonEditor(graphics, window);
            }
        }
        if (draggingFilePath != null) {
            String label = draggingFilePath.substring(draggingFilePath.lastIndexOf('/') + 1);
            graphics.fill((int) dragMouseX + 7, (int) dragMouseY + 7,
                    (int) dragMouseX + 118, (int) dragMouseY + 25, 0xE815354B);
            graphics.fill((int) dragMouseX + 7, (int) dragMouseY + 7,
                    (int) dragMouseX + 118, (int) dragMouseY + 8, RobOSTheme.CYAN);
            graphics.text(font, shorten(label, 100), (int) dragMouseX + 12,
                    (int) dragMouseY + 12, RobOSTheme.TEXT, false);
        }
        if (startMenuOpen) drawStartMenu(graphics);
        if (contextMenuOpen) drawContextMenu(graphics);
        if (nameDialogOpen) drawNameDialog(graphics);
        RobOSWindow activeRenderWindow = focusedWindow();
        boolean docsOwnsRenderSurface = activeRenderWindow != null
                && activeRenderWindow.type == RobOSWindow.Type.DOCUMENTATION && !nameDialogOpen;
        if (!docsOwnsRenderSurface) super.extractRenderState(graphics);
        graphics.pose().popMatrix();
    }

    private void drawBootScreen(GuiGraphicsExtractor graphics) {
        graphics.fill(0, 0, width, height, 0xFF050D18);
        int cx = width / 2, cy = height / 2;
        drawPixelLogo(graphics, cx - 20, cy - 58, 2);
        graphics.text(font, "ROBOS", cx - font.width("ROBOS") / 2, cy - 10, RobOSTheme.CYAN, false);
        graphics.text(font, "PERSONAL ROBOT OPERATING SYSTEM",
                cx - font.width("PERSONAL ROBOT OPERATING SYSTEM") / 2,
                cy + 7, RobOSTheme.MUTED, false);
        String[] lines = {"DISPLAY SERVICES", "ROBOT DISCOVERY", "MOUNTING FILE SYSTEM", "DESKTOP READY"};
        int current = Math.min(lines.length - 1, bootTicks / 8);
        for (int i = 0; i < lines.length; i++) {
            graphics.text(font, (i <= current ? "✓ " : "  ") + lines[i],
                    cx - 72, cy + 34 + i * 12, i <= current ? RobOSTheme.TEXT : 0xFF355064, false);
        }
        int bw = Math.min(220, Math.max(130, width - 40));
        graphics.fill(cx - bw / 2, cy + 91, cx + bw / 2, cy + 96, RobOSTheme.BORDER);
        graphics.fill(cx - bw / 2 + 1, cy + 92, cx - bw / 2 + 1 + (bw - 2) * bootTicks / 32,
                cy + 95, RobOSTheme.CYAN);
        graphics.text(font, "FABRIC 26.4  /  ROBOS DESKTOP",
                cx - font.width("FABRIC 26.4  /  ROBOS DESKTOP") / 2,
                cy + 108, RobOSTheme.MUTED, false);
    }

    private void drawDesktop(GuiGraphicsExtractor graphics) {
        graphics.fill(0, 0, width, height, RobOSTheme.BACKGROUND);
        // Subtle technical grid and decorative illuminated corner traces.
        for (int x = 0; x < width; x += 32) graphics.fill(x, 0, x + 1, height - TASKBAR_HEIGHT, 0x142A7897);
        for (int y = 0; y < height - TASKBAR_HEIGHT; y += 32) graphics.fill(0, y, width, y + 1, 0x142A7897);
        graphics.fill(0, 0, width, 25, 0xE9081929);
        graphics.fill(0, 24, width, 25, RobOSTheme.CYAN_DIM);
        drawPixelLogo(graphics, 9, 6, 1);
        graphics.text(font, "ROBOS", 29, 8, RobOSTheme.CYAN, false);
        graphics.text(font, "DESKTOP", 77, 8, RobOSTheme.MUTED, false);
        String connected = robots.size() + " ROBOT" + (robots.size() == 1 ? "" : "S") + " CONNECTED";
        graphics.text(font, connected, Math.max(150, width - font.width(connected) - 12),
                8, robots.isEmpty() ? RobOSTheme.AMBER : RobOSTheme.GREEN, false);

        for (DesktopIcon icon : icons) drawDesktopIcon(graphics, icon);

        // Bottom taskbar.
        int taskY = height - TASKBAR_HEIGHT;
        graphics.fill(0, taskY, width, height, 0xF0091725);
        graphics.fill(0, taskY, width, taskY + 1, RobOSTheme.CYAN_DIM);
        graphics.fill(8, taskY + 6, 58, height - 5, startMenuOpen ? RobOSTheme.PANEL_HOVER : RobOSTheme.PANEL);
        graphics.text(font, "◈  START", 14, taskY + 11, RobOSTheme.CYAN, false);

        int tx = 66;
        List<RobOSWindow> open = windows.stream().sorted(Comparator.comparingInt(w -> w.z)).toList();
        for (RobOSWindow window : open) {
            if (tx + 104 > width - 76) break;
            int right = tx + 100;
            boolean selected = window.id.equals(focusedWindowId) && !window.minimized;
            graphics.fill(tx, taskY + 5, right, height - 5,
                    selected ? RobOSTheme.PANEL_HOVER : 0xFF142537);
            graphics.fill(tx, taskY + 5, right, taskY + 6,
                    selected ? RobOSTheme.CYAN : RobOSTheme.BORDER);
            graphics.text(font, shorten(window.title, 88), tx + 6, taskY + 11,
                    selected ? RobOSTheme.CYAN : RobOSTheme.TEXT, false);
            tx += 104;
        }

        String clock = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"));
        graphics.fill(width - 66, taskY + 5, width - 6, height - 5, 0xFF142537);
        graphics.text(font, clock, width - 47, taskY + 11, RobOSTheme.TEXT, false);
    }

    private void drawDesktopIcon(GuiGraphicsExtractor graphics, DesktopIcon icon) {
        boolean selected = icon.id.equals(selectedIconId);
        int x = icon.x, y = icon.y;
        if (selected) graphics.fill(x - 3, y - 3, x + ICON_WIDTH - 3, y + ICON_HEIGHT - 2, 0x7040CDE8);
        int accent = icon.type == DesktopIcon.Type.ROBOT
                ? RobOSTheme.accent(icon.color) : appAccent(icon.type);
        if (icon.type == DesktopIcon.Type.ROBOT) {
            drawRobotAvatar(graphics, x + 23, y + 9, accent, 0);
        } else {
            drawAppIcon(graphics, x + 17, y + 3, icon.type, accent);
        }
        String label = shorten(icon.label, ICON_WIDTH);
        graphics.text(font, label, x + (ICON_WIDTH - font.width(label)) / 2, y + 51,
                RobOSTheme.TEXT, false);
        if (icon.type == DesktopIcon.Type.ROBOT) {
            RobotInfo robot = findRobot(icon.root);
            if (robot != null) {
                String state = robot.running() ? "RUNNING" : robot.charging() ? "CHARGING" : "IDLE";
                graphics.text(font, state, x + (ICON_WIDTH - font.width(state)) / 2, y + 63,
                        robot.running() ? RobOSTheme.GREEN : RobOSTheme.MUTED, false);
            }
        } else {
            graphics.text(font, "APP", x + 29, y + 63, RobOSTheme.MUTED, false);
        }
    }

    private void drawAppIcon(GuiGraphicsExtractor graphics, int x, int y, DesktopIcon.Type type, int accent) {
        graphics.fill(x, y + 4, x + 42, y + 42, 0xFF0B2033);
        graphics.fill(x, y + 4, x + 42, y + 5, accent);
        graphics.fill(x, y + 41, x + 42, y + 42, RobOSTheme.BORDER);
        switch (type) {
            case FILES -> {
                graphics.fill(x + 7, y + 12, x + 35, y + 34, accent);
                graphics.fill(x + 8, y + 9, x + 22, y + 16, accent);
                graphics.fill(x + 11, y + 18, x + 31, y + 30, 0xFF071321);
            }
            case DESKTOP_FILE -> {
                graphics.fill(x + 11, y + 8, x + 31, y + 35, accent);
                graphics.fill(x + 15, y + 15, x + 27, y + 17, 0xFF071321);
                graphics.fill(x + 15, y + 21, x + 27, y + 23, 0xFF071321);
                graphics.fill(x + 15, y + 27, x + 24, y + 29, 0xFF071321);
            }
            case DESKTOP_FOLDER -> {
                graphics.fill(x + 7, y + 13, x + 35, y + 34, accent);
                graphics.fill(x + 8, y + 9, x + 22, y + 16, accent);
                graphics.fill(x + 10, y + 18, x + 32, y + 30, 0xFF071321);
            }
            case COMPUTER -> {
                graphics.fill(x + 7, y + 10, x + 35, y + 29, accent);
                graphics.fill(x + 10, y + 13, x + 32, y + 26, 0xFF071321);
                graphics.fill(x + 19, y + 29, x + 23, y + 35, RobOSTheme.TEXT);
                graphics.fill(x + 13, y + 35, x + 29, y + 37, accent);
            }
            case TERMINAL -> {
                graphics.text(font, ">_", x + 8, y + 16, accent, false);
                graphics.fill(x + 8, y + 31, x + 32, y + 33, RobOSTheme.MUTED);
            }
            case SYSTEM -> {
                graphics.fill(x + 11, y + 11, x + 31, y + 31, accent);
                graphics.fill(x + 16, y + 16, x + 26, y + 26, 0xFF071321);
                graphics.fill(x + 19, y + 5, x + 23, y + 11, RobOSTheme.CYAN);
            }
            case HELP -> {
                graphics.fill(x + 11, y + 9, x + 31, y + 34, accent);
                graphics.fill(x + 15, y + 13, x + 27, y + 15, 0xFF071321);
                graphics.fill(x + 15, y + 19, x + 27, y + 21, 0xFF071321);
            }
            case SETTINGS -> {
                graphics.fill(x + 10, y + 10, x + 32, y + 32, accent);
                graphics.fill(x + 16, y + 16, x + 26, y + 26, 0xFF071321);
                graphics.fill(x + 19, y + 5, x + 23, y + 10, accent);
                graphics.fill(x + 19, y + 32, x + 23, y + 37, accent);
            }
            case TASK_MANAGER -> {
                graphics.fill(x + 9, y + 10, x + 33, y + 34, accent);
                graphics.fill(x + 13, y + 14, x + 29, y + 16, 0xFF071321);
                graphics.fill(x + 13, y + 19, x + 29, y + 21, 0xFF071321);
                graphics.fill(x + 13, y + 24, x + 29, y + 26, 0xFF071321);
                graphics.fill(x + 13, y + 29, x + 21, y + 31, 0xFF071321);
                graphics.fill(x + 6, y + 13, x + 9, y + 16, RobOSTheme.GREEN);
                graphics.fill(x + 6, y + 22, x + 9, y + 25, RobOSTheme.GREEN);
            }
            case MINESWEEPER -> {
                graphics.fill(x + 9, y + 9, x + 33, y + 33, 0xFF25394A);
                graphics.fill(x + 12, y + 12, x + 19, y + 19, accent);
                graphics.fill(x + 22, y + 12, x + 29, y + 19, 0xFF4E6B7F);
                graphics.fill(x + 12, y + 22, x + 19, y + 29, 0xFF4E6B7F);
                graphics.text(font, "X", x + 22, y + 22, RobOSTheme.RED, false);
            }
            case SNAKE -> {
                graphics.fill(x + 8, y + 9, x + 34, y + 34, 0xFF142A35);
                graphics.fill(x + 12, y + 13, x + 19, y + 20, accent);
                graphics.fill(x + 19, y + 20, x + 26, y + 27, accent);
                graphics.fill(x + 26, y + 20, x + 33, y + 27, accent);
                graphics.fill(x + 27, y + 11, x + 32, y + 16, RobOSTheme.RED);
            }
            default -> { }
        }
    }

    private void drawGameButton(GuiGraphicsExtractor graphics, int x, int y, int width,
                                 String label, boolean selected) {
        graphics.fill(x, y, x + width, y + 19, selected ? RobOSTheme.PANEL_HOVER : 0xFF142A3D);
        graphics.fill(x, y, x + width, y + 1, selected ? RobOSTheme.CYAN : RobOSTheme.BORDER);
        graphics.text(font, label, x + (width - font.width(label)) / 2, y + 6,
                selected ? RobOSTheme.CYAN : RobOSTheme.TEXT, false);
    }

    private int minesweeperCellSize(RobOSWindow window) {
        RobOSMinesweeper game = window.minesweeper;
        if (game == null) return 12;
        int widthFit = Math.max(1, (window.width - 30) / game.columns());
        int heightFit = Math.max(1, (window.height - 116) / game.rows());
        return Math.max(10, Math.min(24, Math.min(widthFit, heightFit)));
    }

    private int minesweeperBoardX(RobOSWindow window, int cellSize) {
        return window.x + (window.width - window.minesweeper.columns() * cellSize) / 2;
    }

    private int minesweeperBoardY(RobOSWindow window) { return window.y + 91; }

    private void drawMinesweeper(GuiGraphicsExtractor graphics, RobOSWindow window) {
        RobOSMinesweeper game = window.minesweeper;
        if (game == null) return;
        int controlsY = window.y + 37, controlsX = window.x + 12;
        drawGameButton(graphics, controlsX, controlsY, 62, "EASY",
                game.difficulty() == RobOSMinesweeper.Difficulty.BEGINNER);
        drawGameButton(graphics, controlsX + 67, controlsY, 74, "CLASSIC",
                game.difficulty() == RobOSMinesweeper.Difficulty.CLASSIC);
        drawGameButton(graphics, controlsX + 146, controlsY, 66, "EXPERT",
                game.difficulty() == RobOSMinesweeper.Difficulty.EXPERT);
        drawGameButton(graphics, controlsX + 220, controlsY, 58, "RESET", false);

        String counters = "MINES " + game.remainingMines() + "    TIME "
                + String.format(java.util.Locale.ROOT, "%02d:%02d",
                game.elapsedSeconds() / 60, game.elapsedSeconds() % 60);
        graphics.text(font, counters, controlsX, window.y + 65, RobOSTheme.MUTED, false);
        String state = game.isWon() ? "BOARD CLEARED"
                : game.isGameOver() ? "MINE DETONATED — PRESS RESET"
                : !game.isGenerated() ? "REVEAL A TILE TO START" : "LEFT: REVEAL   RIGHT: FLAG   R: RESET";
        graphics.text(font, shorten(state, window.width - 28), controlsX, window.y + 77,
                game.isWon() ? RobOSTheme.GREEN : game.isGameOver() ? RobOSTheme.RED : RobOSTheme.MUTED, false);

        int cellSize = minesweeperCellSize(window);
        int boardX = minesweeperBoardX(window, cellSize);
        int boardY = minesweeperBoardY(window);
        int columns = game.columns(), rows = game.rows();
        graphics.fill(boardX - 3, boardY - 3, boardX + columns * cellSize + 3,
                boardY + rows * cellSize + 3, RobOSTheme.BORDER);

        for (int row = 0; row < rows; row++) {
            for (int column = 0; column < columns; column++) {
                int cellX = boardX + column * cellSize, cellY = boardY + row * cellSize;
                RobOSMinesweeper.CellState cell = game.cellState(row, column);
                int background = switch (cell) {
                    case HIDDEN, FLAGGED -> 0xFF29465B;
                    case REVEALED -> 0xFF132B3D;
                    case MINE -> 0xFF572C39;
                    case EXPLODED -> 0xFF8E243B;
                };
                graphics.fill(cellX, cellY, cellX + cellSize - 1, cellY + cellSize - 1, background);
                if (cell == RobOSMinesweeper.CellState.HIDDEN || cell == RobOSMinesweeper.CellState.FLAGGED) {
                    graphics.fill(cellX, cellY, cellX + cellSize - 1, cellY + 1, 0xFF52758A);
                    graphics.fill(cellX, cellY, cellX + 1, cellY + cellSize - 1, 0xFF52758A);
                    graphics.fill(cellX, cellY + cellSize - 2, cellX + cellSize - 1,
                            cellY + cellSize - 1, 0xFF0A1B28);
                    graphics.fill(cellX + cellSize - 2, cellY, cellX + cellSize - 1,
                            cellY + cellSize - 1, 0xFF0A1B28);
                }

                String symbol = "";
                int color = RobOSTheme.TEXT;
                if (cell == RobOSMinesweeper.CellState.FLAGGED) {
                    symbol = "F";
                    color = RobOSTheme.AMBER;
                } else if (cell == RobOSMinesweeper.CellState.MINE
                        || cell == RobOSMinesweeper.CellState.EXPLODED) {
                    symbol = "X";
                    color = cell == RobOSMinesweeper.CellState.EXPLODED ? RobOSTheme.TEXT : RobOSTheme.RED;
                } else if (cell == RobOSMinesweeper.CellState.REVEALED) {
                    int adjacent = game.adjacentMines(row, column);
                    if (adjacent > 0) {
                        symbol = Integer.toString(adjacent);
                        color = switch (adjacent) {
                            case 1 -> 0xFF63B9FF;
                            case 2 -> 0xFF63E6A9;
                            case 3 -> 0xFFFF7A88;
                            case 4 -> 0xFFB99AFF;
                            case 5 -> 0xFFFFB86B;
                            case 6 -> 0xFF69DDE5;
                            case 7 -> 0xFFE4EDF4;
                            default -> 0xFFB6C4CE;
                        };
                    }
                }
                if (!symbol.isEmpty()) {
                    graphics.text(font, symbol, cellX + (cellSize - font.width(symbol)) / 2,
                            cellY + Math.max(1, (cellSize - 8) / 2), color, false);
                }
            }
        }
    }

    private int snakeCellSize(RobOSWindow window) {
        int widthFit = Math.max(1, (window.width - 30) / RobOSSnake.GRID_WIDTH);
        int heightFit = Math.max(1, (window.height - 108) / RobOSSnake.GRID_HEIGHT);
        return Math.max(10, Math.min(23, Math.min(widthFit, heightFit)));
    }

    private int snakeBoardX(RobOSWindow window, int cellSize) {
        return window.x + (window.width - RobOSSnake.GRID_WIDTH * cellSize) / 2;
    }

    private int snakeBoardY(RobOSWindow window) { return window.y + 78; }

    private void drawSnake(GuiGraphicsExtractor graphics, RobOSWindow window) {
        RobOSSnake game = window.snake;
        if (game == null) return;
        int controlsY = window.y + 37, controlsX = window.x + 12;
        drawGameButton(graphics, controlsX, controlsY, 70, "RESTART", false);
        drawGameButton(graphics, controlsX + 76, controlsY, 70,
                game.isPaused() ? "RESUME" : "PAUSE", game.isPaused());
        graphics.text(font, "WASD / ARROWS   SPACE: PAUSE   R: RESTART",
                controlsX + 157, controlsY + 6, RobOSTheme.MUTED, false);
        String stats = "SCORE " + game.score() + "    SPEED " + game.speedLevel()
                + "    TIME " + String.format(java.util.Locale.ROOT, "%02d:%02d",
                game.elapsedSeconds() / 60, game.elapsedSeconds() % 60);
        graphics.text(font, stats, controlsX, window.y + 66, RobOSTheme.MUTED, false);

        int cellSize = snakeCellSize(window);
        int boardX = snakeBoardX(window, cellSize), boardY = snakeBoardY(window);
        int boardWidth = RobOSSnake.GRID_WIDTH * cellSize;
        int boardHeight = RobOSSnake.GRID_HEIGHT * cellSize;
        graphics.fill(boardX - 3, boardY - 3, boardX + boardWidth + 3,
                boardY + boardHeight + 3, RobOSTheme.BORDER);
        graphics.fill(boardX, boardY, boardX + boardWidth, boardY + boardHeight, 0xFF081B25);
        for (int row = 0; row < RobOSSnake.GRID_HEIGHT; row++) {
            for (int column = 0; column < RobOSSnake.GRID_WIDTH; column++) {
                if (((row + column) & 1) == 0) {
                    int cellX = boardX + column * cellSize, cellY = boardY + row * cellSize;
                    graphics.fill(cellX, cellY, cellX + cellSize, cellY + cellSize, 0xFF0D2430);
                }
            }
        }

        RobOSSnake.Cell food = game.food();
        if (food != null) {
            int foodX = boardX + food.x() * cellSize, foodY = boardY + food.y() * cellSize;
            graphics.fill(foodX + 3, foodY + 3, foodX + cellSize - 3,
                    foodY + cellSize - 3, RobOSTheme.RED);
        }
        List<RobOSSnake.Cell> body = game.body();
        for (int index = body.size() - 1; index >= 0; index--) {
            RobOSSnake.Cell segment = body.get(index);
            int cellX = boardX + segment.x() * cellSize, cellY = boardY + segment.y() * cellSize;
            boolean head = index == 0;
            int inset = head ? 1 : 2;
            graphics.fill(cellX + inset, cellY + inset, cellX + cellSize - inset,
                    cellY + cellSize - inset, head ? RobOSTheme.CYAN : RobOSTheme.CYAN_DIM);
            if (head) {
                graphics.fill(cellX + cellSize / 3, cellY + cellSize / 3,
                        cellX + cellSize / 3 + 2, cellY + cellSize / 3 + 2, 0xFF07111F);
                graphics.fill(cellX + (cellSize * 2) / 3, cellY + cellSize / 3,
                        cellX + (cellSize * 2) / 3 + 2, cellY + cellSize / 3 + 2, 0xFF07111F);
            }
        }

        if (game.isFinished() || game.isPaused()) {
            int bannerY = boardY + boardHeight / 2 - 15;
            graphics.fill(boardX + 24, bannerY, boardX + boardWidth - 24, bannerY + 30, 0xE9081929);
            String message = game.isWon() ? "BOARD CLEARED"
                    : game.isGameOver() ? "GAME OVER — PRESS R" : "PAUSED — PRESS SPACE";
            graphics.text(font, message, boardX + (boardWidth - font.width(message)) / 2,
                    bannerY + 10, game.isGameOver() ? RobOSTheme.RED : RobOSTheme.CYAN, false);
        }
    }

    private boolean handleMinesweeperClick(RobOSWindow window, double mouseX, double mouseY, int button) {
        RobOSMinesweeper game = window.minesweeper;
        if (game == null) return true;
        int controlsY = window.y + 37, controlsX = window.x + 12;
        if (button == InputConstants.MOUSE_BUTTON_LEFT && inside(mouseX, mouseY, controlsX, controlsY, 62, 19)) {
            game.restart(RobOSMinesweeper.Difficulty.BEGINNER);
            return true;
        }
        if (button == InputConstants.MOUSE_BUTTON_LEFT && inside(mouseX, mouseY, controlsX + 67, controlsY, 74, 19)) {
            game.restart(RobOSMinesweeper.Difficulty.CLASSIC);
            return true;
        }
        if (button == InputConstants.MOUSE_BUTTON_LEFT && inside(mouseX, mouseY, controlsX + 146, controlsY, 66, 19)) {
            game.restart(RobOSMinesweeper.Difficulty.EXPERT);
            return true;
        }
        if (button == InputConstants.MOUSE_BUTTON_LEFT && inside(mouseX, mouseY, controlsX + 220, controlsY, 58, 19)) {
            game.restart();
            return true;
        }
        int cellSize = minesweeperCellSize(window);
        int boardX = minesweeperBoardX(window, cellSize), boardY = minesweeperBoardY(window);
        int column = (int) ((mouseX - boardX) / cellSize);
        int row = (int) ((mouseY - boardY) / cellSize);
        if (row >= 0 && row < game.rows() && column >= 0 && column < game.columns()
                && inside(mouseX, mouseY, boardX, boardY,
                game.columns() * cellSize, game.rows() * cellSize)) {
            if (button == InputConstants.MOUSE_BUTTON_RIGHT) game.toggleFlag(row, column);
            else if (button == InputConstants.MOUSE_BUTTON_LEFT) game.reveal(row, column);
        }
        return true;
    }

    private boolean handleSnakeClick(RobOSWindow window, double mouseX, double mouseY, int button) {
        if (button != InputConstants.MOUSE_BUTTON_LEFT || window.snake == null) return true;
        int controlsY = window.y + 37, controlsX = window.x + 12;
        if (inside(mouseX, mouseY, controlsX, controlsY, 70, 19)) {
            window.snake.restart();
            return true;
        }
        if (inside(mouseX, mouseY, controlsX + 76, controlsY, 70, 19)) {
            window.snake.togglePaused();
        }
        return true;
    }

    private void drawWindow(GuiGraphicsExtractor graphics, RobOSWindow window) {
        int x = window.x, y = window.y, w = window.width, h = window.height;
        boolean focused = window.id.equals(focusedWindowId);
        graphics.fill(x - 2, y - 2, x + w + 2, y + h + 2, 0xA0000000);
        graphics.fill(x, y, x + w, y + h, RobOSTheme.BACKGROUND_ALT);
        graphics.fill(x, y, x + w, y + 1, focused ? RobOSTheme.CYAN : RobOSTheme.BORDER);
        graphics.fill(x, y + h - 1, x + w, y + h, RobOSTheme.BORDER);
        graphics.fill(x, y, x + 1, y + h, RobOSTheme.BORDER);
        graphics.fill(x + w - 1, y, x + w, y + h, RobOSTheme.BORDER);
        graphics.fill(x + 1, y + 1, x + w - 1, y + TITLE_HEIGHT,
                focused ? 0xFF122B40 : 0xFF0D2032);
        graphics.text(font, "◈", x + 8, y + 7, RobOSTheme.CYAN, false);
        graphics.text(font, shorten(window.title, w - 80), x + 22, y + 7, RobOSTheme.TEXT, false);
        drawWindowButton(graphics, x + w - 39, y + 4, false);
        drawWindowButton(graphics, x + w - 20, y + 4, true);
        graphics.fill(x + 8, y + 27, x + w - 8, y + 28, RobOSTheme.BORDER);
        if (!window.maximized) drawResizeGrip(graphics, window);

        switch (window.type) {
            case WORKSPACE -> drawWorkspace(graphics, window);
            case EDITOR -> drawEditorFrame(graphics, window);
            case FLOW -> drawFlowEditor(graphics, window);
            case DOCUMENTATION -> DocumentationBrowser.draw(graphics, font, window);
            case SETTINGS -> drawSettings(graphics, window);
            case LOGS -> drawLogs(graphics, window);
            case FILE_VIEWER -> drawFileViewer(graphics, window);
            case TERMINAL -> drawTerminal(graphics, window);
            case SYSTEM -> drawSystemInfo(graphics, window);
            case HUB -> drawHub(graphics, window);
            case TASK_MANAGER -> drawTaskManager(graphics, window);
            case MINESWEEPER -> drawMinesweeper(graphics, window);
            case SNAKE -> drawSnake(graphics, window);
        }
    }

    private void drawWindowButton(GuiGraphicsExtractor graphics, int x, int y, boolean close) {
        graphics.fill(x, y, x + 15, y + 14, close ? 0xFF5A2637 : 0xFF1D4056);
        graphics.fill(x, y, x + 15, y + 1, close ? RobOSTheme.RED : RobOSTheme.CYAN_DIM);
        if (close) {
            // A true diagonal X (the old vertical stroke looked like a T).
            for (int i = 0; i < 7; i++) {
                graphics.fill(x + 4 + i, y + 4 + i, x + 5 + i, y + 5 + i, RobOSTheme.TEXT);
                graphics.fill(x + 10 - i, y + 4 + i, x + 11 - i, y + 5 + i, RobOSTheme.TEXT);
            }
        } else {
            graphics.fill(x + 4, y + 7, x + 11, y + 8, RobOSTheme.TEXT);
        }
    }



    private void showContextMenu(String title, List<String> labels, List<String> actions,
                                 double mouseX, double mouseY) {
        contextMenuTitle = title == null ? "ROBOS" : title;
        contextMenuLabels.clear();
        contextMenuActions.clear();
        contextMenuLabels.addAll(labels);
        contextMenuActions.addAll(actions);
        contextMenuWidth = 190;
        contextMenuHeight = 24 + contextMenuLabels.size() * 21;
        contextMenuX = Math.max(4, Math.min((int) mouseX + 5, width - contextMenuWidth - 4));
        contextMenuY = Math.max(28, Math.min((int) mouseY + 5,
                height - TASKBAR_HEIGHT - contextMenuHeight - 4));
        contextMenuAnchorX = (int) mouseX;
        contextMenuAnchorY = (int) mouseY;
        contextMenuOpen = !contextMenuLabels.isEmpty();
    }

    private int contextMenuItemAt(double mouseX, double mouseY) {
        if (!inside(mouseX, mouseY, contextMenuX, contextMenuY + 22,
                contextMenuWidth, contextMenuLabels.size() * 21)) return -1;
        int index = (int) ((mouseY - contextMenuY - 22) / 21.0D);
        return index >= 0 && index < contextMenuActions.size() ? index : -1;
    }

    private String relativeToRobot(String root, String virtualPath) {
        if (root == null || virtualPath == null || !virtualPath.startsWith(root + "/")) return "";
        return virtualPath.substring(root.length() + 1);
    }

    private boolean robotFileExists(String robotRoot, String relativePath) {
        if (robotRoot == null || relativePath == null) return false;
        String expectedPath = robotRoot + "/" + relativePath;
        for (String line : entriesText.split("\\R")) {
            String[] parts = line.split("\\|", 3);
            if (parts.length >= 2 && parts[0].equals("F") && parts[1].equals(expectedPath)) return true;
        }
        return false;
    }

    private void editPythonWithRobOSFlow(String robotRoot, String pythonFile) {
        if (robotRoot == null || pythonFile == null ||
                !pythonFile.startsWith(robotRoot + "/") ||
                !pythonFile.toLowerCase(java.util.Locale.ROOT).endsWith(".py")) {
            status = "INVALID PYTHON FILE";
            return;
        }
        String relativePython = relativeToRobot(robotRoot, pythonFile);
        String pairedFlow = relativePython.substring(0, relativePython.length() - 3) + ".rflow";
        if (robotFileExists(robotRoot, pairedFlow)) {
            requestFile(robotRoot, pairedFlow);
            return;
        }
        if (pendingOpenFile != null) {
            status = "WAITING FOR FILE SYSTEM";
            return;
        }
        pendingRobotRoot = robotRoot;
        pendingOpenFile = robotRoot + "/" + pairedFlow;
        status = "CREATING " + pairedFlow;
        ClientPlayNetworking.send(new ComputerActionPayload(
                computerPos, "create_file", pendingOpenFile, ""));
    }


    private String parentDirectory(String relativePath) {
        if (relativePath == null) return "";
        int slash = relativePath.lastIndexOf('/');
        return slash < 0 ? "" : relativePath.substring(0, slash);
    }

    private FileInfo visibleFileAt(RobOSWindow window, double mouseX, double mouseY) {
        if (window == null || window.type != RobOSWindow.Type.WORKSPACE) return null;
        int listY = window.y + 60 + (window.currentDirectory.isEmpty() ? 0 : 15);
        if (mouseY < listY || mouseY >= window.y + window.height - 25) return null;
        return fileAt(window, mouseX, mouseY);
    }

    private void showDesktopContextMenu(double mouseX, double mouseY) {
        contextMenuRobotRoot = "desktop";
        contextMenuDirectory = "";
        contextMenuPath = null;
        contextMenuTargetDirectory = false;
        contextMenuWindowId = null;
        contextMenuDesktopIconId = null;
        showContextMenu("DESKTOP", List.of(
                "New file…", "New folder…", "Open My Files", "Refresh desktop"
        ), List.of("new-file", "new-folder", "desktop-open-folder", "refresh"),
                mouseX, mouseY);
    }

    private boolean canDeleteWorkspacePath(FileInfo target) {
        if (target == null || contextMenuRobotRoot == null) return false;
        String relative = relativeToRobot(contextMenuRobotRoot, target.path());
        if ("desktop".equals(contextMenuRobotRoot)) return !relative.isBlank();
        if (target.directory()) return !relative.isBlank() && !relative.equals("logs");
        return !relative.isBlank() && !relative.equals("main.py") &&
                !relative.equals("logs/latest.log") && !relative.equals("logs");
    }

    private void showWorkspaceContextMenu(RobOSWindow window, double mouseX, double mouseY) {
        if (window == null || window.robotRoot == null) return;
        FileInfo target = visibleFileAt(window, mouseX, mouseY);
        contextMenuWindowId = window.id;
        contextMenuRobotRoot = window.robotRoot;
        contextMenuPath = target == null ? null : target.path();
        contextMenuTargetDirectory = target != null && target.directory();

        if ("desktop".equals(window.robotRoot)) {
            if (target == null) {
                contextMenuDirectory = window.currentDirectory;
                showContextMenu(window.currentDirectory.isEmpty() ? "MY FILES" : window.currentDirectory,
                        List.of("New file…", "New folder…", "Refresh"),
                        List.of("new-file", "new-folder", "refresh"), mouseX, mouseY);
                return;
            }
            String desktopRelative = relativeToRobot("desktop", target.path());
            contextMenuDirectory = target.directory() ? desktopRelative : parentDirectory(desktopRelative);
            if (target.directory()) {
                showContextMenu(target.name(),
                        List.of("Open folder", "New file here…", "New folder here…", "Rename / move…", "Delete folder"),
                        List.of("open-folder", "new-file", "new-folder", "desktop-rename", "delete-path"),
                        mouseX, mouseY);
            } else {
                showContextMenu(target.name(),
                        List.of("Open file", "Rename / move…", "Delete file"),
                        List.of("open-selected", "desktop-rename", "delete-path"), mouseX, mouseY);
            }
            return;
        }

        if (target == null) {
            contextMenuDirectory = window.currentDirectory;
            showContextMenu(window.currentDirectory.isEmpty() ? "ROBOT FILES" : window.currentDirectory,
                    List.of("New file…", "New folder…", "New workflow from template…", "Refresh"),
                    List.of("new-file", "new-folder", "new-flow-template", "refresh"), mouseX, mouseY);
            return;
        }

        String relative = relativeToRobot(window.robotRoot, target.path());
        contextMenuDirectory = target.directory() ? relative : parentDirectory(relative);
        if (target.directory()) {
            showContextMenu(target.name(), List.of(
                    "Open folder", "New file here…", "New folder here…",
                    "New workflow from template…", "Delete folder"
            ), List.of("open-folder", "new-file", "new-folder", "new-flow-template", "delete-path"),
                    mouseX, mouseY);
            return;
        }

        String lower = target.name().toLowerCase(java.util.Locale.ROOT);
        boolean deletable = canDeleteWorkspacePath(target);
        if (lower.endsWith(".py")) {
            List<String> labels = new ArrayList<>(List.of(
                    "Open with Python", "Edit with RobOS Flow", "Import to RobOS Flow",
                    "New file here…", "New folder here…"));
            List<String> actions = new ArrayList<>(List.of(
                    "open-python", "edit-flow", "import-flow-python", "new-file", "new-folder"));
            if (deletable) { labels.add("Delete file"); actions.add("delete-path"); }
            showContextMenu(target.name(), labels, actions, mouseX, mouseY);
        } else if (lower.endsWith(".rflow")) {
            List<String> labels = new ArrayList<>(List.of(
                    "Edit with RobOS Flow", "New file here…", "New folder here…"));
            List<String> actions = new ArrayList<>(List.of("open-flow", "new-file", "new-folder"));
            if (deletable) { labels.add("Delete file"); actions.add("delete-path"); }
            showContextMenu(target.name(), labels, actions, mouseX, mouseY);
        } else {
            List<String> labels = new ArrayList<>(List.of(
                    "Open file", "New file here…", "New folder here…"));
            List<String> actions = new ArrayList<>(List.of("open-selected", "new-file", "new-folder"));
            if (deletable) { labels.add("Delete file"); actions.add("delete-path"); }
            showContextMenu(target.name(), labels, actions, mouseX, mouseY);
        }
    }

    private void showFlowContextMenu(RobOSWindow window, double mouseX, double mouseY) {
        if (window == null || window.type != RobOSWindow.Type.FLOW || window.flowGraph == null) return;
        contextMenuWindowId = window.id;
        contextMenuRobotRoot = window.robotRoot;
        contextMenuPath = window.filePath;
        contextMenuFlowCommentId = null;
        contextMenuFlowFrameId = null;
        RobOSFlowGraph.Node node = flowNodeAtScreen(window, mouseX, mouseY);
        if (node != null) {
            contextMenuFlowNodeId = node.id;
            window.selectedFlowNodeId = node.id;
            if (!window.selectedFlowNodeIds.contains(node.id)) {
                window.selectedFlowNodeIds.clear();
                window.selectedFlowNodeIds.add(node.id);
            }
            boolean hasBreakpoint = window.flowBreakpoints.contains(node.id);
            showContextMenu(node.type + " NODE", List.of(
                    "Edit first parameter", hasBreakpoint ? "Remove breakpoint" : "Set breakpoint",
                    "Copy selection", "Cut selection", "Paste",
                    "Duplicate selection", "Disconnect node", "Delete node"
            ), List.of("flow-edit", "flow-toggle-breakpoint", "flow-copy", "flow-cut", "flow-paste",
                    "flow-duplicate", "flow-disconnect", "flow-delete"), mouseX, mouseY);
            return;
        }

        int[] world = flowScreenToWorld(window, mouseX, mouseY);
        Comment comment = window.flowGraph.commentAt(world[0], world[1]);
        if (comment != null) {
            contextMenuFlowCommentId = comment.id();
            showContextMenu("WORKFLOW COMMENT", List.of("Edit comment", "Delete comment"),
                    List.of("flow-comment-edit", "flow-comment-delete"), mouseX, mouseY);
            return;
        }
        Frame frame = window.flowGraph.frameAt(world[0], world[1]);
        if (frame != null) {
            contextMenuFlowFrameId = frame.id();
            showContextMenu("WORKFLOW GROUP", List.of("Rename group", "Delete group"),
                    List.of("flow-frame-edit", "flow-frame-delete"), mouseX, mouseY);
            return;
        }
        contextMenuFlowNodeId = null;
        showContextMenu("FLOW CANVAS", List.of(
                "Open node palette", "Add comment", "Group selected nodes", "Select all nodes",
                "Copy selection", "Cut selection", "Paste", "Export Python...",
                "Validate workflow", "Undo", "Redo"
        ), List.of("flow-open-palette", "flow-comment", "flow-frame", "flow-select-all",
                "flow-copy", "flow-cut", "flow-paste", "flow-export",
                "flow-validate", "flow-undo", "flow-redo"),
                mouseX, mouseY);
    }

    private void handleContextMenuAction(String action) {
        if (action == null) return;
        if (action.startsWith("template:")) {
            openFlowTemplateNameDialog(action.substring("template:".length()));
            return;
        }
        switch (action) {
            case "new-file" -> openNameDialog("desktop".equals(contextMenuRobotRoot)
                    ? "desktop-file" : "file", contextMenuRobotRoot, contextMenuDirectory);
            case "new-flow-template" -> showFlowTemplateMenu(contextMenuAnchorX, contextMenuAnchorY);
            case "new-folder" -> openNameDialog("desktop".equals(contextMenuRobotRoot)
                    ? "desktop-folder" : "folder", contextMenuRobotRoot, contextMenuDirectory);
            case "desktop-open-folder" -> openDesktopWorkspace("");
            case "desktop-open-selected-folder" -> {
                if (contextMenuPath != null && contextMenuPath.startsWith("desktop/")) {
                    openDesktopWorkspace(contextMenuPath.substring("desktop/".length()));
                }
            }
            case "desktop-delete" -> {
                if (contextMenuPath != null) {
                    ClientPlayNetworking.send(new ComputerActionPayload(
                            computerPos, "desktop_delete", contextMenuPath, "desktop"));
                    for (RobOSWindow open : new ArrayList<>(windows)) {
                        if (open.filePath.equals(contextMenuPath)
                                || open.filePath.startsWith(contextMenuPath + "/")) closeWindow(open);
                    }
                    status = "DELETING " + contextMenuPath;
                }
            }
            case "desktop-rename" -> {
                String parent = contextMenuPath == null ? ""
                        : parentDirectory(relativeToRobot("desktop", contextMenuPath));
                openNameDialog("desktop-rename", "desktop", parent);
                refreshNameDialogWidget();
            }
            case "delete-path" -> {
                RobOSWindow workspace = findWindow(contextMenuWindowId);
                if (workspace != null && contextMenuPath != null && canDeleteWorkspacePath(
                        new FileInfo(contextMenuPath,
                                contextMenuPath.substring(contextMenuPath.lastIndexOf('/') + 1),
                                contextMenuTargetDirectory))) {
                    boolean desktop = "desktop".equals(workspace.robotRoot);
                    String activeFile = desktop ? "desktop" : workspace.robotRoot + "/main.py";
                    ClientPlayNetworking.send(new ComputerActionPayload(
                            computerPos, desktop ? "desktop_delete" : "delete", contextMenuPath, activeFile));
                    workspace.status = "DELETING " + contextMenuPath.substring(contextMenuPath.lastIndexOf('/') + 1);
                    workspace.selectedFile = "";
                    if (desktop) {
                        for (RobOSWindow open : new ArrayList<>(windows)) {
                            if (open.filePath.equals(contextMenuPath)
                                    || open.filePath.startsWith(contextMenuPath + "/")) closeWindow(open);
                        }
                    }
                }
            }
            case "refresh" -> {
                ClientPlayNetworking.send(new ComputerActionPayload(computerPos, "refresh", "", ""));
                status = "REFRESHING FILE SYSTEM";
            }
            case "desktop-files", "open-robot-files" -> {
                RobotInfo robot = findRobot(contextMenuRobotRoot);
                if (robot != null) openRobotWorkspace(robot);
            }
            case "desktop-hub" -> openWindow(RobOSWindow.Type.HUB, "Robot Hub", null);
            case "open-icon" -> {
                DesktopIcon icon = icons.stream()
                        .filter(candidate -> candidate.id.equals(contextMenuDesktopIconId))
                        .findFirst().orElse(null);
                if (icon != null) openDesktopIcon(icon);
            }
            case "minimize-window" -> minimizeWindow(findWindow(contextMenuWindowId));
            case "close-window" -> closeWindow(findWindow(contextMenuWindowId));
            case "open-folder" -> {
                RobOSWindow workspace = findWindow(contextMenuWindowId);
                if (workspace != null && workspace.type == RobOSWindow.Type.WORKSPACE) {
                    workspace.currentDirectory = contextMenuDirectory;
                    workspace.scrollLine = 0;
                }
            }
            case "open-selected", "open-python", "open-flow" -> {
                if (contextMenuRobotRoot != null && contextMenuPath != null) {
                    requestFile(contextMenuRobotRoot, relativeToRobot(contextMenuRobotRoot, contextMenuPath));
                }
            }
            case "edit-flow" -> editPythonWithRobOSFlow(contextMenuRobotRoot, contextMenuPath);
            case "import-flow-python" -> requestFlowImport(contextMenuRobotRoot, contextMenuPath);
            case "flow-export" -> openFlowExportDialog(findWindow(contextMenuWindowId));
            case "flow-delete" -> {
                RobOSWindow window = findWindow(contextMenuWindowId);
                if (window != null && window.flowGraph != null) {
                    pushFlowHistory(window);
                    Set<String> removal = new LinkedHashSet<>(window.selectedFlowNodeIds);
                    if (removal.isEmpty() && contextMenuFlowNodeId != null) removal.add(contextMenuFlowNodeId);
                    for (String id : removal) window.flowGraph.remove(id);
                    window.selectedFlowNodeIds.clear();
                    window.selectedFlowNodeId = null;
                    window.flowDirty = true;
                    window.status = "SELECTED NODES REMOVED";
                }
            }
            case "flow-toggle-breakpoint" -> {
                RobOSWindow window = findWindow(contextMenuWindowId);
                if (window == null || window.flowGraph == null || contextMenuFlowNodeId == null
                         || window.flowGraph.find(contextMenuFlowNodeId) == null) return;
                if (window.flowBreakpoints.contains(contextMenuFlowNodeId)) {
                    window.flowBreakpoints.remove(contextMenuFlowNodeId);
                } else {
                    if (window.flowBreakpoints.size() >= 32) {
                        window.status = "MAXIMUM OF 32 BREAKPOINTS";
                        return;
                    }
                    window.flowBreakpoints.add(contextMenuFlowNodeId);
                }
                String encoded = FlowDebugProfile.encodeBreakpointList(window.flowBreakpoints);
                sendAction("debug_breakpoints", window, encoded);
                window.status = "SAVING DEBUG BREAKPOINTS...";
            }
            case "flow-cycle" -> {
                RobOSWindow window = findWindow(contextMenuWindowId);
                if (window != null && window.flowGraph != null) {
                    pushFlowHistory(window);
                    window.flowGraph.cycleValue(contextMenuFlowNodeId);
                    window.flowDirty = true;
                    window.status = "NODE PROPERTY UPDATED";
                }
            }
            case "flow-open-palette" -> {
                RobOSWindow window = findWindow(contextMenuWindowId);
                if (window != null) {
                    window.flowPaletteOpen = true;
                    window.flowPaletteCategory = FlowNodeCategory.TRIGGER;
                    window.flowPaletteScroll = 0;
                }
            }
            case "flow-copy" -> copyFlowSelection(findWindow(contextMenuWindowId), false);
            case "flow-cut" -> copyFlowSelection(findWindow(contextMenuWindowId), true);
            case "flow-paste" -> pasteFlowSelection(findWindow(contextMenuWindowId));
            case "flow-comment" -> {
                RobOSWindow window = findWindow(contextMenuWindowId);
                if (window != null && window.flowGraph != null) {
                    int[] world = flowScreenToWorld(window, contextMenuAnchorX, contextMenuAnchorY);
                    pushFlowHistory(window);
                    Comment comment = window.flowGraph.addComment(world[0], world[1], "Workflow note");
                    window.flowDirty = true;
                    window.status = "COMMENT ADDED";
                    openFlowCommentDialog(window, comment);
                }
            }
            case "flow-comment-edit" -> {
                RobOSWindow window = findWindow(contextMenuWindowId);
                Comment comment = window == null || window.flowGraph == null ? null
                        : window.flowGraph.findComment(contextMenuFlowCommentId);
                if (comment != null) openFlowCommentDialog(window, comment);
            }
            case "flow-comment-delete" -> {
                RobOSWindow window = findWindow(contextMenuWindowId);
                if (window != null && window.flowGraph != null && contextMenuFlowCommentId != null) {
                    pushFlowHistory(window);
                    window.flowGraph.removeComment(contextMenuFlowCommentId);
                    window.flowDirty = true;
                    window.status = "COMMENT DELETED";
                }
            }
            case "flow-frame" -> {
                RobOSWindow window = findWindow(contextMenuWindowId);
                if (window != null && window.flowGraph != null) {
                    pushFlowHistory(window);
                    Frame frame = window.flowGraph.addFrameFor(window.selectedFlowNodeIds, "Group");
                    window.status = frame == null ? "SELECT NODES TO CREATE A FRAME" : "FRAME CREATED";
                    window.flowDirty |= frame != null;
                    if (frame != null) openFlowFrameDialog(window, frame);
                }
            }
            case "flow-frame-edit" -> {
                RobOSWindow window = findWindow(contextMenuWindowId);
                Frame frame = window == null || window.flowGraph == null ? null
                        : window.flowGraph.findFrame(contextMenuFlowFrameId);
                if (frame != null) openFlowFrameDialog(window, frame);
            }
            case "flow-frame-delete" -> {
                RobOSWindow window = findWindow(contextMenuWindowId);
                if (window != null && window.flowGraph != null && contextMenuFlowFrameId != null) {
                    pushFlowHistory(window);
                    window.flowGraph.removeFrame(contextMenuFlowFrameId);
                    window.flowDirty = true;
                    window.status = "GROUP DELETED";
                }
            }
            case "flow-select-all" -> {
                RobOSWindow window = findWindow(contextMenuWindowId);
                if (window != null && window.flowGraph != null) {
                    window.selectedFlowNodeIds.clear();
                    window.flowGraph.nodes().forEach(node -> window.selectedFlowNodeIds.add(node.id));
                    window.selectedFlowNodeId = window.selectedFlowNodeIds.stream().findFirst().orElse(null);
                    window.status = window.selectedFlowNodeIds.size() + " NODES SELECTED";
                }
            }
            case "flow-validate" -> validateFlowWindow(findWindow(contextMenuWindowId));
            case "flow-undo" -> restoreFlowHistory(findWindow(contextMenuWindowId), false);
            case "flow-redo" -> restoreFlowHistory(findWindow(contextMenuWindowId), true);
            case "flow-duplicate" -> {
                RobOSWindow window = findWindow(contextMenuWindowId);
                if (window != null && window.flowGraph != null) {
                    pushFlowHistory(window);
                    List<RobOSFlowGraph.Node> copies = window.flowGraph.duplicateSelection(
                            window.selectedFlowNodeIds.isEmpty()
                                    ? Set.of(contextMenuFlowNodeId) : window.selectedFlowNodeIds, 36, 32);
                    window.selectedFlowNodeIds.clear();
                    for (RobOSFlowGraph.Node copy : copies) window.selectedFlowNodeIds.add(copy.id);
                    window.selectedFlowNodeId = copies.isEmpty() ? null : copies.get(0).id;
                    window.flowDirty |= !copies.isEmpty();
                    window.status = copies.isEmpty() ? "NOTHING TO DUPLICATE" : "NODES DUPLICATED";
                }
            }
            case "flow-disconnect" -> {
                RobOSWindow window = findWindow(contextMenuWindowId);
                if (window != null && window.flowGraph != null && contextMenuFlowNodeId != null) {
                    pushFlowHistory(window);
                    window.flowGraph.disconnect(contextMenuFlowNodeId);
                    window.flowDirty = true;
                    window.status = "NODE CONNECTIONS REMOVED";
                }
            }
            case "flow-edit" -> {
                RobOSWindow window = findWindow(contextMenuWindowId);
                RobOSFlowGraph.Node node = window == null ? null : window.flowGraph.find(contextMenuFlowNodeId);
                FlowNodeType definition = node == null ? null : node.definition();
                if (definition != null && !definition.parameters().isEmpty()) {
                    editFlowParameter(window, node, definition.parameters().get(0));
                } else if (window != null) {
                    window.status = "THIS NODE HAS NO EDITABLE PARAMETERS";
                }
            }
            default -> {
                if (action.startsWith("desktop-files:")) {
                    contextMenuRobotRoot = action.substring("desktop-files:".length());
                    RobotInfo robot = findRobot(contextMenuRobotRoot);
                    if (robot != null) openRobotWorkspace(robot);
                } else if (action.startsWith("flow-add:")) {
                    RobOSWindow window = findWindow(contextMenuWindowId);
                    if (window != null && window.flowGraph != null) {
                        addFlowNode(window, action.substring("flow-add:".length()),
                                contextMenuAnchorX, contextMenuAnchorY);
                    }
                }
            }
        }
    }


    private void showFlowTemplateMenu(double mouseX, double mouseY) {
        List<String> labels = new ArrayList<>();
        List<String> actions = new ArrayList<>();
        for (FlowTemplateCatalog.Template template : FlowTemplateCatalog.all()) {
            labels.add(template.title() + " — " + template.summary());
            actions.add("template:" + template.id());
        }
        showContextMenu("NEW ROBOS FLOW", labels, actions, mouseX, mouseY);
    }

    private void openFlowTemplateNameDialog(String templateId) {
        FlowTemplateCatalog.Template template = FlowTemplateCatalog.find(templateId).orElse(null);
        if (template == null) {
            status = "UNKNOWN FLOW TEMPLATE";
            return;
        }
        openNameDialog("flow-template", contextMenuRobotRoot, contextMenuDirectory);
        selectedFlowTemplateId = template.id();
        nameDialogInitialValue = template.id() + ".rflow";
        refreshNameDialogWidget();
    }

    private void openNameDialog(String type, String robotRoot, String directory) {
        if (robotRoot == null && (type == null || !type.startsWith("fleet-"))) {
            status = "OPEN A ROBOT FILES WINDOW FIRST";
            return;
        }
        nameDialogType = type;
        selectedFlowTemplateId = null;
        nameDialogRobotRoot = robotRoot;
        nameDialogDirectory = directory == null ? "" : directory;
        nameDialogSourcePath = "desktop-rename".equals(type) ? contextMenuPath : null;
        nameDialogInitialValue = nameDialogSourcePath == null ? ""
                : nameDialogSourcePath.substring(nameDialogSourcePath.lastIndexOf('/') + 1);
        nameDialogFlowWindowId = null;
        nameDialogFlowNodeId = null;
        nameDialogFlowParameterId = null;
        nameDialogOpen = true;
        refreshEditorWidget();
    }

    private void closeNameDialog() {
        nameDialogOpen = false;
        nameDialogWidget = null;
        nameDialogInitialValue = "";
        nameDialogSourcePath = null;
        selectedFlowTemplateId = null;
        nameDialogFlowWindowId = null;
        nameDialogFlowNodeId = null;
        nameDialogFlowParameterId = null;
        refreshEditorWidget();
    }

    private void refreshNameDialogWidget() {
        nameDialogWidget = null;
        if (!nameDialogOpen) return;
        int x = width / 2 - 108;
        int y = height / 2 - 2;
        nameDialogWidget = MultiLineEditBox.builder()
                .setX(x).setY(y)
                .setTextColor(0xFFE6F7FF)
                .setTextShadow(false)
                .setCursorColor(RobOSTheme.CYAN)
                .setShowBackground(true)
                .setShowDecorations(false)
                .build(font, 216, 20, Component.literal("Name"));
        nameDialogWidget.setCharacterLimit("fleet-role".equals(nameDialogType) ? 160
                : nameDialogType != null
                && (nameDialogType.equals("flow-parameter") || nameDialogType.equals("flow-search")
                || nameDialogType.equals("flow-comment") || nameDialogType.equals("flow-frame")) ? 512 : 64);
        nameDialogWidget.setLineLimit(1);
        nameDialogWidget.setValue(nameDialogInitialValue == null ? "" : nameDialogInitialValue);
        if (editorWidget != null) editorWidget.setFocused(false);
        nameDialogWidget.setFocused(true);
        addRenderableWidget(nameDialogWidget);
    }

    private void submitNameDialog() {
        if (!nameDialogOpen || nameDialogWidget == null) return;
        String name = nameDialogWidget.getValue() == null ? "" : nameDialogWidget.getValue().strip();

        if ("fleet-group".equals(nameDialogType)) {
            if (!name.matches("[A-Za-z0-9 _.-]{1,32}") || name.equals(".") || name.equals("..")) {
                status = "GROUP NAME MUST BE 1–32 SAFE CHARACTERS";
                return;
            }
            JsonObject request = new JsonObject();
            request.addProperty("name", name);
            JsonArray members = new JsonArray();
            for (String root : fleetSelectedRobotRoots) {
                if (!root.startsWith("@")) continue;
                String rawId = root.substring(1);
                try { members.add(java.util.UUID.fromString(rawId).toString()); }
                catch (IllegalArgumentException ignored) { }
            }
            request.add("robots", members);
            ClientPlayNetworking.send(new ComputerActionPayload(
                    computerPos, "fleet_group_save", "", request.toString()));
            fleetSelectedGroup = name;
            status = "SAVING FLEET GROUP " + name;
            closeNameDialog();
            return;
        }

        if ("fleet-role".equals(nameDialogType)) {
            String[] parts = name.split("\\|", 3);
            String roleName = parts.length > 0 ? parts[0].strip() : "";
            if (!roleName.matches("[A-Za-z0-9 _.-]{1,32}") || roleName.equals(".") || roleName.equals("..")
                    || parts.length < 2) {
                status = "USE RoleName|minimumBattery|upgrade1,upgrade2";
                return;
            }
            int minimumBattery;
            try { minimumBattery = Integer.parseInt(parts[1].strip()); }
            catch (NumberFormatException exception) {
                status = "BATTERY MUST BE A NUMBER FROM 0 TO 100";
                return;
            }
            if (minimumBattery < 0 || minimumBattery > 100) {
                status = "BATTERY MUST BE BETWEEN 0 AND 100";
                return;
            }
            JsonObject request = new JsonObject();
            request.addProperty("name", roleName);
            request.addProperty("minimumBattery", minimumBattery);
            request.addProperty("requireIdle", true);
            JsonArray required = new JsonArray();
            if (parts.length == 3 && !parts[2].isBlank()) {
                for (String raw : parts[2].split(",")) {
                    String upgrade = raw.strip().toLowerCase(java.util.Locale.ROOT);
                    if (!upgrade.matches("[a-z0-9_]{1,32}")) {
                        status = "INVALID UPGRADE ID: " + shorten(upgrade, 32);
                        return;
                    }
                    required.add(upgrade);
                }
            }
            request.add("requiredUpgrades", required);
            ClientPlayNetworking.send(new ComputerActionPayload(
                    computerPos, "fleet_role_save", "", request.toString()));
            fleetSelectedRole = roleName;
            status = "SAVING FLEET ROLE " + roleName;
            closeNameDialog();
            return;
        }

        if ("flow-template".equals(nameDialogType)) {
            if (nameDialogRobotRoot == null || selectedFlowTemplateId == null) {
                status = "FLOW TEMPLATE SELECTION EXPIRED";
                closeNameDialog();
                return;
            }
            if (name.isBlank() || name.equals(".") || name.equals("..")
                    || !name.matches("[A-Za-z0-9 _.-]{1,64}")) {
                status = "INVALID WORKFLOW FILENAME";
                return;
            }
            String filename = name.toLowerCase(java.util.Locale.ROOT).endsWith(".rflow")
                    ? name : name + ".rflow";
            if (!filename.matches("[A-Za-z0-9 _.-]{1,64}\\.rflow") || filename.contains("..")) {
                status = "USE A SIMPLE .RFLOW FILENAME";
                return;
            }
            String relative = nameDialogDirectory.isEmpty() ? filename : nameDialogDirectory + "/" + filename;
            if (relative.length() + nameDialogRobotRoot.length() + 1 > 128) {
                status = "PATH IS TOO LONG";
                return;
            }
            if (robotFileExists(nameDialogRobotRoot, relative)) {
                status = "FILE ALREADY EXISTS";
                return;
            }
            String document;
            try {
                document = FlowTemplateCatalog.readDocument(selectedFlowTemplateId);
                RobOSFlowGraph.parse(document).generatePython();
            } catch (Exception exception) {
                status = "TEMPLATE INVALID: " + shorten(exception.getMessage(), 100);
                return;
            }
            String targetPath = nameDialogRobotRoot + "/" + relative;
            pendingTemplatePath = targetPath;
            pendingTemplateContent = document;
            pendingTemplateRoot = nameDialogRobotRoot;
            pendingOpenFile = targetPath;
            pendingRobotRoot = nameDialogRobotRoot;
            status = "CREATING " + filename + " FROM TEMPLATE";
            ClientPlayNetworking.send(new ComputerActionPayload(computerPos, "create_file", targetPath, ""));
            closeNameDialog();
            return;
        }

        if ("flow-export".equals(nameDialogType)) {
            RobOSWindow window = findWindow(nameDialogFlowWindowId);
            if (window == null || window.flowGraph == null || nameDialogRobotRoot == null) {
                status = "WORKFLOW WINDOW NO LONGER EXISTS";
                closeNameDialog();
                return;
            }
            if (name.isBlank() || name.equals(".") || name.equals("..")
                    || !name.matches("[A-Za-z0-9 _.-]{1,64}")) {
                status = "INVALID PYTHON FILENAME";
                return;
            }
            String filename = name.toLowerCase(java.util.Locale.ROOT).endsWith(".py")
                    ? name.substring(0, name.length() - 3) + ".py" : name + ".py";
            if (filename.contains("..") || !filename.matches("[A-Za-z0-9 _.-]{1,64}\\.py")) {
                status = "USE A SIMPLE .PY FILENAME";
                return;
            }
            String relative = nameDialogDirectory.isEmpty() ? filename : nameDialogDirectory + "/" + filename;
            if (robotFileExists(nameDialogRobotRoot, relative)) {
                status = "FILE ALREADY EXISTS";
                return;
            }
            String python;
            try {
                python = FlowEditorWidget.exportPython(window.flowGraph);
            } catch (RuntimeException exception) {
                status = "EXPORT FAILED: " + shorten(exception.getMessage(), 110);
                window.status = status;
                return;
            }
            String targetPath = nameDialogRobotRoot + "/" + relative;
            if (targetPath.length() > 128) {
                status = "PATH IS TOO LONG";
                return;
            }
            pendingPythonExportPath = targetPath;
            pendingPythonExportContent = python;
            pendingPythonExportRoot = nameDialogRobotRoot;
            status = "CREATING PYTHON EXPORT...";
            ClientPlayNetworking.send(new ComputerActionPayload(computerPos, "create_file", targetPath, ""));
            closeNameDialog();
            return;
        }

        if ("flow-comment".equals(nameDialogType) || "flow-frame".equals(nameDialogType)) {
            RobOSWindow window = findWindow(nameDialogFlowWindowId);
            if (window == null || window.flowGraph == null || name.isBlank()) {
                status = "A NON-EMPTY VALUE IS REQUIRED";
                return;
            }
            pushFlowHistory(window);
            boolean updated = "flow-comment".equals(nameDialogType)
                    ? window.flowGraph.updateComment(nameDialogFlowNodeId, name)
                    : window.flowGraph.updateFrameTitle(nameDialogFlowNodeId, name);
            if (!updated) {
                window.status = "WORKFLOW ITEM NO LONGER EXISTS";
            } else {
                window.flowDirty = true;
                window.status = "flow-comment".equals(nameDialogType) ? "COMMENT UPDATED" : "GROUP RENAMED";
            }
            closeNameDialog();
            return;
        }

        if ("flow-search".equals(nameDialogType)) {
            RobOSWindow window = findWindow(nameDialogFlowWindowId);
            if (window != null) {
                window.flowPaletteSearch = name;
                window.flowPaletteScroll = 0;
                window.flowPaletteOpen = true;
                window.status = name.isBlank() ? "NODE SEARCH CLEARED" : "FILTERING NODES: " + shorten(name, 48);
            }
            closeNameDialog();
            return;
        }

        if ("flow-parameter".equals(nameDialogType)) {
            RobOSWindow window = findWindow(nameDialogFlowWindowId);
            RobOSFlowGraph.Node node = window == null || window.flowGraph == null
                    ? null : window.flowGraph.find(nameDialogFlowNodeId);
            FlowNodeType definition = node == null ? null : node.definition();
            FlowParameterDefinition parameter = definition == null ? null
                    : definition.findParameter(nameDialogFlowParameterId);
            if (window == null || node == null || parameter == null) {
                status = "NODE OR PARAMETER NO LONGER EXISTS";
                closeNameDialog();
                return;
            }
            var error = parameter.validationError(name);
            if (error.isPresent()) {
                window.status = parameter.label().toUpperCase(java.util.Locale.ROOT) + ": " + error.get();
                return;
            }
            pushFlowHistory(window);
            window.flowGraph.setParameter(node.id, parameter.id(), name);
            window.flowDirty = true;
            window.status = parameter.label().toUpperCase(java.util.Locale.ROOT) + " UPDATED";
            closeNameDialog();
            return;
        }

        if ("desktop-file".equals(nameDialogType)
                || "desktop-folder".equals(nameDialogType)
                || "desktop-rename".equals(nameDialogType)) {
            if (name.isBlank() || name.equals(".") || name.equals("..")
                    || !name.matches("[A-Za-z0-9 _.-]{1,40}")) {
                status = "INVALID NAME — USE UP TO 40 SAFE CHARACTERS";
                return;
            }
            if ("desktop-file".equals(nameDialogType)) {
                String lower = name.toLowerCase(java.util.Locale.ROOT);
                if (!lower.contains(".")) name += ".txt";
                lower = name.toLowerCase(java.util.Locale.ROOT);
                if (!(lower.endsWith(".txt") || lower.endsWith(".py")
                        || lower.endsWith(".json") || lower.endsWith(".md"))) {
                    status = "USE .TXT, .PY, .JSON OR .MD";
                    return;
                }
            }
            String relative = nameDialogDirectory == null || nameDialogDirectory.isBlank()
                    ? name : nameDialogDirectory + "/" + name;
            String virtualPath = "desktop/" + relative;
            if (virtualPath.length() > 96 || relative.contains("//")) {
                status = "DESKTOP PATH IS TOO LONG OR INVALID";
                return;
            }
            if ("desktop-rename".equals(nameDialogType)) {
                if (nameDialogSourcePath == null || nameDialogSourcePath.equals(virtualPath)) {
                    closeNameDialog();
                    return;
                }
                ClientPlayNetworking.send(new ComputerActionPayload(
                        computerPos, "desktop_move", nameDialogSourcePath, virtualPath));
                for (RobOSWindow open : new ArrayList<>(windows)) {
                    if (open.filePath.equals(nameDialogSourcePath)
                            || open.filePath.startsWith(nameDialogSourcePath + "/")) closeWindow(open);
                }
                status = "MOVING " + nameDialogSourcePath;
                closeNameDialog();
                return;
            }
            if ("desktop-file".equals(nameDialogType)) {
                pendingRobotRoot = "desktop";
                pendingOpenFile = virtualPath;
                ClientPlayNetworking.send(new ComputerActionPayload(
                        computerPos, "desktop_create_file", virtualPath, ""));
                status = "CREATING " + name;
            } else {
                ClientPlayNetworking.send(new ComputerActionPayload(
                        computerPos, "desktop_create_dir", virtualPath, ""));
                status = "CREATING FOLDER " + name;
            }
            closeNameDialog();
            return;
        }

        if (name.isBlank() || name.equals(".") || name.equals("..") ||
                !name.matches("[A-Za-z0-9 _.-]{1,64}")) {
            status = "INVALID NAME";
            return;
        }
        if (nameDialogType.equals("file")) {
            String lower = name.toLowerCase(java.util.Locale.ROOT);
            if (!lower.endsWith(".py") && !lower.endsWith(".txt") && !lower.endsWith(".rflow")) {
                name += ".py";
            }
            lower = name.toLowerCase(java.util.Locale.ROOT);
            if (!(lower.endsWith(".py") || lower.endsWith(".txt") || lower.endsWith(".rflow"))) {
                status = "USE .PY, .TXT OR .RFLOW";
                return;
            }
        }
        String relative = nameDialogDirectory.isEmpty() ? name : nameDialogDirectory + "/" + name;
        if (relative.length() + nameDialogRobotRoot.length() + 1 > 128) {
            status = "PATH IS TOO LONG";
            return;
        }
        String virtualPath = nameDialogRobotRoot + "/" + relative;
        if (nameDialogType.equals("file")) {
            if (robotFileExists(nameDialogRobotRoot, relative)) {
                status = "FILE ALREADY EXISTS";
                return;
            }
            pendingRobotRoot = nameDialogRobotRoot;
            pendingOpenFile = virtualPath;
            status = "CREATING " + name;
            ClientPlayNetworking.send(new ComputerActionPayload(
                    computerPos, "create_file", virtualPath, ""));
        } else {
            ClientPlayNetworking.send(new ComputerActionPayload(
                    computerPos, "create_dir", virtualPath, nameDialogRobotRoot + "/main.py"));
            status = "CREATING FOLDER " + name;
        }
        closeNameDialog();
    }

    private void drawContextMenu(GuiGraphicsExtractor graphics) {
        int x = contextMenuX, y = contextMenuY;
        graphics.fill(x - 2, y - 2, x + contextMenuWidth + 2,
                y + contextMenuHeight + 2, 0xB0000000);
        graphics.fill(x, y, x + contextMenuWidth, y + contextMenuHeight, 0xF00B1C2B);
        graphics.fill(x, y, x + contextMenuWidth, y + 1, RobOSTheme.CYAN);
        graphics.text(font, shorten(contextMenuTitle, contextMenuWidth - 18),
                x + 9, y + 7, RobOSTheme.CYAN, false);
        graphics.fill(x + 5, y + 19, x + contextMenuWidth - 5, y + 20, RobOSTheme.BORDER);
        for (int i = 0; i < contextMenuLabels.size(); i++) {
            int iy = y + 22 + i * 21;
            graphics.fill(x + 4, iy, x + contextMenuWidth - 4, iy + 20,
                    0xFF142F44);
            graphics.text(font, shorten(contextMenuLabels.get(i), contextMenuWidth - 22),
                    x + 11, iy + 6, RobOSTheme.TEXT, false);
        }
    }

    private void drawNameDialog(GuiGraphicsExtractor graphics) {
        int x = width / 2 - 132, y = height / 2 - 58;
        graphics.fill(0, 0, width, height, 0x99000000);
        graphics.fill(x - 2, y - 2, x + 264, y + 126, 0xB0000000);
        graphics.fill(x, y, x + 260, y + 122, 0xF00B1C2B);
        graphics.fill(x, y, x + 260, y + 2, RobOSTheme.CYAN);
        String title = "desktop-file".equals(nameDialogType) ? "CREATE DESKTOP FILE"
                : "desktop-folder".equals(nameDialogType) ? "CREATE DESKTOP FOLDER"
                : "desktop-rename".equals(nameDialogType) ? "RENAME / MOVE DESKTOP ITEM"
                : "fleet-group".equals(nameDialogType) ? "CREATE FLEET GROUP"
                : "fleet-role".equals(nameDialogType) ? "SAVE FLEET ROLE"
                : "flow-parameter".equals(nameDialogType) ? "EDIT NODE PARAMETER"
                : "flow-search".equals(nameDialogType) ? "SEARCH FLOW NODES"
                : "flow-comment".equals(nameDialogType) ? "EDIT WORKFLOW COMMENT"
                : "flow-frame".equals(nameDialogType) ? "RENAME WORKFLOW GROUP"
                : "flow-export".equals(nameDialogType) ? "EXPORT PYTHON FILE"
                : nameDialogType.equals("folder") ? "CREATE FOLDER" : "CREATE FILE";
        graphics.text(font, title, x + 12, y + 12, RobOSTheme.CYAN, false);
        String label = "desktop-file".equals(nameDialogType) ? "Name with .txt, .py, .json or .md extension"
                : "desktop-folder".equals(nameDialogType) ? "New folder name"
                : "desktop-rename".equals(nameDialogType) ? "New name (drag items between folders to move)"
                : "fleet-group".equals(nameDialogType) ? "Group name (selected robots are saved)"
                : "fleet-role".equals(nameDialogType) ? "Role|minimum battery %|upgrade IDs (scanner,long_arm)"
                : "flow-parameter".equals(nameDialogType) ? "Value (validated by node type)"
                : "flow-search".equals(nameDialogType) ? "Filter by node name, ID or description"
                : "flow-comment".equals(nameDialogType) ? "Comment text"
                : "flow-frame".equals(nameDialogType) ? "Group title"
                : "flow-export".equals(nameDialogType) ? "Destination filename (.py)"
                : "Name (extension optional)";
        graphics.text(font, label, x + 12, y + 39, RobOSTheme.MUTED, false);
        drawActionButton(graphics, x + 118, y + 87, 62, "CANCEL", RobOSTheme.AMBER);
        drawActionButton(graphics, x + 186, y + 87, 62,
                ("flow-parameter".equals(nameDialogType) || "flow-search".equals(nameDialogType)
                        || "flow-comment".equals(nameDialogType) || "flow-frame".equals(nameDialogType)
                        || "flow-export".equals(nameDialogType))
                        ? "APPLY" : "CREATE", RobOSTheme.GREEN);
    }

    private int[] flowCanvasBounds(RobOSWindow window) {
        return FlowCanvas.bounds(window);
    }

    private int[] flowScreenToWorld(RobOSWindow window, double mouseX, double mouseY) {
        return FlowCanvas.screenToWorld(window, mouseX, mouseY);
    }

    private RobOSFlowGraph.Node flowNodeAtScreen(RobOSWindow window, double mouseX, double mouseY) {
        int[] bounds = flowCanvasBounds(window);
        if (!inside(mouseX, mouseY, bounds[0], bounds[1], bounds[2], bounds[3])) return null;
        int[] world = flowScreenToWorld(window, mouseX, mouseY);
        return window.flowGraph == null ? null : window.flowGraph.nodeAt(world[0], world[1]);
    }

    private RobOSFlowGraph.PortHit flowPortAtScreen(RobOSWindow window, double mouseX, double mouseY) {
        return FlowCanvas.portAtScreen(window, mouseX, mouseY);
    }

    private int[] flowPortScreenPosition(RobOSWindow window, RobOSFlowGraph.Node node, Port port) {
        return FlowCanvas.portScreenPosition(window, window.flowGraph, node, port);
    }

    private void pushFlowHistory(RobOSWindow window) {
        if (window == null || window.flowGraph == null) return;
        String snapshot;
        try { snapshot = window.flowGraph.serialize(); }
        catch (RuntimeException exception) { return; }
        if (!window.flowUndo.isEmpty() && window.flowUndo.peekLast().equals(snapshot)) return;
        window.flowUndo.addLast(snapshot);
        while (window.flowUndo.size() > 64) window.flowUndo.removeFirst();
        window.flowRedo.clear();
    }

    private void restoreFlowHistory(RobOSWindow window, boolean redo) {
        if (window == null || window.flowGraph == null) return;
        Deque<String> source = redo ? window.flowRedo : window.flowUndo;
        Deque<String> target = redo ? window.flowUndo : window.flowRedo;
        if (source.isEmpty()) {
            window.status = redo ? "NOTHING TO REDO" : "NOTHING TO UNDO";
            return;
        }
        target.addLast(window.flowGraph.serialize());
        while (target.size() > 64) target.removeFirst();
        window.flowGraph = RobOSFlowGraph.parse(source.removeLast());
        window.selectedFlowNodeIds.clear();
        window.selectedFlowNodeId = null;
        window.connectingFlowNodeId = null;
        window.connectingFlowPortId = null;
        window.flowDirty = true;
        window.status = redo ? "REDO COMPLETE" : "UNDO COMPLETE";
    }

    private void addFlowNode(RobOSWindow window, String type, double anchorX, double anchorY) {
        if (window == null || window.flowGraph == null) return;
        int[] world = flowScreenToWorld(window, anchorX, anchorY);
        int offset = (window.flowGraph.nodes().size() % 6) * 26;
        pushFlowHistory(window);
        RobOSFlowGraph.Node added = window.flowGraph.addNode(type,
                Math.max(12, Math.min(4096, world[0] - RobOSFlowGraph.NODE_WIDTH / 2 + offset)),
                Math.max(12, Math.min(4096, world[1] - RobOSFlowGraph.NODE_HEIGHT / 2 + offset)));
        if (added == null) {
            window.status = type.equals("START") ? "A START NODE ALREADY EXISTS" : "NODE LIMIT REACHED";
            return;
        }
        window.selectedFlowNodeIds.clear();
        window.selectedFlowNodeIds.add(added.id);
        window.selectedFlowNodeId = added.id;
        window.flowDirty = true;
        window.status = added.type + " NODE ADDED";
    }

    private void openFlowParameterDialog(RobOSWindow window, RobOSFlowGraph.Node node,
                                         FlowParameterDefinition parameter) {
        if (window == null || node == null || parameter == null) return;
        nameDialogType = "flow-parameter";
        nameDialogRobotRoot = window.robotRoot;
        nameDialogDirectory = "";
        nameDialogFlowWindowId = window.id;
        nameDialogFlowNodeId = node.id;
        nameDialogFlowParameterId = parameter.id();
        nameDialogInitialValue = node.parameter(parameter.id(), parameter.defaultValue());
        nameDialogOpen = true;
        refreshEditorWidget();
    }

    private void editFlowParameter(RobOSWindow window, RobOSFlowGraph.Node node,
                                   FlowParameterDefinition parameter) {
        if (window == null || node == null || parameter == null) return;
        String current = node.parameter(parameter.id(), parameter.defaultValue());
        if (parameter.type() == FlowParameterType.BOOLEAN) {
            pushFlowHistory(window);
            window.flowGraph.setParameter(node.id, parameter.id(), Boolean.toString(!Boolean.parseBoolean(current)));
            window.flowDirty = true;
            window.status = parameter.label().toUpperCase(java.util.Locale.ROOT) + " UPDATED";
        } else if (parameter.type() == FlowParameterType.ENUM || parameter.type() == FlowParameterType.DIRECTION) {
            pushFlowHistory(window);
            List<String> options = parameter.options();
            int index = options.indexOf(current);
            String next = options.get((index + 1 + options.size()) % options.size());
            window.flowGraph.setParameter(node.id, parameter.id(), next);
            window.flowDirty = true;
            window.status = parameter.label().toUpperCase(java.util.Locale.ROOT) + ": " + next;
        } else {
            openFlowParameterDialog(window, node, parameter);
        }
    }

    private void finishFlowConnection(RobOSWindow window, RobOSFlowGraph.PortHit target) {
        if (window == null || target == null || window.connectingFlowNodeId == null
                || window.connectingFlowPortId == null) return;
        RobOSFlowGraph.Node origin = window.flowGraph.find(window.connectingFlowNodeId);
        Port originPort = origin == null ? null : origin.findPort(window.connectingFlowPortId);
        Port targetPort = target.port();
        boolean connected = false;
        if (originPort != null && originPort.direction() == PortDirection.OUTPUT
                && targetPort.direction() == PortDirection.INPUT) {
            pushFlowHistory(window);
            connected = window.flowGraph.connect(origin.id, originPort.id(), target.node().id, targetPort.id());
        } else if (originPort != null && originPort.direction() == PortDirection.INPUT
                && targetPort.direction() == PortDirection.OUTPUT) {
            pushFlowHistory(window);
            connected = window.flowGraph.connect(target.node().id, targetPort.id(), origin.id, originPort.id());
        }
        window.status = connected ? "TYPED PORTS CONNECTED" : "INCOMPATIBLE OR OCCUPIED PORTS";
        window.flowDirty |= connected;
        window.connectingFlowNodeId = null;
        window.connectingFlowPortId = null;
    }

    private void validateFlowWindow(RobOSWindow window) {
        if (window == null || window.flowGraph == null) return;
        FlowValidationResult validation = FlowEditorWidget.validate(window.flowGraph);
        if (validation.hasErrors()) {
            FlowDiagnostic first = validation.diagnostics().stream()
                    .filter(diagnostic -> diagnostic.severity() == FlowDiagnostic.Severity.ERROR)
                    .findFirst().orElse(null);
            window.status = first == null ? "WORKFLOW INVALID" : first.code() + ": " + first.message();
        } else {
            window.status = "VALID · " + window.flowGraph.nodes().size() + " NODES · "
                    + validation.warningCount() + " WARNINGS";
        }
    }


    private void openFlowSearchDialog(RobOSWindow window) {
        if (window == null) return;
        nameDialogType = "flow-search";
        nameDialogRobotRoot = window.robotRoot;
        nameDialogDirectory = "";
        nameDialogFlowWindowId = window.id;
        nameDialogFlowNodeId = null;
        nameDialogFlowParameterId = null;
        nameDialogInitialValue = window.flowPaletteSearch;
        nameDialogOpen = true;
        refreshEditorWidget();
    }

    private void openFlowExportDialog(RobOSWindow window) {
        if (window == null || window.flowGraph == null || window.robotRoot == null) return;
        nameDialogType = "flow-export";
        nameDialogRobotRoot = window.robotRoot;
        nameDialogDirectory = parentDirectory(relativeToRobot(window.robotRoot, window.filePath));
        nameDialogFlowWindowId = window.id;
        nameDialogFlowNodeId = null;
        nameDialogFlowParameterId = null;
        String filename = window.filePath.substring(window.filePath.lastIndexOf('/') + 1);
        if (filename.toLowerCase(java.util.Locale.ROOT).endsWith(".rflow")) {
            filename = filename.substring(0, filename.length() - 6);
        }
        nameDialogInitialValue = filename + ".py";
        nameDialogOpen = true;
        refreshEditorWidget();
    }

    private void requestFlowImport(String robotRoot, String pythonFile) {
        if (robotRoot == null || pythonFile == null
                || !pythonFile.toLowerCase(java.util.Locale.ROOT).endsWith(".py")
                || !pythonFile.startsWith(robotRoot + "/")) {
            status = "SELECT A PYTHON EXPORT FROM THIS ROBOT";
            return;
        }
        if (pendingOpenFile != null || pendingPythonImportSourcePath != null) {
            status = "WAITING FOR FILE SYSTEM";
            return;
        }
        pendingPythonImportSourcePath = pythonFile;
        pendingPythonImportRoot = robotRoot;
        requestFile(robotRoot, relativeToRobot(robotRoot, pythonFile));
        status = "READING ROBOS FLOW PYTHON EXPORT...";
    }



    private void openFlowCommentDialog(RobOSWindow window, Comment comment) {
        if (window == null || comment == null) return;
        nameDialogType = "flow-comment";
        nameDialogRobotRoot = window.robotRoot;
        nameDialogDirectory = "";
        nameDialogFlowWindowId = window.id;
        nameDialogFlowNodeId = comment.id();
        nameDialogFlowParameterId = null;
        nameDialogInitialValue = comment.text();
        nameDialogOpen = true;
        refreshEditorWidget();
    }

    private void openFlowFrameDialog(RobOSWindow window, Frame frame) {
        if (window == null || frame == null) return;
        nameDialogType = "flow-frame";
        nameDialogRobotRoot = window.robotRoot;
        nameDialogDirectory = "";
        nameDialogFlowWindowId = window.id;
        nameDialogFlowNodeId = frame.id();
        nameDialogFlowParameterId = null;
        nameDialogInitialValue = frame.title();
        nameDialogOpen = true;
        refreshEditorWidget();
    }

    private void copyFlowSelection(RobOSWindow window, boolean cut) {
        if (window == null || window.flowGraph == null) return;
        Set<String> selection = new LinkedHashSet<>(window.selectedFlowNodeIds);
        if (selection.isEmpty() && window.selectedFlowNodeId != null) selection.add(window.selectedFlowNodeId);
        flowClipboard = window.flowGraph.copySelection(selection);
        if (flowClipboard.isBlank()) {
            window.status = "NO NODES TO COPY";
            return;
        }
        if (cut) {
            pushFlowHistory(window);
            for (String nodeId : selection) window.flowGraph.remove(nodeId);
            window.selectedFlowNodeIds.clear();
            window.selectedFlowNodeId = null;
            window.flowDirty = true;
            window.status = "NODES CUT TO CLIPBOARD";
        } else {
            window.status = selection.size() + " NODES COPIED";
        }
    }

    private void pasteFlowSelection(RobOSWindow window) {
        if (window == null || window.flowGraph == null || flowClipboard.isBlank()) return;
        int[] bounds = flowCanvasBounds(window);
        int[] world = flowScreenToWorld(window, bounds[0] + bounds[2] / 2.0D,
                bounds[1] + bounds[3] / 2.0D);
        pushFlowHistory(window);
        List<RobOSFlowGraph.Node> pasted = window.flowGraph.pasteSelection(flowClipboard, world[0], world[1]);
        window.selectedFlowNodeIds.clear();
        for (RobOSFlowGraph.Node node : pasted) window.selectedFlowNodeIds.add(node.id);
        window.selectedFlowNodeId = pasted.isEmpty() ? null : pasted.get(0).id;
        window.flowDirty |= !pasted.isEmpty();
        window.status = pasted.isEmpty() ? "NOTHING PASTED" : pasted.size() + " NODES PASTED";
    }

    private void previewFlowWindow(RobOSWindow window) {
        if (window == null || window.flowGraph == null) return;
        try {
            String generated = FlowEditorWidget.generatePython(window.flowGraph);
            RobOSWindow preview = createWindow(RobOSWindow.Type.FILE_VIEWER,
                    window.title + " — Python Preview", window.robotRoot);
            preview.filePath = "generated-preview.py";
            preview.content = generated;
            preview.status = "READ-ONLY PREVIEW · NOT SAVED";
            focusWindow(preview);
        } catch (RuntimeException exception) {
            window.status = exception.getMessage() == null
                    ? "WORKFLOW VALIDATION FAILED" : shorten(exception.getMessage(), 160);
        }
    }

    private void createFlowFile(RobOSWindow workspace) {

        if (workspace.robotRoot == null || pendingOpenFile != null) return;
        String base = workspace.currentDirectory.isEmpty() ? "" : workspace.currentDirectory + "/";
        String relative = base + "workflow.rflow";
        int suffix = 2;
        while (entriesText.contains(workspace.robotRoot + "/" + relative + "|") ||
                entriesText.contains(workspace.robotRoot + "/" + relative + "\n")) {
            relative = base + "workflow-" + suffix++ + ".rflow";
        }
        pendingRobotRoot = workspace.robotRoot;
        pendingOpenFile = workspace.robotRoot + "/" + relative;
        status = "CREATING " + relative;
        ClientPlayNetworking.send(new ComputerActionPayload(computerPos, "create_file", pendingOpenFile, ""));
    }

    private void saveFlowWindow(RobOSWindow window) {
        if (window == null || window.type != RobOSWindow.Type.FLOW ||
                window.flowGraph == null || !window.flowDirty || window.filePath.isBlank()) return;
        String serialized = window.flowGraph.serialize();
        if (serialized.length() > 1_048_576) {
            window.status = "WORKFLOW TOO LARGE";
            return;
        }
        window.content = serialized;
        // Keep the graph dirty until the server acknowledges this exact document.
        // A failed save must never make Fleet believe the workflow is ready to assign.
        window.flowDirty = true;
        window.status = "SAVING WORKFLOW...";
        sendAction("save", window, serialized);
    }

    private void runFlowWindow(RobOSWindow window) {
        if (window == null || window.type != RobOSWindow.Type.FLOW || window.flowGraph == null) return;
        String serialized;
        try {
            // Keep fast editor feedback, but never transmit this generated Python.
            FlowEditorWidget.generatePython(window.flowGraph);
            serialized = window.flowGraph.serialize();
        } catch (RuntimeException exception) {
            String message = exception.getMessage();
            window.status = message == null || message.isBlank()
                    ? "WORKFLOW VALIDATION FAILED" : shorten(message, 160);
            return;
        }
        if (serialized.length() > 1_048_576) {
            window.status = "WORKFLOW PAYLOAD TOO LARGE";
            return;
        }

        // The server validates and compiles this exact graph, then persists it atomically
        // with the run request. No client-generated Python crosses the trust boundary.
        window.content = serialized;
        // Keep the graph dirty until the server acknowledges this exact serialized document.
        // If server validation rejects it, the user's in-memory edits must remain intact.
        window.status = "SENDING WORKFLOW TO SERVER...";
        ClientPlayNetworking.send(new ComputerActionPayload(
                computerPos, "run_flow", window.filePath, serialized
        ));
    }

    private boolean handleFlowEditorClick(RobOSWindow window, double mx, double my) {
        if (window.flowGraph == null) window.flowGraph = RobOSFlowGraph.createDefault();

        int toolbarY = window.y + 31;
        if (inside(mx, my, window.x + 10, toolbarY, 48, 19)) {
            saveFlowWindow(window);
            return true;
        }
        if (inside(mx, my, window.x + 64, toolbarY, 48, 19)) {
            runFlowWindow(window);
            return true;
        }
        if (inside(mx, my, window.x + 118, toolbarY, 48, 19)) {
            ClientPlayNetworking.send(new ComputerActionPayload(
                    computerPos, "stop", window.robotRoot + "/main.py", ""));
            window.status = "STOP REQUESTED";
            return true;
        }
        if (inside(mx, my, window.x + 172, toolbarY, 40, 19)) {
            restoreFlowHistory(window, false);
            return true;
        }
        if (inside(mx, my, window.x + 216, toolbarY, 40, 19)) {
            restoreFlowHistory(window, true);
            return true;
        }
        if (inside(mx, my, window.x + 260, toolbarY, 56, 19)) {
            window.flowPaletteOpen = !window.flowPaletteOpen;
            return true;
        }
        if (inside(mx, my, window.x + 320, toolbarY, 62, 19)) {
            previewFlowWindow(window);
            return true;
        }
        if (inside(mx, my, window.x + 390, toolbarY, 38, 19)) {
            fitFlowWindow(window);
            return true;
        }

        int debugY = toolbarY + 22;
        if (inside(mx, my, window.x + 10, debugY, 48, 19)) {
            sendAction("debug_pause", window, "");
            window.status = "PAUSE REQUESTED";
            return true;
        }
        if (inside(mx, my, window.x + 64, debugY, 58, 19)) {
            sendAction("debug_resume", window, "");
            window.status = "RESUME REQUESTED";
            return true;
        }
        if (inside(mx, my, window.x + 128, debugY, 44, 19)) {
            sendAction("debug_step", window, "");
            window.status = "STEP REQUESTED";
            return true;
        }

        int inspectorX = window.x + window.width - 198;
        int inspectorY = window.y + 80;
        if (inside(mx, my, inspectorX + 6, inspectorY + 7, 86, 19)) {
            window.flowPaletteOpen = false;
            return true;
        }
        if (inside(mx, my, inspectorX + 96, inspectorY + 7, 86, 19)) {
            window.flowPaletteOpen = true;
            return true;
        }

        if (window.flowPaletteOpen && inside(mx, my, inspectorX, inspectorY + 31, 188,
                Math.max(1, window.height - 201))) {
            if (inside(mx, my, inspectorX + 6, inspectorY + 31, 176, 21)) {
                openFlowSearchDialog(window);
                return true;
            }
            if (inside(mx, my, inspectorX + 6, inspectorY + 55, 176, 21)) {
                window.flowPaletteCategory = FlowPalette.categoryAt(mx, inspectorX);
                window.flowPaletteScroll = 0;
                return true;
            }
            List<FlowNodeType> types = FlowPalette.visibleTypes(window);
            int listY = inspectorY + 80;
            int visibleRows = Math.max(1, (window.height - 232) / 30);
            int row = (int) ((my - listY) / 30.0D);
            if (mx >= inspectorX + 6 && mx <= inspectorX + 182
                    && row >= 0 && row < visibleRows && row + window.flowPaletteScroll < types.size()) {
                FlowNodeType type = types.get(row + window.flowPaletteScroll);
                int[] bounds = flowCanvasBounds(window);
                addFlowNode(window, type.id(), bounds[0] + bounds[2] / 2.0D,
                        bounds[1] + bounds[3] / 2.0D);
            }
            return true;
        }

        RobOSFlowGraph.Node selected = window.flowGraph.find(window.selectedFlowNodeId);
        if (selected != null) {
            FlowParameterDefinition parameter = FlowNodeInspector.parameterAt(
                    window, inspectorX, inspectorY, mx, my);
            if (parameter != null) {
                editFlowParameter(window, selected, parameter);
                return true;
            }
            if (inside(mx, my, inspectorX + 7, window.y + window.height - 61, 84, 20)) {
                pushFlowHistory(window);
                if (window.flowGraph.remove(selected.id)) {
                    window.selectedFlowNodeId = null;
                    window.selectedFlowNodeIds.clear();
                    window.flowDirty = true;
                    window.status = "NODE REMOVED";
                }
                return true;
            }
            if (inside(mx, my, inspectorX + 98, window.y + window.height - 61, 84, 20)) {
                pushFlowHistory(window);
                List<RobOSFlowGraph.Node> copies = window.flowGraph.duplicateSelection(
                        window.selectedFlowNodeIds.isEmpty() ? Set.of(selected.id) : window.selectedFlowNodeIds, 36, 32);
                window.selectedFlowNodeIds.clear();
                for (RobOSFlowGraph.Node copy : copies) window.selectedFlowNodeIds.add(copy.id);
                window.selectedFlowNodeId = copies.isEmpty() ? selected.id : copies.get(0).id;
                window.flowDirty |= !copies.isEmpty();
                window.status = copies.isEmpty() ? "NOTHING TO DUPLICATE" : "NODES DUPLICATED";
                return true;
            }
        }

        int[] bounds = flowCanvasBounds(window);
        if (!inside(mx, my, bounds[0], bounds[1], bounds[2], bounds[3])) return true;

        // Clicking the minimap recentres the viewport without changing the graph.
        int miniX = bounds[0] + bounds[2] - 104;
        int miniY = bounds[1] + 8;
        if (bounds[2] > 180 && inside(mx, my, miniX, miniY, 96, 62)) {
            List<RobOSFlowGraph.Node> nodes = window.flowGraph.nodes();
            if (!nodes.isEmpty()) {
                int minX = nodes.stream().mapToInt(node -> node.x).min().orElse(0);
                int minY = nodes.stream().mapToInt(node -> node.y).min().orElse(0);
                int maxX = nodes.stream().mapToInt(node -> node.x + RobOSFlowGraph.NODE_WIDTH).max().orElse(1);
                int maxY = nodes.stream().mapToInt(node -> node.y + RobOSFlowGraph.NODE_HEIGHT).max().orElse(1);
                double scale = Math.min(82.0D / Math.max(1, maxX - minX),
                        48.0D / Math.max(1, maxY - minY));
                double targetX = minX + (mx - miniX - 7) / Math.max(0.01D, scale);
                double targetY = minY + (my - miniY - 7) / Math.max(0.01D, scale);
                window.flowPanX = (bounds[2] / 2.0D) / window.flowZoom - targetX;
                window.flowPanY = (bounds[3] / 2.0D) / window.flowZoom - targetY;
            }
            return true;
        }

        RobOSFlowGraph.PortHit portHit = flowPortAtScreen(window, mx, my);
        if (portHit != null) {
            if (window.connectingFlowNodeId == null) {
                window.connectingFlowNodeId = portHit.node().id;
                window.connectingFlowPortId = portHit.port().id();
                flowWireCandidateWindowId = window.id;
                draggingFlowWireWindowId = null;
                window.status = "DRAG TO A COMPATIBLE " +
                        (portHit.port().direction() == PortDirection.OUTPUT ? "INPUT" : "OUTPUT") + " PORT";
            } else {
                finishFlowConnection(window, portHit);
                flowWireCandidateWindowId = null;
                draggingFlowWireWindowId = null;
            }
            window.selectedFlowNodeId = portHit.node().id;
            return true;
        }

        int[] world = flowScreenToWorld(window, mx, my);
        RobOSFlowGraph.Node node = window.flowGraph.nodeAt(world[0], world[1]);
        if (node == null) {
            if (Minecraft.getInstance().hasShiftDown()) {
                flowSelecting = true;
                flowSelectionWindowId = window.id;
                flowSelectionStartX = (int) mx;
                flowSelectionStartY = (int) my;
                flowSelectionCurrentX = (int) mx;
                flowSelectionCurrentY = (int) my;
                return true;
            }
            window.selectedFlowNodeId = null;
            window.selectedFlowNodeIds.clear();
            window.connectingFlowNodeId = null;
            window.connectingFlowPortId = null;
            panningFlowWindowId = window.id;
            flowPanStartMouseX = mx;
            flowPanStartMouseY = my;
            flowPanStartX = window.flowPanX;
            flowPanStartY = window.flowPanY;
            return true;
        }

        boolean multiSelect = Minecraft.getInstance().hasShiftDown();
        if (multiSelect) {
            if (!window.selectedFlowNodeIds.add(node.id)) window.selectedFlowNodeIds.remove(node.id);
            if (window.selectedFlowNodeIds.isEmpty()) window.selectedFlowNodeId = null;
            else window.selectedFlowNodeId = node.id;
        } else {
            if (!window.selectedFlowNodeIds.contains(node.id)) {
                window.selectedFlowNodeIds.clear();
                window.selectedFlowNodeIds.add(node.id);
            }
            window.selectedFlowNodeId = node.id;
        }
        if (window.selectedFlowNodeIds.contains(node.id)) {
            pushFlowHistory(window);
            flowLastDragWorldX = world[0];
            flowLastDragWorldY = world[1];
            window.draggingFlowNodeId = node.id;
            window.flowDragOffsetX = world[0] - node.x;
            window.flowDragOffsetY = world[1] - node.y;
            draggingFlowNodeWindowId = window.id;
        }
        return true;
    }


    private void fitFlowWindow(RobOSWindow window) {
        if (window == null || window.flowGraph == null) return;
        double minX = Double.POSITIVE_INFINITY;
        double minY = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY;
        double maxY = Double.NEGATIVE_INFINITY;
        for (RobOSFlowGraph.Node node : window.flowGraph.nodes()) {
            minX = Math.min(minX, node.x);
            minY = Math.min(minY, node.y);
            maxX = Math.max(maxX, node.x + RobOSFlowGraph.NODE_WIDTH);
            maxY = Math.max(maxY, node.y + RobOSFlowGraph.NODE_HEIGHT);
        }
        for (Comment comment : window.flowGraph.comments()) {
            minX = Math.min(minX, comment.x());
            minY = Math.min(minY, comment.y());
            maxX = Math.max(maxX, comment.x() + comment.width());
            maxY = Math.max(maxY, comment.y() + comment.height());
        }
        for (Frame frame : window.flowGraph.frames()) {
            minX = Math.min(minX, frame.x());
            minY = Math.min(minY, frame.y());
            maxX = Math.max(maxX, frame.x() + frame.width());
            maxY = Math.max(maxY, frame.y() + frame.height());
        }
        if (!Double.isFinite(minX) || !Double.isFinite(minY)
                || !Double.isFinite(maxX) || !Double.isFinite(maxY)) {
            window.flowZoom = 1.0D;
            window.flowPanX = 0.0D;
            window.flowPanY = 0.0D;
            window.status = "EMPTY GRAPH · VIEW RESET";
            return;
        }
        int[] viewport = flowCanvasBounds(window);
        RobOSFlowZoom.View view = RobOSFlowZoom.fit(minX - 30.0D, minY - 30.0D,
                maxX + 30.0D, maxY + 30.0D, viewport[2], viewport[3], 28.0D);
        window.flowZoom = view.zoom();
        window.flowPanX = view.panX();
        window.flowPanY = view.panY();
        window.status = "FIT TO VIEW · " + Math.round(window.flowZoom * 100.0D) + "%";
    }

    private void drawFlowEditor(GuiGraphicsExtractor graphics, RobOSWindow window) {
        if (window.flowGraph == null) window.flowGraph = RobOSFlowGraph.createDefault();
        FlowEditorWidget.drawToolbar(graphics, font, window);

        FlowCanvas.draw(graphics, font, window, flowSelecting,
                flowSelectionStartX, flowSelectionStartY,
                flowSelectionCurrentX, flowSelectionCurrentY,
                dragMouseX, dragMouseY, window.id.equals(draggingFlowWireWindowId));

        int inspectorX = window.x + window.width - 198;
        int inspectorY = window.y + 80;
        int inspectorH = window.height - 170;
        if (window.flowPaletteOpen) {
            FlowPalette.draw(graphics, font, window, inspectorX, inspectorY, inspectorH);
        } else {
            FlowNodeInspector.draw(graphics, font, window, inspectorX, inspectorY, inspectorH);
        }
        FlowEditorWidget.drawDebugPanel(graphics, font, window);
    }



    private void drawWorkspace(GuiGraphicsExtractor graphics, RobOSWindow window) {
        int x = window.x + 12, y = window.y + 37, right = window.x + window.width - 12;
        graphics.text(font, window.currentDirectory.isEmpty() ? window.robotName : window.robotName + " / " + window.currentDirectory,
                x, y, RobOSTheme.CYAN, false);
        drawActionButton(graphics, right - 76, y - 4, 76,
                "desktop".equals(window.robotRoot) ? "NEW FILE" : "NEW FLOW", RobOSTheme.CYAN_DIM);
        graphics.fill(x, y + 15, right, y + 16, RobOSTheme.BORDER);
        if (!window.currentDirectory.isEmpty()) {
            graphics.text(font, "←  ..", x, y + 22, RobOSTheme.AMBER, false);
        }
        List<FileInfo> files = directChildren(window);
        int listY = y + (window.currentDirectory.isEmpty() ? 23 : 38);
        int firstRow = Math.min(window.scrollLine, Math.max(0, files.size() - 1));
        FileInfo dropTarget = draggingFilePath == null ? null : fileAt(window, dragMouseX, dragMouseY);
        for (int i = firstRow; i < files.size(); i++) {
            FileInfo file = files.get(i);
            int fy = listY + (i - firstRow) * 17;
            if (fy > window.y + window.height - 26) break;
            if (file.path().equals(window.selectedFile)) {
                graphics.fill(x - 3, fy - 2, right, fy + 13, 0xFF17364D);
            }
            if (dropTarget != null && dropTarget.directory() && dropTarget.path().equals(file.path())) {
                graphics.fill(x - 3, fy - 2, right, fy + 13, 0xFF1B5366);
            }
            String glyph = file.directory() ? "▣" : file.name().endsWith(".py") ? "PY" :
                    file.name().endsWith(".rflow") ? "FLOW" : file.name().endsWith(".log") ? "LOG" : "TXT";
            int color = file.directory() ? RobOSTheme.AMBER :
                    (file.name().endsWith(".py") || file.name().endsWith(".rflow"))
                            ? RobOSTheme.CYAN : RobOSTheme.TEXT;
            graphics.text(font, glyph + "   " + file.name(), x + 4, fy, color, false);
        }
        if (files.isEmpty()) {
            graphics.text(font, "THIS FOLDER IS EMPTY", x + 8, listY + 8, RobOSTheme.MUTED, false);
        }
        graphics.text(font, files.size() + " ITEMS  ·  DRAG FILES INTO FOLDERS", x,
                window.y + window.height - 17, RobOSTheme.MUTED, false);
    }


    private boolean isPythonFile(String path) {
        return path != null && path.toLowerCase().endsWith(".py");
    }

    private void drawPythonEditor(GuiGraphicsExtractor graphics, RobOSWindow window) {
        if (editorWidget == null || !window.id.equals(editorWidgetWindowId)) return;
        String code = editorWidget.getValue();
        if (!code.equals(pythonTokenCacheCode)) {
            pythonTokenCacheCode = code;
            pythonTokenCache = RobOSCodeEditor.tokenize(code);
            pythonVisualLayoutCode = null;
        }

        int left = editorWidget.getX() + 5;
        int top = editorWidget.getY() + 5;
        int right = editorWidget.getX() + editorWidget.getWidth() - 8;
        int bottom = editorWidget.getY() + editorWidget.getHeight() - 5;
        int availableWidth = Math.max(20, right - left);
        int lineHeight = Math.max(1, font.lineHeight);
        ensurePythonVisualLayout(code, availableWidth);

        float scroll = (float) editorWidget.scrollAmount();
        int firstRow = Math.max(0, Math.min(pythonVisualLines.size() - 1,
                (int) Math.floor(scroll / lineHeight)));
        int visibleRows = Math.max(1, (bottom - top) / lineHeight + 2);
        int lastRow = Math.min(pythonVisualLines.size(), firstRow + visibleRows);
        int tokenIndex = firstPythonTokenAt(pythonVisualLines.get(firstRow)[0]);
        graphics.enableScissor(left, editorWidget.getY() + 2, right, bottom);
        for (int row = firstRow; row < lastRow; row++) {
            int[] range = pythonVisualLines.get(row);
            float y = top + row * lineHeight - scroll;
            tokenIndex = drawPythonStyledChunk(graphics, code, range[0], range[1],
                    left, Math.round(y), tokenIndex);
        }
        graphics.disableScissor();

        MultilineTextField textField = ((RobOSMultiLineEditBoxAccessor) editorWidget)
                .programmableRobot$getTextField();
        RobOSCodeEditor.CompletionMatch match =
                RobOSCodeEditor.completionAt(code, textField.cursor());
        if (match.prefix().equals(editorCompletionPrefix)) {
            if (!match.isEmpty()) {
                editorCompletionSelection = Math.floorMod(editorCompletionSelection, match.suggestions().size());
            } else {
                editorCompletionSelection = 0;
                editorCompletionSelectionActive = false;
            }
        } else {
            editorCompletionPrefix = match.prefix();
            editorCompletionSelection = 0;
            editorCompletionSelectionActive = false;
        }
        RobOSMultilineTextFieldAccessor selection = (RobOSMultilineTextFieldAccessor) textField;
        if (textField.cursor() != selection.programmableRobot$getSelectCursor() && !match.isEmpty()) {
            match = new RobOSCodeEditor.CompletionMatch(match.prefix(), match.replacementStart(),
                    match.replacementEnd(), List.of());
        }
        if (!match.isEmpty()) drawPythonCompletionPopup(graphics, match, window);
    }

    private void ensurePythonVisualLayout(String code, int availableWidth) {
        if (code.equals(pythonVisualLayoutCode) && availableWidth == pythonVisualLayoutWidth) return;
        List<int[]> visual = new ArrayList<>();
        int sourceOffset = 0;
        String[] physicalLines = code.split("\\n", -1);
        for (String physicalLine : physicalLines) {
            String line = physicalLine.endsWith("\r")
                    ? physicalLine.substring(0, physicalLine.length() - 1) : physicalLine;
            if (line.isEmpty()) {
                visual.add(new int[]{sourceOffset, sourceOffset});
            } else {
                int consumed = 0;
                while (consumed < line.length()) {
                    String remainder = line.substring(consumed);
                    String chunk = font.plainSubstrByWidth(remainder, availableWidth);
                    if (chunk.isEmpty()) {
                        int next = Character.charCount(line.codePointAt(consumed));
                        chunk = line.substring(consumed, Math.min(line.length(), consumed + next));
                    }
                    visual.add(new int[]{sourceOffset + consumed, sourceOffset + consumed + chunk.length()});
                    consumed += chunk.length();
                }
            }
            sourceOffset += physicalLine.length() + 1;
        }
        if (visual.isEmpty()) visual.add(new int[]{0, 0});
        pythonVisualLayoutCode = code;
        pythonVisualLayoutWidth = availableWidth;
        pythonVisualLines = List.copyOf(visual);
    }

    private int firstPythonTokenAt(int sourceOffset) {
        int low = 0;
        int high = pythonTokenCache.size();
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (pythonTokenCache.get(middle).end() <= sourceOffset) low = middle + 1;
            else high = middle;
        }
        return low;
    }

    private int drawPythonStyledChunk(GuiGraphicsExtractor graphics, String code, int start, int end,
                                      int x, int y, int tokenIndex) {
        int index = tokenIndex;
        while (index < pythonTokenCache.size() && pythonTokenCache.get(index).end() <= start) index++;
        int cursor = start;
        while (index < pythonTokenCache.size()) {
            RobOSCodeEditor.Token token = pythonTokenCache.get(index);
            if (token.start() >= end) break;
            int tokenStart = Math.max(start, token.start());
            int tokenEnd = Math.min(end, token.end());
            if (tokenStart > cursor) {
                String plain = code.substring(cursor, tokenStart);
                graphics.text(font, plain, x, y, RobOSTheme.TEXT, false);
                x += font.width(plain);
            }
            if (tokenEnd > Math.max(cursor, tokenStart)) {
                int visibleStart = Math.max(cursor, tokenStart);
                String part = code.substring(visibleStart, tokenEnd);
                graphics.text(font, part, x, y, pythonTokenColor(token.kind()), false);
                x += font.width(part);
                cursor = tokenEnd;
            }
            if (token.end() <= end) index++;
            else break;
        }
        if (cursor < end) {
            String plain = code.substring(cursor, end);
            graphics.text(font, plain, x, y, RobOSTheme.TEXT, false);
        }
        return index;
    }

    private int pythonTokenColor(RobOSCodeEditor.TokenKind kind) {
        return switch (kind) {
            case KEYWORD -> 0xFFC792EA;
            case STRING -> RobOSTheme.AMBER;
            case COMMENT -> 0xFF71909D;
            case NUMBER -> 0xFFF78C6C;
            case OPERATOR -> 0xFF89DDFF;
            case BUILTIN -> 0xFF82AAFF;
            case ROBOT_API -> RobOSTheme.CYAN;
            case IDENTIFIER -> RobOSTheme.TEXT;
        };
    }

    private void drawPythonCompletionPopup(GuiGraphicsExtractor graphics,
                                           RobOSCodeEditor.CompletionMatch match,
                                           RobOSWindow window) {
        int count = Math.min(5, match.suggestions().size());
        int popupWidth = Math.min(238, Math.max(170, window.width - 24));
        int x = Math.min(window.x + window.width - popupWidth - 10,
                editorWidget.getX() + editorWidget.getWidth() - popupWidth - 4);
        int y = editorWidget.getY() + 7;
        graphics.fill(x, y, x + popupWidth, y + 4 + count * 19, 0xF00A1928);
        graphics.fill(x, y, x + popupWidth, y + 1, RobOSTheme.CYAN);
        for (int i = 0; i < count; i++) {
            int rowY = y + 3 + i * 19;
            RobOSCodeEditor.Completion completion = match.suggestions().get(i);
            if (i == editorCompletionSelection) {
                graphics.fill(x + 2, rowY, x + popupWidth - 2, rowY + 18, 0xFF1B4058);
            }
            int color = switch (completion.kind()) {
                case KEYWORD -> 0xFFC792EA;
                case BUILTIN -> 0xFF82AAFF;
                case ROBOT_API -> RobOSTheme.CYAN;
            };
            graphics.text(font, shorten(completion.name(), 76), x + 7, rowY + 4, color, false);
            int signatureX = x + Math.min(82, popupWidth / 2);
            graphics.text(font, shorten(completion.signature(), popupWidth - (signatureX - x) - 10),
                    signatureX, rowY + 4, RobOSTheme.MUTED, false);
        }
    }

    private boolean handlePythonEditorKey(KeyEvent event) {
        RobOSWindow active = focusedWindow();
        if (active == null || active.type != RobOSWindow.Type.EDITOR
                || !active.id.equals(editorWidgetWindowId) || !isPythonFile(active.filePath)
                || editorWidget == null) return false;

        MultilineTextField textField = ((RobOSMultiLineEditBoxAccessor) editorWidget)
                .programmableRobot$getTextField();
        int cursor = textField.cursor();
        RobOSMultilineTextFieldAccessor selection =
                (RobOSMultilineTextFieldAccessor) textField;
        int anchor = selection.programmableRobot$getSelectCursor();
        String code = editorWidget.getValue();
        RobOSCodeEditor.CompletionMatch match = cursor == anchor
                ? RobOSCodeEditor.completionAt(code, cursor)
                : new RobOSCodeEditor.CompletionMatch("", cursor, cursor, List.of());
        int key = event.key();

        if (event.hasControlDown() && key == InputConstants.KEY_SPACE) {
            editorCompletionPrefix = match.prefix();
            editorCompletionSelection = 0;
            editorCompletionSelectionActive = !match.isEmpty();
            return !match.isEmpty();
        }
        if ((key == InputConstants.KEY_UP || key == InputConstants.KEY_DOWN)
                && editorCompletionSelectionActive && !match.isEmpty()) {
            int size = Math.min(5, match.suggestions().size());
            int delta = key == InputConstants.KEY_DOWN ? 1 : -1;
            editorCompletionSelection = Math.floorMod(editorCompletionSelection + delta, size);
            editorCompletionPrefix = match.prefix();
            return true;
        }

        RobOSCodeEditor.Edit edit = null;
        if (key == InputConstants.KEY_TAB) {
            if (event.hasShiftDown()) {
                edit = RobOSCodeEditor.indent(code, cursor, anchor, true);
            } else if (cursor != anchor) {
                edit = RobOSCodeEditor.indent(code, cursor, anchor, false);
            } else if (!match.isEmpty()) {
                int selected = editorCompletionSelectionActive
                        ? Math.min(editorCompletionSelection, match.suggestions().size() - 1) : 0;
                edit = RobOSCodeEditor.applyCompletion(code, match, selected);
            } else {
                edit = RobOSCodeEditor.indent(code, cursor, anchor, false);
            }
        } else if (key == InputConstants.KEY_RETURN) {
            edit = RobOSCodeEditor.smartEnter(code, cursor, anchor);
        }
        if (edit == null) return false;
        if (edit.text().equals(code) && edit.cursor() == cursor && edit.anchor() == anchor) return true;

        editorWidget.setValue(edit.text());
        MultilineTextField updatedField = ((RobOSMultiLineEditBoxAccessor) editorWidget)
                .programmableRobot$getTextField();
        RobOSMultilineTextFieldAccessor updatedSelection =
                (RobOSMultilineTextFieldAccessor) updatedField;
        updatedSelection.programmableRobot$setCursor(edit.cursor());
        updatedSelection.programmableRobot$setSelectCursor(edit.anchor());
        updatedSelection.programmableRobot$setSelecting(edit.hasSelection());
        editorWidget.refreshScrollAmount();
        active.editorCode = edit.text();
        active.status = "UNSAVED CHANGES";
        active.autoSaveTicks = 0;
        lastEditorValue = edit.text();
        editorCompletionPrefix = "";
        editorCompletionSelection = 0;
        editorCompletionSelectionActive = false;
        pythonTokenCacheCode = null;
        return true;
    }

    private void drawEditorFrame(GuiGraphicsExtractor graphics, RobOSWindow window) {
        graphics.text(font, window.filePath, window.x + 12, window.y + 36, RobOSTheme.CYAN, false);
        int y = window.y + window.height - 29;
        drawActionButton(graphics, window.x + 10, y, 48, "SAVE", RobOSTheme.CYAN_DIM);
        if (!"desktop".equals(window.robotRoot)) {
            drawActionButton(graphics, window.x + 64, y, 48, "RUN", RobOSTheme.GREEN);
            drawActionButton(graphics, window.x + 118, y, 48, "STOP", RobOSTheme.AMBER);
        }
        graphics.text(font, shorten(window.status, window.width - 190), window.x + 178, y + 5,
                window.status.startsWith("ERROR") ? RobOSTheme.RED : RobOSTheme.MUTED, false);
    }


    private void drawResizeGrip(GuiGraphicsExtractor graphics, RobOSWindow window) {
        int x = window.x + window.width - 10;
        int y = window.y + window.height - 10;
        for (int line = 0; line < 3; line++) {
            int offset = line * 3;
            graphics.fill(x + offset, y + 8 - offset, x + offset + 1, y + 9 - offset, RobOSTheme.MUTED);
        }
    }

    private int resizeEdgesAt(RobOSWindow window, double mouseX, double mouseY) {
        if (window == null || window.maximized) return 0;
        int handle = 6;
        int edges = 0;
        if (mouseX >= window.x - 1 && mouseX <= window.x + handle) edges |= RobOSWindowGeometry.LEFT;
        if (mouseX >= window.x + window.width - handle && mouseX <= window.x + window.width + 1) {
            edges |= RobOSWindowGeometry.RIGHT;
        }
        if (mouseY >= window.y - 1 && mouseY <= window.y + handle) edges |= RobOSWindowGeometry.TOP;
        if (mouseY >= window.y + window.height - handle && mouseY <= window.y + window.height + 1) {
            edges |= RobOSWindowGeometry.BOTTOM;
        }
        return edges;
    }

    private int minimumWindowWidth(RobOSWindow window) {
        return switch (window.type) {
            case FLOW -> 460;
            case TASK_MANAGER -> 470;
            case SETTINGS -> 520;
            case DOCUMENTATION -> 600;
            case MINESWEEPER, SNAKE -> 420;
            case EDITOR -> 260;
            default -> 230;
        };
    }

    private int minimumWindowHeight(RobOSWindow window) {
        return switch (window.type) {
            case FLOW -> 320;
            case TASK_MANAGER -> 280;
            case SETTINGS -> 390;
            case DOCUMENTATION -> 360;
            case MINESWEEPER -> 360;
            case SNAKE -> 340;
            case EDITOR -> 220;
            default -> 180;
        };
    }

    private void applyWindowBounds(RobOSWindow window, RobOSWindowGeometry.Bounds bounds) {
        window.x = bounds.x();
        window.y = bounds.y();
        window.width = bounds.width();
        window.height = bounds.height();
        if (editorWidget != null && window.id.equals(editorWidgetWindowId)) {
            editorWidget.setX(window.x + 10);
            editorWidget.setY(window.y + 55);
            editorWidget.setWidth(Math.max(100, window.width - 20));
            editorWidget.setHeight(Math.max(80, window.height - 93));
            editorWidget.refreshScrollAmount();
        }
    }

    private void beginWindowResize(RobOSWindow window, int edges, double mouseX, double mouseY) {
        resizingWindowId = window.id;
        resizeEdges = edges;
        resizeStartMouseX = mouseX;
        resizeStartMouseY = mouseY;
        resizeStartBounds = new RobOSWindowGeometry.Bounds(
                window.x, window.y, window.width, window.height);
        draggingWindowId = null;
    }

    private void updateWindowResize(double mouseX, double mouseY) {
        RobOSWindow window = findWindow(resizingWindowId);
        if (window == null || resizeStartBounds == null) return;
        RobOSWindowGeometry.Bounds next = RobOSWindowGeometry.resize(
                resizeStartBounds,
                (int) Math.round(mouseX - resizeStartMouseX),
                (int) Math.round(mouseY - resizeStartMouseY),
                resizeEdges, width, height, TASKBAR_HEIGHT,
                minimumWindowWidth(window), minimumWindowHeight(window));
        applyWindowBounds(window, next);
    }

    private void drawSettings(GuiGraphicsExtractor graphics, RobOSWindow window) {
        int x = window.x + 16;
        int contentWidth = Math.max(1, window.width - 32);
        int y = window.y + 39;
        graphics.text(font, "PERSONALIZE YOUR ROBOS DESKTOP", x, y, RobOSTheme.CYAN, false);
        graphics.text(font, "Themes and preferences are stored locally on this client.",
                x, y + 16, RobOSTheme.MUTED, false);

        int themeY = y + 43;
        graphics.text(font, "DESKTOP THEME", x, themeY, RobOSTheme.TEXT, false);
        String[] themes = {"midnight", "graphite", "ocean"};
        String[] themeLabels = {"MIDNIGHT", "GRAPHITE", "OCEAN"};
        int themeGap = 8;
        int themeWidth = Math.max(90, (contentWidth - themeGap * 2) / 3);
        for (int i = 0; i < themes.length; i++) {
            drawSettingsOption(graphics, x + i * (themeWidth + themeGap), themeY + 16,
                    themeWidth, 25, themeLabels[i],
                    RobOSClientSettings.theme().equals(themes[i]), RobOSTheme.CYAN);
        }

        int accentY = themeY + 57;
        graphics.text(font, "ACCENT COLOR", x, accentY, RobOSTheme.TEXT, false);
        String[] accents = {"cyan", "blue", "purple", "green", "orange", "pink"};
        int accentGap = 6;
        int accentWidth = Math.max(48, (contentWidth - accentGap * 5) / 6);
        for (int i = 0; i < accents.length; i++) {
            int color = RobOSTheme.accent(accents[i]);
            drawSettingsOption(graphics, x + i * (accentWidth + accentGap), accentY + 16,
                    accentWidth, 25, accents[i].toUpperCase(java.util.Locale.ROOT),
                    RobOSClientSettings.accent().equals(accents[i]), color);
        }

        int scaleY = accentY + 58;
        graphics.text(font, "INTERFACE SCALE", x, scaleY, RobOSTheme.TEXT, false);
        double[] scales = {0.8D, 0.9D, 1.0D, 1.1D, 1.2D};
        int scaleGap = 7;
        int scaleWidth = Math.max(54, (contentWidth - scaleGap * 4) / 5);
        for (int i = 0; i < scales.length; i++) {
            String label = (int) Math.round(scales[i] * 100) + "%";
            drawSettingsOption(graphics, x + i * (scaleWidth + scaleGap), scaleY + 16,
                    scaleWidth, 25, label,
                    Math.abs(RobOSClientSettings.uiScale() - scales[i]) < 0.001D, RobOSTheme.CYAN);
        }

        int densityY = scaleY + 58;
        graphics.text(font, "WINDOW SIZE / APP DENSITY", x, densityY, RobOSTheme.TEXT, false);
        String[] densities = {"compact", "balanced", "roomy"};
        String[] densityLabels = {"COMPACT", "BALANCED", "ROOMY"};
        int densityWidth = themeWidth;
        for (int i = 0; i < densities.length; i++) {
            drawSettingsOption(graphics, x + i * (densityWidth + themeGap), densityY + 16,
                    densityWidth, 25, densityLabels[i],
                    RobOSClientSettings.windowDensity().equals(densities[i]), RobOSTheme.CYAN);
        }

        graphics.text(font, "Changes apply to existing and newly opened windows.",
                x, densityY + 54, RobOSTheme.MUTED, false);
        int resetY = window.y + window.height - 44;
        drawSettingsOption(graphics, x, resetY, 110, 24, "RESET DEFAULTS", false, RobOSTheme.AMBER);
        graphics.text(font, shorten(window.status, Math.max(100, contentWidth - 122)),
                x + 122, resetY + 7, RobOSTheme.MUTED, false);
    }

    private void drawSettingsOption(GuiGraphicsExtractor graphics, int x, int y, int w, int h,
                                    String label, boolean selected, int accent) {
        graphics.fill(x, y, x + w, y + h, selected ? 0xFF1A3D54 : RobOSTheme.PANEL);
        graphics.fill(x, y, x + w, y + 1, selected ? accent : RobOSTheme.BORDER);
        graphics.fill(x, y + h - 1, x + w, y + h, RobOSTheme.BORDER);
        graphics.text(font, shorten(label, w - 8),
                x + Math.max(4, (w - font.width(shorten(label, w - 8))) / 2),
                y + (h - font.lineHeight) / 2, selected ? RobOSTheme.CYAN : RobOSTheme.TEXT, false);
    }

    private boolean handleSettingsClick(RobOSWindow window, double mouseX, double mouseY) {
        int x = window.x + 16;
        int contentWidth = Math.max(1, window.width - 32);
        int y = window.y + 39;
        int themeY = y + 59;
        int themeGap = 8;
        int themeWidth = Math.max(90, (contentWidth - themeGap * 2) / 3);
        String[] themes = {"midnight", "graphite", "ocean"};
        for (int i = 0; i < themes.length; i++) {
            if (inside(mouseX, mouseY, x + i * (themeWidth + themeGap), themeY, themeWidth, 25)) {
                RobOSClientSettings.setTheme(themes[i]);
                window.status = "THEME: " + themes[i].toUpperCase(java.util.Locale.ROOT);
                return true;
            }
        }

        int accentY = y + 116;
        int accentGap = 6;
        int accentWidth = Math.max(48, (contentWidth - accentGap * 5) / 6);
        String[] accents = {"cyan", "blue", "purple", "green", "orange", "pink"};
        for (int i = 0; i < accents.length; i++) {
            if (inside(mouseX, mouseY, x + i * (accentWidth + accentGap), accentY, accentWidth, 25)) {
                RobOSClientSettings.setAccent(accents[i]);
                window.status = "ACCENT: " + accents[i].toUpperCase(java.util.Locale.ROOT);
                return true;
            }
        }

        int scaleY = y + 174;
        double[] scales = {0.8D, 0.9D, 1.0D, 1.1D, 1.2D};
        int scaleGap = 7;
        int scaleWidth = Math.max(54, (contentWidth - scaleGap * 4) / 5);
        for (int i = 0; i < scales.length; i++) {
            if (inside(mouseX, mouseY, x + i * (scaleWidth + scaleGap), scaleY, scaleWidth, 25)) {
                RobOSClientSettings.setUiScale(scales[i]);
                applyUiScaleChange();
                RobOSWindow active = findWindow(window.id);
                if (active != null) active.status = "INTERFACE SCALE: " +
                        (int) Math.round(scales[i] * 100) + "%";
                return true;
            }
        }

        int densityY = y + 232;
        String[] densities = {"compact", "balanced", "roomy"};
        int densityGap = 8;
        int densityWidth = Math.max(90, (contentWidth - densityGap * 2) / 3);
        for (int i = 0; i < densities.length; i++) {
            if (inside(mouseX, mouseY, x + i * (densityWidth + densityGap), densityY, densityWidth, 25)) {
                double oldScale = RobOSClientSettings.windowScale();
                RobOSClientSettings.setWindowDensity(densities[i]);
                applyWindowDensityChange(oldScale, RobOSClientSettings.windowScale());
                window.status = "WINDOW DENSITY: " + densities[i].toUpperCase(java.util.Locale.ROOT);
                return true;
            }
        }

        int resetY = window.y + window.height - 44;
        if (inside(mouseX, mouseY, x, resetY, 110, 24)) {
            double oldDensity = RobOSClientSettings.windowScale();
            RobOSClientSettings.reset();
            applyWindowDensityChange(oldDensity, RobOSClientSettings.windowScale());
            applyUiScaleChange();
            window.status = "DEFAULT PREFERENCES RESTORED";
            return true;
        }
        return true;
    }

    private void applyUiScaleChange() {
        double scale = uiCoordinateScale();
        width = Math.max(1, (int) Math.round(Minecraft.getInstance().getWindow().getGuiScaledWidth() * scale));
        height = Math.max(1, (int) Math.round(Minecraft.getInstance().getWindow().getGuiScaledHeight() * scale));
        for (RobOSWindow window : windows) {
            if (window.maximized) {
                window.x = 6; window.y = 29;
                window.width = Math.max(1, width - 12);
                window.height = Math.max(1, height - TASKBAR_HEIGHT - 35);
            } else {
                var bounds = RobOSWindowGeometry.keepReachable(
                        new RobOSWindowGeometry.Bounds(window.x, window.y, window.width, window.height),
                        width, height, TASKBAR_HEIGHT, 80, TITLE_HEIGHT);
                applyWindowBounds(window, bounds);
            }
        }
        rebuildDesktopIcons();
        refreshEditorWidget();
    }

    private void applyWindowDensityChange(double oldScale, double newScale) {
        double ratio = oldScale <= 0.0D ? 1.0D : newScale / oldScale;
        for (RobOSWindow window : windows) {
            if (window.maximized) {
                window.restoreWidth = Math.max(minimumWindowWidth(window),
                        (int) Math.round(window.restoreWidth * ratio));
                window.restoreHeight = Math.max(minimumWindowHeight(window),
                        (int) Math.round(window.restoreHeight * ratio));
                var restore = RobOSWindowGeometry.keepReachable(
                        new RobOSWindowGeometry.Bounds(window.restoreX, window.restoreY,
                                window.restoreWidth, window.restoreHeight),
                        width, height, TASKBAR_HEIGHT, 80, TITLE_HEIGHT);
                window.restoreX = restore.x(); window.restoreY = restore.y();
                window.restoreWidth = restore.width(); window.restoreHeight = restore.height();
                continue;
            }
            int nextWidth = Math.max(minimumWindowWidth(window),
                    Math.min(width - 12, (int) Math.round(window.width * ratio)));
            int nextHeight = Math.max(minimumWindowHeight(window),
                    Math.min(height - TASKBAR_HEIGHT - 8, (int) Math.round(window.height * ratio)));
            int centerX = window.x + window.width / 2;
            int centerY = window.y + window.height / 2;
            var next = new RobOSWindowGeometry.Bounds(centerX - nextWidth / 2,
                    centerY - nextHeight / 2, nextWidth, nextHeight);
            applyWindowBounds(window, RobOSWindowGeometry.keepReachable(
                    next, width, height, TASKBAR_HEIGHT, 80, TITLE_HEIGHT));
        }
        refreshEditorWidget();
    }

    private void drawLogs(GuiGraphicsExtractor graphics, RobOSWindow window) {
        graphics.text(font, window.filePath, window.x + 12, window.y + 36, RobOSTheme.CYAN, false);
        String[] lines = window.content.split("\\R");
        int max = Math.max(1, (window.height - 76) / 10);
        int start = Math.max(0, lines.length - max);
        graphics.enableScissor(window.x + 10, window.y + 52, window.x + window.width - 10,
                window.y + window.height - 28);
        for (int i = start; i < lines.length; i++) {
            graphics.text(font, shorten(lines[i], window.width - 28),
                    window.x + 12, window.y + 53 + (i - start) * 10,
                    lines[i].contains("ERROR") ? RobOSTheme.RED : RobOSTheme.TEXT, false);
        }
        graphics.disableScissor();
        graphics.text(font, "READ ONLY  ·  " + lines.length + " LINES",
                window.x + 12, window.y + window.height - 17, RobOSTheme.MUTED, false);
    }

    private void drawFileViewer(GuiGraphicsExtractor graphics, RobOSWindow window) {
        graphics.text(font, window.filePath, window.x + 12, window.y + 36, RobOSTheme.CYAN, false);
        String[] lines = window.content.split("\\R", -1);
        int max = Math.max(1, (window.height - 70) / 10);
        int start = Math.max(0, Math.min(window.scrollLine, Math.max(0, lines.length - max)));
        graphics.enableScissor(window.x + 10, window.y + 50,
                window.x + window.width - 10, window.y + window.height - 10);
        for (int i = start; i < Math.min(lines.length, start + max); i++) {
            graphics.text(font, shorten(lines[i], window.width - 28), window.x + 12,
                    window.y + 52 + (i - start) * 10, RobOSTheme.TEXT, false);
        }
        graphics.disableScissor();
    }

    private void drawTerminal(GuiGraphicsExtractor graphics, RobOSWindow window) {
        graphics.fill(window.x + 9, window.y + 34, window.x + window.width - 9,
                window.y + window.height - 10, 0xFF030B13);
        graphics.text(font, "ROBOS TERMINAL  ·  LOCAL SESSION",
                window.x + 17, window.y + 43, RobOSTheme.CYAN, false);
        String[] lines = {
                "RobOS shell ready.",
                "Connected robots: " + robots.size(),
                "Filesystem provider: server",
                "Python runtime: GraalPy",
                "Type commands in a future update."
        };
        for (int i = 0; i < lines.length; i++) {
            graphics.text(font, "> " + lines[i], window.x + 17, window.y + 65 + i * 13,
                    i == 0 ? RobOSTheme.GREEN : RobOSTheme.TEXT, false);
        }
        graphics.text(font, "●", window.x + 17, window.y + window.height - 24, RobOSTheme.CYAN, false);
        graphics.fill(window.x + 27, window.y + window.height - 21,
                window.x + 33, window.y + window.height - 20, RobOSTheme.CYAN);
    }

    private void drawSystemInfo(GuiGraphicsExtractor graphics, RobOSWindow window) {
        int x = window.x + 14, y = window.y + 42;
        graphics.text(font, "ROBOS SYSTEM MONITOR", x, y, RobOSTheme.CYAN, false);
        graphics.text(font, "Fabric / Minecraft 26.4", x, y + 18, RobOSTheme.TEXT, false);
        graphics.text(font, "Connected units: " + robots.size(), x, y + 32, RobOSTheme.TEXT, false);
        graphics.text(font, "Computer position: " + computerPos.toShortString(), x, y + 46, RobOSTheme.MUTED, false);
        graphics.text(font, "Network status: " + shorten(status, 180), x, y + 60, RobOSTheme.MUTED, false);
    }

    private void drawHub(GuiGraphicsExtractor graphics, RobOSWindow window) {
        int x = window.x + 12, y = window.y + 38;
        graphics.text(font, "CONNECTED ROBOTS", x, y, RobOSTheme.CYAN, false);
        int row = 0;
        for (RobotInfo robot : robots) {
            int ry = y + 22 + row * 24;
            drawRobotAvatar(graphics, x, ry - 2, RobOSTheme.accent(robot.color()), 0);
            graphics.text(font, robot.name(), x + 32, ry + 1, RobOSTheme.TEXT, false);
            String state = robot.running() ? "RUNNING" : robot.charging() ? "CHARGING" : "IDLE";
            String event = robot.lastEvent().isBlank() ? "AUTO —"
                    : "AUTO " + robot.lastEvent() + " / " + robot.lastOutcome();
            graphics.text(font, shorten(state + "  " + robot.battery() + "%  ·  " + event, 240),
                    x + 150, ry + 1, RobOSTheme.MUTED, false);
            row++;
        }
    }

    private void drawTaskManager(GuiGraphicsExtractor graphics, RobOSWindow window) {
        int x = window.x + 12;
        int y = window.y + 38;
        graphics.text(font, fleetManagerMode ? "ROBOT FLEET" : "PROCESS OVERVIEW",
                x, y, RobOSTheme.CYAN, false);

        String capacity = "WORKERS " + taskWorkersActive + "/" + taskWorkerCapacity
                + "   QUEUE " + taskQueuedRuns + "/" + taskQueueCapacity;
        int capacityColor = taskQueuedRuns >= taskQueueCapacity
                ? RobOSTheme.RED : taskQueuedRuns > 0 ? RobOSTheme.AMBER : RobOSTheme.GREEN;
        graphics.text(font, capacity, x, y + 17, capacityColor, false);
        int refreshX = window.x + window.width - 84;
        drawActionButton(graphics, refreshX, y - 2, 72, "REFRESH", RobOSTheme.CYAN);
        int fleetX = window.x + window.width - 146;
        drawActionButton(graphics, fleetX, y - 2, 56,
                fleetManagerMode ? "TASKS" : "FLEET",
                fleetManagerMode ? RobOSTheme.AMBER : RobOSTheme.CYAN);
        if (fleetManagerMode) {
            drawFleetManager(graphics, window);
            return;
        }

        int rowTop = y + 42;
        int rowHeight = 78;
        int visibleRows = Math.max(1, (window.height - 98) / rowHeight);
        int first = Math.min(window.scrollLine,
                Math.max(0, taskManagerRobots.size() - visibleRows));
        int last = Math.min(taskManagerRobots.size(), first + visibleRows);
        if (taskManagerRobots.isEmpty()) {
            graphics.fill(x, rowTop, window.x + window.width - 12, rowTop + 58, 0xFF10243A);
            graphics.text(font, "No accessible robot processes were found.",
                    x + 12, rowTop + 13, RobOSTheme.TEXT, false);
            graphics.text(font, "Snapshots refresh automatically while this window is open.",
                    x + 12, rowTop + 30, RobOSTheme.MUTED, false);
        }

        for (int i = first; i < last; i++) {
            TaskRobotInfo robot = taskManagerRobots.get(i);
            int rowY = rowTop + (i - first) * rowHeight;
            int rowRight = window.x + window.width - 12;
            int accent = RobOSTheme.accent(robot.color());
            graphics.fill(x, rowY, rowRight, rowY + rowHeight - 5, 0xFF10243A);
            graphics.fill(x, rowY, x + 2, rowY + rowHeight - 5,
                    robot.lastError().isBlank() ? accent : RobOSTheme.RED);

            drawRobotAvatar(graphics, x + 10, rowY + 13, accent, 0);
            graphics.text(font, shorten(robot.name(), 210), x + 52, rowY + 6,
                    RobOSTheme.TEXT, false);

            String state = robot.state();
            int stateColor = state.equalsIgnoreCase("ERROR") || !robot.lastError().isBlank()
                    ? RobOSTheme.RED
                    : state.equalsIgnoreCase("QUEUED") || state.equalsIgnoreCase("STARTING")
                    ? RobOSTheme.AMBER
                    : state.equalsIgnoreCase("RUNNING") || state.equalsIgnoreCase("PAUSED")
                    ? RobOSTheme.GREEN : RobOSTheme.MUTED;
            graphics.text(font, shorten(state, 100), x + 52, rowY + 19,
                    stateColor, false);

            String program = "PROGRAM  " + robot.programFile() + "   BATTERY  "
                    + robot.battery() + "%" + (robot.charging() ? "  CHARGING" : "");
            graphics.text(font, shorten(program, Math.max(80, window.width - 245)),
                    x + 52, rowY + 32, RobOSTheme.MUTED, false);

            String runtime = "RUNTIME  " + formatRuntime(robot.runtimeMillis());
            String activity = robot.state().equalsIgnoreCase("QUEUED")
                    ? "QUEUE POSITION  " + Math.max(1, robot.queuePosition())
                    : !robot.activeNode().isBlank() ? "NODE  " + robot.activeNode()
                    : robot.remote() ? "MANUAL CONTROL" : runtime;
            graphics.text(font, shorten(activity, Math.max(80, window.width - 245)),
                    x + 52, rowY + 44, RobOSTheme.CYAN_DIM, false);

            String detail = !robot.lastError().isBlank()
                    ? "ERROR  " + robot.lastError()
                    : !robot.recentLog().isBlank() ? robot.recentLog()
                    : !robot.lastEvent().isBlank()
                    ? "AUTO  " + robot.lastEvent() + " / " + robot.lastOutcome()
                    : "NO RECENT OUTPUT";
            graphics.text(font, shorten(detail, Math.max(80, window.width - 245)),
                    x + 52, rowY + 57,
                    robot.lastError().isBlank() ? RobOSTheme.MUTED : RobOSTheme.RED, false);

            int actionX = window.x + window.width - 164;
            int actionY = rowY + 22;
            if (robot.remote()) {
                drawActionButton(graphics, actionX + 100, actionY, 48, "OPEN", RobOSTheme.CYAN);
                graphics.text(font, "REMOTE", actionX, actionY + 26, RobOSTheme.AMBER, false);
            } else {
                drawActionButton(graphics, actionX, actionY, 44, "STOP", RobOSTheme.RED);
                drawActionButton(graphics, actionX + 48, actionY, 50, "RESTART", RobOSTheme.AMBER);
                drawActionButton(graphics, actionX + 102, actionY, 48, "OPEN", RobOSTheme.CYAN);
            }
        }

        if (taskManagerRobots.size() > visibleRows) {
            String page = "SHOWING " + (first + 1) + "-" + last + " OF " + taskManagerRobots.size()
                    + "   ·   SCROLL TO VIEW MORE";
            graphics.text(font, page, x, window.y + window.height - 18, RobOSTheme.MUTED, false);
        }
    }

    private void drawFleetManager(GuiGraphicsExtractor graphics, RobOSWindow window) {
        int x = window.x + 12;
        int y = window.y + 62;
        int contentWidth = window.width - 24;
        int half = (contentWidth - 10) / 2;
        int roleX = x + half + 10;

        graphics.text(font, "GROUPS", x, y, RobOSTheme.CYAN, false);
        graphics.text(font, "ROLES", roleX, y, RobOSTheme.CYAN, false);
        int groupEnd = Math.min(fleetGroups.size(), fleetGroupScroll + 3);
        for (int i = fleetGroupScroll; i < groupEnd; i++) {
            FleetGroupInfo group = fleetGroups.get(i);
            int rowY = y + 14 + (i - fleetGroupScroll) * 14;
            int color = group.name().equals(fleetSelectedGroup) ? RobOSTheme.GREEN : RobOSTheme.TEXT;
            graphics.fill(x, rowY - 2, x + half, rowY + 11,
                    group.name().equals(fleetSelectedGroup) ? 0xFF15344A : 0xFF0D2032);
            graphics.text(font, shorten(group.name() + "  (" + group.members().size() + ")",
                    half - 8), x + 5, rowY, color, false);
        }
        if (fleetGroups.isEmpty()) graphics.text(font, "No groups saved", x + 4, y + 17, RobOSTheme.MUTED, false);
        drawActionButton(graphics, x + half - 36, y - 3, 16, "<", RobOSTheme.CYAN_DIM);
        drawActionButton(graphics, x + half - 18, y - 3, 16, ">", RobOSTheme.CYAN_DIM);

        int roleEnd = Math.min(fleetRoles.size(), fleetRoleScroll + 3);
        for (int i = fleetRoleScroll; i < roleEnd; i++) {
            FleetRoleInfo role = fleetRoles.get(i);
            int rowY = y + 14 + (i - fleetRoleScroll) * 14;
            int color = role.name().equals(fleetSelectedRole) ? RobOSTheme.GREEN : RobOSTheme.TEXT;
            graphics.fill(roleX, rowY - 2, roleX + half, rowY + 11,
                    role.name().equals(fleetSelectedRole) ? 0xFF15344A : 0xFF0D2032);
            graphics.text(font, shorten(role.name() + "  " + role.minimumBattery() + "%  "
                    + String.join(",", role.requiredUpgrades()), half - 8),
                    roleX + 5, rowY, color, false);
        }
        if (fleetRoles.isEmpty()) graphics.text(font, "No roles saved", roleX + 4, y + 17, RobOSTheme.MUTED, false);
        drawActionButton(graphics, roleX + half - 36, y - 3, 16, "<", RobOSTheme.CYAN_DIM);
        drawActionButton(graphics, roleX + half - 18, y - 3, 16, ">", RobOSTheme.CYAN_DIM);

        int buttonY = y + 60;
        int bx = x;
        int[] widths = {66, 76, 58, 62, 56, 82};
        String[] labels = {"NEW GROUP", "SAVE MEMBERS", "DEL GROUP", "NEW ROLE", "DEL ROLE", "ASSIGN FLOW"};
        int[] colors = {RobOSTheme.CYAN, RobOSTheme.GREEN, RobOSTheme.RED,
                RobOSTheme.CYAN, RobOSTheme.RED, RobOSTheme.AMBER};
        for (int i = 0; i < widths.length; i++) {
            drawActionButton(graphics, bx, buttonY, widths[i], labels[i], colors[i]);
            bx += widths[i] + 4;
        }

        int listY = buttonY + 25;
        graphics.text(font, "AVAILABLE ROBOTS  ·  SELECT MEMBERS FOR THE ACTIVE GROUP",
                x, listY, RobOSTheme.CYAN_DIM, false);
        int rowTop = listY + 14;
        int rowHeight = 18;
        int visibleRows = Math.max(1, (window.y + window.height - 20 - rowTop) / rowHeight);
        int first = Math.min(window.scrollLine, Math.max(0, taskManagerRobots.size() - visibleRows));
        int last = Math.min(taskManagerRobots.size(), first + visibleRows);
        for (int i = first; i < last; i++) {
            TaskRobotInfo robot = taskManagerRobots.get(i);
            int ry = rowTop + (i - first) * rowHeight;
            boolean selected = fleetSelectedRobotRoots.contains(robot.root());
            graphics.fill(x, ry - 1, x + contentWidth, ry + rowHeight - 2,
                    selected ? 0xFF15344A : 0xFF0D2032);
            graphics.text(font, selected ? "[x]" : "[ ]", x + 4, ry + 3,
                    selected ? RobOSTheme.GREEN : RobOSTheme.MUTED, false);
            graphics.text(font, shorten(robot.name(), 112), x + 30, ry + 3, RobOSTheme.TEXT, false);
            String details = robot.battery() + "%  " + (robot.remote() ? "REMOTE" : robot.state())
                    + "  " + (robot.upgrades().isBlank() ? "no upgrades" : robot.upgrades());
            graphics.text(font, shorten(details, Math.max(100, contentWidth - 170)),
                    x + 150, ry + 3, RobOSTheme.MUTED, false);
        }
        if (taskManagerRobots.isEmpty()) {
            graphics.text(font, "No accessible robots are currently in range of this computer.",
                    x, rowTop + 5, RobOSTheme.MUTED, false);
        }
        String selection = "GROUP: " + (fleetSelectedGroup.isBlank() ? "NONE" : fleetSelectedGroup)
                + "   ROLE: " + (fleetSelectedRole.isBlank() ? "NONE" : fleetSelectedRole)
                + "   SELECTED: " + fleetSelectedRobotRoots.size();
        if (taskManagerRobots.size() > visibleRows) selection += "   ·   SCROLL TO VIEW MORE";
        graphics.text(font, shorten(selection, contentWidth),
                x, window.y + window.height - 17, RobOSTheme.MUTED, false);
    }

    private boolean handleFleetManagerClick(RobOSWindow window, double mouseX, double mouseY) {
        int x = window.x + 12;
        int y = window.y + 62;
        int contentWidth = window.width - 24;
        int half = (contentWidth - 10) / 2;
        int roleX = x + half + 10;
        if (inside(mouseX, mouseY, window.x + window.width - 146, window.y + 36, 56, 18)) {
            fleetManagerMode = false;
            window.status = "TASK MANAGER";
            return true;
        }
        int refreshX = window.x + window.width - 84;
        if (inside(mouseX, mouseY, refreshX, window.y + 36, 72, 18)) {
            requestTaskManagerSnapshot(true);
            window.status = "FLEET REFRESH REQUESTED";
            return true;
        }

        if (inside(mouseX, mouseY, x + half - 36, y - 3, 16, 18)) {
            fleetGroupScroll = Math.max(0, fleetGroupScroll - 1);
            return true;
        }
        if (inside(mouseX, mouseY, x + half - 18, y - 3, 16, 18)) {
            fleetGroupScroll = Math.min(Math.max(0, fleetGroups.size() - 3), fleetGroupScroll + 1);
            return true;
        }
        if (inside(mouseX, mouseY, roleX + half - 36, y - 3, 16, 18)) {
            fleetRoleScroll = Math.max(0, fleetRoleScroll - 1);
            return true;
        }
        if (inside(mouseX, mouseY, roleX + half - 18, y - 3, 16, 18)) {
            fleetRoleScroll = Math.min(Math.max(0, fleetRoles.size() - 3), fleetRoleScroll + 1);
            return true;
        }

        for (int i = fleetGroupScroll; i < Math.min(fleetGroups.size(), fleetGroupScroll + 3); i++) {
            int rowY = y + 14 + (i - fleetGroupScroll) * 14;
            if (inside(mouseX, mouseY, x, rowY - 2, half - 40, 13)) {
                FleetGroupInfo group = fleetGroups.get(i);
                fleetSelectedGroup = group.name();
                fleetSelectedRobotRoots.clear();
                for (String id : group.members()) fleetSelectedRobotRoots.add("@" + id);
                window.status = "SELECTED GROUP " + group.name();
                return true;
            }
        }
        for (int i = fleetRoleScroll; i < Math.min(fleetRoles.size(), fleetRoleScroll + 3); i++) {
            int rowY = y + 14 + (i - fleetRoleScroll) * 14;
            if (inside(mouseX, mouseY, roleX, rowY - 2, half - 40, 13)) {
                fleetSelectedRole = fleetRoles.get(i).name();
                window.status = "SELECTED ROLE " + fleetSelectedRole;
                return true;
            }
        }

        int buttonY = y + 60;
        int bx = x;
        int[] widths = {66, 76, 58, 62, 56, 82};
        int button = -1;
        for (int i = 0; i < widths.length; i++) {
            if (inside(mouseX, mouseY, bx, buttonY, widths[i], 18)) { button = i; break; }
            bx += widths[i] + 4;
        }
        if (button == 0) {
            openNameDialog("fleet-group", null, "");
            return true;
        }
        if (button == 1) {
            if (fleetSelectedGroup.isBlank()) { window.status = "SELECT OR CREATE A GROUP FIRST"; return true; }
            JsonObject request = new JsonObject();
            request.addProperty("name", fleetSelectedGroup);
            JsonArray members = new JsonArray();
            for (String root : fleetSelectedRobotRoots) {
                try { members.add(java.util.UUID.fromString(root.substring(1)).toString()); }
                catch (RuntimeException ignored) { }
            }
            request.add("robots", members);
            ClientPlayNetworking.send(new ComputerActionPayload(
                    computerPos, "fleet_group_save", "", request.toString()));
            window.status = "SAVING GROUP MEMBERS...";
            return true;
        }
        if (button == 2) {
            if (fleetSelectedGroup.isBlank()) { window.status = "SELECT A GROUP FIRST"; return true; }
            ClientPlayNetworking.send(new ComputerActionPayload(
                    computerPos, "fleet_group_delete", "", fleetSelectedGroup));
            fleetSelectedGroup = "";
            fleetSelectedRobotRoots.clear();
            window.status = "DELETING FLEET GROUP...";
            return true;
        }
        if (button == 3) {
            openNameDialog("fleet-role", null, "");
            return true;
        }
        if (button == 4) {
            if (fleetSelectedRole.isBlank()) { window.status = "SELECT A ROLE FIRST"; return true; }
            ClientPlayNetworking.send(new ComputerActionPayload(
                    computerPos, "fleet_role_delete", "", fleetSelectedRole));
            fleetSelectedRole = "";
            window.status = "DELETING FLEET ROLE...";
            return true;
        }
        if (button == 5) {
            if (fleetSelectedGroup.isBlank() || fleetSelectedRole.isBlank()) {
                window.status = "SELECT A GROUP AND ROLE FIRST";
                return true;
            }
            RobOSWindow workflow = windows.stream()
                    .filter(candidate -> candidate.type == RobOSWindow.Type.FLOW
                            && candidate.filePath != null && candidate.filePath.endsWith(".rflow"))
                    .max(Comparator.comparingInt(candidate -> candidate.z)).orElse(null);
            if (workflow == null) {
                window.status = "OPEN A SAVED .RFLOW WORKFLOW FIRST";
                return true;
            }
            if (workflow.flowDirty) {
                saveFlowWindow(workflow);
                window.status = "WORKFLOW SAVE REQUESTED — ASSIGN AGAIN AFTER SAVE";
                return true;
            }
            JsonObject request = new JsonObject();
            request.addProperty("group", fleetSelectedGroup);
            request.addProperty("role", fleetSelectedRole);
            request.addProperty("requestId", java.util.UUID.randomUUID().toString());
            ClientPlayNetworking.send(new ComputerActionPayload(
                    computerPos, "fleet_assign", workflow.filePath, request.toString()));
            window.status = "ASSIGNING " + workflow.filePath + " TO " + fleetSelectedGroup;
            return true;
        }

        int listY = buttonY + 25 + 14;
        int rowHeight = 18;
        int visibleRows = Math.max(1, (window.y + window.height - 20 - listY) / rowHeight);
        int first = Math.min(window.scrollLine, Math.max(0, taskManagerRobots.size() - visibleRows));
        int row = (int) ((mouseY - listY) / rowHeight);
        int index = first + row;
        if (row >= 0 && row < visibleRows && index >= 0 && index < taskManagerRobots.size()
                && mouseY < listY + visibleRows * rowHeight) {
            String root = taskManagerRobots.get(index).root();
            if (!fleetSelectedRobotRoots.add(root)) fleetSelectedRobotRoots.remove(root);
            window.status = fleetSelectedRobotRoots.size() + " ROBOTS SELECTED";
            return true;
        }
        return true;
    }

    private static String formatRuntime(long millis) {
        long seconds = Math.max(0L, millis / 1_000L);
        long hours = seconds / 3_600L;
        long minutes = (seconds / 60L) % 60L;
        long remainder = seconds % 60L;
        return hours > 0
                ? String.format(java.util.Locale.ROOT, "%d:%02d:%02d", hours, minutes, remainder)
                : String.format(java.util.Locale.ROOT, "%02d:%02d", minutes, remainder);
    }

    private boolean handleTaskManagerClick(RobOSWindow window, double mouseX, double mouseY) {
        if (fleetManagerMode) return handleFleetManagerClick(window, mouseX, mouseY);
        int y = window.y + 38;
        int fleetX = window.x + window.width - 146;
        if (inside(mouseX, mouseY, fleetX, y - 2, 56, 18)) {
            fleetManagerMode = true;
            window.status = "FLEET MANAGEMENT";
            requestTaskManagerSnapshot(true);
            return true;
        }
        int refreshX = window.x + window.width - 84;
        if (inside(mouseX, mouseY, refreshX, y - 2, 72, 18)) {
            requestTaskManagerSnapshot(true);
            window.status = "REFRESH REQUESTED";
            return true;
        }

        int rowTop = y + 42;
        int rowHeight = 78;
        int visibleRows = Math.max(1, (window.height - 98) / rowHeight);
        int first = Math.min(window.scrollLine,
                Math.max(0, taskManagerRobots.size() - visibleRows));
        int row = (int) ((mouseY - rowTop) / rowHeight);
        int index = first + row;
        if (row >= 0 && row < visibleRows && index < taskManagerRobots.size()
                && index >= 0 && mouseY < rowTop + visibleRows * rowHeight) {
            TaskRobotInfo robot = taskManagerRobots.get(index);
            int actionX = window.x + window.width - 164;
            int actionY = rowTop + row * rowHeight + 22;
            String activeFile = robot.programFile().isBlank()
                    ? robot.defaultEntry() : robot.programFile();
            String virtualPath = robot.root() + "/" + activeFile;

            if (robot.remote()) {
                if (inside(mouseX, mouseY, actionX + 100, actionY, 48, 18)) {
                    requestTaskManagerFile(robot, activeFile);
                    return true;
                }
                return true;
            }
            if (inside(mouseX, mouseY, actionX, actionY, 44, 18)) {
                ClientPlayNetworking.send(new ComputerActionPayload(
                        computerPos, "stop", virtualPath, ""));
                window.status = "STOP REQUESTED · " + robot.name();
                return true;
            }
            if (inside(mouseX, mouseY, actionX + 48, actionY, 50, 18)) {
                ClientPlayNetworking.send(new ComputerActionPayload(
                        computerPos, "task_restart", virtualPath, ""));
                window.status = "RESTART REQUESTED · " + robot.name();
                return true;
            }
            if (inside(mouseX, mouseY, actionX + 102, actionY, 48, 18)) {
                requestTaskManagerFile(robot, activeFile);
                return true;
            }
            return true;
        }
        return true;
    }

    private void requestTaskManagerFile(TaskRobotInfo robot, String relativePath) {
        if (robot == null || pendingOpenFile != null) return;
        String safePath = relativePath == null || relativePath.isBlank()
                ? robot.defaultEntry() : relativePath;
        if (safePath.startsWith("/") || safePath.contains("..") || safePath.length() > 128) return;
        pendingRobotRoot = robot.root();
        pendingOpenFile = robot.root() + "/" + safePath;
        ClientPlayNetworking.send(new ComputerActionPayload(
                computerPos, "open", pendingOpenFile, ""));
    }

    private void drawActionButton(GuiGraphicsExtractor graphics, int x, int y, int w,
                                  String label, int accent) {
        graphics.fill(x, y, x + w, y + 18, 0xFF15344A);
        graphics.fill(x, y, x + w, y + 1, accent);
        graphics.fill(x, y + 17, x + w, y + 18, RobOSTheme.BORDER);
        graphics.text(font, label, x + (w - font.width(label)) / 2, y + 5, RobOSTheme.TEXT, false);
    }

    private List<FileInfo> directChildren(RobOSWindow window) {
        String prefix = window.robotRoot + "/" +
                (window.currentDirectory.isEmpty() ? "" : window.currentDirectory + "/");
        Map<String, FileInfo> children = new LinkedHashMap<>();
        for (String line : entriesText.split("\\R")) {
            String[] parts = line.split("\\|", 3);
            if (parts.length < 2 || !(parts[0].equals("D") || parts[0].equals("F"))) continue;
            String path = parts[1];
            if (!path.startsWith(prefix) || path.equals(window.robotRoot)) continue;
            String remaining = path.substring(prefix.length());
            if (remaining.isEmpty()) continue;
            int slash = remaining.indexOf('/');
            if (slash >= 0) {
                String folderName = remaining.substring(0, slash);
                String folderPath = prefix + folderName;
                children.putIfAbsent(folderPath, new FileInfo(folderPath, folderName, true));
            } else {
                children.put(path, new FileInfo(path, remaining, parts[0].equals("D")));
            }
        }
        return children.values().stream()
                .sorted(Comparator.comparing(FileInfo::directory).reversed()
                        .thenComparing(FileInfo::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    private RobotInfo findRobot(String root) {
        return robots.stream().filter(r -> r.root().equals(root)).findFirst().orElse(null);
    }

    private void openLoadedFile(String root, String file, String content, String newStatus) {
        RobotInfo robot = findRobot(root);
        String name = "desktop".equals(root) ? "My Files"
                : robot == null ? root == null ? "Robot" : root : robot.name();
        RobOSWindow.Type type;
        if (file.endsWith("/logs/latest.log")) type = RobOSWindow.Type.LOGS;
        else if (file.endsWith(".py") || ("desktop".equals(root)
                && (file.endsWith(".txt") || file.endsWith(".json") || file.endsWith(".md")))) {
            type = RobOSWindow.Type.EDITOR;
        } else if (file.endsWith(".rflow")) type = RobOSWindow.Type.FLOW;
        else type = RobOSWindow.Type.FILE_VIEWER;

        RobOSWindow existing = windows.stream()
                .filter(w -> w.type == type && w.filePath.equals(file)).findFirst().orElse(null);
        if (existing != null) {
            existing.content = content;
            if (existing.type == RobOSWindow.Type.FLOW) {
                if (!existing.flowDirty) {
                    existing.flowGraph = RobOSFlowGraph.parse(content);
                    existing.flowDirty = existing.flowGraph.migratedFromV1();
                }
                existing.flowDirty = existing.flowDirty || content == null || content.isBlank();
            } else {
                existing.editorCode = content;
                existing.lastSentCode = content;
            }
            existing.status = newStatus == null ? "READY" : newStatus;
            focusWindow(existing);
            if (existing.type == RobOSWindow.Type.FLOW && !existing.maximized) toggleMaximize(existing);
            refreshEditorWidget();
            return;
        }

        String fileName = file.substring(file.lastIndexOf('/') + 1);
        RobOSWindow window = createWindow(type, name + " — " + fileName, root);
        window.filePath = file;
        window.content = content;
        window.editorCode = content;
        window.lastSentCode = content;
        window.flowGraph = type == RobOSWindow.Type.FLOW ? RobOSFlowGraph.parse(content) : null;
        window.flowDirty = type == RobOSWindow.Type.FLOW && (content == null || content.isBlank()
                || window.flowGraph.migratedFromV1());
        window.status = window.flowDirty ? "NEW WORKFLOW · UNSAVED"
                : newStatus == null ? "READY" : newStatus;
        focusWindow(window);
        if (window.type == RobOSWindow.Type.FLOW && !window.maximized) toggleMaximize(window);
        refreshEditorWidget();
    }

    private void requestFile(String root, String relativePath) {
        if (pendingOpenFile != null) {
            status = "WAITING FOR FILE SYSTEM";
            return;
        }
        pendingRobotRoot = root;
        pendingOpenFile = root + "/" + relativePath;
        status = "OPENING " + relativePath;
        ClientPlayNetworking.send(new ComputerActionPayload(
                computerPos, "desktop".equals(root) ? "desktop_open" : "open", pendingOpenFile, ""
        ));
    }

    private void sendAction(String action, RobOSWindow window, String code) {
        if (window == null || window.filePath.isBlank()) return;
        String serverAction = "desktop".equals(window.robotRoot) && "save".equals(action)
                ? "desktop_save" : action;
        ClientPlayNetworking.send(new ComputerActionPayload(computerPos, serverAction, window.filePath,
                code == null ? "" : code));
    }

    private void openRobotWorkspace(RobotInfo robot) {
        if (robot == null) return;
        lastWorkspaceRobotRoot = robot.root();
        RobOSWindow existing = windows.stream()
                .filter(w -> w.type == RobOSWindow.Type.WORKSPACE && robot.root().equals(w.robotRoot))
                .findFirst().orElse(null);
        if (existing != null) {
            existing.minimized = false;
            focusWindow(existing);
            return;
        }
        RobOSWindow window = createWindow(RobOSWindow.Type.WORKSPACE, robot.name() + " — Files", robot.root());
        window.robotName = robot.name();
        focusWindow(window);
    }

    private void openDesktopIcon(DesktopIcon icon) {
        switch (icon.type) {
            case ROBOT -> openRobotWorkspace(findRobot(icon.root));
            case COMPUTER -> openWindow(RobOSWindow.Type.HUB, "Robot Hub", null);
            case FILES -> openDesktopWorkspace("");
            case DESKTOP_FOLDER -> openDesktopWorkspace(icon.root.substring("desktop/".length()));
            case DESKTOP_FILE -> requestFile("desktop", icon.root.substring("desktop/".length()));
            case TASK_MANAGER -> openTaskManager();
            case TERMINAL -> openWindow(RobOSWindow.Type.TERMINAL, "Terminal", null);
            case SYSTEM -> openWindow(RobOSWindow.Type.SYSTEM, "System Monitor", null);
            case HELP -> requestHelp();
            case SETTINGS -> openWindow(RobOSWindow.Type.SETTINGS, "Settings", null);
            case MINESWEEPER -> openMinesweeper();
            case SNAKE -> openSnake();
        }
    }

    private void openMinesweeper() {
        RobOSWindow existing = windows.stream()
                .filter(candidate -> candidate.type == RobOSWindow.Type.MINESWEEPER)
                .findFirst().orElse(null);
        if (existing == null) existing = createWindow(RobOSWindow.Type.MINESWEEPER, "Minesweeper", null);
        focusWindow(existing);
    }

    private void openSnake() {
        RobOSWindow existing = windows.stream()
                .filter(candidate -> candidate.type == RobOSWindow.Type.SNAKE)
                .findFirst().orElse(null);
        if (existing == null) existing = createWindow(RobOSWindow.Type.SNAKE, "Snake", null);
        focusWindow(existing);
    }

    private void openDesktopWorkspace(String directory) {
        RobOSWindow existing = windows.stream()
                .filter(w -> w.type == RobOSWindow.Type.WORKSPACE && "desktop".equals(w.robotRoot))
                .findFirst().orElse(null);
        if (existing == null) existing = createWindow(RobOSWindow.Type.WORKSPACE, "My Files", "desktop");
        existing.robotName = "My Files";
        existing.currentDirectory = directory == null ? "" : directory;
        existing.selectedFile = "";
        existing.scrollLine = 0;
        focusWindow(existing);
    }

    private void openTaskManager() {
        fleetManagerMode = false;
        RobOSWindow existing = windows.stream()
                .filter(window -> window.type == RobOSWindow.Type.TASK_MANAGER)
                .findFirst().orElse(null);
        if (existing != null) {
            focusWindow(existing);
        } else {
            openWindow(RobOSWindow.Type.TASK_MANAGER, "Robot Task Manager", null);
        }
        requestTaskManagerSnapshot(true);
    }

    private void requestHelp() {
        openDocumentation();
    }

    private void openDocumentation() {
        RobOSWindow documentation = windows.stream()
                .filter(window -> window.type == RobOSWindow.Type.DOCUMENTATION)
                .findFirst().orElse(null);
        if (documentation == null) {
            documentation = createWindow(RobOSWindow.Type.DOCUMENTATION, "Documentation", null);
            DocumentationBrowser.open(documentation);
        }
        focusWindow(documentation);
    }

    private void openWindow(RobOSWindow.Type type, String title, String robotRoot) {
        RobOSWindow window = createWindow(type, title, robotRoot);
        focusWindow(window);
    }

    private RobOSWindow createWindow(RobOSWindow.Type type, String title, String robotRoot) {
        double density = RobOSClientSettings.windowScale();
        int baseWidth = (int) Math.round((type == RobOSWindow.Type.FLOW ? 760
                : type == RobOSWindow.Type.EDITOR ? 530
                : type == RobOSWindow.Type.SETTINGS ? 620
                : type == RobOSWindow.Type.DOCUMENTATION ? 820
                : type == RobOSWindow.Type.MINESWEEPER ? 620
                : type == RobOSWindow.Type.SNAKE ? 680 : 460) * density);
        int baseHeight = (int) Math.round((type == RobOSWindow.Type.FLOW ? 520
                : type == RobOSWindow.Type.EDITOR ? 360
                : type == RobOSWindow.Type.SETTINGS ? 470
                : type == RobOSWindow.Type.DOCUMENTATION ? 520
                : type == RobOSWindow.Type.MINESWEEPER ? 440
                : type == RobOSWindow.Type.SNAKE ? 420 : 300) * density);
        int w;
        int h;
        if (type == RobOSWindow.Type.FLOW) {
            w = Math.min(width - 26, Math.max(360, (int) Math.round(width * 0.76 * density)));
            h = Math.min(height - TASKBAR_HEIGHT - 30,
                    Math.max(280, (int) Math.round(height * 0.72 * density)));
        } else if (type == RobOSWindow.Type.TASK_MANAGER) {
            w = Math.min(width - 20, Math.max(500, (int) Math.round(width * 0.82 * density)));
            h = Math.min(height - TASKBAR_HEIGHT - 30,
                    Math.max(300, (int) Math.round(height * 0.76 * density)));
        } else if (type == RobOSWindow.Type.SETTINGS) {
            w = Math.min(width - 26, Math.max(520, (int) Math.round(width * 0.66 * density)));
            h = Math.min(height - TASKBAR_HEIGHT - 30,
                    Math.max(390, (int) Math.round(height * 0.68 * density)));
        } else if (type == RobOSWindow.Type.DOCUMENTATION) {
            w = Math.min(width - 20, Math.max(600, (int) Math.round(width * 0.86 * density)));
            h = Math.min(height - TASKBAR_HEIGHT - 30,
                    Math.max(360, (int) Math.round(height * 0.84 * density)));
        } else if (type == RobOSWindow.Type.MINESWEEPER || type == RobOSWindow.Type.SNAKE) {
            int preferredWidth = type == RobOSWindow.Type.SNAKE ? 680 : 620;
            int preferredHeight = type == RobOSWindow.Type.SNAKE ? 420 : 440;
            w = Math.min(width - 20, Math.max(420, (int) Math.round(preferredWidth * density)));
            h = Math.min(height - TASKBAR_HEIGHT - 30, Math.max(340,
                    Math.min(preferredHeight, (int) Math.round(height * 0.72 * density))));
        } else {
            w = Math.min(baseWidth, Math.max(210,
                    Math.min(width - 26, (int) Math.round(width * 0.28 * density))));
            h = Math.min(baseHeight, Math.max(160,
                    Math.min(height - TASKBAR_HEIGHT - 30, (int) Math.round(height * 0.34 * density))));
        }
        int offset = (windows.size() % 5) * 18;
        int maxX = Math.max(8, width - w - 8);
        int maxY = Math.max(30, height - TASKBAR_HEIGHT - h - 6);
        RobOSWindow window = new RobOSWindow("window-" + nextWindowId++, type, title,
                Math.max(8, Math.min(maxX, (width - w) / 2 + offset)),
                Math.max(30, Math.min(maxY, (height - TASKBAR_HEIGHT - h) / 2 + offset)),
                w, h, zCounter++, robotRoot);
        if (type == RobOSWindow.Type.MINESWEEPER) window.minesweeper = new RobOSMinesweeper();
        if (type == RobOSWindow.Type.SNAKE) window.snake = new RobOSSnake();
        windows.add(window);
        return window;
    }

    private void focusWindow(RobOSWindow window) {
        if (window == null) return;
        boolean wasFocused = window.id.equals(focusedWindowId) && !window.minimized;
        if (!wasFocused) {
            saveFocusedEditorIfDirty();
            saveFlowWindow(focusedWindow());
        }
        window.minimized = false;
        window.z = ++zCounter;
        RobOSWindow previousFocused = wasFocused ? null : findWindow(focusedWindowId);
        if (previousFocused != null && previousFocused.type == RobOSWindow.Type.DOCUMENTATION
                && !previousFocused.id.equals(window.id)) {
            previousFocused.docsSearchFocused = false;
        }
        focusedWindowId = window.id;
        startMenuOpen = false;
        if (!wasFocused) {
            refreshEditorWidget();
            clearForeignWidgetsForDocumentation();
        }
    }

    private void saveFocusedEditorIfDirty() {
        if (editorWidget == null || editorWidgetWindowId == null) return;
        RobOSWindow active = findWindow(editorWidgetWindowId);
        if (active == null) return;
        String value = editorWidget.getValue();
        active.editorCode = value;
        if (!value.equals(active.lastSentCode)) {
            active.lastSentCode = value;
            active.status = "SAVING...";
            active.autoSaveTicks = 0;
            sendAction("save", active, value);
        }
    }

    private RobOSWindow focusedWindow() {
        return windows.stream().filter(w -> w.id.equals(focusedWindowId) && !w.minimized)
                .findFirst().orElse(null);
    }

    private void refreshEditorWidget() {
        if (docsSearchWidget != null) clearDocumentationSearchWidget();
        if (editorWidget != null && editorWidgetWindowId != null) {
            RobOSWindow previous = findWindow(editorWidgetWindowId);
            if (previous != null) previous.editorCode = editorWidget.getValue();
        }
        clearWidgets();
        editorWidget = null;
        editorWidgetWindowId = null;
        RobOSWindow active = focusedWindow();
        if (active == null || active.type != RobOSWindow.Type.EDITOR) {
            refreshNameDialogWidget();
            return;
        }

        int editorX = active.x + 10;
        int editorY = active.y + 55;
        int editorWidth = Math.max(100, active.width - 20);
        int editorHeight = Math.max(80, active.height - 93);
        editorWidget = MultiLineEditBox.builder()
                .setX(editorX).setY(editorY)
                .setTextColor(isPythonFile(active.filePath) ? 0x00000000 : 0xFFE6F7FF)
                .setTextShadow(false)
                .setCursorColor(RobOSTheme.CYAN)
                .setShowBackground(false)
                .setShowDecorations(true)
                .build(font, editorWidth, editorHeight, Component.literal(active.filePath));
        editorWidget.setCharacterLimit(32_768);
        editorWidget.setLineLimit(900);
        editorWidget.setValue(active.editorCode);
        editorWidget.setFocused(true);
        editorCompletionPrefix = "";
        editorCompletionSelection = 0;
        editorCompletionSelectionActive = false;
        pythonTokenCacheCode = null;
        pythonVisualLayoutCode = null;
        pythonVisualLayoutWidth = -1;
        pythonTokenCache = List.of();
        pythonVisualLayoutCode = null;
        pythonVisualLayoutWidth = -1;
        pythonVisualLines = List.of();
        lastEditorValue = active.editorCode;
        editorWidgetWindowId = active.id;
        addRenderableWidget(editorWidget);
        refreshNameDialogWidget();
    }

    private RobOSWindow findWindow(String id) {
        return windows.stream().filter(w -> w.id.equals(id)).findFirst().orElse(null);
    }

    private void closeWindow(RobOSWindow window) {
        if (window == null) return;
        if (editorWidget != null && window.id.equals(editorWidgetWindowId)) {
            saveFocusedEditorIfDirty();
            window.editorCode = editorWidget.getValue();
            editorWidget = null;
            editorWidgetWindowId = null;
        }
        saveFlowWindow(window);
        windows.remove(window);
        focusedWindowId = windows.stream().filter(w -> !w.minimized)
                .max(Comparator.comparingInt(w -> w.z)).map(w -> w.id).orElse(null);
        refreshEditorWidget();
    }

    private void minimizeWindow(RobOSWindow window) {
        if (window == null) return;
        if (editorWidget != null && window.id.equals(editorWidgetWindowId)) {
            saveFocusedEditorIfDirty();
            window.editorCode = editorWidget.getValue();
            editorWidget = null;
            editorWidgetWindowId = null;
        }
        saveFlowWindow(window);
        window.minimized = true;
        focusedWindowId = windows.stream().filter(w -> !w.minimized)
                .max(Comparator.comparingInt(w -> w.z)).map(w -> w.id).orElse(null);
        refreshEditorWidget();
    }

    private int desktopBottom() {
        return height - TASKBAR_HEIGHT - 4;
    }

    private boolean inside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }


    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (isBooting()) return true;
        MouseButtonEvent uiEvent = toUiEvent(event);
        double mx = uiEvent.x(), my = uiEvent.y();
        int button = event.buttonInfo().button();
        boolean left = button == InputConstants.MOUSE_BUTTON_LEFT;
        boolean right = button == InputConstants.MOUSE_BUTTON_RIGHT;
        boolean middle = button == InputConstants.MOUSE_BUTTON_MIDDLE;

        if (contextMenuOpen) {
            if (left) {
                int item = contextMenuItemAt(mx, my);
                if (item >= 0) {
                    String action = contextMenuActions.get(item);
                    contextMenuOpen = false;
                    handleContextMenuAction(action);
                    return true;
                }
                contextMenuOpen = false;
            } else if (right) {
                contextMenuOpen = false;
            }
        }

        if (nameDialogOpen) {
            if (left) {
                int dialogX = width / 2 - 132;
                int dialogY = height / 2 - 58;
                if (inside(mx, my, dialogX + 118, dialogY + 87, 62, 18)) {
                    closeNameDialog();
                    return true;
                }
                if (inside(mx, my, dialogX + 186, dialogY + 87, 62, 18)) {
                    submitNameDialog();
                    return true;
                }
                if (nameDialogWidget != null &&
                        inside(mx, my, width / 2 - 112, height / 2 - 5, 224, 28)) {
                    return super.mouseClicked(uiEvent, doubleClick);
                }
            }
            return true;
        }

        if (startMenuOpen && left) {
            int menuX = 8, menuHeight = 266, menuWidth = 190;
            int menuY = height - TASKBAR_HEIGHT - menuHeight - 4;
            if (inside(mx, my, menuX, menuY, menuWidth, menuHeight)) {
                int item = (int) ((my - menuY - 27) / 28);
                startMenuOpen = false;
                if (item == 0) openWindow(RobOSWindow.Type.HUB, "Robot Hub", null);
                else if (item == 1) openTaskManager();
                else if (item == 2) openWindow(RobOSWindow.Type.TERMINAL, "Terminal", null);
                else if (item == 3) openWindow(RobOSWindow.Type.SYSTEM, "System Monitor", null);
                else if (item == 4) requestHelp();
                else if (item == 5) openWindow(RobOSWindow.Type.SETTINGS, "Settings", null);
                else if (item == 6) openMinesweeper();
                else if (item == 7) openSnake();
                return true;
            }
            startMenuOpen = false;
        }

        if (left && my >= height - TASKBAR_HEIGHT) {
            if (mx < 64) {
                startMenuOpen = !startMenuOpen;
                return true;
            }
            int tx = 66;
            for (RobOSWindow window : windows.stream().sorted(Comparator.comparingInt(w -> w.z)).toList()) {
                if (inside(mx, my, tx, height - TASKBAR_HEIGHT + 4, 100, TASKBAR_HEIGHT - 8)) {
                    if (!window.minimized && window.id.equals(focusedWindowId)) minimizeWindow(window);
                    else focusWindow(window);
                    return true;
                }
                tx += 104;
            }
            return true;
        }

        List<RobOSWindow> topDown = windows.stream().filter(w -> !w.minimized)
                .sorted(Comparator.comparingInt((RobOSWindow w) -> w.z).reversed()).toList();
        for (RobOSWindow window : topDown) {
            if (!inside(mx, my, window.x, window.y, window.width, window.height)) continue;
            focusWindow(window);

            if (right) {
                // Minesweeper uses right-click to flag a tile; do not let the
                // generic RobOS window context menu consume the board gesture.
                if (window.type == RobOSWindow.Type.MINESWEEPER) {
                    return handleMinesweeperClick(window, mx, my, button);
                }
                if (window.type == RobOSWindow.Type.WORKSPACE) {
                    showWorkspaceContextMenu(window, mx, my);
                    return true;
                }
                if (window.type == RobOSWindow.Type.FLOW) {
                    showFlowContextMenu(window, mx, my);
                    return true;
                }
                contextMenuWindowId = window.id;
                contextMenuRobotRoot = window.robotRoot;
                contextMenuDesktopIconId = null;
                showContextMenu(window.title, List.of(
                        "Minimize window", "Close window", "Refresh desktop"
                ), List.of("minimize-window", "close-window", "refresh"), mx, my);
                return true;
            }

            if (left && !window.maximized) {
                int edges = resizeEdgesAt(window, mx, my);
                if (edges != 0) {
                    beginWindowResize(window, edges, mx, my);
                    return true;
                }
            }

            if (middle && window.type == RobOSWindow.Type.FLOW) {
                int[] bounds = flowCanvasBounds(window);
                if (inside(mx, my, bounds[0], bounds[1], bounds[2], bounds[3])) {
                    panningFlowWindowId = window.id;
                    flowPanStartMouseX = mx;
                    flowPanStartMouseY = my;
                    flowPanStartX = window.flowPanX;
                    flowPanStartY = window.flowPanY;
                    return true;
                }
            }

            if (my < window.y + TITLE_HEIGHT) {
                if (inside(mx, my, window.x + window.width - 22, window.y + 3, 17, 16)) {
                    closeWindow(window);
                    return true;
                }
                if (inside(mx, my, window.x + window.width - 41, window.y + 3, 17, 16)) {
                    minimizeWindow(window);
                    return true;
                }
                if (doubleClick) {
                    toggleMaximize(window);
                    return true;
                }
                if (window.maximized) restoreWindow(window);
                draggingWindowId = window.id;
                dragOffsetX = (int) mx - window.x;
                dragOffsetY = (int) my - window.y;
                return true;
            }

            if (window.type == RobOSWindow.Type.EDITOR && window.id.equals(editorWidgetWindowId)) {
                int buttonY = window.y + window.height - 29;
                if (inside(mx, my, window.x + 10, buttonY, 48, 18)) {
                    window.editorCode = editorWidget.getValue();
                    window.lastSentCode = window.editorCode;
                    window.status = "SAVING...";
                    sendAction("save", window, window.editorCode);
                    return true;
                }
                if (!"desktop".equals(window.robotRoot)
                        && inside(mx, my, window.x + 64, buttonY, 48, 18)) {
                    window.editorCode = editorWidget.getValue();
                    window.lastSentCode = window.editorCode;
                    RobotMainProgramPolicy.EntryPoint entryPoint;
                    try {
                        entryPoint = RobotMainProgramPolicy.explicitEntryPoint(window.filePath);
                    } catch (IllegalArgumentException exception) {
                        window.status = "ONLY ROOT main.py OR main.rflow CAN RUN DIRECTLY";
                        return true;
                    }
                    window.status = "STARTING...";
                    String runAction = entryPoint == RobotMainProgramPolicy.EntryPoint.PYTHON
                            ? "run_python" : "run_flow";
                    sendAction(runAction, window, window.editorCode);
                    return true;
                }
                if (!"desktop".equals(window.robotRoot)
                        && inside(mx, my, window.x + 118, buttonY, 48, 18)) {
                    window.status = "STOPPING...";
                    sendAction("stop", window, "");
                    return true;
                }
                if (inside(mx, my, window.x + 8, window.y + 52, window.width - 16, window.height - 88)) {
                    return super.mouseClicked(uiEvent, doubleClick);
                }
            }

            if (window.type == RobOSWindow.Type.DOCUMENTATION) {
                boolean handled = DocumentationBrowser.mouseClicked(window, mx, my);
                if (window.docsSearchFocused) {
                    ensureDocumentationSearchWidget(window);
                    if (inside(mx, my, docsSearchWidgetX, docsSearchWidgetY,
                            docsSearchWidgetWidth, 17)) {
                        docsSearchWidget.mouseClicked(uiEvent, doubleClick);
                    }
                } else {
                    clearDocumentationSearchWidget();
                }
                return handled;
            }

            if (window.type == RobOSWindow.Type.MINESWEEPER) {
                return handleMinesweeperClick(window, mx, my, button);
            }

            if (window.type == RobOSWindow.Type.SNAKE) {
                return handleSnakeClick(window, mx, my, button);
            }

            if (window.type == RobOSWindow.Type.FLOW) {
                return handleFlowEditorClick(window, mx, my);
            }

            if (window.type == RobOSWindow.Type.SETTINGS) {
                return handleSettingsClick(window, mx, my);
            }

            if (window.type == RobOSWindow.Type.TASK_MANAGER) {
                return handleTaskManagerClick(window, mx, my);
            }

            if (window.type == RobOSWindow.Type.WORKSPACE) {
                if (left && inside(mx, my, window.x + window.width - 88, window.y + 33, 80, 21)) {
                    if ("desktop".equals(window.robotRoot)) {
                        openNameDialog("desktop-file", "desktop", window.currentDirectory);
                    } else {
                        createFlowFile(window);
                    }
                    return true;
                }
                if (!window.currentDirectory.isEmpty() &&
                        inside(mx, my, window.x + 8, window.y + 54, 54, 18)) {
                    int slash = window.currentDirectory.lastIndexOf('/');
                    window.currentDirectory = slash < 0 ? "" : window.currentDirectory.substring(0, slash);
                    window.scrollLine = 0;
                    return true;
                }

                List<FileInfo> files = directChildren(window);
                int firstRow = Math.min(window.scrollLine, Math.max(0, files.size() - 1));
                for (int i = firstRow; i < files.size(); i++) {
                    int fy = window.y + 60 + (window.currentDirectory.isEmpty() ? 0 : 15)
                            + (i - firstRow) * 17;
                    if (fy > window.y + window.height - 26) break;
                    if (inside(mx, my, window.x + 8, fy - 2, window.width - 16, 16)) {
                        FileInfo file = files.get(i);
                        window.selectedFile = file.path();
                        if (doubleClick) {
                            if (file.directory()) {
                                String prefix = window.robotRoot + "/";
                                window.currentDirectory = file.path().startsWith(prefix)
                                        ? file.path().substring(prefix.length()) : "";
                                window.scrollLine = 0;
                            } else {
                                requestFile(window.robotRoot,
                                        file.path().substring((window.robotRoot + "/").length()));
                            }
                        } else if ((!file.directory() || "desktop".equals(window.robotRoot))
                                && !file.path().equals(window.robotRoot + "/logs/latest.log")) {
                            draggingFileWindowId = window.id;
                            draggingFilePath = file.path();
                            dragMouseX = mx;
                            dragMouseY = my;
                        }
                        return true;
                    }
                }
            }

            if (window.type == RobOSWindow.Type.FILE_VIEWER || window.type == RobOSWindow.Type.LOGS) {
                return true;
            }
            return true;
        }

        if (right) {
            for (int i = icons.size() - 1; i >= 0; i--) {
                DesktopIcon icon = icons.get(i);
                if (!inside(mx, my, icon.x, icon.y, ICON_WIDTH, ICON_HEIGHT)) continue;
                contextMenuDesktopIconId = icon.id;
                contextMenuWindowId = null;
                if (icon.type == DesktopIcon.Type.ROBOT) {
                    contextMenuRobotRoot = icon.root;
                    contextMenuDirectory = "";
                    contextMenuPath = null;
                    showContextMenu(icon.label, List.of(
                            "Open robot files", "New file…", "New folder…", "Refresh"
                    ), List.of("open-robot-files", "new-file", "new-folder", "refresh"),
                            mx, my);
                } else if (icon.type == DesktopIcon.Type.DESKTOP_FILE
                        || icon.type == DesktopIcon.Type.DESKTOP_FOLDER) {
                    contextMenuRobotRoot = "desktop";
                    contextMenuPath = icon.root;
                    contextMenuTargetDirectory = icon.type == DesktopIcon.Type.DESKTOP_FOLDER;
                    String relative = relativeToRobot("desktop", icon.root);
                    contextMenuDirectory = contextMenuTargetDirectory ? relative : parentDirectory(relative);
                    List<String> labels = contextMenuTargetDirectory
                            ? List.of("Open folder", "New file here…", "New folder here…", "Rename / move…", "Delete folder")
                            : List.of("Open file", "Rename / move…", "Delete file");
                    List<String> actions = contextMenuTargetDirectory
                            ? List.of("desktop-open-selected-folder", "new-file", "new-folder", "desktop-rename", "desktop-delete")
                            : List.of("open-selected", "desktop-rename", "desktop-delete");
                    showContextMenu(icon.label, labels, actions, mx, my);
                } else {
                    contextMenuRobotRoot = "desktop";
                    showContextMenu(icon.label, List.of("Open", "Refresh desktop"),
                            List.of("open-icon", "refresh"), mx, my);
                }
                return true;
            }
            showDesktopContextMenu(mx, my);
            return true;
        }

        if (left) {
            for (int i = icons.size() - 1; i >= 0; i--) {
                DesktopIcon icon = icons.get(i);
                if (inside(mx, my, icon.x, icon.y, ICON_WIDTH, ICON_HEIGHT)) {
                    selectedIconId = icon.id;
                    if (doubleClick) {
                        openDesktopIcon(icon);
                    } else {
                        draggingIconId = icon.id;
                        dragOffsetX = (int) mx - icon.x;
                        dragOffsetY = (int) my - icon.y;
                    }
                    return true;
                }
            }
            selectedIconId = null;
            return true;
        }
        return super.mouseClicked(uiEvent, doubleClick);
    }


    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        MouseButtonEvent uiEvent = toUiEvent(event);
        double mouseX = uiEvent.x();
        double mouseY = uiEvent.y();

        if (resizingWindowId != null) {
            updateWindowResize(mouseX, mouseY);
            return true;
        }

        if (flowSelecting) {
            flowSelectionCurrentX = (int) mouseX;
            flowSelectionCurrentY = (int) mouseY;
            return true;
        }

        if (panningFlowWindowId != null) {
            RobOSWindow window = findWindow(panningFlowWindowId);
            if (window != null) {
                double scale = Math.max(RobOSFlowZoom.MIN_ZOOM, window.flowZoom);
                window.flowPanX = flowPanStartX + (mouseX - flowPanStartMouseX) / scale;
                window.flowPanY = flowPanStartY + (mouseY - flowPanStartMouseY) / scale;
            }
            return true;
        }

        if (flowWireCandidateWindowId != null) {
            RobOSWindow wireWindow = findWindow(flowWireCandidateWindowId);
            if (wireWindow != null && wireWindow.type == RobOSWindow.Type.FLOW) {
                draggingFlowWireWindowId = flowWireCandidateWindowId;
                dragMouseX = mouseX;
                dragMouseY = mouseY;
                return true;
            }
            flowWireCandidateWindowId = null;
        }

        if (draggingWindowId != null) {
            RobOSWindow window = findWindow(draggingWindowId);
            if (window != null) {
                var moved = RobOSWindowGeometry.keepReachable(
                        new RobOSWindowGeometry.Bounds((int) mouseX - dragOffsetX,
                                (int) mouseY - dragOffsetY, window.width, window.height),
                        width, height, TASKBAR_HEIGHT, 80, TITLE_HEIGHT);
                applyWindowBounds(window, moved);
            }
            return true;
        }

        if (draggingFlowNodeWindowId != null) {
            RobOSWindow flowWindow = findWindow(draggingFlowNodeWindowId);
            if (flowWindow != null && flowWindow.flowGraph != null) {
                int[] world = flowScreenToWorld(flowWindow, mouseX, mouseY);
                int dx = world[0] - flowLastDragWorldX;
                int dy = world[1] - flowLastDragWorldY;
                Set<String> moving = flowWindow.selectedFlowNodeIds.isEmpty()
                        ? Set.of(flowWindow.draggingFlowNodeId) : flowWindow.selectedFlowNodeIds;
                for (String nodeId : moving) {
                    RobOSFlowGraph.Node node = flowWindow.flowGraph.find(nodeId);
                    if (node != null) {
                        node.x = Math.max(0, Math.min(4096, node.x + dx));
                        node.y = Math.max(0, Math.min(4096, node.y + dy));
                    }
                }
                flowLastDragWorldX = world[0];
                flowLastDragWorldY = world[1];
                flowWindow.flowDirty = true;
            }
            return true;
        }

        if (draggingIconId != null) {
            DesktopIcon icon = icons.stream().filter(i -> i.id.equals(draggingIconId)).findFirst().orElse(null);
            if (icon != null) {
                icon.x = Math.max(0, Math.min(width - ICON_WIDTH, (int) mouseX - dragOffsetX));
                icon.y = Math.max(28, Math.min(desktopBottom() - ICON_HEIGHT, (int) mouseY - dragOffsetY));
                iconPositions.put(icon.id, new Point(icon.x, icon.y));
            }
            return true;
        }

        if (draggingFilePath != null) {
            dragMouseX = mouseX;
            dragMouseY = mouseY;
            return true;
        }
        return super.mouseDragged(uiEvent, dragX * uiCoordinateScale(), dragY * uiCoordinateScale());
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        MouseButtonEvent uiEvent = toUiEvent(event);
        double mouseX = uiEvent.x();
        double mouseY = uiEvent.y();

        if (resizingWindowId != null) {
            resizingWindowId = null;
            resizeEdges = 0;
            resizeStartBounds = null;
        }

        if (flowSelecting) {
            RobOSWindow window = findWindow(flowSelectionWindowId);
            if (window != null && window.flowGraph != null) {
                int[] first = flowScreenToWorld(window, flowSelectionStartX, flowSelectionStartY);
                int[] second = flowScreenToWorld(window, flowSelectionCurrentX, flowSelectionCurrentY);
                int left = Math.min(first[0], second[0]);
                int top = Math.min(first[1], second[1]);
                int right = Math.max(first[0], second[0]);
                int bottom = Math.max(first[1], second[1]);
                window.selectedFlowNodeIds.clear();
                for (RobOSFlowGraph.Node node : window.flowGraph.nodes()) {
                    if (node.x + RobOSFlowGraph.NODE_WIDTH >= left && node.x <= right
                            && node.y + RobOSFlowGraph.NODE_HEIGHT >= top && node.y <= bottom) {
                        window.selectedFlowNodeIds.add(node.id);
                    }
                }
                window.selectedFlowNodeId = window.selectedFlowNodeIds.stream().findFirst().orElse(null);
                window.status = window.selectedFlowNodeIds.size() + " NODES SELECTED";
            }
            flowSelecting = false;
            flowSelectionWindowId = null;
        }

        if (draggingFlowWireWindowId != null) {
            RobOSWindow flowWindow = findWindow(draggingFlowWireWindowId);
            if (flowWindow != null && flowWindow.flowGraph != null) {
                RobOSFlowGraph.PortHit target = flowPortAtScreen(flowWindow, mouseX, mouseY);
                if (target != null) finishFlowConnection(flowWindow, target);
                else {
                    flowWindow.status = "CONNECTION CANCELLED";
                    flowWindow.connectingFlowNodeId = null;
                    flowWindow.connectingFlowPortId = null;
                }
            }
            draggingFlowWireWindowId = null;
            flowWireCandidateWindowId = null;
        } else if (flowWireCandidateWindowId != null) {
            // A click on a socket arms the connection; a later click may complete it.
            flowWireCandidateWindowId = null;
        }

        if (panningFlowWindowId != null) panningFlowWindowId = null;

        if (draggingFilePath != null) {
            RobOSWindow sourceWindow = findWindow(draggingFileWindowId);
            if (sourceWindow != null && sourceWindow.type == RobOSWindow.Type.WORKSPACE) {
                for (RobOSWindow targetWindow : windows.stream()
                        .filter(w -> !w.minimized && w.type == RobOSWindow.Type.WORKSPACE)
                        .sorted(Comparator.comparingInt((RobOSWindow w) -> w.z).reversed()).toList()) {
                    if (!inside(mouseX, mouseY, targetWindow.x, targetWindow.y,
                            targetWindow.width, targetWindow.height)) continue;
                    if (!sourceWindow.robotRoot.equals(targetWindow.robotRoot)) break;

                    String targetDirectory = targetWindow.currentDirectory;
                    if (!targetWindow.currentDirectory.isEmpty() &&
                            inside(mouseX, mouseY, targetWindow.x + 8, targetWindow.y + 54, 54, 18)) {
                        int slash = targetDirectory.lastIndexOf('/');
                        targetDirectory = slash < 0 ? "" : targetDirectory.substring(0, slash);
                    } else {
                        FileInfo target = fileAt(targetWindow, mouseX, mouseY);
                        if (target == null || !target.directory()) break;
                        String prefix = targetWindow.robotRoot + "/";
                        targetDirectory = target.path().startsWith(prefix)
                                ? target.path().substring(prefix.length()) : "";
                    }
                    String rootPrefix = sourceWindow.robotRoot + "/";
                    String sourceRelative = draggingFilePath.startsWith(rootPrefix)
                            ? draggingFilePath.substring(rootPrefix.length()) : "";
                    if (!sourceRelative.isBlank()) {
                        if ("desktop".equals(sourceWindow.robotRoot)) {
                            String itemName = sourceRelative.substring(sourceRelative.lastIndexOf('/') + 1);
                            String targetRelative = targetDirectory.isBlank()
                                    ? itemName : targetDirectory + "/" + itemName;
                            if (!targetRelative.equals(sourceRelative)) {
                                ClientPlayNetworking.send(new ComputerActionPayload(
                                        computerPos, "desktop_move", draggingFilePath, rootPrefix + targetRelative
                                ));
                                status = "MOVING " + sourceRelative;
                            }
                        } else if (!targetDirectory.equals(sourceRelative)) {
                            ClientPlayNetworking.send(new ComputerActionPayload(
                                    computerPos, "move", draggingFilePath, rootPrefix + targetDirectory
                            ));
                            status = "MOVING " + sourceRelative;
                        }
                    }
                    break;
                }
            }
        }
        draggingWindowId = null;
        draggingIconId = null;
        draggingFileWindowId = null;
        draggingFilePath = null;
        draggingFlowNodeWindowId = null;
        return super.mouseReleased(uiEvent);
    }

    private FileInfo fileAt(RobOSWindow window, double mouseX, double mouseY) {
        int listY = window.y + 60 + (window.currentDirectory.isEmpty() ? 0 : 15);
        int row = (int) ((mouseY - listY) / 17.0D) + window.scrollLine;
        if (row < 0) return null;
        List<FileInfo> files = directChildren(window);
        return row < files.size() ? files.get(row) : null;
    }

    private void toggleMaximize(RobOSWindow window) {
        if (window.maximized) {
            restoreWindow(window);
            return;
        }
        window.restoreX = window.x;
        window.restoreY = window.y;
        window.restoreWidth = window.width;
        window.restoreHeight = window.height;
        window.maximized = true;
        window.x = 6;
        window.y = 29;
        window.width = Math.max(1, width - 12);
        window.height = Math.max(1, height - TASKBAR_HEIGHT - 35);
        refreshEditorWidget();
    }

    private void restoreWindow(RobOSWindow window) {
        if (!window.maximized) return;
        window.maximized = false;
        var restored = RobOSWindowGeometry.keepReachable(
                new RobOSWindowGeometry.Bounds(window.restoreX, window.restoreY,
                        Math.max(1, window.restoreWidth), Math.max(1, window.restoreHeight)),
                width, height, TASKBAR_HEIGHT, 80, TITLE_HEIGHT);
        applyWindowBounds(window, restored);
        refreshEditorWidget();
    }


    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        mouseX *= uiCoordinateScale();
        mouseY *= uiCoordinateScale();
        for (RobOSWindow window : windows.stream()
                .filter(w -> !w.minimized)
                .sorted(Comparator.comparingInt((RobOSWindow w) -> w.z).reversed()).toList()) {
            if (!inside(mouseX, mouseY, window.x, window.y, window.width, window.height)) continue;
            if (window.type == RobOSWindow.Type.FLOW) {
                int inspectorX = window.x + window.width - 198;
                int inspectorY = window.y + 80;
                if (inside(mouseX, mouseY, inspectorX, inspectorY + 31, 188, window.height - 201)) {
                    if (window.flowPaletteOpen) {
                        window.flowPaletteScroll = Math.max(0, window.flowPaletteScroll
                                - (int) Math.signum(scrollY) * 2);
                    } else {
                        window.flowInspectorScroll = Math.max(0, window.flowInspectorScroll
                                - (int) Math.signum(scrollY));
                    }
                    return true;
                }
                int[] bounds = flowCanvasBounds(window);
                if (!inside(mouseX, mouseY, bounds[0], bounds[1], bounds[2], bounds[3])) return true;
                RobOSFlowZoom.View zoomed = RobOSFlowZoom.zoomAt(window.flowZoom,
                        window.flowPanX, window.flowPanY, mouseX, mouseY,
                        bounds[0], bounds[1], Math.pow(1.14D, scrollY));
                window.flowZoom = zoomed.zoom();
                window.flowPanX = zoomed.panX();
                window.flowPanY = zoomed.panY();
                return true;
            }
            if (window.type == RobOSWindow.Type.DOCUMENTATION) {
                return DocumentationBrowser.mouseScrolled(window, mouseX, mouseY, scrollY);
            }
            if (window.type == RobOSWindow.Type.TASK_MANAGER) {
                if (fleetManagerMode) {
                    // Fleet renders compact 18px robot rows below the groups/roles and action bar.
                    // Do not use the 78px process-card viewport for the Fleet list.
                    int rowTop = window.y + 161;
                    if (mouseY >= rowTop) {
                        int rowHeight = 18;
                        int availableHeight = Math.max(1, window.y + window.height - 20 - rowTop);
                        int visibleRows = Math.max(1, availableHeight / rowHeight);
                        int max = Math.max(0, taskManagerRobots.size() - visibleRows);
                        int scrollStep = Math.max(1, (int) Math.ceil(Math.abs(scrollY) * 3.0D));
                        window.scrollLine = Math.max(0, Math.min(max,
                                window.scrollLine - (int) Math.signum(scrollY) * scrollStep));
                    }
                    return true;
                }
                int rowHeight = 78;
                int visibleRows = Math.max(1, (window.height - 98) / rowHeight);
                int max = Math.max(0, taskManagerRobots.size() - visibleRows);
                window.scrollLine = Math.max(0, Math.min(max,
                        window.scrollLine - (int) Math.signum(scrollY)));
                return true;
            }
            if (window.type == RobOSWindow.Type.FILE_VIEWER || window.type == RobOSWindow.Type.WORKSPACE) {
                int amount = (int) Math.round(scrollY * 3);
                if (window.type == RobOSWindow.Type.WORKSPACE) {
                    int max = Math.max(0, directChildren(window).size() - 1);
                    window.scrollLine = Math.max(0, Math.min(max, window.scrollLine - amount));
                } else {
                    window.scrollLine = Math.max(0, window.scrollLine - amount);
                }
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (isBooting()) return true;
        RobOSWindow activeGame = focusedWindow();
        if (activeGame != null && activeGame.type == RobOSWindow.Type.SNAKE && activeGame.snake != null) {
            int key = event.key();
            if (key == InputConstants.KEY_UP || key == InputConstants.KEY_W) {
                activeGame.snake.changeDirection(RobOSSnake.Direction.UP);
                return true;
            }
            if (key == InputConstants.KEY_DOWN || key == InputConstants.KEY_S) {
                activeGame.snake.changeDirection(RobOSSnake.Direction.DOWN);
                return true;
            }
            if (key == InputConstants.KEY_LEFT || key == InputConstants.KEY_A) {
                activeGame.snake.changeDirection(RobOSSnake.Direction.LEFT);
                return true;
            }
            if (key == InputConstants.KEY_RIGHT || key == InputConstants.KEY_D) {
                activeGame.snake.changeDirection(RobOSSnake.Direction.RIGHT);
                return true;
            }
            if (key == InputConstants.KEY_SPACE) {
                activeGame.snake.togglePaused();
                return true;
            }
            if (key == InputConstants.KEY_R) {
                activeGame.snake.restart();
                return true;
            }
        } else if (activeGame != null && activeGame.type == RobOSWindow.Type.MINESWEEPER
                && activeGame.minesweeper != null) {
            int key = event.key();
            if (key == InputConstants.KEY_R) {
                activeGame.minesweeper.restart();
                return true;
            }
            if (key == InputConstants.KEY_1 || key == InputConstants.KEY_2 || key == InputConstants.KEY_3) {
                RobOSMinesweeper.Difficulty difficulty = key == InputConstants.KEY_1
                        ? RobOSMinesweeper.Difficulty.BEGINNER
                        : key == InputConstants.KEY_2
                        ? RobOSMinesweeper.Difficulty.CLASSIC : RobOSMinesweeper.Difficulty.EXPERT;
                activeGame.minesweeper.restart(difficulty);
                return true;
            }
        }
        RobOSWindow documentation = focusedWindow();
        if (documentation != null && documentation.type == RobOSWindow.Type.DOCUMENTATION) {
            boolean handled = DocumentationBrowser.keyPressed(documentation, event);
            if (handled) {
                if (documentation.docsSearchFocused) {
                    ensureDocumentationSearchWidget(documentation);
                } else {
                    clearDocumentationSearchWidget();
                }
                return true;
            }
            if (documentation.docsSearchFocused) {
                ensureDocumentationSearchWidget(documentation);
                boolean widgetHandled = super.keyPressed(event);
                syncDocumentationSearchWidget();
                return widgetHandled || true;
            }
        }
        if (event.isEscape()) {
            if (nameDialogOpen) {
                closeNameDialog();
            } else if (contextMenuOpen || startMenuOpen) {
                contextMenuOpen = false;
                startMenuOpen = false;
            } else if (focusedWindow() != null) {
                minimizeWindow(focusedWindow());
            } else {
                onClose();
            }
            return true;
        }
        if (nameDialogOpen) return super.keyPressed(event);
        if (handlePythonEditorKey(event)) return true;
        RobOSWindow flowWindow = focusedWindow();
        if (flowWindow != null && flowWindow.type == RobOSWindow.Type.FLOW && flowWindow.flowGraph != null) {
            if (event.hasControlDown()) {
                int key = event.key();
                if (key == InputConstants.KEY_C) {
                    copyFlowSelection(flowWindow, false);
                    return true;
                }
                if (key == InputConstants.KEY_X) {
                    copyFlowSelection(flowWindow, true);
                    return true;
                }
                if (key == InputConstants.KEY_V) {
                    pasteFlowSelection(flowWindow);
                    return true;
                }
                if (key == InputConstants.KEY_Z) {
                    restoreFlowHistory(flowWindow, false);
                    return true;
                }
                if (key == InputConstants.KEY_Y) {
                    restoreFlowHistory(flowWindow, true);
                    return true;
                }
                if (key == InputConstants.KEY_A) {
                    flowWindow.selectedFlowNodeIds.clear();
                    flowWindow.flowGraph.nodes().forEach(node -> flowWindow.selectedFlowNodeIds.add(node.id));
                    flowWindow.selectedFlowNodeId = flowWindow.selectedFlowNodeIds.stream().findFirst().orElse(null);
                    flowWindow.status = flowWindow.selectedFlowNodeIds.size() + " NODES SELECTED";
                    return true;
                }
            }
            if (event.key() == InputConstants.KEY_DELETE || event.key() == InputConstants.KEY_BACKSPACE) {
                Set<String> selection = new LinkedHashSet<>(flowWindow.selectedFlowNodeIds);
                if (selection.isEmpty() && flowWindow.selectedFlowNodeId != null) {
                    selection.add(flowWindow.selectedFlowNodeId);
                }
                if (!selection.isEmpty()) {
                    pushFlowHistory(flowWindow);
                    for (String id : selection) flowWindow.flowGraph.remove(id);
                    flowWindow.selectedFlowNodeIds.clear();
                    flowWindow.selectedFlowNodeId = null;
                    flowWindow.flowDirty = true;
                    flowWindow.status = "SELECTED NODES DELETED";
                    return true;
                }
            }
        }
        return super.keyPressed(event);
    }

    private void drawStartMenu(GuiGraphicsExtractor graphics) {
        int x = 8, menuWidth = 190, menuHeight = 266;
        int y = height - TASKBAR_HEIGHT - menuHeight - 4;
        graphics.fill(x, y, x + menuWidth, y + menuHeight, 0xF00B1C2B);
        graphics.fill(x, y, x + menuWidth, y + 1, RobOSTheme.CYAN);
        graphics.text(font, "ROBOS APPLICATIONS", x + 10, y + 10, RobOSTheme.CYAN, false);
        String[] items = {"Robot Hub", "Task Manager", "Terminal", "System Monitor",
                "Documentation", "Settings", "Minesweeper", "Snake"};
        for (int i = 0; i < items.length; i++) {
            int itemY = y + 31 + i * 28;
            graphics.fill(x + 6, itemY - 4, x + menuWidth - 6, itemY + 20, 0xFF132B40);
            graphics.text(font, items[i], x + 14, itemY + 3, RobOSTheme.TEXT, false);
        }
    }

    private void drawRobotAvatar(GuiGraphicsExtractor graphics, int x, int y, int accent, int extra) {
        int scale = 1 + extra;
        graphics.fill(x + 12 * scale, y, x + 18 * scale, y + 5 * scale, accent);
        graphics.fill(x + 14 * scale, y - 4 * scale, x + 16 * scale, y + scale, RobOSTheme.CYAN);
        graphics.fill(x + 3 * scale, y + 7 * scale, x + 29 * scale, y + 31 * scale, 0xFF06111D);
        graphics.fill(x + 5 * scale, y + 5 * scale, x + 27 * scale, y + 29 * scale, accent);
        graphics.fill(x + 8 * scale, y + 8 * scale, x + 24 * scale, y + 25 * scale, 0xFF0A1A2A);
        graphics.fill(x + 10 * scale, y + 12 * scale, x + 13 * scale, y + 17 * scale, RobOSTheme.CYAN);
        graphics.fill(x + 19 * scale, y + 12 * scale, x + 22 * scale, y + 17 * scale, RobOSTheme.CYAN);
        graphics.fill(x + 13 * scale, y + 21 * scale, x + 19 * scale, y + 23 * scale, RobOSTheme.TEXT);
        graphics.fill(x, y + 13 * scale, x + 4 * scale, y + 22 * scale, accent);
        graphics.fill(x + 28 * scale, y + 13 * scale, x + 32 * scale, y + 22 * scale, accent);
    }

    private int appAccent(DesktopIcon.Type type) {
        return switch (type) {
            case COMPUTER -> RobOSTheme.CYAN;
            case FILES, DESKTOP_FOLDER -> RobOSTheme.AMBER;
            case DESKTOP_FILE -> RobOSTheme.CYAN;
            case TASK_MANAGER -> RobOSTheme.accent("blue");
            case TERMINAL -> RobOSTheme.GREEN;
            case SYSTEM -> RobOSTheme.accent("purple");
            case HELP -> RobOSTheme.AMBER;
            case MINESWEEPER -> RobOSTheme.GREEN;
            case SNAKE -> RobOSTheme.CYAN;
            default -> RobOSTheme.CYAN;
        };
    }

    private void drawPixelLogo(GuiGraphicsExtractor graphics, int x, int y, int scale) {
        int s = Math.max(1, scale);
        graphics.fill(x + 4 * s, y, x + 8 * s, y + 3 * s, RobOSTheme.CYAN);
        graphics.fill(x + s, y + 3 * s, x + 11 * s, y + 10 * s, RobOSTheme.CYAN_DIM);
        graphics.fill(x + 3 * s, y + 5 * s, x + 9 * s, y + 8 * s, RobOSTheme.PANEL);
        graphics.fill(x + 4 * s, y + 6 * s, x + 5 * s, y + 7 * s, RobOSTheme.CYAN);
        graphics.fill(x + 7 * s, y + 6 * s, x + 8 * s, y + 7 * s, RobOSTheme.CYAN);
        graphics.fill(x + 5 * s, y + 8 * s, x + 7 * s, y + 9 * s, RobOSTheme.TEXT);
    }

    private String shorten(String value, int maxWidth) {
        if (value == null) return "";
        String result = value;
        while (result.length() > 2 && font.width(result) > maxWidth) {
            result = result.substring(0, result.length() - 2) + "…";
        }
        return result;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        ProgrammableRobotClient.clearRobOSScreen(this);
        super.onClose();
    }
}

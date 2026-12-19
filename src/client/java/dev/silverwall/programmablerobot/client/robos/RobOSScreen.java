package dev.silverwall.programmablerobot.client.robos;

import dev.silverwall.programmablerobot.client.ProgrammableRobotClient;
import dev.silverwall.programmablerobot.network.ComputerActionPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import com.mojang.blaze3d.platform.InputConstants;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * RobOS desktop. Desktop icons are draggable and applications live in their own
 * managed windows. File reads/writes remain server-authoritative.
 */
public final class RobOSScreen extends Screen {
    private record RobotInfo(String root, String name, String color, boolean running,
                             boolean charging, int battery) {}
    private record FileInfo(String path, String name, boolean directory) {}
    private record Point(int x, int y) {}

    private static final int TITLE_HEIGHT = 22;
    private static final int TASKBAR_HEIGHT = 28;
    private static final int ICON_WIDTH = 76;
    private static final int ICON_HEIGHT = 78;

    private final BlockPos computerPos;
    private final List<RobotInfo> robots = new ArrayList<>();
    private final List<RobOSWindow> windows = new ArrayList<>();
    private final List<DesktopIcon> icons = new ArrayList<>();
    private final Map<String, Point> iconPositions = new HashMap<>();

    private String status;
    private String entriesText;
    private String pendingOpenFile;
    private String pendingRobotRoot;
    private String selectedIconId;
    private String focusedWindowId;
    private int nextWindowId = 1;
    private int zCounter = 1;
    private int bootTicks;
    private int dragOffsetX, dragOffsetY;
    private String draggingWindowId;
    private String draggingIconId;
    private String draggingFileWindowId;
    private String draggingFilePath;
    private String draggingFlowNodeWindowId;
    private double dragMouseX, dragMouseY;
    private boolean startMenuOpen;
    private boolean desktopContextMenu;
    private boolean workspaceContextMenu;
    private int workspaceContextMenuX, workspaceContextMenuY;
    private String workspaceContextWindowId;
    private String workspaceContextRobotRoot;
    private String workspaceContextFile;
    private MultiLineEditBox editorWidget;
    private String editorWidgetWindowId;
    private String lastEditorValue = "";

    public RobOSScreen(BlockPos computerPos, String status, String entries) {
        super(Component.literal("RobOS — Programmable Robot"));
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

        if (pendingOpenFile != null && pendingOpenFile.equals(file)) {
            String root = pendingRobotRoot;
            pendingOpenFile = null;
            pendingRobotRoot = null;
            openLoadedFile(root, file, content == null ? "" : content, newStatus);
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
                window.flowDirty = false;
                window.status = newStatus == null ? "SAVED" : newStatus;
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
        for (String line : entriesText.split("\\R")) {
            String[] parts = line.split("\\|", -1);
            if (parts.length < 2 || !parts[0].equals("D") || !parts[1].startsWith("@")) continue;
            String root = parts[1];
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
            robots.add(new RobotInfo(root, name, color, running, charging, battery));
        }
        robots.sort(Comparator.comparing(RobotInfo::name, String.CASE_INSENSITIVE_ORDER));
    }

    private void rebuildDesktopIcons() {
        Map<String, Point> old = new HashMap<>(iconPositions);
        icons.clear();
        int columns = Math.max(1, Math.min(8, (width - 24) / 88));
        DesktopIcon.Type[] appTypes = {
                DesktopIcon.Type.COMPUTER, DesktopIcon.Type.TERMINAL,
                DesktopIcon.Type.SYSTEM, DesktopIcon.Type.HELP
        };
        String[] appIds = {"computer", "terminal", "system", "help"};
        String[] appNames = {"My Computer", "Terminal", "System Info", "Documentation"};
        String[] appColors = {"cyan", "green", "purple", "amber"};
        for (int i = 0; i < appTypes.length; i++) {
            int x = 12 + (i % columns) * 88;
            int y = 38 + (i / columns) * 86;
            addIcon(appIds[i], appNames[i], appTypes[i], null, appColors[i], x, y, old);
        }
        for (int i = 0; i < robots.size(); i++) {
            RobotInfo robot = robots.get(i);
            int slot = appTypes.length + i;
            int x = 12 + (slot % columns) * 88;
            int y = 38 + (slot / columns) * 86;
            addIcon(robot.root(), robot.name(), DesktopIcon.Type.ROBOT,
                    robot.root(), robot.color(), x, y, old);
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
        // The complete desktop uses one virtual coordinate system.
        // GUI 2 matches GUI 1; GUI 3 is just slightly larger.
        return guiScale >= 3.0D ? guiScale / 1.08D : guiScale;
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
        rebuildDesktopIcons();
        refreshEditorWidget();
    }

    @Override
    public void tick() {
        super.tick();
        if (bootTicks < 32) bootTicks++;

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

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        graphics.pose().pushMatrix();
        graphics.pose().scale((float) (1.0D / uiCoordinateScale()), (float) (1.0D / uiCoordinateScale()));
        if (isBooting()) {
            drawBootScreen(graphics);
            graphics.pose().popMatrix();
            return;
        }
        drawDesktop(graphics);
        List<RobOSWindow> visible = windows.stream()
                .filter(w -> !w.minimized)
                .sorted(Comparator.comparingInt(w -> w.z))
                .toList();
        for (RobOSWindow window : visible) drawWindow(graphics, window);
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
        if (desktopContextMenu) drawDesktopContextMenu(graphics);
        if (workspaceContextMenu) drawWorkspaceContextMenu(graphics);
        super.extractRenderState(graphics);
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
        graphics.fill(0, 0, width, height, 0xFF071321);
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
            default -> { }
        }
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

        switch (window.type) {
            case WORKSPACE -> drawWorkspace(graphics, window);
            case EDITOR -> drawEditorFrame(graphics, window);
            case FLOW -> drawFlowEditor(graphics, window);
            case LOGS -> drawLogs(graphics, window);
            case FILE_VIEWER -> drawFileViewer(graphics, window);
            case TERMINAL -> drawTerminal(graphics, window);
            case SYSTEM -> drawSystemInfo(graphics, window);
            case HUB -> drawHub(graphics, window);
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


    private boolean robotFileExists(String robotRoot, String relativePath) {
        String expectedPath = robotRoot + "/" + relativePath;
        for (String line : entriesText.split("\\R")) {
            String[] parts = line.split("\\|", 3);
            if (parts.length >= 2 && parts[0].equals("F") && parts[1].equals(expectedPath)) {
                return true;
            }
        }
        return false;
    }

    private void editPythonWithRobOSFlow(String robotRoot, String pythonFile) {
        if (robotRoot == null || pythonFile == null ||
                !pythonFile.startsWith(robotRoot + "/") || !pythonFile.toLowerCase(java.util.Locale.ROOT).endsWith(".py")) {
            status = "INVALID PYTHON FILE";
            return;
        }
        String relativePython = pythonFile.substring(robotRoot.length() + 1);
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
                computerPos, "create_file", pendingOpenFile, ""
        ));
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
        if (serialized.length() > 32_768) {
            window.status = "WORKFLOW TOO LARGE";
            return;
        }
        window.content = serialized;
        window.flowDirty = false;
        window.status = "SAVING WORKFLOW...";
        sendAction("save", window, serialized);
    }

    private void runFlowWindow(RobOSWindow window) {
        if (window == null || window.type != RobOSWindow.Type.FLOW || window.flowGraph == null) return;
        String generated;
        try {
            generated = window.flowGraph.generatePython();
        } catch (IllegalStateException exception) {
            window.status = exception.getMessage();
            return;
        }
        saveFlowWindow(window);
        window.status = "STARTING WORKFLOW...";
        ClientPlayNetworking.send(new ComputerActionPayload(
                computerPos, "run_flow", window.filePath, generated
        ));
    }

    private boolean handleFlowEditorClick(RobOSWindow window, double mx, double my) {
        if (window.flowGraph == null) window.flowGraph = RobOSFlowGraph.createDefault();
        int actionY = window.y + window.height - 26;
        if (inside(mx, my, window.x + 10, actionY, 48, 18)) {
            saveFlowWindow(window);
            if (!window.flowDirty) window.status = "WORKFLOW SAVED";
            return true;
        }
        if (inside(mx, my, window.x + 64, actionY, 48, 18)) {
            runFlowWindow(window);
            return true;
        }
        if (inside(mx, my, window.x + 118, actionY, 48, 18)) {
            ClientPlayNetworking.send(new ComputerActionPayload(
                    computerPos, "stop", window.robotRoot + "/main.py", ""
            ));
            window.status = "STOP REQUESTED";
            return true;
        }
        if (inside(mx, my, window.x + 172, actionY, 48, 18)) {
            if (window.selectedFlowNodeId != null && window.flowGraph.remove(window.selectedFlowNodeId)) {
                window.selectedFlowNodeId = null;
                window.flowDirty = true;
                window.status = "NODE REMOVED";
            }
            return true;
        }

        String[] palette = {"MOVE", "WAIT", "BREAK", "LOOK", "USE", "SAY"};
        for (int i = 0; i < palette.length; i++) {
            int py = window.y + 61 + i * 27;
            if (inside(mx, my, window.x + 9, py, 84, 21)) {
                int index = window.flowGraph.nodes().size() - 1;
                int canvasWidth = Math.max(120, window.width - 112);
                int nodeX = Math.min(canvasWidth - RobOSFlowGraph.NODE_WIDTH - 6, 16 + (index % 2) * 148);
                int nodeY = 16 + (index / 2) * 82;
                RobOSFlowGraph.Node added = window.flowGraph.addNode(palette[i], nodeX, nodeY);
                window.selectedFlowNodeId = added.id;
                window.flowDirty = true;
                window.status = palette[i] + " NODE ADDED";
                return true;
            }
        }

        int canvasX = window.x + 102, canvasY = window.y + 58;
        int canvasWidth = Math.max(100, window.width - 112);
        int canvasHeight = Math.max(80, window.height - 94);
        if (!inside(mx, my, canvasX, canvasY, canvasWidth, canvasHeight)) return true;
        int localX = (int) mx - canvasX, localY = (int) my - canvasY;
        RobOSFlowGraph.Node node = window.flowGraph.nodeAt(localX, localY);
        if (node == null) {
            window.selectedFlowNodeId = null;
            window.connectingFlowNodeId = null;
            return true;
        }
        if (localX <= node.x + 15 && localY >= node.y + 19 && localY <= node.y + 43) {
            if (window.connectingFlowNodeId != null) {
                if (window.flowGraph.connect(window.connectingFlowNodeId, node.id)) {
                    window.flowDirty = true;
                    window.status = "NODES CONNECTED";
                } else window.status = "INVALID CONNECTION";
                window.connectingFlowNodeId = null;
            }
            window.selectedFlowNodeId = node.id;
            return true;
        }
        if (localX >= node.x + RobOSFlowGraph.NODE_WIDTH - 16 &&
                localY >= node.y + 19 && localY <= node.y + 43) {
            window.connectingFlowNodeId = node.id;
            window.selectedFlowNodeId = node.id;
            window.status = "SELECT AN INPUT PORT";
            return true;
        }
        window.selectedFlowNodeId = node.id;
        if (localY >= node.y + 34) {
            window.flowGraph.cycleValue(node.id);
            window.flowDirty = true;
            window.status = "NODE PROPERTY CHANGED";
            return true;
        }
        window.draggingFlowNodeId = node.id;
        window.flowDragOffsetX = localX - node.x;
        window.flowDragOffsetY = localY - node.y;
        draggingFlowNodeWindowId = window.id;
        return true;
    }

    private void drawFlowEditor(GuiGraphicsExtractor graphics, RobOSWindow window) {
        if (window.flowGraph == null) window.flowGraph = RobOSFlowGraph.createDefault();
        int x = window.x, y = window.y;
        graphics.text(font, window.filePath, x + 12, y + 36, RobOSTheme.CYAN, false);
        graphics.text(font, "VISUAL ROBOT WORKFLOW",
                Math.max(x + 12, x + window.width - font.width("VISUAL ROBOT WORKFLOW") - 12),
                y + 36, RobOSTheme.MUTED, false);

        String[] palette = {"MOVE", "WAIT", "BREAK", "LOOK", "USE", "SAY"};
        for (int i = 0; i < palette.length; i++) {
            int py = y + 61 + i * 27;
            graphics.fill(x + 9, py, x + 93, py + 21, 0xFF10283B);
            graphics.fill(x + 9, py, x + 10, py + 21, flowAccent(palette[i]));
            graphics.text(font, "+  " + palette[i], x + 16, py + 7, RobOSTheme.TEXT, false);
        }
        graphics.text(font, "ADD NODE", x + 10, y + 47, RobOSTheme.MUTED, false);

        int canvasX = x + 102, canvasY = y + 58;
        int canvasRight = x + window.width - 10, canvasBottom = y + window.height - 36;
        graphics.fill(canvasX, canvasY, canvasRight, canvasBottom, 0xFF06121D);
        graphics.fill(canvasX, canvasY, canvasRight, canvasY + 1, RobOSTheme.BORDER);
        graphics.fill(canvasX, canvasBottom - 1, canvasRight, canvasBottom, RobOSTheme.BORDER);
        for (int gx = canvasX + 12; gx < canvasRight; gx += 18) {
            for (int gy = canvasY + 12; gy < canvasBottom; gy += 18) {
                graphics.fill(gx, gy, gx + 1, gy + 1, 0xFF244052);
            }
        }
        for (RobOSFlowGraph.Node source : window.flowGraph.nodes()) {
            RobOSFlowGraph.Node target = window.flowGraph.find(source.nextId);
            if (target == null) continue;
            drawFlowWire(graphics, canvasX + source.x + RobOSFlowGraph.NODE_WIDTH - 2,
                    canvasY + source.y + 31, canvasX + target.x + 2,
                    canvasY + target.y + 31, RobOSTheme.CYAN_DIM);
        }
        for (RobOSFlowGraph.Node node : window.flowGraph.nodes()) {
            int nx = canvasX + node.x, ny = canvasY + node.y;
            int accent = flowAccent(node.type);
            boolean selected = node.id.equals(window.selectedFlowNodeId);
            graphics.fill(nx - 2, ny - 2, nx + RobOSFlowGraph.NODE_WIDTH + 2,
                    ny + RobOSFlowGraph.NODE_HEIGHT + 2, selected ? 0xA040CDE8 : 0x90000000);
            graphics.fill(nx, ny, nx + RobOSFlowGraph.NODE_WIDTH, ny + RobOSFlowGraph.NODE_HEIGHT, 0xFF10273A);
            graphics.fill(nx, ny, nx + RobOSFlowGraph.NODE_WIDTH, ny + 2, selected ? RobOSTheme.CYAN : accent);
            graphics.fill(nx, ny + 2, nx + RobOSFlowGraph.NODE_WIDTH, ny + 21, 0xFF18364C);
            graphics.text(font, node.type, nx + 10, ny + 7, accent, false);
            graphics.fill(nx + 10, ny + 24, nx + RobOSFlowGraph.NODE_WIDTH - 9, ny + 25, RobOSTheme.BORDER);
            String property = node.type.equals("WAIT") ? node.value + " sec" : node.value;
            if (property.isBlank()) property = "Click to configure";
            graphics.text(font, shorten(property, RobOSFlowGraph.NODE_WIDTH - 18), nx + 10, ny + 39,
                    RobOSTheme.TEXT, false);
            graphics.fill(nx + 1, ny + 26, nx + 8, ny + 36, 0xFF071521);
            graphics.fill(nx + RobOSFlowGraph.NODE_WIDTH - 8, ny + 26,
                    nx + RobOSFlowGraph.NODE_WIDTH - 1, ny + 36, 0xFF071521);
            graphics.fill(nx + 3, ny + 29, nx + 6, ny + 33, RobOSTheme.CYAN);
            graphics.fill(nx + RobOSFlowGraph.NODE_WIDTH - 6, ny + 29,
                    nx + RobOSFlowGraph.NODE_WIDTH - 3, ny + 33, RobOSTheme.CYAN);
        }
        int actionY = y + window.height - 26;
        drawActionButton(graphics, x + 10, actionY, 48, "SAVE", RobOSTheme.CYAN_DIM);
        drawActionButton(graphics, x + 64, actionY, 48, "RUN", RobOSTheme.GREEN);
        drawActionButton(graphics, x + 118, actionY, 48, "STOP", RobOSTheme.AMBER);
        drawActionButton(graphics, x + 172, actionY, 48, "DELETE", RobOSTheme.RED);
        String hint = window.connectingFlowNodeId == null
                ? "DRAG NODES · CLICK OUTPUT THEN INPUT TO CONNECT · CLICK VALUE TO CHANGE"
                : "CONNECTING FROM " + window.connectingFlowNodeId + " · CLICK AN INPUT PORT";
        graphics.text(font, shorten(hint, window.width - 250), x + 232, actionY + 5, RobOSTheme.MUTED, false);
        String state = window.flowDirty ? "UNSAVED" : window.status;
        graphics.text(font, shorten(state, window.width - 24), x + 12, y + window.height - 42,
                state.startsWith("ERROR") ? RobOSTheme.RED : RobOSTheme.MUTED, false);
    }

    private void drawFlowWire(GuiGraphicsExtractor graphics, int x1, int y1, int x2, int y2, int color) {
        int middle = (x1 + x2) / 2;
        graphics.fill(Math.min(x1, middle), y1 - 1, Math.max(x1, middle) + 1, y1 + 2, color);
        graphics.fill(middle - 1, Math.min(y1, y2), middle + 2, Math.max(y1, y2) + 1, color);
        graphics.fill(Math.min(middle, x2), y2 - 1, Math.max(middle, x2) + 1, y2 + 2, color);
    }

    private int flowAccent(String type) {
        return switch (type) {
            case "START" -> RobOSTheme.GREEN;
            case "MOVE" -> RobOSTheme.CYAN;
            case "WAIT" -> RobOSTheme.AMBER;
            case "BREAK" -> RobOSTheme.RED;
            case "LOOK" -> 0xFFB58BFF;
            case "USE" -> 0xFFFF9E70;
            case "SAY" -> 0xFF79D6A6;
            default -> RobOSTheme.TEXT;
        };
    }

    private void drawWorkspace(GuiGraphicsExtractor graphics, RobOSWindow window) {
        int x = window.x + 12, y = window.y + 37, right = window.x + window.width - 12;
        graphics.text(font, window.currentDirectory.isEmpty() ? window.robotName : window.robotName + " / " + window.currentDirectory,
                x, y, RobOSTheme.CYAN, false);
        drawActionButton(graphics, right - 76, y - 4, 76, "NEW FLOW", RobOSTheme.CYAN_DIM);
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

    private void drawEditorFrame(GuiGraphicsExtractor graphics, RobOSWindow window) {
        graphics.text(font, window.filePath, window.x + 12, window.y + 36, RobOSTheme.CYAN, false);
        int y = window.y + window.height - 29;
        drawActionButton(graphics, window.x + 10, y, 48, "SAVE", RobOSTheme.CYAN_DIM);
        drawActionButton(graphics, window.x + 64, y, 48, "RUN", RobOSTheme.GREEN);
        drawActionButton(graphics, window.x + 118, y, 48, "STOP", RobOSTheme.AMBER);
        graphics.text(font, shorten(window.status, window.width - 190), window.x + 178, y + 5,
                window.status.startsWith("ERROR") ? RobOSTheme.RED : RobOSTheme.MUTED, false);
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
            graphics.text(font, state + "  " + robot.battery() + "%",
                    x + 150, ry + 1, RobOSTheme.MUTED, false);
            row++;
        }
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
        String name = robot == null ? root == null ? "Robot" : root : robot.name();
        RobOSWindow.Type type;
        if (file.endsWith("/logs/latest.log")) type = RobOSWindow.Type.LOGS;
        else if (file.endsWith(".py")) type = RobOSWindow.Type.EDITOR;
        else if (file.endsWith(".rflow")) type = RobOSWindow.Type.FLOW;
        else type = RobOSWindow.Type.FILE_VIEWER;

        RobOSWindow existing = windows.stream()
                .filter(w -> w.type == type && w.filePath.equals(file)).findFirst().orElse(null);
        if (existing != null) {
            existing.content = content;
            if (existing.type == RobOSWindow.Type.FLOW) {
                if (!existing.flowDirty) existing.flowGraph = RobOSFlowGraph.parse(content);
                existing.flowDirty = existing.flowDirty || content == null || content.isBlank();
            } else {
                existing.editorCode = content;
                existing.lastSentCode = content;
            }
            existing.status = newStatus == null ? "READY" : newStatus;
            focusWindow(existing);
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
        window.flowDirty = type == RobOSWindow.Type.FLOW && (content == null || content.isBlank());
        window.status = window.flowDirty ? "NEW WORKFLOW · UNSAVED"
                : newStatus == null ? "READY" : newStatus;
        focusWindow(window);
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
                computerPos, "open", pendingOpenFile, ""
        ));
    }

    private void sendAction(String action, RobOSWindow window, String code) {
        if (window == null || window.filePath.isBlank()) return;
        ClientPlayNetworking.send(new ComputerActionPayload(computerPos, action, window.filePath,
                code == null ? "" : code));
    }

    private void openRobotWorkspace(RobotInfo robot) {
        if (robot == null) return;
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
            case TERMINAL -> openWindow(RobOSWindow.Type.TERMINAL, "Terminal", null);
            case SYSTEM -> openWindow(RobOSWindow.Type.SYSTEM, "System Monitor", null);
            case HELP -> requestHelp();
        }
    }

    private void requestHelp() {
        if (pendingOpenFile != null) return;
        pendingRobotRoot = null;
        pendingOpenFile = "help/info.rtf";
        ClientPlayNetworking.send(new ComputerActionPayload(computerPos, "open", pendingOpenFile, ""));
    }

    private void openWindow(RobOSWindow.Type type, String title, String robotRoot) {
        RobOSWindow window = createWindow(type, title, robotRoot);
        focusWindow(window);
    }

    private RobOSWindow createWindow(RobOSWindow.Type type, String title, String robotRoot) {
        int baseWidth = type == RobOSWindow.Type.FLOW ? 760
                : type == RobOSWindow.Type.EDITOR ? 530 : 460;
        int baseHeight = type == RobOSWindow.Type.FLOW ? 520
                : type == RobOSWindow.Type.EDITOR ? 360 : 300;
        int w;
        int h;
        if (type == RobOSWindow.Type.FLOW) {
            w = Math.min(width - 26, Math.max(360, (int) Math.round(width * 0.76)));
            h = Math.min(height - TASKBAR_HEIGHT - 30,
                    Math.max(280, (int) Math.round(height * 0.72)));
        } else {
            w = Math.min(baseWidth, Math.max(210,
                    Math.min(width - 26, (int) Math.round(width * 0.28))));
            h = Math.min(baseHeight, Math.max(160,
                    Math.min(height - TASKBAR_HEIGHT - 30, (int) Math.round(height * 0.34))));
        }
        int offset = (windows.size() % 5) * 18;
        int maxX = Math.max(8, width - w - 8);
        int maxY = Math.max(30, height - TASKBAR_HEIGHT - h - 6);
        RobOSWindow window = new RobOSWindow("window-" + nextWindowId++, type, title,
                Math.max(8, Math.min(maxX, (width - w) / 2 + offset)),
                Math.max(30, Math.min(maxY, (height - TASKBAR_HEIGHT - h) / 2 + offset)),
                w, h, zCounter++, robotRoot);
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
        focusedWindowId = window.id;
        startMenuOpen = false;
        if (!wasFocused) refreshEditorWidget();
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
        if (editorWidget != null && editorWidgetWindowId != null) {
            RobOSWindow previous = findWindow(editorWidgetWindowId);
            if (previous != null) previous.editorCode = editorWidget.getValue();
        }
        clearWidgets();
        editorWidget = null;
        editorWidgetWindowId = null;
        RobOSWindow active = focusedWindow();
        if (active == null || active.type != RobOSWindow.Type.EDITOR) return;

        int editorX = active.x + 10;
        int editorY = active.y + 55;
        int editorWidth = Math.max(100, active.width - 20);
        int editorHeight = Math.max(80, active.height - 93);
        editorWidget = MultiLineEditBox.builder()
                .setX(editorX).setY(editorY)
                .setTextColor(0xFFE6F7FF)
                .setTextShadow(false)
                .setCursorColor(RobOSTheme.CYAN)
                .setShowBackground(false)
                .setShowDecorations(true)
                .build(font, editorWidth, editorHeight, Component.literal(active.filePath));
        editorWidget.setCharacterLimit(32_768);
        editorWidget.setLineLimit(900);
        editorWidget.setValue(active.editorCode);
        editorWidget.setFocused(true);
        lastEditorValue = active.editorCode;
        editorWidgetWindowId = active.id;
        addRenderableWidget(editorWidget);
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

        if (workspaceContextMenu && left) {
            int menuX = workspaceContextMenuX, menuY = workspaceContextMenuY;
            if (inside(mx, my, menuX, menuY, 190, 64)) {
                String robotRoot = workspaceContextRobotRoot;
                String targetFile = workspaceContextFile;
                boolean openPython = inside(mx, my, menuX + 5, menuY + 20, 180, 20);
                boolean editFlow = inside(mx, my, menuX + 5, menuY + 41, 180, 19);
                workspaceContextMenu = false;
                if (openPython && robotRoot != null && targetFile != null &&
                        targetFile.startsWith(robotRoot + "/")) {
                    requestFile(robotRoot, targetFile.substring(robotRoot.length() + 1));
                } else if (editFlow) {
                    editPythonWithRobOSFlow(robotRoot, targetFile);
                }
                return true;
            }
            workspaceContextMenu = false;
        }

        if (startMenuOpen && left) {
            int menuX = 8, menuY = height - TASKBAR_HEIGHT - 158;
            if (inside(mx, my, menuX, menuY, 178, 152)) {
                int item = (int) ((my - menuY - 29) / 29);
                startMenuOpen = false;
                if (item == 0) openWindow(RobOSWindow.Type.HUB, "Robot Hub", null);
                else if (item == 1) openWindow(RobOSWindow.Type.TERMINAL, "Terminal", null);
                else if (item == 2) openWindow(RobOSWindow.Type.SYSTEM, "System Monitor", null);
                else if (item == 3) requestHelp();
                return true;
            }
            startMenuOpen = false;
        }

        if (desktopContextMenu && left) {
            desktopContextMenu = false;
            rebuildDesktopIcons();
            return true;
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

        // Window controls and title-bar dragging take precedence over desktop icons.
        List<RobOSWindow> topDown = windows.stream().filter(w -> !w.minimized)
                .sorted(Comparator.comparingInt((RobOSWindow w) -> w.z).reversed()).toList();
        for (RobOSWindow window : topDown) {
            if (!inside(mx, my, window.x, window.y, window.width, window.height)) continue;
            focusWindow(window);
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
                if (inside(mx, my, window.x + 64, buttonY, 48, 18)) {
                    window.editorCode = editorWidget.getValue();
                    window.lastSentCode = window.editorCode;
                    window.status = "STARTING...";
                    sendAction("run", window, window.editorCode);
                    return true;
                }
                if (inside(mx, my, window.x + 118, buttonY, 48, 18)) {
                    window.status = "STOPPING...";
                    sendAction("stop", window, "");
                    return true;
                }
                if (inside(mx, my, window.x + 8, window.y + 52, window.width - 16, window.height - 88)) {
                    return super.mouseClicked(uiEvent, doubleClick);
                }
            }
            if (window.type == RobOSWindow.Type.FLOW) {
                return handleFlowEditorClick(window, mx, my);
            }
            if (window.type == RobOSWindow.Type.WORKSPACE) {
                if (inside(mx, my, window.x + window.width - 88, window.y + 33, 80, 21)) {
                    createFlowFile(window);
                    return true;
                }
                int contentY = window.y + 60;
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
                    int fy = contentY + (window.currentDirectory.isEmpty() ? 0 : 15) + (i - firstRow) * 17;
                    if (inside(mx, my, window.x + 8, fy - 2, window.width - 16, 16)) {
                        FileInfo file = files.get(i);
                        window.selectedFile = file.path();
                        if (right) {
                            if (!file.directory() && file.name().toLowerCase(java.util.Locale.ROOT).endsWith(".py")) {
                                workspaceContextMenu = true;
                                workspaceContextWindowId = window.id;
                                workspaceContextRobotRoot = window.robotRoot;
                                workspaceContextFile = file.path();
                                workspaceContextMenuX = Math.max(4, Math.min((int) mx, width - 194));
                                workspaceContextMenuY = Math.max(28,
                                        Math.min((int) my, height - TASKBAR_HEIGHT - 68));
                                startMenuOpen = false;
                                desktopContextMenu = false;
                            }
                            return true;
                        }
                        if (doubleClick) {
                            if (file.directory()) {
                                String prefix = window.robotRoot + "/";
                                window.currentDirectory = file.path().startsWith(prefix)
                                        ? file.path().substring(prefix.length()) : "";
                                window.scrollLine = 0;
                            } else {
                                requestFile(window.robotRoot, file.path().substring((window.robotRoot + "/").length()));
                            }
                        } else if (!file.path().equals(window.robotRoot + "/main.py")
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
                // Viewer windows are read-only; wheel scrolling is handled below.
                return true;
            }
            return true;
        }

        if (right) {
            desktopContextMenu = true;
            startMenuOpen = false;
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
        if (draggingWindowId != null) {
            RobOSWindow window = findWindow(draggingWindowId);
            if (window != null) {
                window.x = Math.max(0, Math.min(width - 80, (int) mouseX - dragOffsetX));
                window.y = Math.max(25, Math.min(height - TASKBAR_HEIGHT - 28,
                        (int) mouseY - dragOffsetY));
                if (editorWidget != null && window.id.equals(editorWidgetWindowId)) {
                    editorWidget.setX(window.x + 10);
                    editorWidget.setY(window.y + 55);
                }
            }
            return true;
        }
        if (draggingFlowNodeWindowId != null) {
            RobOSWindow flowWindow = findWindow(draggingFlowNodeWindowId);
            if (flowWindow != null && flowWindow.flowGraph != null) {
                RobOSFlowGraph.Node node = flowWindow.flowGraph.find(flowWindow.draggingFlowNodeId);
                if (node != null) {
                    int canvasX = flowWindow.x + 102;
                    int canvasY = flowWindow.y + 58;
                    int canvasWidth = Math.max(100, flowWindow.width - 112);
                    int canvasHeight = Math.max(80, flowWindow.height - 94);
                    node.x = Math.max(4, Math.min(canvasWidth - RobOSFlowGraph.NODE_WIDTH - 4,
                            (int) mouseX - canvasX - flowWindow.flowDragOffsetX));
                    node.y = Math.max(4, Math.min(canvasHeight - RobOSFlowGraph.NODE_HEIGHT - 4,
                            (int) mouseY - canvasY - flowWindow.flowDragOffsetY));
                    flowWindow.flowDirty = true;
                }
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
        int button = event.buttonInfo().button();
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
                    if (!sourceRelative.isBlank() && !targetDirectory.equals(sourceRelative)) {
                        ClientPlayNetworking.send(new ComputerActionPayload(
                                computerPos, "move", draggingFilePath,
                                rootPrefix + targetDirectory
                        ));
                        status = "MOVING " + sourceRelative;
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
        window.width = width - 12;
        window.height = height - TASKBAR_HEIGHT - 35;
        refreshEditorWidget();
    }

    private void restoreWindow(RobOSWindow window) {
        if (!window.maximized) return;
        window.maximized = false;
        window.x = window.restoreX;
        window.y = window.restoreY;
        window.width = window.restoreWidth;
        window.height = window.restoreHeight;
        refreshEditorWidget();
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        mouseX *= uiCoordinateScale();
        mouseY *= uiCoordinateScale();
        for (RobOSWindow window : windows) {
            if (window.minimized || !inside(mouseX, mouseY, window.x, window.y, window.width, window.height)) continue;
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
        if (event.isEscape()) {
            if (startMenuOpen || desktopContextMenu || workspaceContextMenu) {
                startMenuOpen = false;
                desktopContextMenu = false;
                workspaceContextMenu = false;
            } else if (focusedWindow() != null) {
                minimizeWindow(focusedWindow());
            } else {
                onClose();
            }
            return true;
        }
        return super.keyPressed(event);
    }

    private void drawStartMenu(GuiGraphicsExtractor graphics) {
        int x = 8, y = height - TASKBAR_HEIGHT - 158;
        graphics.fill(x, y, x + 178, y + 152, 0xF00B1C2B);
        graphics.fill(x, y, x + 178, y + 1, RobOSTheme.CYAN);
        graphics.text(font, "ROBOS APPLICATIONS", x + 10, y + 10, RobOSTheme.CYAN, false);
        String[] items = {"Robot Hub", "Terminal", "System Monitor", "Documentation"};
        for (int i = 0; i < items.length; i++) {
            int iy = y + 31 + i * 29;
            graphics.fill(x + 6, iy - 4, x + 172, iy + 21, 0xFF132B40);
            graphics.text(font, items[i], x + 14, iy + 3, RobOSTheme.TEXT, false);
        }
    }

    private void drawWorkspaceContextMenu(GuiGraphicsExtractor graphics) {
        int x = workspaceContextMenuX, y = workspaceContextMenuY;
        graphics.fill(x - 2, y - 2, x + 192, y + 66, 0xB0000000);
        graphics.fill(x, y, x + 190, y + 64, 0xF00B1C2B);
        graphics.fill(x, y, x + 190, y + 1, RobOSTheme.CYAN);
        graphics.fill(x, y + 18, x + 190, y + 19, RobOSTheme.BORDER);
        graphics.text(font, "PYTHON FILE", x + 9, y + 6, RobOSTheme.MUTED, false);

        graphics.fill(x + 5, y + 21, x + 185, y + 40, 0xFF142F44);
        graphics.text(font, "OPEN WITH PYTHON", x + 12, y + 27, RobOSTheme.TEXT, false);
        graphics.fill(x + 5, y + 42, x + 185, y + 61, 0xFF142F44);
        graphics.fill(x + 5, y + 42, x + 7, y + 61, RobOSTheme.CYAN);
        graphics.text(font, "EDIT WITH ROBOS FLOW", x + 12, y + 48, RobOSTheme.CYAN, false);
    }

    private void drawDesktopContextMenu(GuiGraphicsExtractor graphics) {
        int x = 8, y = height - TASKBAR_HEIGHT - 54;
        graphics.fill(x, y, x + 142, y + 48, 0xF00B1C2B);
        graphics.fill(x, y, x + 142, y + 1, RobOSTheme.CYAN);
        graphics.text(font, "REFRESH DESKTOP", x + 9, y + 10, RobOSTheme.TEXT, false);
        graphics.text(font, "SYSTEM SETTINGS", x + 9, y + 29, RobOSTheme.MUTED, false);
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
            case TERMINAL -> RobOSTheme.GREEN;
            case SYSTEM -> RobOSTheme.accent("purple");
            case HELP -> RobOSTheme.AMBER;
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
    public void onClose() {
        ProgrammableRobotClient.clearRobOSScreen(this);
        super.onClose();
    }
}

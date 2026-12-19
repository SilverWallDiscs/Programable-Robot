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
    private String contextMenuDesktopIconId;

    private String lastWorkspaceRobotRoot;

    private boolean nameDialogOpen;
    private String nameDialogType;
    private String nameDialogRobotRoot;
    private String nameDialogDirectory;
    private MultiLineEditBox nameDialogWidget;

    private String panningFlowWindowId;
    private double flowPanStartMouseX, flowPanStartMouseY;
    private double flowPanStartX, flowPanStartY;
    private String flowWireCandidateWindowId;
    private String draggingFlowWireWindowId;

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
                if (!window.flowDirty) {
                    window.flowGraph = RobOSFlowGraph.parse(window.content);
                    window.flowDirty = window.flowGraph.migratedFromV1();
                }
                window.status = window.flowDirty ? "MIGRATING V1 WORKFLOW..." : (newStatus == null ? "SAVED" : newStatus);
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
        if (contextMenuOpen) drawContextMenu(graphics);
        if (nameDialogOpen) drawNameDialog(graphics);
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
        RobOSWindow focused = focusedWindow();
        String root = focused != null && focused.robotRoot != null
                ? focused.robotRoot : lastWorkspaceRobotRoot;
        if (root == null && robots.size() == 1) root = robots.get(0).root();

        contextMenuRobotRoot = root;
        contextMenuDirectory = "";
        contextMenuPath = null;
        contextMenuTargetDirectory = false;
        contextMenuWindowId = null;
        if (root != null) {
            showContextMenu("DESKTOP", List.of(
                    "New file…", "New folder…", "Open robot files", "Refresh desktop"
            ), List.of("new-file", "new-folder", "desktop-files", "refresh"),
                    mouseX, mouseY);
        } else if (robots.size() > 1) {
            List<String> labels = new ArrayList<>();
            List<String> actions = new ArrayList<>();
            for (RobotInfo robot : robots) {
                labels.add("Open " + robot.name() + " files");
                actions.add("desktop-files:" + robot.root());
            }
            labels.add("Open Robot Hub");
            actions.add("desktop-hub");
            labels.add("Refresh desktop");
            actions.add("refresh");
            showContextMenu("CHOOSE ROBOT", labels, actions, mouseX, mouseY);
        } else {
            showContextMenu("DESKTOP", List.of(
                    "Open Robot Hub", "Refresh desktop"
            ), List.of("desktop-hub", "refresh"), mouseX, mouseY);
        }
    }

    private void showWorkspaceContextMenu(RobOSWindow window, double mouseX, double mouseY) {
        if (window == null || window.robotRoot == null) return;
        FileInfo target = visibleFileAt(window, mouseX, mouseY);
        contextMenuWindowId = window.id;
        contextMenuRobotRoot = window.robotRoot;
        contextMenuPath = target == null ? null : target.path();
        contextMenuTargetDirectory = target != null && target.directory();

        if (target == null) {
            contextMenuDirectory = window.currentDirectory;
            showContextMenu(window.currentDirectory.isEmpty() ? "ROBOT FILES" : window.currentDirectory,
                    List.of("New file…", "New folder…", "Refresh"),
                    List.of("new-file", "new-folder", "refresh"), mouseX, mouseY);
            return;
        }

        String relative = relativeToRobot(window.robotRoot, target.path());
        contextMenuDirectory = target.directory() ? relative : parentDirectory(relative);
        if (target.directory()) {
            showContextMenu(target.name(), List.of(
                    "Open folder", "New file here…", "New folder here…"
            ), List.of("open-folder", "new-file", "new-folder"),
                    mouseX, mouseY);
            return;
        }

        String lower = target.name().toLowerCase(java.util.Locale.ROOT);
        if (lower.endsWith(".py")) {
            showContextMenu(target.name(), List.of(
                    "Open with Python", "Edit with RobOS Flow", "New file here…", "New folder here…"
            ), List.of("open-python", "edit-flow", "new-file", "new-folder"),
                    mouseX, mouseY);
        } else if (lower.endsWith(".rflow")) {
            showContextMenu(target.name(), List.of(
                    "Edit with RobOS Flow", "New file here…", "New folder here…"
            ), List.of("open-flow", "new-file", "new-folder"),
                    mouseX, mouseY);
        } else {
            showContextMenu(target.name(), List.of(
                    "Open file", "New file here…", "New folder here…"
            ), List.of("open-selected", "new-file", "new-folder"),
                    mouseX, mouseY);
        }
    }

    private void showFlowContextMenu(RobOSWindow window, double mouseX, double mouseY) {
        if (window == null || window.type != RobOSWindow.Type.FLOW || window.flowGraph == null) return;
        contextMenuWindowId = window.id;
        contextMenuRobotRoot = window.robotRoot;
        contextMenuPath = window.filePath;
        RobOSFlowGraph.Node node = flowNodeAtScreen(window, mouseX, mouseY);
        contextMenuFlowNodeId = node == null ? null : node.id;
        if (node != null) {
            window.selectedFlowNodeId = node.id;
            List<String> labels = new ArrayList<>(List.of("Delete node"));
            List<String> actions = new ArrayList<>(List.of("flow-delete"));
            if (node.type.equals("MOVE") || node.type.equals("LOOK") ||
                    node.type.equals("WAIT") || node.type.equals("SAY")) {
                labels.add("Change node value");
                actions.add("flow-cycle");
            }
            showContextMenu(node.type + " NODE", labels, actions, mouseX, mouseY);
        } else {
            showContextMenu("ADD A NODE", List.of(
                    "Move", "Wait", "Break block", "Look", "Use", "Say"
            ), List.of(
                    "flow-add:MOVE", "flow-add:WAIT", "flow-add:BREAK",
                    "flow-add:LOOK", "flow-add:USE", "flow-add:SAY"
            ), mouseX, mouseY);
        }
    }

    private void handleContextMenuAction(String action) {
        if (action == null) return;
        switch (action) {
            case "new-file" -> openNameDialog("file", contextMenuRobotRoot, contextMenuDirectory);
            case "new-folder" -> openNameDialog("folder", contextMenuRobotRoot, contextMenuDirectory);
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
            case "open-selected", "open-python" -> {
                if (contextMenuRobotRoot != null && contextMenuPath != null) {
                    requestFile(contextMenuRobotRoot, relativeToRobot(contextMenuRobotRoot, contextMenuPath));
                }
            }
            case "open-flow" -> {
                if (contextMenuRobotRoot != null && contextMenuPath != null) {
                    requestFile(contextMenuRobotRoot, relativeToRobot(contextMenuRobotRoot, contextMenuPath));
                }
            }
            case "edit-flow" -> editPythonWithRobOSFlow(contextMenuRobotRoot, contextMenuPath);
            case "flow-delete" -> {
                RobOSWindow window = findWindow(contextMenuWindowId);
                if (window != null && window.flowGraph != null &&
                        window.flowGraph.remove(contextMenuFlowNodeId)) {
                    window.selectedFlowNodeId = null;
                    window.flowDirty = true;
                    window.status = "NODE REMOVED";
                }
            }
            case "flow-cycle" -> {
                RobOSWindow window = findWindow(contextMenuWindowId);
                if (window != null && window.flowGraph != null) {
                    window.flowGraph.cycleValue(contextMenuFlowNodeId);
                    window.flowDirty = true;
                    window.status = "NODE PROPERTY UPDATED";
                }
            }
            default -> {
                if (action.startsWith("desktop-files:")) {
                    contextMenuRobotRoot = action.substring("desktop-files:".length());
                    RobotInfo robot = findRobot(contextMenuRobotRoot);
                    if (robot != null) openRobotWorkspace(robot);
                } else if (action.startsWith("flow-add:")) {
                    RobOSWindow window = findWindow(contextMenuWindowId);
                    if (window == null || window.flowGraph == null) return;
                    String type = action.substring("flow-add:".length());
                    int[] world = flowScreenToWorld(window, contextMenuAnchorX, contextMenuAnchorY);
                    int nodeX = Math.max(12, Math.min(4096, world[0] - RobOSFlowGraph.NODE_WIDTH / 2));
                    int nodeY = Math.max(12, Math.min(4096, world[1] - RobOSFlowGraph.NODE_HEIGHT / 2));
                    RobOSFlowGraph.Node added = window.flowGraph.addNode(type, nodeX, nodeY);
                    window.selectedFlowNodeId = added.id;
                    window.flowDirty = true;
                    window.status = type + " NODE ADDED";
                }
            }
        }
    }

    private void openNameDialog(String type, String robotRoot, String directory) {
        if (robotRoot == null) {
            status = "OPEN A ROBOT FILES WINDOW FIRST";
            return;
        }
        nameDialogType = type;
        nameDialogRobotRoot = robotRoot;
        nameDialogDirectory = directory == null ? "" : directory;
        nameDialogOpen = true;
        refreshEditorWidget();
    }

    private void closeNameDialog() {
        nameDialogOpen = false;
        nameDialogWidget = null;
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
        nameDialogWidget.setCharacterLimit(64);
        nameDialogWidget.setLineLimit(1);
        nameDialogWidget.setValue("");
        if (editorWidget != null) editorWidget.setFocused(false);
        nameDialogWidget.setFocused(true);
        addRenderableWidget(nameDialogWidget);
    }

    private void submitNameDialog() {
        if (!nameDialogOpen || nameDialogWidget == null) return;
        String name = nameDialogWidget.getValue() == null ? "" : nameDialogWidget.getValue().strip();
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
        graphics.text(font, nameDialogType.equals("folder") ? "CREATE FOLDER" : "CREATE FILE",
                x + 12, y + 12, RobOSTheme.CYAN, false);
        graphics.text(font, "Name (extension optional)", x + 12, y + 39, RobOSTheme.MUTED, false);
        drawActionButton(graphics, x + 118, y + 87, 62, "CANCEL", RobOSTheme.AMBER);
        drawActionButton(graphics, x + 186, y + 87, 62, "CREATE", RobOSTheme.GREEN);
    }

    private int[] flowCanvasBounds(RobOSWindow window) {
        return new int[]{window.x + 12, window.y + 58,
                Math.max(120, window.width - 222), Math.max(80, window.height - 88)};
    }

    private int[] flowScreenToWorld(RobOSWindow window, double mouseX, double mouseY) {
        int[] bounds = flowCanvasBounds(window);
        double zoom = Math.max(0.25D, window.flowZoom);
        return new int[]{
                (int) Math.floor((mouseX - bounds[0]) / zoom - window.flowPanX),
                (int) Math.floor((mouseY - bounds[1]) / zoom - window.flowPanY)
        };
    }

    private RobOSFlowGraph.Node flowNodeAtScreen(RobOSWindow window, double mouseX, double mouseY) {
        int[] bounds = flowCanvasBounds(window);
        if (!inside(mouseX, mouseY, bounds[0], bounds[1], bounds[2], bounds[3])) return null;
        int[] world = flowScreenToWorld(window, mouseX, mouseY);
        return window.flowGraph == null ? null : window.flowGraph.nodeAt(world[0], world[1]);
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

        int toolbarY = window.y + 31;
        if (inside(mx, my, window.x + 10, toolbarY, 48, 19)) {
            saveFlowWindow(window);
            window.status = "SAVING WORKFLOW...";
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

        int inspectorX = window.x + window.width - 198;
        int inspectorY = window.y + 58;
        if (inside(mx, my, inspectorX + 8, inspectorY + 74, 172, 42)) {
            if (window.selectedFlowNodeId != null) {
                window.flowGraph.cycleValue(window.selectedFlowNodeId);
                window.flowDirty = true;
                window.status = "NODE VALUE UPDATED";
            }
            return true;
        }
        if (inside(mx, my, inspectorX + 8, inspectorY + 126, 172, 20)) {
            if (window.selectedFlowNodeId != null && window.flowGraph.remove(window.selectedFlowNodeId)) {
                window.selectedFlowNodeId = null;
                window.flowDirty = true;
                window.status = "NODE REMOVED";
            }
            return true;
        }

        int[] bounds = flowCanvasBounds(window);
        if (!inside(mx, my, bounds[0], bounds[1], bounds[2], bounds[3])) return true;
        int[] world = flowScreenToWorld(window, mx, my);
        RobOSFlowGraph.Node node = window.flowGraph.nodeAt(world[0], world[1]);
        if (node == null) {
            window.selectedFlowNodeId = null;
            window.connectingFlowNodeId = null;
            panningFlowWindowId = window.id;
            flowPanStartMouseX = mx;
            flowPanStartMouseY = my;
            flowPanStartX = window.flowPanX;
            flowPanStartY = window.flowPanY;
            return true;
        }

        int localX = world[0] - node.x;
        int localY = world[1] - node.y;
        if (localX >= RobOSFlowGraph.NODE_WIDTH - 14 &&
                localY >= 20 && localY <= RobOSFlowGraph.NODE_HEIGHT - 12) {
            window.connectingFlowNodeId = node.id;
            flowWireCandidateWindowId = window.id;
            draggingFlowWireWindowId = null;
            window.selectedFlowNodeId = node.id;
            window.status = "DRAG TO AN INPUT PORT OR CLICK ANOTHER NODE";
            return true;
        }
        if (localX <= 14 && localY >= 20 && localY <= RobOSFlowGraph.NODE_HEIGHT - 12 &&
                window.connectingFlowNodeId != null) {
            if (window.flowGraph.connect(window.connectingFlowNodeId, node.id)) {
                window.flowDirty = true;
                window.status = "NODES CONNECTED";
            } else {
                window.status = "INVALID CONNECTION";
            }
            window.connectingFlowNodeId = null;
            flowWireCandidateWindowId = null;
            return true;
        }

        if (window.connectingFlowNodeId != null) {
            if (window.flowGraph.connect(window.connectingFlowNodeId, node.id)) {
                window.flowDirty = true;
                window.status = "NODES CONNECTED";
            } else {
                window.status = "INVALID CONNECTION";
            }
            window.connectingFlowNodeId = null;
        }
        window.selectedFlowNodeId = node.id;
        window.draggingFlowNodeId = node.id;
        window.flowDragOffsetX = localX;
        window.flowDragOffsetY = localY;
        draggingFlowNodeWindowId = window.id;
        return true;
    }

    private void drawFlowEditor(GuiGraphicsExtractor graphics, RobOSWindow window) {
        if (window.flowGraph == null) window.flowGraph = RobOSFlowGraph.createDefault();
        int x = window.x, y = window.y;
        drawActionButton(graphics, x + 10, y + 31, 48, "SAVE", RobOSTheme.CYAN_DIM);
        drawActionButton(graphics, x + 64, y + 31, 48, "RUN", RobOSTheme.GREEN);
        drawActionButton(graphics, x + 118, y + 31, 48, "STOP", RobOSTheme.AMBER);
        graphics.text(font, shorten(window.filePath, window.width - 210),
                x + 176, y + 36, RobOSTheme.CYAN, false);

        int[] bounds = flowCanvasBounds(window);
        int canvasX = bounds[0], canvasY = bounds[1], canvasW = bounds[2], canvasH = bounds[3];
        graphics.fill(canvasX, canvasY, canvasX + canvasW, canvasY + canvasH, 0xFF06121D);
        graphics.fill(canvasX, canvasY, canvasX + canvasW, canvasY + 1, RobOSTheme.BORDER);
        graphics.fill(canvasX, canvasY + canvasH - 1, canvasX + canvasW, canvasY + canvasH, RobOSTheme.BORDER);
        graphics.enableScissor(canvasX, canvasY, canvasX + canvasW, canvasY + canvasH);

        int spacing = Math.max(10, (int) Math.round(28 * window.flowZoom));
        int offsetX = Math.floorMod((int) Math.round(window.flowPanX * window.flowZoom), spacing);
        int offsetY = Math.floorMod((int) Math.round(window.flowPanY * window.flowZoom), spacing);
        for (int gx = canvasX + offsetX; gx < canvasX + canvasW; gx += spacing) {
            graphics.fill(gx, canvasY, gx + 1, canvasY + canvasH, 0xFF172F40);
        }
        for (int gy = canvasY + offsetY; gy < canvasY + canvasH; gy += spacing) {
            graphics.fill(canvasX, gy, canvasX + canvasW, gy + 1, 0xFF172F40);
        }

        int nodeW = Math.max(80, (int) Math.round(RobOSFlowGraph.NODE_WIDTH * window.flowZoom));
        int nodeH = Math.max(44, (int) Math.round(RobOSFlowGraph.NODE_HEIGHT * window.flowZoom));
        for (RobOSFlowGraph.Node source : window.flowGraph.nodes()) {
            RobOSFlowGraph.Node target = window.flowGraph.find(source.nextId);
            if (target == null) continue;
            int sx = canvasX + (int) Math.round((source.x + window.flowPanX) * window.flowZoom) + nodeW;
            int sy = canvasY + (int) Math.round((source.y + window.flowPanY) * window.flowZoom) + nodeH / 2;
            int tx = canvasX + (int) Math.round((target.x + window.flowPanX) * window.flowZoom);
            int ty = canvasY + (int) Math.round((target.y + window.flowPanY) * window.flowZoom) + nodeH / 2;
            drawFlowWire(graphics, sx, sy, tx, ty, RobOSTheme.CYAN_DIM);
        }

        for (RobOSFlowGraph.Node node : window.flowGraph.nodes()) {
            int nx = canvasX + (int) Math.round((node.x + window.flowPanX) * window.flowZoom);
            int ny = canvasY + (int) Math.round((node.y + window.flowPanY) * window.flowZoom);
            int accent = flowAccent(node.type);
            boolean selected = node.id.equals(window.selectedFlowNodeId);
            graphics.fill(nx - 3, ny - 3, nx + nodeW + 3, ny + nodeH + 3,
                    selected ? 0xA040CDE8 : 0x90000000);
            graphics.fill(nx, ny, nx + nodeW, ny + nodeH, 0xFF10273A);
            graphics.fill(nx, ny, nx + nodeW, ny + 2, selected ? RobOSTheme.CYAN : accent);
            graphics.fill(nx, ny + 2, nx + nodeW, ny + 22, 0xFF18364C);
            graphics.text(font, node.type, nx + 9, ny + 7, accent, false);
            graphics.text(font, shorten(node.type.equals("START") ? "Program starts" : node.value,
                    nodeW - 18), nx + 9, ny + 34, RobOSTheme.TEXT, false);
            int portY = ny + nodeH / 2;
            graphics.fill(nx - 4, portY - 4, nx + 4, portY + 4, 0xFF06121D);
            graphics.fill(nx - 2, portY - 2, nx + 2, portY + 2, RobOSTheme.CYAN);
            graphics.fill(nx + nodeW - 4, portY - 4, nx + nodeW + 4, portY + 4, 0xFF06121D);
            graphics.fill(nx + nodeW - 2, portY - 2, nx + nodeW + 2, portY + 2, RobOSTheme.CYAN);
        }

        if (window.connectingFlowNodeId != null && draggingFlowWireWindowId != null) {
            RobOSFlowGraph.Node source = window.flowGraph.find(window.connectingFlowNodeId);
            if (source != null) {
                int sx = canvasX + (int) Math.round((source.x + window.flowPanX) * window.flowZoom) + nodeW;
                int sy = canvasY + (int) Math.round((source.y + window.flowPanY) * window.flowZoom) + nodeH / 2;
                drawFlowWire(graphics, sx, sy, (int) dragMouseX, (int) dragMouseY, RobOSTheme.CYAN);
            }
        }
        graphics.disableScissor();

        int inspectorX = x + window.width - 198;
        int inspectorY = y + 58;
        graphics.fill(inspectorX, inspectorY, inspectorX + 188, inspectorY + window.height - 88, 0xFF0D1E2C);
        graphics.fill(inspectorX, inspectorY, inspectorX + 188, inspectorY + 1, RobOSTheme.CYAN_DIM);
        graphics.text(font, "NODE SETTINGS", inspectorX + 10, inspectorY + 10, RobOSTheme.CYAN, false);
        RobOSFlowGraph.Node selected = window.flowGraph.find(window.selectedFlowNodeId);
        if (selected == null) {
            graphics.text(font, "Select a node", inspectorX + 10, inspectorY + 38, RobOSTheme.TEXT, false);
            graphics.text(font, "to edit its value.", inspectorX + 10, inspectorY + 52, RobOSTheme.MUTED, false);
            graphics.text(font, "Right-click canvas", inspectorX + 10, inspectorY + 80, RobOSTheme.MUTED, false);
            graphics.text(font, "to add more nodes.", inspectorX + 10, inspectorY + 94, RobOSTheme.MUTED, false);
        } else {
            graphics.text(font, selected.type, inspectorX + 10, inspectorY + 38,
                    flowAccent(selected.type), false);
            graphics.text(font, "VALUE", inspectorX + 10, inspectorY + 58, RobOSTheme.MUTED, false);
            graphics.fill(inspectorX + 8, inspectorY + 72, inspectorX + 180, inspectorY + 114, 0xFF142F44);
            String value = selected.type.equals("START") ? "Program starts" : selected.value;
            graphics.text(font, shorten(value, 156), inspectorX + 14, inspectorY + 87, RobOSTheme.TEXT, false);
            graphics.text(font, "CLICK TO CHANGE", inspectorX + 14, inspectorY + 101, RobOSTheme.MUTED, false);
            drawActionButton(graphics, inspectorX + 8, inspectorY + 126, 172, "DELETE NODE", RobOSTheme.RED);
            graphics.text(font, "Right-click a node", inspectorX + 10, inspectorY + 158, RobOSTheme.MUTED, false);
            graphics.text(font, "for quick actions.", inspectorX + 10, inspectorY + 172, RobOSTheme.MUTED, false);
        }
        graphics.text(font, String.format(java.util.Locale.ROOT, "ZOOM %.0f%%", window.flowZoom * 100.0D),
                canvasX + 8, canvasY + canvasH - 16, RobOSTheme.MUTED, false);
        String hint = "MIDDLE-DRAG TO PAN  ·  SCROLL TO ZOOM  ·  DRAG OUTPUT TO INPUT";
        graphics.text(font, shorten(hint, canvasW - 16), canvasX + 8, canvasY + canvasH - 30,
                RobOSTheme.MUTED, false);
        graphics.text(font, shorten(window.flowDirty ? "UNSAVED CHANGES" : window.status,
                window.width - 24), x + 12, y + window.height - 17,
                window.status.startsWith("ERROR") ? RobOSTheme.RED : RobOSTheme.MUTED, false);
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
                if (left && inside(mx, my, window.x + window.width - 88, window.y + 33, 80, 21)) {
                    createFlowFile(window);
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
                        } else if (!file.directory() &&
                                !file.path().equals(window.robotRoot + "/logs/latest.log")) {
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
                } else {
                    contextMenuRobotRoot = lastWorkspaceRobotRoot;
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

        if (panningFlowWindowId != null) {
            RobOSWindow window = findWindow(panningFlowWindowId);
            if (window != null) {
                double scale = Math.max(0.25D, window.flowZoom);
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
                    int[] world = flowScreenToWorld(flowWindow, mouseX, mouseY);
                    node.x = Math.max(0, Math.min(4096, world[0] - flowWindow.flowDragOffsetX));
                    node.y = Math.max(0, Math.min(4096, world[1] - flowWindow.flowDragOffsetY));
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

        if (draggingFlowWireWindowId != null) {
            RobOSWindow flowWindow = findWindow(draggingFlowWireWindowId);
            if (flowWindow != null && flowWindow.flowGraph != null) {
                RobOSFlowGraph.Node target = flowNodeAtScreen(flowWindow, mouseX, mouseY);
                if (target != null && flowWindow.connectingFlowNodeId != null &&
                        flowWindow.flowGraph.connect(flowWindow.connectingFlowNodeId, target.id)) {
                    flowWindow.flowDirty = true;
                    flowWindow.status = "NODES CONNECTED";
                    flowWindow.connectingFlowNodeId = null;
                } else if (target == null) {
                    flowWindow.status = "CONNECTION CANCELLED";
                } else {
                    flowWindow.status = "INVALID CONNECTION";
                }
            }
            draggingFlowWireWindowId = null;
            flowWireCandidateWindowId = null;
        } else if (flowWireCandidateWindowId != null) {
            // A simple click on an output arms a connection; the next input click completes it.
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
        for (RobOSWindow window : windows.stream()
                .filter(w -> !w.minimized)
                .sorted(Comparator.comparingInt((RobOSWindow w) -> w.z).reversed()).toList()) {
            if (!inside(mouseX, mouseY, window.x, window.y, window.width, window.height)) continue;
            if (window.type == RobOSWindow.Type.FLOW) {
                int[] bounds = flowCanvasBounds(window);
                if (!inside(mouseX, mouseY, bounds[0], bounds[1], bounds[2], bounds[3])) return true;
                double oldZoom = window.flowZoom;
                double newZoom = Math.max(0.45D, Math.min(2.25D,
                        oldZoom * Math.pow(1.12D, scrollY)));
                if (Math.abs(newZoom - oldZoom) > 1.0E-4D) {
                    double worldX = (mouseX - bounds[0]) / oldZoom - window.flowPanX;
                    double worldY = (mouseY - bounds[1]) / oldZoom - window.flowPanY;
                    window.flowZoom = newZoom;
                    window.flowPanX = (mouseX - bounds[0]) / newZoom - worldX;
                    window.flowPanY = (mouseY - bounds[1]) / newZoom - worldY;
                }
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

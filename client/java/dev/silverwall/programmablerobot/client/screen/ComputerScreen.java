package dev.silverwall.programmablerobot.client.screen;

import dev.silverwall.programmablerobot.network.ComputerActionPayload;
import dev.silverwall.programmablerobot.network.ComputerStatusPayload;
import dev.silverwall.programmablerobot.client.ProgrammableRobotClient;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import com.mojang.blaze3d.platform.InputConstants;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * RobOS: the computer block's screen, drawn as a tiny fake operating system.
 * Same behaviour as before (explorer, editor, autosave, diagnostics, run/stop, logs),
 * plus a live "Robot" window with battery, position, held item and inventory.
 */
public final class ComputerScreen extends Screen {
    // ---- RobOS palette -------------------------------------------------------------
    private static final int INK = 0xFF151A1E;
    private static final int DESK = 0xFF1B242A;
    private static final int BEZEL = 0xFF2A343B;
    private static final int PANEL = 0xFFC3C9CE;
    private static final int HI = 0xFFF4F7F8;
    private static final int LO = 0xFF76808A;
    private static final int CY = 0xFF3FD6E8;
    private static final int CYD = 0xFF0E7F90;
    private static final int AMBER = 0xFFF0B648;
    private static final int RED = 0xFFFF6B6B;
    private static final int SCR = 0xFF0D1519;
    private static final int TXT = 0xFFD3E6EA;
    private static final int DIM = 0xFF4A555D;
    private static final int OK = 0xFF1E8E3E;
    private static final int BAD = 0xFFC62828;

    private static final int TASKBAR = 20;
    private static final int SB_W = 118;
    private static final int GUTTER = 30;
    private static final int ROW_H = 12;
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm");

    private static final String[] ROBOT_PIX = {
            "....xx....", "....##....", ".########.", "#ffffffff#", "#fxxffxxf#",
            "#ffffffff#", "#f######f#", ".########.", "..#....#.."
    };
    private static final String[] BOOT_LINES = {
            "RobOS 1.0", "Memoria ......... ok", "Disco ........... ok",
            "Enlazando robot . ok", "Iniciando escritorio"
    };
    private static final int BOOT_TICKS = 30;

    private record Entry(boolean directory, String path, String displayName) {
        String name() {
            if (displayName != null && !displayName.isBlank()) return displayName;
            int slash = path.lastIndexOf('/');
            return slash < 0 ? path : path.substring(slash + 1);
        }
        String parent() { int slash = path.lastIndexOf('/'); return slash < 0 ? "" : path.substring(0, slash); }
        int depth() { return (int) path.chars().filter(ch -> ch == '/').count(); }
    }

    private record RobotInfo(String root, String name, int battery, boolean running, boolean charging,
                             int x, int y, int z, String facing, String handId, int handCount,
                             String[] ids, int[] counts, List<String> log) {}

    private final BlockPos computerPos;
    private String currentFile, source, status, entriesText;
    private final List<Entry> entries = new ArrayList<>();
    private final Set<String> expanded = new HashSet<>();
    private String selectedPath = "config";
    private MultiLineEditBox editor;
    private int panelX, panelY, panelWidth, panelHeight, menuX, menuY;
    private boolean contextMenu;
    private int promptMode;
    private String promptText = "";
    private String lastEditorValue = "";
    private int autoSaveDelay = 0;
    private boolean autoSaveDirty = false;
    private boolean pendingOpen = false;
    private String lastSaveSent = "";
    private int readOnlyScrollLine = 0;
    private int diagnosticLine = 0;
    private String diagnosticMessage = "";

    // RobOS layout (recomputed in init)
    private int sx, sy, sw, sh, ty;
    private int ex, ey, ew, eh, cx, cy, cw, ch, px, pw;
    private int edBoxY, edBoxH, dockH;
    private int bx, by, bw, bh;
    private boolean showBot;
    private int gridX, gridY, cell;

    // RobOS state
    private boolean botOpen = true;
    private boolean startMenu;
    private boolean booting = true;
    private int bootTicks = 0;
    private int statusTimer = 0;
    private RobotInfo robot;
    private int selSlot = -1;

    public ComputerScreen(BlockPos computerPos, String file, String content, String status, String entries) {
        super(Component.literal("RobOS"));
        this.computerPos = computerPos;
        this.currentFile = file == null ? "config/info.txt" : file;
        this.source = content == null ? "" : content;
        this.status = status == null ? "UNKNOWN" : status;
        this.entriesText = entries == null ? "" : entries;
        expanded.addAll(List.of("", "config"));
        parseEntries();
    }

    private void parseEntries() {
        entries.clear();
        for (String line : entriesText.split("\\R")) {
            String[] parts = line.split("\\|", 3);
            if (parts.length >= 2 && (parts[0].equals("D") || parts[0].equals("F"))) {
                String displayName = parts.length == 3 ? parts[2] : null;
                entries.add(new Entry(parts[0].equals("D"), parts[1], displayName));
            }
        }
        entries.sort(Comparator.comparing(Entry::path, String.CASE_INSENSITIVE_ORDER));
        if (entries.isEmpty()) {
            entries.add(new Entry(true, "config", null));
            entries.add(new Entry(false, "config/info.txt", null));
        }
    }

    private List<Entry> visibleEntries() {
        List<Entry> result = new ArrayList<>();
        for (Entry entry : entries) {
            if (entry.parent().isEmpty() || expanded.contains(entry.parent())) result.add(entry);
        }
        return result;
    }

    private boolean isReadOnly() {
        return "config/info.txt".equals(currentFile) || currentFile.endsWith("logs/latest.log");
    }

    private boolean isMain() { return isMainPath(currentFile); }

    private static boolean isMainPath(String path) {
        return path != null && (path.equals("main.py") || path.endsWith("/main.py"));
    }

    private static String mainPathFor(String path) {
        if (path != null && path.startsWith("@")) {
            int slash = path.indexOf('/');
            if (slash > 0) return path.substring(0, slash) + "/main.py";
        }
        return "config/info.txt";
    }
    private boolean isPythonFile() { return currentFile != null && currentFile.toLowerCase().endsWith(".py"); }

    private static String robotRoot(String path) {
        if (path == null || !path.startsWith("@")) return null;
        int slash = path.indexOf('/');
        return slash < 0 ? path : path.substring(0, slash);
    }

    private String activeRobotRoot() {
        String root = robotRoot(selectedPath);
        if (root == null) root = robotRoot(currentFile);
        if (root == null) {
            for (Entry entry : entries) {
                if (entry.path().startsWith("@") && !entry.path().contains("/")) return entry.path();
            }
        }
        return root;
    }

    private String shownPath() {
        String root = robotRoot(currentFile);
        if (root == null) return currentFile;
        String robotName = root;
        for (Entry entry : entries) {
            if (entry.path().equals(root)) { robotName = entry.name(); break; }
        }
        return robotName + currentFile.substring(root.length());
    }

    @Override
    protected void init() {
        panelWidth = Math.min(860, width - 12);
        panelHeight = Math.min(500, height - 12);
        panelX = (width - panelWidth) / 2;
        panelY = (height - panelHeight) / 2;

        sx = panelX + 6;
        sy = panelY + 6;
        sw = panelWidth - 12;
        sh = panelHeight - 12;
        ty = sy + sh - TASKBAR;

        showBot = botOpen && sw >= 440;
        bw = 172;
        bx = sx + sw - 8 - bw;
        by = sy + 8;
        bh = ty - sy - 16;

        ex = sx + 8;
        ey = sy + 8;
        ew = sw - 16 - (showBot ? bw + 8 : 0);
        eh = ty - sy - 16;
        cx = ex + 4;
        cy = ey + 20;
        cw = ew - 8;
        ch = eh - 24;
        px = cx + SB_W + 5;
        pw = Math.max(120, cw - SB_W - 5);

        dockH = isMain() ? Math.max(0, Math.min(58, ch / 4)) : 0;
        edBoxY = cy + 20;
        edBoxH = Math.max(40, ch - 20 - 14 - (dockH > 0 ? dockH + 4 : 0));

        if (isReadOnly()) {
            editor = null;
            return;
        }
        int editorX = px + GUTTER;
        int editorY = edBoxY + 2;
        int editorWidth = Math.max(80, pw - GUTTER - 2);
        int editorHeight = Math.max(36, edBoxH - 4);
        editor = MultiLineEditBox.builder()
                .setX(editorX).setY(editorY)
                .setTextColor(isPythonFile() ? 0x00000000 : TXT)
                .setTextShadow(false)
                .setCursorColor(CY)
                .setShowBackground(false)
                .setShowDecorations(true)
                .build(font, editorWidth, editorHeight, Component.literal(currentFile));
        editor.setCharacterLimit(32_768);
        editor.setLineLimit(900);
        editor.setValue(source);
        lastEditorValue = source;
        editor.setFocused(!booting);
        addRenderableWidget(editor);
    }

    private String editorValue() { return editor == null ? source : editor.getValue(); }

    private int readOnlyVisibleLines() { return Math.max(1, (edBoxH - 8) / 10); }

    private int maxReadOnlyScrollLine() {
        if (!isReadOnly()) return 0;
        int totalLines = source.split("\\R", -1).length;
        return Math.max(0, totalLines - readOnlyVisibleLines());
    }

    public String currentFile() { return currentFile; }

    public void acceptDiagnostic(String file, int line, String message, int revision) {
        if (file == null || !file.equals(currentFile) || !isPythonFile()) return;
        String currentText = editor == null ? source : editor.getValue();
        if (currentText.hashCode() != revision) return;

        diagnosticLine = Math.max(0, line);
        diagnosticMessage = message == null ? "" : message;
        if (diagnosticLine > 0 && !diagnosticMessage.isBlank()) {
            status = "ERROR · LINE " + diagnosticLine + ": " + diagnosticMessage;
        } else {
            diagnosticLine = 0;
            status = diagnosticMessage.isBlank() ? "PYTHON OK" : diagnosticMessage;
        }
    }

    public void acceptRobotStatus(ComputerStatusPayload p) {
        String root = activeRobotRoot();
        if (root == null || !root.equals(p.robotPath())) return;

        String[] ids = new String[27];
        int[] counts = new int[27];
        for (String part : p.inv().split(";")) {
            String[] f = part.split(",");
            if (f.length != 3) continue;
            try {
                int slot = Integer.parseInt(f[0]);
                if (slot >= 0 && slot < 27) {
                    ids[slot] = f[1];
                    counts[slot] = Integer.parseInt(f[2]);
                }
            } catch (NumberFormatException ignored) {
            }
        }
        String handId = "";
        int handCount = 0;
        String[] hand = p.hand().split(",");
        if (hand.length == 2) {
            handId = hand[0];
            try { handCount = Integer.parseInt(hand[1]); } catch (NumberFormatException ignored) { }
        }
        List<String> log = new ArrayList<>();
        for (String line : p.logTail().split("\\R")) if (!line.isBlank()) log.add(line);
        robot = new RobotInfo(p.robotPath(), p.name(), p.battery(), p.running(), p.charging(),
                p.x(), p.y(), p.z(), p.facing(), handId, handCount, ids, counts, log);
    }

    public boolean matches(BlockPos pos, String file) {
        return computerPos.equals(pos) && currentFile.equals(file);
    }

    public boolean belongsTo(BlockPos pos) {
        return computerPos.equals(pos);
    }

    public void acceptExplorerUpdate(String newEntries) {
        if (newEntries == null || newEntries.equals(entriesText)) return;
        entriesText = newEntries;
        parseEntries();
    }

    public void acceptServerUpdate(String file, String content, String newStatus, String newEntries) {
        if (file == null || !file.equals(currentFile)) return;
        source = content == null ? "" : content;
        status = newStatus == null ? status : newStatus;
        if (newEntries != null && !newEntries.equals(entriesText)) {
            entriesText = newEntries;
            parseEntries();
        }

        if (pendingOpen) {
            if (editor != null) editor.setValue(source);
            lastEditorValue = source;
            lastSaveSent = source;
            autoSaveDirty = false;
            autoSaveDelay = 0;
            readOnlyScrollLine = currentFile.endsWith("logs/latest.log") ? maxReadOnlyScrollLine() : 0;
            pendingOpen = false;
            return;
        }

        if (editor != null) {
            String localText = editor.getValue();
            lastEditorValue = localText;
            if (localText.equals(source)) {
                lastSaveSent = source;
                autoSaveDirty = false;
                autoSaveDelay = 0;
            } else if (!localText.equals(lastSaveSent)) {
                // A late acknowledgement must never overwrite newer text typed locally.
                autoSaveDirty = true;
                autoSaveDelay = 0;
            }
        }
    }

    @Override
    public void onClose() {
        if (promptMode != 0) Minecraft.getInstance().onTextInputFocusChange(this, false);
        ProgrammableRobotClient.clearActiveScreen(this);
        super.onClose();
    }

    private void finishBoot() {
        booting = false;
        if (editor != null && promptMode == 0) editor.setFocused(true);
    }

    @Override
    public void tick() {
        super.tick();
        if (booting) {
            if (++bootTicks >= BOOT_TICKS) finishBoot();
        }

        if (++statusTimer >= 10) {
            statusTimer = 0;
            String root = activeRobotRoot();
            if (root != null) {
                ClientPlayNetworking.send(new ComputerActionPayload(computerPos, "status", root + "/main.py", ""));
            }
        }

        if (editor == null || isReadOnly()) return;
        String value = editor.getValue();
        if (!value.equals(lastEditorValue)) {
            lastEditorValue = value;
            diagnosticLine = 0;
            diagnosticMessage = "";
            status = "CHECKING...";
            autoSaveDirty = true;
            autoSaveDelay = 0;
        } else if (autoSaveDirty && ++autoSaveDelay >= 12) {
            autoSaveDirty = false;
            autoSaveDelay = 0;
            source = value;
            lastSaveSent = value;
            ClientPlayNetworking.send(new ComputerActionPayload(computerPos, "save", currentFile, source));
            status = "AUTO-SAVED";
        }
    }

    private void saveBeforeFileOperation() {
        if (editor != null && !editor.getValue().equals(source)) {
            source = editor.getValue();
            ClientPlayNetworking.send(new ComputerActionPayload(computerPos, "save", currentFile, source));
        }
    }

    private void prepareFileSwitch(String path) {
        contextMenu = false;
        currentFile = path;
        source = "";
        lastEditorValue = "";
        lastSaveSent = "";
        pendingOpen = true;
        autoSaveDirty = false;
        autoSaveDelay = 0;
        readOnlyScrollLine = 0;
        clearWidgets();
        init();
    }

    private void openFile(String path) {
        saveBeforeFileOperation();
        prepareFileSwitch(path);
        status = "OPENING " + path;
        ClientPlayNetworking.send(new ComputerActionPayload(computerPos, "open", path, ""));
    }

    private void send(String action) {
        if (isReadOnly() || editor == null) return;
        if ((action.equals("run") || action.equals("stop")) && !isMain()) return;
        source = editor.getValue();
        status = switch (action) {
            case "run" -> "STARTING...";
            case "stop" -> "STOPPING...";
            default -> "SAVING...";
        };
        ClientPlayNetworking.send(new ComputerActionPayload(computerPos, action, currentFile, source));
    }

    private String contextDirectory() {
        Entry selected = entries.stream().filter(e -> e.path().equals(selectedPath)).findFirst().orElse(null);
        if (selected == null) return "";
        return selected.directory() ? selected.path() : selected.parent();
    }

    private void openPrompt(int mode) {
        contextMenu = false;
        promptMode = mode;
        promptText = "";

        // The code editor must stop owning keyboard focus while the modal name field is open.
        if (editor != null) editor.setFocused(false);
        clearFocus();
        Minecraft.getInstance().onTextInputFocusChange(this, true);
    }

    private void closePrompt(boolean restoreEditorFocus) {
        if (promptMode == 0) return;
        promptMode = 0;
        Minecraft.getInstance().onTextInputFocusChange(this, false);
        if (restoreEditorFocus && editor != null) {
            setInitialFocus(editor);
        } else {
            clearFocus();
        }
    }

    private void submitPrompt() {
        int mode = promptMode;
        String name = promptText.strip();
        if (name.isEmpty() || name.contains("/") || name.contains("\\") ||
                name.equals(".") || name.equals("..") || !name.matches("[A-Za-z0-9 _.-]{1,40}")) {
            status = "INVALID NAME — USE LETTERS, NUMBERS, _ . -";
            return;
        }

        String path = contextDirectory().isBlank() ? name : contextDirectory() + "/" + name;
        if (mode == 1) {
            if (!name.contains(".")) path += ".py";
            if (!path.endsWith(".py") && !path.endsWith(".txt")) {
                status = "USE .PY OR .TXT";
                return;
            }
        }

        saveBeforeFileOperation();
        if (mode == 1) {
            String previousFile = currentFile;
            closePrompt(false);
            prepareFileSwitch(path);
            ClientPlayNetworking.send(new ComputerActionPayload(computerPos, "create_file", path, previousFile));
            status = "CREATING " + path;
        } else {
            closePrompt(true);
            ClientPlayNetworking.send(new ComputerActionPayload(computerPos, "create_dir", path, currentFile));
            status = "CREATING FOLDER";
        }
    }

    private void deleteSelected() {
        contextMenu = false;
        if (selectedPath == null || selectedPath.isBlank() ||
                isMainPath(selectedPath) || selectedPath.equals("config/info.txt") ||
                selectedPath.endsWith("logs/latest.log") ||
                (selectedPath.startsWith("@") && !selectedPath.contains("/"))) {
            status = "THIS ITEM IS PROTECTED";
            return;
        }
        saveBeforeFileOperation();
        String activeFile = currentFile;
        boolean deletingActive = activeFile.equals(selectedPath) || activeFile.startsWith(selectedPath + "/");
        String fallbackMain = mainPathFor(activeFile);
        if (deletingActive) prepareFileSwitch(fallbackMain);
        ClientPlayNetworking.send(new ComputerActionPayload(computerPos, "delete", selectedPath,
                deletingActive ? fallbackMain : activeFile));
        status = "DELETING " + selectedPath;
    }

    private void copyLog() {
        if (!currentFile.endsWith("logs/latest.log")) return;
        Minecraft.getInstance().keyboardHandler.setClipboard(source);
        status = "LOG COPIED TO CLIPBOARD";
    }

    private void toggleRobotWindow() {
        botOpen = !botOpen;
        startMenu = false;
        String keep = editor == null ? source : editor.getValue();
        if (editor != null) source = keep;
        clearWidgets();
        init();
    }

    // ---- input ------------------------------------------------------------------------

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x();
        double mouseY = event.y();
        // Read the raw mouse button from MouseInput, not the compatibility accessor on Click.
        int button = event.buttonInfo().button();
        boolean leftClick = button == InputConstants.MOUSE_BUTTON_LEFT;
        boolean rightClick = button == InputConstants.MOUSE_BUTTON_RIGHT;

        if (booting) {
            finishBoot();
            return true;
        }
        if (promptMode != 0) return true;

        // Start menu popup.
        if (startMenu && leftClick) {
            int mx = sx + 3, my = ty - 52;
            if (inside(mouseX, mouseY, mx, my, 132, 50)) {
                int item = (int) ((mouseY - my - 2) / 16.0);
                startMenu = false;
                if (item == 1 && sw >= 440) toggleRobotWindow();
                else if (item == 2) onClose();
                return true;
            }
            startMenu = false;
        }

        // Taskbar.
        if (leftClick && mouseY >= ty) {
            if (inside(mouseX, mouseY, sx + 3, ty + 2, 58, 16)) {
                startMenu = !startMenu;
            } else if (sw >= 440 && inside(mouseX, mouseY, sx + 126, ty + 2, 54, 16)) {
                toggleRobotWindow();
            }
            return true;
        }

        if (contextMenu && leftClick) {
            if (inside(mouseX, mouseY, menuX, menuY, 156, 72)) {
                int item = (int) ((mouseY - menuY) / 24.0);
                contextMenu = false;
                if (item == 0) openPrompt(1);
                else if (item == 1) openPrompt(2);
                else deleteSelected();
                return true;
            }
            contextMenu = false;
        }

        int listTop = cy + 16;
        boolean inExplorer = inside(mouseX, mouseY, cx, cy, SB_W, ch);
        if (rightClick && inExplorer) {
            int row = (int) ((mouseY - listTop) / (double) ROW_H);
            List<Entry> visible = visibleEntries();
            if (row >= 0 && row < visible.size()) selectedPath = visible.get(row).path();
            menuX = Math.max(0, Math.min((int) mouseX, width - 156));
            menuY = Math.max(0, Math.min((int) mouseY, height - 72));
            contextMenu = true;
            return true;
        }

        if (leftClick && inExplorer && mouseY >= listTop) {
            int row = (int) ((mouseY - listTop) / (double) ROW_H);
            List<Entry> visible = visibleEntries();
            if (row >= 0 && row < visible.size()) {
                Entry entry = visible.get(row);
                selectedPath = entry.path();
                if (entry.directory()) {
                    if (!expanded.add(entry.path())) expanded.remove(entry.path());
                } else {
                    openFile(entry.path());
                }
            }
            return true;
        }

        if (leftClick && currentFile.endsWith("logs/latest.log") &&
                inside(mouseX, mouseY, px, cy, 92, 16)) {
            copyLog();
            return true;
        }

        if (leftClick && isMain()) {
            if (inside(mouseX, mouseY, px, cy, 50, 16)) { send("save"); return true; }
            if (inside(mouseX, mouseY, px + 54, cy, 58, 16)) { send("run"); return true; }
            if (inside(mouseX, mouseY, px + 116, cy, 52, 16)) { send("stop"); return true; }
        }

        if (leftClick && !isMain() && !isReadOnly() && inside(mouseX, mouseY, px, cy, 50, 16)) {
            send("save");
            return true;
        }

        // Robot inventory slots.
        if (leftClick && showBot && robot != null && cell > 0 &&
                inside(mouseX, mouseY, gridX, gridY, cell * 9, cell * 3)) {
            int col = (int) ((mouseX - gridX) / cell);
            int row = (int) ((mouseY - gridY) / cell);
            int slot = row * 9 + col;
            selSlot = slot == selSlot ? -1 : slot;
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        boolean inTextPane = inside(mouseX, mouseY, px, edBoxY, pw, edBoxH);
        if (isReadOnly() && inTextPane) {
            int delta = (int) Math.round(scrollY * 3.0D);
            if (delta != 0) {
                readOnlyScrollLine = Math.max(0, Math.min(maxReadOnlyScrollLine(), readOnlyScrollLine - delta));
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (booting) {
            finishBoot();
            return true;
        }
        if (promptMode != 0) {
            if (event.isEscape()) {
                closePrompt(true);
                return true;
            }
            if (event.isConfirmation()) {
                submitPrompt();
                return true;
            }
            if (event.key() == InputConstants.KEY_BACKSPACE) {
                if (!promptText.isEmpty()) {
                    int lastCodePoint = promptText.codePointBefore(promptText.length());
                    promptText = promptText.substring(0, promptText.length() -
                            Character.charCount(lastCodePoint));
                }
                return true;
            }
            return true;
        }
        if ((contextMenu || startMenu) && event.isEscape()) {
            contextMenu = false;
            startMenu = false;
            return true;
        }
        if (event.key() == InputConstants.KEY_TAB && editor != null && !isReadOnly() &&
                editor.isFocused() && !contextMenu) {
            insertEditorIndent();
            return true;
        }
        if (event.isCopy() && currentFile.endsWith("logs/latest.log")) {
            copyLog();
            return true;
        }
        return super.keyPressed(event);
    }

    private void insertEditorIndent() {
        try {
            // MultiLineEditBox delegates editing to its internal multiline text field.
            // Resolve insertText(String) reflectively so this remains compatible with
            // Minecraft 26.4 mappings without hard-coding the internal field's class.
            Class<?> current = editor.getClass();
            while (current != null) {
                for (Field field : current.getDeclaredFields()) {
                    field.setAccessible(true);
                    Object inner = field.get(editor);
                    if (inner == null) continue;

                    Class<?> innerType = inner.getClass();
                    while (innerType != null) {
                        try {
                            Method insert = innerType.getDeclaredMethod("insertText", String.class);
                            insert.setAccessible(true);
                            insert.invoke(inner, "    ");
                            status = "INDENTED";
                            return;
                        } catch (NoSuchMethodException ignored) {
                            innerType = innerType.getSuperclass();
                        }
                    }
                }
                current = current.getSuperclass();
            }
            status = "TAB INSERTION FAILED";
        } catch (ReflectiveOperationException | RuntimeException exception) {
            status = "TAB INSERTION FAILED";
        }
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (booting) return true;
        if (promptMode != 0) {
            String typed = event.codepointAsString();
            if (!typed.isEmpty() && promptText.codePointCount(0, promptText.length()) < 40) {
                int cp = typed.codePointAt(0);
                if (Character.isLetterOrDigit(cp) || cp == ' ' || cp == '_' || cp == '.' || cp == '-') {
                    promptText += typed;
                }
            }
            return true;
        }
        return super.charTyped(event);
    }

    // ---- drawing helpers -----------------------------------------------------------------

    private static void bevel(GuiGraphicsExtractor g, int x, int y, int w, int h, int face) {
        g.fill(x, y, x + w, y + h, INK);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, face);
        g.fill(x + 1, y + 1, x + w - 1, y + 2, HI);
        g.fill(x + 1, y + 1, x + 2, y + h - 1, HI);
        g.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, LO);
        g.fill(x + w - 2, y + 1, x + w - 1, y + h - 1, LO);
    }

    private static void sunk(GuiGraphicsExtractor g, int x, int y, int w, int h, int face) {
        g.fill(x, y, x + w, y + h, face);
        g.fill(x, y, x + w, y + 1, LO);
        g.fill(x, y, x + 1, y + h, LO);
        g.fill(x, y + h - 1, x + w, y + h, HI);
        g.fill(x + w - 1, y, x + w, y + h, HI);
    }

    private static void screenInset(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, 0xFF000000);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, SCR);
        g.fill(x + 1, y + h - 1, x + w, y + h, 0xFF2C3A42);
        g.fill(x + w - 1, y + 1, x + w, y + h, 0xFF2C3A42);
    }

    private void button(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, int face, int text) {
        bevel(g, x, y, w, h, face);
        g.text(font, label, x + (w - font.width(label)) / 2, y + (h - 8) / 2, text, false);
    }

    private void titleBar(GuiGraphicsExtractor g, int x, int y, int w, String title) {
        g.fill(x + 3, y + 3, x + w - 3, y + 16, INK);
        g.text(font, title, x + 8, y + 6, CY, false);
    }

    private static void pix(GuiGraphicsExtractor g, String[] rows, int x, int y, int s,
                            int outline, int face, int accent) {
        for (int r = 0; r < rows.length; r++) {
            String row = rows[r];
            for (int c = 0; c < row.length(); c++) {
                int color = switch (row.charAt(c)) {
                    case '#' -> outline;
                    case 'f' -> face;
                    case 'x' -> accent;
                    default -> 0;
                };
                if (color != 0) g.fill(x + c * s, y + r * s, x + (c + 1) * s, y + (r + 1) * s, color);
            }
        }
    }

    private static String itemName(String id) {
        if (id == null || id.isEmpty()) return "";
        String raw = id.substring(id.indexOf(':') + 1).replace('_', ' ');
        return raw.isEmpty() ? raw : Character.toUpperCase(raw.charAt(0)) + raw.substring(1);
    }

    private static int itemColor(String id) {
        int h = id.hashCode() * 0x9E3779B1;
        int r = 70 + ((h >>> 16) & 0x7F);
        int gr = 70 + ((h >>> 8) & 0x7F);
        int b = 70 + (h & 0x7F);
        return 0xFF000000 | (r << 16) | (gr << 8) | b;
    }

    private static String facingName(String f) {
        return switch (f) {
            case "north" -> "Norte";
            case "south" -> "Sur";
            case "east" -> "Este";
            case "west" -> "Oeste";
            default -> f;
        };
    }

    // ---- rendering ---------------------------------------------------------------------

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        // Monitor.
        graphics.fill(0, 0, width, height, 0xB0000000);
        graphics.fill(panelX - 2, panelY - 2, panelX + panelWidth + 2, panelY + panelHeight + 2, 0xFF05080A);
        graphics.fill(panelX, panelY, panelX + panelWidth, panelY + panelHeight, BEZEL);
        graphics.fill(sx - 1, sy - 1, sx + sw + 1, sy + sh + 1, 0xFF000000);
        graphics.fill(sx, sy, sx + sw, sy + sh, DESK);

        drawDesktop(graphics);
        drawEditorWindow(graphics);
        if (showBot) drawRobotWindow(graphics);
        drawTaskbar(graphics);

        if (editor != null && isPythonFile()) drawPythonSyntax(graphics);
        super.extractRenderState(graphics);

        drawEditorLabels(graphics);

        if (startMenu) {
            int mx = sx + 3, my = ty - 52;
            bevel(graphics, mx, my, 132, 50, PANEL);
            String[] items = {"Editor de código", showBot ? "Ocultar robot" : "Estado del robot", "Apagar"};
            for (int i = 0; i < items.length; i++) {
                graphics.text(font, items[i], mx + 10, my + 7 + i * 16, i == 2 ? BAD : INK, false);
            }
        }

        if (contextMenu) {
            bevel(graphics, menuX, menuY, 156, 72, PANEL);
            graphics.text(font, "Nuevo archivo...", menuX + 8, menuY + 8, INK, false);
            graphics.text(font, "Nueva carpeta...", menuX + 8, menuY + 32, INK, false);
            graphics.text(font, "Eliminar", menuX + 8, menuY + 56, BAD, false);
        }

        if (promptMode != 0) {
            graphics.fill(sx, sy, sx + sw, sy + sh, 0xCC000000);
            int dx = sx + sw / 2 - 125;
            int dy = sy + sh / 2 - 34;
            bevel(graphics, dx, dy, 250, 70, PANEL);
            titleBar(graphics, dx, dy, 250, promptMode == 1 ? "Nuevo archivo" : "Nueva carpeta");
            sunk(graphics, dx + 10, dy + 24, 230, 18, SCR);
            graphics.text(font, promptText + "_", dx + 15, dy + 29, CY, false);
            graphics.text(font, "ENTER crea   ESC cancela", dx + 10, dy + 52, DIM, false);
        }

        if (booting) drawBoot(graphics);
    }

    private void drawDesktop(GuiGraphicsExtractor g) {
        for (int x = sx; x < sx + sw; x += 24) g.fill(x, sy, x + 1, ty, 0x0DFFFFFF);
        for (int y = sy; y < ty; y += 24) g.fill(sx, y, sx + sw, y + 1, 0x0DFFFFFF);
        pix(g, ROBOT_PIX, sx + sw - 130, ty - 120, 10, 0x1AB9C1C8, 0x10B9C1C8, 0x1A3FD6E8);
    }

    private void drawEditorWindow(GuiGraphicsExtractor g) {
        bevel(g, ex, ey, ew, eh, PANEL);
        titleBar(g, ex, ey, ew, "Editor de código");
        String shown = shownPath();
        while (font.width(shown) > ew / 2 && shown.length() > 6) shown = shown.substring(1);
        g.text(font, shown, ex + ew - 8 - font.width(shown), ey + 6, 0xFF8FA0A8, false);

        // Explorer.
        sunk(g, cx, cy, SB_W, ch, PANEL);
        g.text(font, "robot/", cx + 6, cy + 4, DIM, false);
        List<Entry> visible = visibleEntries();
        int maxRows = Math.max(0, (ch - 18) / ROW_H);
        for (int i = 0; i < Math.min(visible.size(), maxRows); i++) {
            Entry entry = visible.get(i);
            int y = cy + 16 + i * ROW_H;
            boolean selected = entry.path().equals(selectedPath);
            if (selected) g.fill(cx + 2, y - 2, cx + SB_W - 2, y + 10, INK);
            int x = cx + 6 + entry.depth() * 8;
            String icon = entry.directory() ? (expanded.contains(entry.path()) ? "▾" : "▸") : "·";
            int color = selected ? CY : entry.directory() ? 0xFF8A5A00 : entry.path().endsWith(".py") ? CYD : INK;
            String label = icon + " " + entry.name();
            while (font.width(label) > SB_W - 8 - entry.depth() * 8 && label.length() > 4) {
                label = label.substring(0, label.length() - 2) + ".";
            }
            g.text(font, label, x, y, color, false);
        }

        // Toolbar.
        if (isMain()) {
            button(g, px, cy, 50, 16, "Guardar", PANEL, INK);
            button(g, px + 54, cy, 58, 16, "Ejecutar", 0xFF7EE7F2, INK);
            button(g, px + 116, cy, 52, 16, "Detener", 0xFFF3C978, INK);
        } else if (!isReadOnly()) {
            button(g, px, cy, 50, 16, "Guardar", PANEL, INK);
        } else if (currentFile.endsWith("logs/latest.log")) {
            button(g, px, cy, 92, 16, "Copiar registro", PANEL, INK);
        }

        boolean running = robot != null && robot.running();
        String chip = robot == null ? "Sin enlace" : robot.charging() ? "Cargando" : running ? "Ejecutando" : "Detenido";
        int chipW = font.width(chip) + 22;
        int chipX = px + pw - chipW;
        g.fill(chipX, cy + 1, chipX + chipW, cy + 15, INK);
        g.fill(chipX + 6, cy + 5, chipX + 11, cy + 10, running ? CY : robot != null && robot.charging() ? AMBER : 0xFF5E6B73);
        g.text(font, chip, chipX + 16, cy + 4, running ? CY : 0xFF8FA0A8, false);

        // Editor / viewer well.
        screenInset(g, px, edBoxY, pw, edBoxH);

        if (isReadOnly()) drawReadOnly(g);

        // Log dock.
        if (dockH > 0) {
            int dy = edBoxY + edBoxH + 4;
            screenInset(g, px, dy, pw, dockH);
            g.enableScissor(px + 2, dy + 2, px + pw - 2, dy + dockH - 2);
            List<String> lines = robot == null ? List.of() : robot.log();
            int rows = Math.max(1, (dockH - 6) / 10);
            int start = Math.max(0, lines.size() - rows);
            for (int i = start; i < lines.size(); i++) {
                String line = lines.get(i);
                int color = line.contains("ERROR") ? RED : line.contains("[RUN]") || line.contains("[POWER]") ? CY : 0xFF9FC2CA;
                g.text(font, line, px + 6, dy + 4 + (i - start) * 10, color, false);
            }
            if (lines.isEmpty()) g.text(font, "Sin mensajes del robot todavía.", px + 6, dy + 4, 0xFF5F7882, false);
            g.disableScissor();
        }
    }

    private void drawEditorLabels(GuiGraphicsExtractor g) {
        int sy2 = cy + ch - 11;
        boolean error = status.startsWith("ERROR");
        g.text(font, "● " + status, px, sy2, error ? BAD : OK, false);
        if (diagnosticLine > 0 && !diagnosticMessage.isBlank() && isPythonFile()) {
            String diagnostic = "▲ " + diagnosticMessage;
            int maxWidth = Math.max(40, pw - font.width("● " + status) - 16);
            while (font.width(diagnostic) > maxWidth && diagnostic.length() > 4) {
                diagnostic = diagnostic.substring(0, diagnostic.length() - 4) + "...";
            }
            g.text(font, diagnostic, px + font.width("● " + status) + 12, sy2, BAD, false);
        }
    }

    private void drawReadOnly(GuiGraphicsExtractor g) {
        String[] lines = source.split("\\R", -1);
        int viewX = px + 6;
        int viewY = edBoxY + 4;
        int viewRight = px + pw - 10;
        int viewBottom = edBoxY + edBoxH - 4;
        int visibleLines = readOnlyVisibleLines();
        int maxScroll = Math.max(0, lines.length - visibleLines);
        readOnlyScrollLine = Math.max(0, Math.min(maxScroll, readOnlyScrollLine));

        g.enableScissor(viewX, viewY, viewRight, viewBottom);
        for (int i = readOnlyScrollLine; i < Math.min(lines.length, readOnlyScrollLine + visibleLines); i++) {
            String line = lines[i];
            int lineY = viewY + (i - readOnlyScrollLine) * 10;
            if ("config/info.txt".equals(currentFile)) {
                drawInfoLine(g, line, viewX, lineY);
            } else {
                if (line.length() > 100) line = line.substring(0, 97) + "...";
                int color = line.contains("[ERROR]") ? RED : 0xFFB7C5D3;
                g.text(font, line, viewX, lineY, color, false);
            }
        }
        g.disableScissor();

        if (maxScroll > 0) {
            int trackX = px + pw - 6;
            int trackHeight = Math.max(18, viewBottom - viewY);
            int thumbHeight = Math.max(18, trackHeight * visibleLines / Math.max(visibleLines, lines.length));
            int thumbTravel = trackHeight - thumbHeight;
            int thumbY = viewY + (thumbTravel * readOnlyScrollLine / maxScroll);
            g.fill(trackX, viewY, trackX + 3, viewBottom, 0xFF252B35);
            g.fill(trackX, thumbY, trackX + 3, thumbY + thumbHeight, CYD);
        }
    }

    private void drawRobotWindow(GuiGraphicsExtractor g) {
        bevel(g, bx, by, bw, bh, PANEL);
        titleBar(g, bx, by, bw, "Robot");
        int x = bx + 8;
        int y = by + 22;

        if (robot == null) {
            pix(g, ROBOT_PIX, x, y, 2, INK, 0xFF8F979E, LO);
            g.text(font, "Sin enlace", x + 26, y + 5, INK, false);
            g.text(font, "Coloca un robot a menos", x, y + 28, DIM, false);
            g.text(font, "de 3 bloques del PC.", x, y + 39, DIM, false);
            return;
        }

        pix(g, ROBOT_PIX, x, y, 2, INK, 0xFFB9C1C8, CY);
        String name = robot.name();
        while (font.width(name) > bw - 44 && name.length() > 3) name = name.substring(0, name.length() - 2) + ".";
        g.text(font, name, x + 26, y + 5, INK, false);
        y += 24;

        // Status box.
        sunk(g, bx + 6, y, bw - 12, 44, PANEL);
        g.text(font, "Posición", x, y + 5, DIM, false);
        String pos = robot.x() + ", " + robot.y() + ", " + robot.z();
        g.text(font, pos, bx + bw - 10 - font.width(pos), y + 5, INK, false);
        g.text(font, "Mirando", x, y + 17, DIM, false);
        String face = facingName(robot.facing());
        g.text(font, face, bx + bw - 10 - font.width(face), y + 17, INK, false);
        g.text(font, "Energía", x, y + 30, DIM, false);
        int barX = x + 46, barW = bw - 16 - 46 - 28;
        g.fill(barX, y + 28, barX + barW, y + 39, INK);
        int pct = Math.max(0, Math.min(100, robot.battery()));
        int fillColor = pct <= 10 ? RED : pct <= 20 ? AMBER : CY;
        g.fill(barX + 2, y + 30, barX + 2 + (barW - 4) * pct / 100, y + 37, fillColor);
        String pctText = pct + "%";
        g.text(font, pctText, bx + bw - 10 - font.width(pctText), y + 30, INK, false);
        y += 50;

        // Hand.
        g.text(font, "En la mano", x, y, INK, false);
        y += 11;
        sunk(g, x, y, 20, 20, 0xFF8F979E);
        if (!robot.handId().isEmpty()) {
            g.fill(x + 4, y + 4, x + 16, y + 16, itemColor(robot.handId()));
            g.text(font, itemName(robot.handId()) + (robot.handCount() > 1 ? " ×" + robot.handCount() : ""),
                    x + 26, y + 6, INK, false);
        } else {
            g.text(font, "Vacía", x + 26, y + 6, DIM, false);
        }
        y += 26;

        // Inventory.
        g.text(font, "Inventario", x, y, INK, false);
        y += 11;
        cell = Math.max(10, Math.min(17, (bw - 16) / 9));
        gridX = x;
        gridY = y;
        for (int i = 0; i < 27; i++) {
            int sxp = gridX + (i % 9) * cell;
            int syp = gridY + (i / 9) * cell;
            sunk(g, sxp, syp, cell - 1, cell - 1, 0xFF8F979E);
            String id = robot.ids()[i];
            if (id != null) {
                g.fill(sxp + 3, syp + 3, sxp + cell - 4, syp + cell - 4, itemColor(id));
                int count = robot.counts()[i];
                if (count > 1 && cell >= 15) {
                    String c = Integer.toString(count);
                    g.text(font, c, sxp + cell - 2 - font.width(c), syp + cell - 10, 0xFFFFFFFF, true);
                }
            }
            if (i == selSlot) {
                g.fill(sxp, syp, sxp + cell - 1, syp + 1, CY);
                g.fill(sxp, syp + cell - 2, sxp + cell - 1, syp + cell - 1, CY);
                g.fill(sxp, syp, sxp + 1, syp + cell - 1, CY);
                g.fill(sxp + cell - 2, syp, sxp + cell - 1, syp + cell - 1, CY);
            }
        }
        y += cell * 3 + 4;
        String detail = "Toca un espacio para ver qué hay.";
        if (selSlot >= 0 && selSlot < 27) {
            String id = robot.ids()[selSlot];
            detail = id == null ? "Espacio vacío" : itemName(id) + " ×" + robot.counts()[selSlot];
        }
        g.text(font, detail, x, y, selSlot >= 0 ? INK : DIM, false);
    }

    private void drawTaskbar(GuiGraphicsExtractor g) {
        g.fill(sx, ty, sx + sw, sy + sh, PANEL);
        g.fill(sx, ty, sx + sw, ty + 1, INK);
        g.fill(sx, ty + 1, sx + sw, ty + 2, HI);

        button(g, sx + 3, ty + 2, 58, 16, "", startMenu ? 0xFFD8DDE1 : PANEL, INK);
        pix(g, ROBOT_PIX, sx + 7, ty + 6, 1, INK, 0xFFB9C1C8, CYD);
        g.text(font, "RobOS", sx + 20, ty + 6, INK, false);

        button(g, sx + 66, ty + 2, 54, 16, "Editor", 0xFFD8DDE1, INK);
        if (sw >= 440) button(g, sx + 126, ty + 2, 54, 16, "Robot", showBot ? 0xFFD8DDE1 : PANEL, INK);

        String clock = LocalTime.now().format(CLOCK);
        String battery = robot == null ? "" : robot.battery() + "%  ";
        int trayW = font.width(clock) + font.width(battery) + 24;
        int trayX = sx + sw - trayW - 4;
        sunk(g, trayX, ty + 3, trayW, 14, PANEL);
        boolean running = robot != null && robot.running();
        g.fill(trayX + 6, ty + 8, trayX + 11, ty + 13, running ? CY : 0xFF5E6B73);
        g.text(font, battery + clock, trayX + 16, ty + 6, INK, false);
    }

    private void drawBoot(GuiGraphicsExtractor g) {
        g.fill(sx, sy, sx + sw, sy + sh, 0xFF05080A);
        int mid = sx + sw / 2;
        int top = sy + sh / 2 - 60;
        pix(g, ROBOT_PIX, mid - 35, top, 7, 0xFF9FE7F0, 0xFF05080A, 0xFF9FE7F0);
        int shown = Math.min(BOOT_LINES.length, bootTicks / 5 + 1);
        for (int i = 0; i < shown; i++) {
            g.text(font, BOOT_LINES[i], mid - 80, top + 76 + i * 11, 0xFF9FE7F0, false);
        }
        int barX = mid - 80, barY = top + 76 + BOOT_LINES.length * 11 + 8;
        g.fill(barX, barY, barX + 160, barY + 8, 0xFF9FE7F0);
        g.fill(barX + 1, barY + 1, barX + 159, barY + 7, 0xFF05080A);
        g.fill(barX + 2, barY + 2, barX + 2 + 156 * Math.min(bootTicks, BOOT_TICKS) / BOOT_TICKS, barY + 6, 0xFF9FE7F0);
        g.text(font, "Toca para saltar", mid - font.width("Toca para saltar") / 2, barY + 16, 0xFF3C6A70, false);
    }

    private static final Set<String> PY_KEYWORDS = Set.of(
            "def", "class", "return", "yield", "async", "await", "if", "elif", "else",
            "for", "while", "break", "continue", "try", "except", "finally", "raise",
            "with", "pass", "lambda", "global", "nonlocal", "assert", "del",
            "in", "is", "not", "and", "or", "match", "case"
    );
    private static final Set<String> PY_BUILTINS = Set.of(
            "print", "len", "range", "str", "int", "float", "bool", "list", "dict",
            "tuple", "set", "sum", "min", "max", "abs", "round", "enumerate", "zip",
            "map", "filter", "open", "type", "super", "object", "isinstance", "hasattr", "say"
    );
    private static final Set<String> ROBOT_API = Set.of(
            "move", "look", "looking", "hit", "break_block", "mine", "use", "fix_position",
            "place_block", "surround", "jump", "coords", "inv", "equip", "drop", "transfer",
            "name", "sleep", "log"
    );

    private void drawPythonSyntax(GuiGraphicsExtractor graphics) {
        if (editor == null) return;
        int editorX = px + GUTTER;
        int editorY = edBoxY + 2;
        int editorWidth = Math.max(80, pw - GUTTER - 2);
        int editorHeight = Math.max(36, edBoxH - 4);
        int gutterX = px + 2;
        int textX = editorX + 4;
        int textY = editorY + 4;
        int lineHeight = font.lineHeight;
        double scroll = editor.scrollAmount();
        int firstLine = Math.max(0, (int) (scroll / lineHeight));
        int scrollOffset = (int) (scroll - (double) firstLine * lineHeight);
        String[] lines = editor.getValue().split("\\n", -1);

        graphics.fill(gutterX, editorY, editorX, editorY + editorHeight, 0xFF111A20);
        graphics.fill(editorX - 1, editorY, editorX, editorY + editorHeight, 0xFF283241);
        graphics.enableScissor(gutterX, textY, editorX + editorWidth - 8, editorY + editorHeight - 4);
        for (int lineIndex = firstLine; lineIndex < lines.length; lineIndex++) {
            int y = textY + (lineIndex - firstLine) * lineHeight - scrollOffset;
            if (y >= editorY + editorHeight - 5) break;

            boolean errorLine = diagnosticLine == lineIndex + 1;
            if (errorLine) {
                graphics.fill(gutterX, y - 2, px + pw - 4, y + lineHeight, 0x663F151B);
            }

            String number = Integer.toString(lineIndex + 1);
            int numberColor = errorLine ? RED : 0xFF4F6670;
            graphics.text(font, number, editorX - 8 - font.width(number), y, numberColor, false);
            drawPythonLine(graphics, lines[lineIndex], textX, y);
        }
        graphics.disableScissor();
    }

    private void drawPythonLine(GuiGraphicsExtractor graphics, String line, int startX, int y) {
        int i = 0;
        int x = startX;
        while (i < line.length()) {
            int begin = i;
            char ch = line.charAt(i);
            int color;

            if (ch == '#') {
                color = 0xFF6B8590;
                i = line.length();
            } else if (ch == '\'' || ch == '"') {
                color = 0xFFF0C674;
                boolean triple = i + 2 < line.length() &&
                        line.charAt(i + 1) == ch && line.charAt(i + 2) == ch;
                i += triple ? 3 : 1;
                while (i < line.length()) {
                    if (line.charAt(i) == '\\') {
                        i = Math.min(line.length(), i + 2);
                        continue;
                    }
                    if (line.charAt(i) == ch) {
                        if (!triple) { i++; break; }
                        if (i + 2 < line.length() && line.charAt(i + 1) == ch && line.charAt(i + 2) == ch) {
                            i += 3;
                            break;
                        }
                    }
                    i++;
                }
            } else if (Character.isDigit(ch)) {
                color = 0xFF9BE37A;
                i++;
                while (i < line.length()) {
                    char n = line.charAt(i);
                    if (Character.isLetterOrDigit(n) || n == '_' || n == '.') i++;
                    else break;
                }
            } else if (Character.isJavaIdentifierStart(ch)) {
                i++;
                while (i < line.length() && Character.isJavaIdentifierPart(line.charAt(i))) i++;
                String word = line.substring(begin, i);
                int next = i;
                while (next < line.length() && Character.isWhitespace(line.charAt(next))) next++;
                boolean call = next < line.length() && line.charAt(next) == '(';
                if (word.equals("import") || word.equals("from") || word.equals("as") ||
                        PY_KEYWORDS.contains(word)) {
                    color = 0xFFFF8FA3;
                } else if (word.equals("True") || word.equals("False") || word.equals("None")) {
                    color = AMBER;
                } else if (call && ROBOT_API.contains(word)) {
                    color = CY;
                } else if (PY_BUILTINS.contains(word)) {
                    color = 0xFFC9A7FF;
                } else {
                    color = TXT;
                }
            } else {
                i++;
                color = "+-=*/%<>!&|^~".indexOf(ch) >= 0 ? 0xFFD19A66 : 0xFF8FA0A8;
            }

            String token = line.substring(begin, i);
            graphics.text(font, token, x, y, color, false);
            x += font.width(token);
        }
    }

    private void drawInfoLine(GuiGraphicsExtractor graphics, String line, int x, int y) {
        final int defaultColor = 0xFFB7C5D3;
        int color = defaultColor;
        StringBuilder segment = new StringBuilder();
        int drawX = x;

        for (int i = 0; i < line.length(); i++) {
            char current = line.charAt(i);
            if (current == '\u00A7' && i + 1 < line.length()) {
                if (!segment.isEmpty()) {
                    String value = segment.toString();
                    graphics.text(font, value, drawX, y, color, false);
                    drawX += font.width(value);
                    segment.setLength(0);
                }

                int nextColor = legacyTextColor(Character.toLowerCase(line.charAt(++i)));
                if (nextColor >= 0) color = nextColor;
                else color = defaultColor;
            } else {
                segment.append(current);
            }
        }

        if (!segment.isEmpty()) {
            graphics.text(font, segment.toString(), drawX, y, color, false);
        }
    }

    private static int legacyTextColor(char code) {
        return switch (code) {
            case '0' -> 0xFF000000;
            case '1' -> 0xFF0000AA;
            case '2' -> 0xFF00AA00;
            case '3' -> 0xFF00AAAA;
            case '4' -> 0xFFAA0000;
            case '5' -> 0xFFAA00AA;
            case '6' -> 0xFFFFAA00;
            case '7' -> 0xFFAAAAAA;
            case '8' -> 0xFF555555;
            case '9' -> 0xFF5555FF;
            case 'a' -> 0xFF55FF55;
            case 'b' -> 0xFF55FFFF;
            case 'c' -> 0xFFFF5555;
            case 'd' -> 0xFFFF55FF;
            case 'e' -> 0xFFFFFF55;
            case 'f' -> 0xFFFFFFFF;
            case 'r' -> 0xFFB7C5D3;
            default -> -1;
        };
    }

    private static boolean inside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    @Override
    public boolean isPauseScreen() { return false; }
}

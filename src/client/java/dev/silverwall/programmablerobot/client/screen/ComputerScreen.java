package dev.silverwall.programmablerobot.client.screen;

import dev.silverwall.programmablerobot.network.ComputerActionPayload;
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
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class ComputerScreen extends Screen {
    private record RichTextRun(String text, int color, boolean bold, boolean underline) {}

    private record Entry(boolean directory, String path, String displayName) {
        String name() {
            if (displayName != null && !displayName.isBlank()) return displayName;
            int slash = path.lastIndexOf('/');
            return slash < 0 ? path : path.substring(slash + 1);
        }
        String parent() { int slash = path.lastIndexOf('/'); return slash < 0 ? "" : path.substring(0, slash); }
        int depth() { return (int) path.chars().filter(ch -> ch == '/').count(); }
    }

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
    private int explorerScrollRow = 0;
    private List<List<RichTextRun>> richLines = List.of();
    private int diagnosticLine = 0;
    private String diagnosticMessage = "";

    public ComputerScreen(BlockPos computerPos, String file, String content, String status, String entries) {
        super(Component.literal("Programmable Robot"));
        this.computerPos = computerPos;
        this.currentFile = file == null ? "help/info.rtf" : file;
        this.source = content == null ? "" : content;
        this.richLines = parseRtfDocument(this.source);
        this.status = status == null ? "UNKNOWN" : status;
        this.entriesText = entries == null ? "" : entries;
        expanded.addAll(List.of("", "help"));
        if (this.currentFile.startsWith("@")) {
            int slash = this.currentFile.indexOf('/');
            if (slash > 1) {
                String robotRoot = this.currentFile.substring(0, slash);
                expanded.add(robotRoot);
                selectedPath = robotRoot;
            }
        }
        parseEntries();
    }

    private void parseEntries() {
        entries.clear();
        for (String line : entriesText.split("\\R")) {
            String[] parts = line.split("\\|", -1);
            if (parts.length >= 2 && (parts[0].equals("D") || parts[0].equals("F"))) {
                // Robot-root entries carry metadata after the display name.
                String displayName = parts.length >= 3 ? parts[2] : null;
                entries.add(new Entry(parts[0].equals("D"), parts[1], displayName));
            }
        }
        entries.sort(Comparator.comparing(Entry::parent, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(Entry::directory, Comparator.reverseOrder())
                .thenComparing(Entry::name, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(Entry::path, String.CASE_INSENSITIVE_ORDER));
        if (entries.isEmpty()) {
            entries.add(new Entry(true, "help", null));
            entries.add(new Entry(false, "help/info.rtf", null));
        }
    }

    private List<Entry> visibleEntries() {
        // The server sends a flat list of paths. Render it as a real tree:
        // each folder is followed immediately by its children, recursively.
        java.util.Map<String, List<Entry>> children = new java.util.HashMap<>();
        for (Entry entry : entries) {
            children.computeIfAbsent(entry.parent(), ignored -> new ArrayList<>()).add(entry);
        }
        Comparator<Entry> siblingOrder = Comparator
                .comparing(Entry::directory, Comparator.reverseOrder())
                .thenComparing(Entry::name, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(Entry::path, String.CASE_INSENSITIVE_ORDER);
        children.values().forEach(list -> list.sort(siblingOrder));

        List<Entry> result = new ArrayList<>();
        appendVisibleChildren("", children, result);
        return result;
    }

    private void appendVisibleChildren(String parent, java.util.Map<String, List<Entry>> children,
                                       List<Entry> result) {
        for (Entry entry : children.getOrDefault(parent, List.of())) {
            result.add(entry);
            if (entry.directory() && expanded.contains(entry.path())) {
                appendVisibleChildren(entry.path(), children, result);
            }
        }
    }

    private int maxExplorerRows() {
        return Math.max(1, (panelHeight > 0 ? panelHeight - 132 : 470 - 132) / 17);
    }

    private int maxExplorerScrollRow(List<Entry> visible) {
        return Math.max(0, visible.size() - maxExplorerRows());
    }

    private boolean isReadOnly() {
        return currentFile != null && (currentFile.startsWith("help/") || currentFile.endsWith("logs/latest.log"));
    }

    private boolean isMain() { return isMainPath(currentFile); }

    private String mainFlowPath() {
        if (currentFile != null && currentFile.startsWith("@")) {
            int slash = currentFile.indexOf('/');
            if (slash > 1) return currentFile.substring(0, slash) + "/main.rflow";
        }
        return "main.rflow";
    }

    private boolean hasMainFlowFile() {
        String path = mainFlowPath();
        return entries.stream().anyMatch(entry -> !entry.directory() && path.equals(entry.path()));
    }

    private static boolean isMainPath(String path) {
        return path != null && (path.equals("main.py") || path.endsWith("/main.py"));
    }

    private static String mainPathFor(String path) {
        if (path != null && path.startsWith("@")) {
            int slash = path.indexOf('/');
            if (slash > 0) return path.substring(0, slash) + "/main.py";
        }
        return "help/info.rtf";
    }
    private boolean isPythonFile() { return currentFile != null && currentFile.toLowerCase().endsWith(".py"); }

    @Override
    protected void init() {
        panelWidth = Math.min(820, width - 20);
        panelHeight = Math.min(470, height - 20);
        panelX = (width - panelWidth) / 2;
        panelY = (height - panelHeight) / 2;
        if (isReadOnly()) {
            editor = null;
            return;
        }
        int editorX = panelX + 230;
        int editorY = panelY + 78;
        int editorWidth = Math.max(80, panelWidth - 246);
        int editorHeight = Math.max(80, panelHeight - 132);
        editor = MultiLineEditBox.builder()
                .setX(editorX).setY(editorY)
                .setTextColor(isPythonFile() ? 0x00000000 : 0xFFE6EDF3)
                .setTextShadow(false)
                .setCursorColor(0xFF58A6FF)
                .setShowBackground(false)
                .setShowDecorations(true)
                .build(font, editorWidth, editorHeight, Component.literal(currentFile));
        editor.setCharacterLimit(32_768);
        editor.setLineLimit(900);
        editor.setValue(source);
        lastEditorValue = source;
        editor.setFocused(true);
        addRenderableWidget(editor);
    }

    private String editorValue() { return editor == null ? source : editor.getValue(); }

    private int maxReadOnlyScrollLine() {
        if (!isReadOnly()) return 0;
        int visibleLines = Math.max(1, (panelHeight - 118) / 10);
        int totalLines = currentFile.startsWith("help/") ? richLines.size() : source.split("\\R", -1).length;
        return Math.max(0, totalLines - visibleLines);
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
        if (currentFile.startsWith("help/")) richLines = parseRtfDocument(source);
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

    @Override
    public void tick() {
        super.tick();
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
        richLines = List.of();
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
        if ((action.equals("run") || action.equals("run_python") || action.equals("stop")) && !isMain()) return;
        source = editor.getValue();
        status = switch (action) {
            case "run" -> hasMainFlowFile() ? "STARTING MAIN FLOW..." : "STARTING PYTHON...";
            case "run_python" -> "STARTING PYTHON...";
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
            if (!path.endsWith(".py") && !path.endsWith(".rtf") && !path.endsWith(".txt")) {
                status = "USE .PY, .RTF OR .TXT";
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
                isMainPath(selectedPath) || selectedPath.equals("help") || selectedPath.startsWith("help/") ||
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

    private static String richLineText(List<RichTextRun> runs) {
        StringBuilder text = new StringBuilder();
        for (RichTextRun run : runs) text.append(run.text());
        return text.toString();
    }

    private static boolean looksLikePythonCode(String line) {
        String value = line.stripLeading();
        if (value.isEmpty()) return false;
        return value.startsWith("#") || value.startsWith(">>>") ||
                value.matches("(?s)^(def|class|if|elif|else|for|while|try|except|finally|with|import|from|return|print|pass|break|continue|raise|assert|async|await)\\b.*") ||
                value.matches("(?s)^[A-Za-z_][A-Za-z0-9_.]*\\s*(?:=|\\+=|-=|\\*=|\\().*") ||
                (line.length() > value.length() && value.matches(".*[()=:].*"));
    }

    private void copyRtfCode() {
        if (!currentFile.startsWith("help/")) return;
        List<String> code = new ArrayList<>();
        boolean inCodeBlock = false;
        for (List<RichTextRun> runs : richLines) {
            String line = richLineText(runs);
            if (looksLikePythonCode(line)) {
                inCodeBlock = true;
                code.add(line);
            } else if (inCodeBlock && line.isBlank()) {
                code.add("");
            } else {
                inCodeBlock = false;
            }
        }
        while (!code.isEmpty() && code.get(code.size() - 1).isBlank()) code.remove(code.size() - 1);
        if (code.isEmpty()) {
            status = "NO PYTHON CODE FOUND";
            return;
        }
        Minecraft.getInstance().keyboardHandler.setClipboard(String.join("\n", code));
        status = "PYTHON CODE COPIED";
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x();
        double mouseY = event.y();
        // Read the raw mouse button from MouseInput, not the compatibility accessor on Click.
        int button = event.buttonInfo().button();
        boolean leftClick = button == InputConstants.MOUSE_BUTTON_LEFT;
        boolean rightClick = button == InputConstants.MOUSE_BUTTON_RIGHT;
        if (promptMode != 0) return true;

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

        boolean inExplorer = inside(mouseX, mouseY, panelX + 8, panelY + 64, 176, panelHeight - 106);
        if (rightClick && inExplorer) {
            int row = (int) (((mouseY - (panelY + 82)) / 17.0) + explorerScrollRow);
            List<Entry> visible = visibleEntries();
            if (mouseY >= panelY + 82 && mouseY < panelY + panelHeight - 42 &&
                    row >= 0 && row < visible.size()) selectedPath = visible.get(row).path();
            menuX = Math.max(0, Math.min((int) mouseX, width - 156));
            menuY = Math.max(0, Math.min((int) mouseY, height - 72));
            contextMenu = true;
            return true;
        }

        if (leftClick && inExplorer &&
                mouseY >= panelY + 82 && mouseY <= panelY + panelHeight - 42) {
            int row = (int) (((mouseY - (panelY + 82)) / 17.0) + explorerScrollRow);
            List<Entry> visible = visibleEntries();
            if (row >= 0 && row < visible.size()) {
                Entry entry = visible.get(row);
                selectedPath = entry.path();
                if (entry.directory()) {
                    if (!expanded.add(entry.path())) expanded.remove(entry.path());
                } else {
                    openFile(entry.path());
                }
                return true;
            }
            return true;
        }

        if (leftClick && currentFile.endsWith("logs/latest.log") &&
                inside(mouseX, mouseY, panelX + panelWidth - 94, panelY + 42, 80, 23)) {
            copyLog();
            return true;
        }
        if (leftClick && currentFile.startsWith("help/") &&
                inside(mouseX, mouseY, panelX + panelWidth - 102, panelY + 42, 90, 23)) {
            copyRtfCode();
            return true;
        }

        if (leftClick && isMain() &&
                mouseY >= panelY + panelHeight - 36 && mouseY <= panelY + panelHeight - 8) {
            if (hasMainFlowFile()) {
                if (inside(mouseX, mouseY, panelX + panelWidth - 262, panelY + panelHeight - 36, 60, 26)) {
                    send("save");
                    return true;
                }
                if (inside(mouseX, mouseY, panelX + panelWidth - 198, panelY + panelHeight - 36, 60, 26)) {
                    send("run");
                    return true;
                }
                if (inside(mouseX, mouseY, panelX + panelWidth - 134, panelY + panelHeight - 36, 60, 26)) {
                    send("run_python");
                    return true;
                }
                if (inside(mouseX, mouseY, panelX + panelWidth - 70, panelY + panelHeight - 36, 60, 26)) {
                    send("stop");
                    return true;
                }
            } else {
                if (inside(mouseX, mouseY, panelX + panelWidth - 198, panelY + panelHeight - 36, 62, 26)) {
                    send("save");
                    return true;
                }
                if (inside(mouseX, mouseY, panelX + panelWidth - 134, panelY + panelHeight - 36, 64, 26)) {
                    send("run");
                    return true;
                }
                if (inside(mouseX, mouseY, panelX + panelWidth - 68, panelY + panelHeight - 36, 60, 26)) {
                    send("stop");
                    return true;
                }
            }
        }

        if (leftClick && !isMain() && !isReadOnly() &&
                inside(mouseX, mouseY, panelX + panelWidth - 78, panelY + panelHeight - 36, 66, 26)) {
            send("save");
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        boolean inExplorer = inside(mouseX, mouseY, panelX + 8, panelY + 64, 176, panelHeight - 106);
        if (inExplorer) {
            int delta = (int) Math.round(scrollY * 3.0D);
            if (delta != 0) {
                List<Entry> visible = visibleEntries();
                explorerScrollRow = Math.max(0, Math.min(maxExplorerScrollRow(visible), explorerScrollRow - delta));
                return true;
            }
        }

        boolean inTextPane = inside(mouseX, mouseY, panelX + 194, panelY + 70,
                Math.max(80, panelWidth - 224), panelHeight - 112);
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
        if (contextMenu && event.isEscape()) {
            contextMenu = false;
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
        if (event.isCopy() && currentFile.startsWith("help/")) {
            copyRtfCode();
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

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        graphics.fill(0, 0, width, height, 0xA9000000);
        graphics.fill(panelX, panelY, panelX + panelWidth, panelY + panelHeight, 0xFF171A21);
        graphics.fill(panelX, panelY, panelX + panelWidth, panelY + 30, 0xFF202631);
        graphics.fill(panelX, panelY + 30, panelX + panelWidth, panelY + 31, 0xFF343B48);
        graphics.fill(panelX + 8, panelY + 66, panelX + 184, panelY + panelHeight - 42, 0xFF202630);
        graphics.fill(panelX + 190, panelY + 66, panelX + panelWidth - 10, panelY + panelHeight - 42, 0xFF0D1117);
        if (editor != null && isPythonFile()) drawPythonSyntax(graphics);
        super.extractRenderState(graphics);

        graphics.text(font, "◈  ROBOT WORKSPACE", panelX + 12, panelY + 10, 0xFFE6EDF3, false);
        graphics.text(font, "C:\\PROGRAMMABLE_ROBOT", panelX + 14, panelY + 48, 0xFF8B949E, false);
        graphics.text(font, "EXPLORER", panelX + 16, panelY + 69, 0xFF58A6FF, false);
        graphics.text(font, currentFile, panelX + 202, panelY + 49, 0xFFE6EDF3, false);

        List<Entry> visible = visibleEntries();
        int maxRows = maxExplorerRows();
        explorerScrollRow = Math.max(0, Math.min(maxExplorerScrollRow(visible), explorerScrollRow));
        int explorerTop = panelY + 82;
        int explorerBottom = panelY + panelHeight - 42;
        graphics.enableScissor(panelX + 12, explorerTop - 2, panelX + 176, explorerBottom);
        for (int i = explorerScrollRow; i < Math.min(visible.size(), explorerScrollRow + maxRows); i++) {
            Entry entry = visible.get(i);
            int row = i - explorerScrollRow;
            int y = explorerTop + row * 17;
            if (entry.path().equals(selectedPath))
                graphics.fill(panelX + 12, y - 3, panelX + 176, y + 12, 0xFF34445A);
            int x = panelX + 18 + entry.depth() * 10;
            String icon = entry.directory() ? (expanded.contains(entry.path()) ? "▾" : "▸") : "·";
            int color = entry.directory() ? 0xFFF2CC60 : entry.path().endsWith(".py") ? 0xFF58A6FF : 0xFFB7C5D3;
            graphics.text(font, icon + " " + entry.name(), x, y, color, false);
        }
        graphics.disableScissor();
        if (visible.size() > maxRows) {
            int trackX = panelX + 179;
            int trackHeight = Math.max(1, explorerBottom - explorerTop);
            int thumbHeight = Math.max(18, trackHeight * maxRows / visible.size());
            int thumbTravel = Math.max(0, trackHeight - thumbHeight);
            int maxScroll = maxExplorerScrollRow(visible);
            int thumbY = explorerTop + (maxScroll == 0 ? 0 : thumbTravel * explorerScrollRow / maxScroll);
            graphics.fill(trackX, explorerTop, trackX + 2, explorerBottom, 0xFF252B35);
            graphics.fill(trackX, thumbY, trackX + 2, thumbY + thumbHeight, 0xFF718096);
        }

        if (isReadOnly()) {
            if (currentFile.endsWith("logs/latest.log")) {
                graphics.fill(panelX + panelWidth - 92, panelY + 42, panelX + panelWidth - 12, panelY + 64, 0xFF26394B);
                graphics.text(font, "COPY LOG", panelX + panelWidth - 82, panelY + 49, 0xFF79C0FF, false);
            } else if (currentFile.startsWith("help/")) {
                graphics.fill(panelX + panelWidth - 102, panelY + 42, panelX + panelWidth - 12, panelY + 64, 0xFF26394B);
                graphics.text(font, "COPY CODE", panelX + panelWidth - 94, panelY + 49, 0xFF79C0FF, false);
            }

            String[] lines = source.split("\\R", -1);
            int viewX = panelX + 202;
            int viewY = panelY + 76;
            int viewRight = panelX + panelWidth - 25;
            int viewBottom = panelY + panelHeight - 42;
            int visibleLines = Math.max(1, (viewBottom - viewY) / 10);
            int totalLines = currentFile.startsWith("help/") ? richLines.size() : lines.length;
            int maxScroll = Math.max(0, totalLines - visibleLines);
            readOnlyScrollLine = Math.max(0, Math.min(maxScroll, readOnlyScrollLine));

            graphics.enableScissor(viewX, viewY, viewRight, viewBottom);
            for (int i = readOnlyScrollLine; i < Math.min(totalLines, readOnlyScrollLine + visibleLines); i++) {
                String line = lines[i];
                int lineY = viewY + (i - readOnlyScrollLine) * 10;
                if (currentFile.startsWith("help/")) {
                    if (i < richLines.size()) {
                        String richLine = richLineText(richLines.get(i));
                        if (looksLikePythonCode(richLine)) drawPythonLine(graphics, richLine, viewX, lineY);
                        else drawRichTextLine(graphics, richLines.get(i), viewX, lineY);
                    }
                } else {
                    if (line.length() > 100) line = line.substring(0, 97) + "...";
                    graphics.text(font, line, viewX, lineY, 0xFFB7C5D3, false);
                }
            }
            graphics.disableScissor();

            if (maxScroll > 0) {
                int trackX = panelX + panelWidth - 18;
                int trackHeight = Math.max(18, viewBottom - viewY);
                int thumbHeight = Math.max(18, trackHeight * visibleLines / Math.max(visibleLines, totalLines));
                int thumbTravel = trackHeight - thumbHeight;
                int thumbY = viewY + (maxScroll == 0 ? 0 : thumbTravel * readOnlyScrollLine / maxScroll);
                graphics.fill(trackX, viewY, trackX + 3, viewBottom, 0xFF252B35);
                graphics.fill(trackX, thumbY, trackX + 3, thumbY + thumbHeight, 0xFF58677A);
            }
        }

        if (isMain()) {
            int by = panelY + panelHeight - 34;
            if (hasMainFlowFile()) {
                drawButton(graphics, panelX + panelWidth - 262, by, "Save", 0xFF26394B, 0xFFE6EDF3);
                drawButton(graphics, panelX + panelWidth - 198, by, "Run Flow", 0xFF194D36, 0xFF7EE787);
                drawButton(graphics, panelX + panelWidth - 134, by, "Run .py", 0xFF203B50, 0xFF79C0FF);
                drawButton(graphics, panelX + panelWidth - 70, by, "Stop ■", 0xFF4B2525, 0xFFFF7B72);
            } else {
                drawButton(graphics, panelX + panelWidth - 196, by, "Save", 0xFF26394B, 0xFFE6EDF3);
                drawButton(graphics, panelX + panelWidth - 132, by, "Run ▶", 0xFF194D36, 0xFF7EE787);
                drawButton(graphics, panelX + panelWidth - 66, by, "Stop ■", 0xFF4B2525, 0xFFFF7B72);
            }
        } else if (!isReadOnly()) {
            drawButton(graphics, panelX + panelWidth - 76, panelY + panelHeight - 34, "Save", 0xFF26394B, 0xFFE6EDF3);
        }

        graphics.text(font, "● " + status, panelX + 12, panelY + panelHeight - 23,
                status.startsWith("ERROR") ? 0xFFFF7B72 : 0xFF3FB950, false);
        if (diagnosticLine > 0 && !diagnosticMessage.isBlank() && isPythonFile()) {
            String diagnostic = "▲ " + diagnosticMessage;
            int maxWidth = Math.max(40, panelWidth - 430);
            while (font.width(diagnostic) > maxWidth && diagnostic.length() > 4) {
                diagnostic = diagnostic.substring(0, diagnostic.length() - 4) + "...";
            }
            graphics.text(font, diagnostic, panelX + 230, panelY + panelHeight - 23,
                    0xFFFF7B72, false);
        }

        if (contextMenu) {
            graphics.fill(menuX, menuY, menuX + 156, menuY + 72, 0xFF202631);
            graphics.fill(menuX, menuY, menuX + 156, menuY + 1, 0xFF58A6FF);
            graphics.text(font, "New file...", menuX + 8, menuY + 8, 0xFFE6EDF3, false);
            graphics.text(font, "New folder...", menuX + 8, menuY + 32, 0xFFE6EDF3, false);
            graphics.text(font, "Delete", menuX + 8, menuY + 56, 0xFFFF7B72, false);
        }

        if (promptMode != 0) {
            graphics.fill(panelX, panelY, panelX + panelWidth, panelY + panelHeight, 0xCC000000);
            int dx = panelX + panelWidth / 2 - 125;
            int dy = panelY + panelHeight / 2 - 34;
            graphics.fill(dx, dy, dx + 250, dy + 68, 0xFF202631);
            graphics.text(font, promptMode == 1 ? "Create Python / RTF file" : "Create folder",
                    dx + 12, dy + 10, 0xFFE6EDF3, false);
            graphics.fill(dx + 12, dy + 28, dx + 238, dy + 48, 0xFF0D1117);
            graphics.text(font, promptText + "_", dx + 18, dy + 34, 0xFF79C0FF, false);
            graphics.text(font, "ENTER to create  •  ESC to cancel", dx + 12, dy + 54, 0xFF8B949E, false);
        }
        graphics.fill(panelX, panelY + panelHeight - 1, panelX + panelWidth, panelY + panelHeight, 0xFF303846);
    }



    private static int rtfColor(int index) {
        return switch (index) {
            case 2 -> 0xFF58A6FF;
            case 3 -> 0xFFF2CC60;
            case 4 -> 0xFF7EE787;
            case 5 -> 0xFFE6EDF3;
            case 6 -> 0xFF8B949E;
            case 7 -> 0xFFC792EA;
            case 8 -> 0xFFFF7B72;
            case 9 -> 0xFF56B6C2;
            case 10 -> 0xFFAAAAAA;
            case 11 -> 0xFF555555;
            default -> 0xFFB7C5D3;
        };
    }

    private static void flushRichRun(List<RichTextRun> line, StringBuilder text,
                                     int color, boolean bold, boolean underline) {
        if (text.isEmpty()) return;
        String value = text.toString();
        if (!line.isEmpty()) {
            RichTextRun previous = line.get(line.size() - 1);
            if (previous.color() == color && previous.bold() == bold && previous.underline() == underline) {
                line.set(line.size() - 1,
                        new RichTextRun(previous.text() + value, color, bold, underline));
                text.setLength(0);
                return;
            }
        }
        line.add(new RichTextRun(value, color, bold, underline));
        text.setLength(0);
    }

    private static List<List<RichTextRun>> parseRtfDocument(String rtf) {
        if (rtf == null || rtf.isBlank()) return List.of();
        int bodyStart = 0;
        int colorTableStart = rtf.indexOf("\\colortbl");
        if (colorTableStart >= 0) {
            int colorTableEnd = rtf.indexOf('}', colorTableStart);
            if (colorTableEnd >= 0) bodyStart = colorTableEnd + 1;
        }
        List<List<RichTextRun>> lines = new ArrayList<>();
        List<RichTextRun> line = new ArrayList<>();
        StringBuilder text = new StringBuilder();
        int color = 0xFFB7C5D3;
        boolean bold = false;
        boolean underline = false;
        int unicodeFallback = 1;

        for (int i = bodyStart; i < rtf.length();) {
            char current = rtf.charAt(i++);
            if (current == '\r' || current == '\n' || current == '{' || current == '}') continue;
            if (current != '\\') {
                text.append(current);
                continue;
            }
            if (i >= rtf.length()) break;
            char next = rtf.charAt(i++);
            if (next == '\\' || next == '{' || next == '}') {
                text.append(next);
                continue;
            }
            if (next == '\'') {
                if (i + 1 < rtf.length()) {
                    try {
                        text.append((char) Integer.parseInt(rtf.substring(i, i + 2), 16));
                    } catch (NumberFormatException ignored) { }
                    i += 2;
                }
                continue;
            }
            if (!Character.isLetter(next)) {
                if (next == '~') text.append(' ');
                else if (next == '_') text.append('-');
                continue;
            }

            int wordStart = i - 1;
            while (i < rtf.length() && Character.isLetter(rtf.charAt(i))) i++;
            String word = rtf.substring(wordStart, i);
            int sign = 1;
            if (i < rtf.length() && rtf.charAt(i) == '-') { sign = -1; i++; }
            int numberStart = i;
            while (i < rtf.length() && Character.isDigit(rtf.charAt(i))) i++;
            Integer parameter = numberStart == i ? null :
                    sign * Integer.parseInt(rtf.substring(numberStart, i));
            if (i < rtf.length() && rtf.charAt(i) == ' ') i++;

            switch (word) {
                case "cf" -> {
                    flushRichRun(line, text, color, bold, underline);
                    color = rtfColor(parameter == null ? 1 : parameter);
                }
                case "b" -> {
                    flushRichRun(line, text, color, bold, underline);
                    bold = parameter == null || parameter != 0;
                }
                case "ul" -> {
                    flushRichRun(line, text, color, bold, underline);
                    underline = parameter == null || parameter != 0;
                }
                case "ulnone" -> {
                    flushRichRun(line, text, color, bold, underline);
                    underline = false;
                }
                case "plain" -> {
                    flushRichRun(line, text, color, bold, underline);
                    color = 0xFFB7C5D3;
                    bold = false;
                    underline = false;
                }
                case "par", "line" -> {
                    flushRichRun(line, text, color, bold, underline);
                    lines.add(List.copyOf(line));
                    line = new ArrayList<>();
                }
                case "tab" -> text.append("    ");
                case "u" -> {
                    int codeUnit = parameter == null ? 0 : parameter;
                    if (codeUnit < 0) codeUnit += 65_536;
                    text.append((char) codeUnit);
                    for (int skip = 0; skip < unicodeFallback && i < rtf.length(); skip++) i++;
                }
                case "uc" -> unicodeFallback = Math.max(0, Math.min(8, parameter == null ? 1 : parameter));
                default -> { }
            }
        }
        flushRichRun(line, text, color, bold, underline);
        if (!line.isEmpty() || lines.isEmpty()) lines.add(List.copyOf(line));
        return List.copyOf(lines);
    }

    private void drawRichTextLine(GuiGraphicsExtractor graphics, List<RichTextRun> runs, int x, int y) {
        int drawX = x;
        for (RichTextRun run : runs) {
            if (run.text().isEmpty()) continue;
            graphics.text(font, run.text(), drawX, y, run.color(), false);
            int runWidth = font.width(run.text());
            if (run.bold()) graphics.text(font, run.text(), drawX + 1, y, run.color(), false);
            if (run.underline()) {
                graphics.fill(drawX, y + font.lineHeight - 2, drawX + runWidth, y + font.lineHeight - 1, run.color());
            }
            drawX += runWidth;
        }
    }

    private static final Set<String> PY_KEYWORDS = Set.of(
            "def", "class", "return", "yield", "async", "await", "if", "elif", "else",
            "for", "while", "break", "continue", "try", "except", "finally", "raise",
            "with", "as", "pass", "lambda", "global", "nonlocal", "assert", "del",
            "in", "is", "not", "and", "or", "match", "case"
    );
    private static final Set<String> PY_BUILTINS = Set.of(
            "print", "len", "range", "str", "int", "float", "bool", "list", "dict",
            "tuple", "set", "sum", "min", "max", "abs", "round", "enumerate", "zip",
            "map", "filter", "open", "type", "super", "object", "isinstance", "hasattr"
    );

    private void drawPythonSyntax(GuiGraphicsExtractor graphics) {
        if (editor == null) return;
        int editorX = panelX + 230;
        int editorY = panelY + 78;
        int editorWidth = Math.max(80, panelWidth - 246);
        int editorHeight = Math.max(80, panelHeight - 132);
        int gutterX = panelX + 198;
        int textX = editorX + 4;
        int textY = editorY + 4;
        int lineHeight = font.lineHeight;
        double scroll = editor.scrollAmount();
        int firstLine = Math.max(0, (int) (scroll / lineHeight));
        int scrollOffset = (int) (scroll - (double) firstLine * lineHeight);
        String[] lines = editor.getValue().split("\\n", -1);

        graphics.fill(gutterX, editorY, editorX, editorY + editorHeight, 0xFF111720);
        graphics.fill(editorX - 1, editorY, editorX, editorY + editorHeight, 0xFF283241);
        graphics.enableScissor(gutterX, textY, editorX + editorWidth - 8, editorY + editorHeight - 4);
        for (int lineIndex = firstLine; lineIndex < lines.length; lineIndex++) {
            int y = textY + (lineIndex - firstLine) * lineHeight - scrollOffset;
            if (y >= editorY + editorHeight - 5) break;

            boolean errorLine = diagnosticLine == lineIndex + 1;
            if (errorLine) {
                graphics.fill(gutterX, y - 2, panelX + panelWidth - 20,
                        y + lineHeight, 0x663F151B);
            }

            String number = Integer.toString(lineIndex + 1);
            int numberColor = errorLine ? 0xFFFF7B72 : 0xFF6E7B8B;
            graphics.text(font, number, editorX - 10 - font.width(number), y, numberColor, false);
            drawPythonLine(graphics, lines[lineIndex], textX, y);
        }
        graphics.disableScissor();
    }

    private void drawPythonLine(GuiGraphicsExtractor graphics, String line, int startX, int y) {
        int i = 0;
        int x = startX;
        String previousWord = "";
        while (i < line.length()) {
            int begin = i;
            char ch = line.charAt(i);
            int color;

            if (ch == '#') {
                color = 0xFF8B949E;
                i = line.length();
            } else if (ch == '\'' || ch == '"') {
                color = 0xFF98C379;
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
                color = 0xFF79C0FF;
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
                if (word.equals("import") || word.equals("from") || word.equals("as")) {
                    color = 0xFFFF79C6;
                } else if (word.equals("def") || word.equals("class") || PY_KEYWORDS.contains(word)) {
                    color = 0xFFC792EA;
                } else if (word.equals("True") || word.equals("False") || word.equals("None")) {
                    color = 0xFFFFB86C;
                } else if (call) {
                    color = 0xFFC792EA;
                } else if (PY_BUILTINS.contains(word)) {
                    color = 0xFF56B6C2;
                } else if (previousWord.equals("def") || previousWord.equals("class")) {
                    color = 0xFFC792EA;
                } else {
                    color = 0xFFE6EDF3;
                }
                previousWord = word;
            } else {
                i++;
                if ("+-=*/%<>!&|^~".indexOf(ch) >= 0) color = 0xFFD19A66;
                else color = 0xFF8B949E;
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

    private void drawButton(GuiGraphicsExtractor graphics, int x, int y, String label, int background, int foreground) {
        int width = label.startsWith("Stop") ? 56 : label.startsWith("Run") ? 60 : 58;
        graphics.fill(x, y, x + width, y + 22, background);
        graphics.text(font, label, x + 8, y + 7, foreground, false);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}

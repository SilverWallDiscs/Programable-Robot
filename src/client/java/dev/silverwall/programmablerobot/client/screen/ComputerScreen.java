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

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class ComputerScreen extends Screen {
    private record Entry(boolean directory, String path) {
        String name() { int slash = path.lastIndexOf('/'); return slash < 0 ? path : path.substring(slash + 1); }
        String parent() { int slash = path.lastIndexOf('/'); return slash < 0 ? "" : path.substring(0, slash); }
        int depth() { return (int) path.chars().filter(ch -> ch == '/').count(); }
    }

    private final BlockPos computerPos;
    private String currentFile, source, status, entriesText;
    private final List<Entry> entries = new ArrayList<>();
    private final Set<String> expanded = new HashSet<>();
    private String selectedPath = "robot";
    private MultiLineEditBox editor;
    private int panelX, panelY, panelWidth, panelHeight, menuX, menuY;
    private boolean contextMenu;
    private int promptMode;
    private String promptText = "";
    private String lastEditorValue = "";
    private int autoSaveDelay = 0;
    private boolean autoSaveDirty = false;

    public ComputerScreen(BlockPos computerPos, String file, String content, String status, String entries) {
        super(Component.literal("Programmable Robot"));
        this.computerPos = computerPos;
        this.currentFile = file == null ? "robot/main.py" : file;
        this.source = content == null ? "" : content;
        this.status = status == null ? "UNKNOWN" : status;
        this.entriesText = entries == null ? "" : entries;
        expanded.addAll(List.of("", "robot", "modules", "config", "logs"));
        parseEntries();
    }

    private void parseEntries() {
        entries.clear();
        for (String line : entriesText.split("\\R")) {
            if (line.length() < 3 || line.charAt(1) != '|') continue;
            if (line.charAt(0) == 'D' || line.charAt(0) == 'F')
                entries.add(new Entry(line.charAt(0) == 'D', line.substring(2)));
        }
        entries.sort(Comparator.comparing(Entry::path, String.CASE_INSENSITIVE_ORDER));
        if (entries.isEmpty()) {
            entries.add(new Entry(true, "robot"));
            entries.add(new Entry(true, "modules"));
            entries.add(new Entry(true, "config"));
            entries.add(new Entry(true, "logs"));
            entries.add(new Entry(false, "robot/main.py"));
            entries.add(new Entry(false, "info.txt"));
            entries.add(new Entry(false, "logs/latest.log"));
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
        return "info.txt".equals(currentFile) || "logs/latest.log".equals(currentFile);
    }

    private boolean isMain() { return "robot/main.py".equals(currentFile); }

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
        int editorX = panelX + 194;
        int editorY = panelY + 78;
        int editorWidth = Math.max(100, panelWidth - 210);
        int editorHeight = Math.max(80, panelHeight - 132);
        editor = MultiLineEditBox.builder()
                .setX(editorX).setY(editorY)
                .setTextColor(0xFFE6EDF3)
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

    public String currentFile() { return currentFile; }

    public boolean matches(BlockPos pos, String file) {
        return computerPos.equals(pos) && currentFile.equals(file);
    }

    public void acceptServerUpdate(String file, String content, String newStatus, String newEntries) {
        if (file == null || !file.equals(currentFile)) return;
        source = content == null ? "" : content;
        status = newStatus == null ? status : newStatus;
        if (newEntries != null && !newEntries.equals(entriesText)) {
            entriesText = newEntries;
            parseEntries();
        }
        if (editor != null && !editor.getValue().equals(source)) editor.setValue(source);
        lastEditorValue = source;
        autoSaveDirty = false;
        autoSaveDelay = 0;
    }

    @Override
    public void onClose() {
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
            autoSaveDirty = true;
            autoSaveDelay = 0;
        } else if (autoSaveDirty && ++autoSaveDelay >= 12) {
            autoSaveDirty = false;
            autoSaveDelay = 0;
            source = value;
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

    private void openFile(String path) {
        saveBeforeFileOperation();
        contextMenu = false;
        currentFile = path;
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
    }

    private void submitPrompt() {
        String name = promptText.strip();
        if (name.isEmpty() || name.contains("/") || name.contains("\\\\") ||
                name.equals(".") || name.equals("..") || !name.matches("[A-Za-z0-9 _.-]{1,40}")) {
            status = "INVALID NAME";
            promptMode = 0;
            return;
        }
        String path = contextDirectory().isBlank() ? name : contextDirectory() + "/" + name;
        saveBeforeFileOperation();
        if (promptMode == 1) {
            if (!name.contains(".")) path += ".py";
            if (!path.endsWith(".py") && !path.endsWith(".txt")) {
                status = "USE .PY OR .TXT";
                promptMode = 0;
                return;
            }
            ClientPlayNetworking.send(new ComputerActionPayload(computerPos, "create_file", path, currentFile));
            status = "CREATING " + path;
        } else {
            ClientPlayNetworking.send(new ComputerActionPayload(computerPos, "create_dir", path, currentFile));
            status = "CREATING FOLDER";
        }
        promptMode = 0;
    }

    private void deleteSelected() {
        contextMenu = false;
        if (selectedPath == null || selectedPath.isBlank() ||
                selectedPath.equals("robot/main.py") || selectedPath.equals("info.txt") ||
                selectedPath.equals("logs/latest.log")) {
            status = "THIS ITEM IS PROTECTED";
            return;
        }
        saveBeforeFileOperation();
        ClientPlayNetworking.send(new ComputerActionPayload(computerPos, "delete", selectedPath, currentFile));
        status = "DELETING " + selectedPath;
    }

    private void copyLog() {
        if (!"logs/latest.log".equals(currentFile)) return;
        Minecraft.getInstance().keyboardHandler.setClipboard(source);
        status = "LOG COPIED TO CLIPBOARD";
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x();
        double mouseY = event.y();
        int button = event.button();
        if (promptMode != 0) return true;

        if (contextMenu && button == 0) {
            if (mouseX >= menuX && mouseX <= menuX + 156 &&
                    mouseY >= menuY && mouseY < menuY + 72) {
                int item = (int) ((mouseY - menuY) / 24.0);
                contextMenu = false;
                if (item == 0) openPrompt(1);
                else if (item == 1) openPrompt(2);
                else deleteSelected();
                return true;
            }
            contextMenu = false;
        }

        if (button == 1 && mouseX >= panelX + 8 && mouseX <= panelX + 184 &&
                mouseY >= panelY + 64 && mouseY <= panelY + panelHeight - 42) {
            int row = (int) ((mouseY - (panelY + 82)) / 17.0);
            List<Entry> visible = visibleEntries();
            if (row >= 0 && row < visible.size()) selectedPath = visible.get(row).path();
            menuX = Math.min((int) mouseX, width - 140);
            menuY = Math.min((int) mouseY, height - 68);
            contextMenu = true;
            return true;
        }

        if (button == 0 && mouseX >= panelX + 8 && mouseX <= panelX + 184 &&
                mouseY >= panelY + 82 && mouseY <= panelY + panelHeight - 42) {
            int row = (int) ((mouseY - (panelY + 82)) / 17.0);
            List<Entry> visible = visibleEntries();
            if (row >= 0 && row < visible.size()) {
                Entry entry = visible.get(row);
                selectedPath = entry.path();
                if (entry.directory()) {
                    if (!expanded.add(entry.path())) expanded.remove(entry.path());
                } else openFile(entry.path());
                return true;
            }
        }

        if (button == 0 && "logs/latest.log".equals(currentFile) &&
                mouseX >= panelX + panelWidth - 94 && mouseX <= panelX + panelWidth - 14 &&
                mouseY >= panelY + 42 && mouseY <= panelY + 65) {
            copyLog();
            return true;
        }

        if (button == 0 && mouseY >= panelY + panelHeight - 36 && mouseY <= panelY + panelHeight - 8) {
            if (isMain()) {
                if (inside(mouseX, mouseY, panelX + panelWidth - 198, panelY + panelHeight - 36, 62, 26)) send("save");
                else if (inside(mouseX, mouseY, panelX + panelWidth - 134, panelY + panelHeight - 36, 64, 26)) send("run");
                else if (inside(mouseX, mouseY, panelX + panelWidth - 68, panelY + panelHeight - 36, 60, 26)) send("stop");
                else return super.mouseClicked(event, doubleClick);
                return true;
            }
            if (!isReadOnly() && inside(mouseX, mouseY, panelX + panelWidth - 78, panelY + panelHeight - 36, 66, 26)) {
                send("save");
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int keyCode = event.keycode();
        int modifiers = event.modifiers();
        if (promptMode != 0) {
            if (keyCode == 256) { promptMode = 0; return true; }
            if (keyCode == 257 || keyCode == 335) { submitPrompt(); return true; }
            if (keyCode == 259) {
                if (!promptText.isEmpty()) promptText = promptText.substring(0, promptText.length() - 1);
                return true;
            }
            return true;
        }
        if (contextMenu && keyCode == 256) { contextMenu = false; return true; }
        if (keyCode == 67 && (modifiers & 2) != 0 && "logs/latest.log".equals(currentFile)) {
            copyLog();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (promptMode != 0) {
            String typed = event.codepointAsString();
            if (!typed.isEmpty() && !Character.isISOControl(typed.charAt(0)) &&
                    promptText.length() + typed.length() <= 48) promptText += typed;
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
        super.extractRenderState(graphics);

        graphics.text(font, "◈  ROBOT WORKSPACE", panelX + 12, panelY + 10, 0xFFE6EDF3, false);
        graphics.text(font, "C:\\PROGRAMMABLE_ROBOT", panelX + 14, panelY + 48, 0xFF8B949E, false);
        graphics.text(font, "EXPLORER", panelX + 16, panelY + 69, 0xFF58A6FF, false);
        graphics.text(font, currentFile, panelX + 202, panelY + 49, 0xFFE6EDF3, false);

        List<Entry> visible = visibleEntries();
        int maxRows = Math.max(0, (panelHeight - 132) / 17);
        for (int i = 0; i < Math.min(visible.size(), maxRows); i++) {
            Entry entry = visible.get(i);
            int y = panelY + 82 + i * 17;
            if (entry.path().equals(selectedPath))
                graphics.fill(panelX + 12, y - 3, panelX + 180, y + 12, 0xFF34445A);
            int x = panelX + 18 + entry.depth() * 10;
            String icon = entry.directory() ? (expanded.contains(entry.path()) ? "▾" : "▸") : "·";
            int color = entry.directory() ? 0xFFF2CC60 : entry.path().endsWith(".py") ? 0xFF58A6FF : 0xFFB7C5D3;
            graphics.text(font, icon + " " + entry.name(), x, y, color, false);
        }

        if (isReadOnly()) {
            if ("logs/latest.log".equals(currentFile)) {
                graphics.fill(panelX + panelWidth - 92, panelY + 42, panelX + panelWidth - 12, panelY + 64, 0xFF26394B);
                graphics.text(font, "COPY LOG", panelX + panelWidth - 82, panelY + 49, 0xFF79C0FF, false);
            }
            String[] lines = source.split("\\R", -1);
            int maxLines = Math.max(1, (panelHeight - 110) / 10);
            for (int i = 0; i < Math.min(lines.length, maxLines); i++) {
                String line = lines[i];
                if (line.length() > 100) line = line.substring(0, 97) + "...";
                graphics.text(font, line, panelX + 202, panelY + 76 + i * 10, 0xFFB7C5D3, false);
            }
            graphics.text(font, "READ ONLY", panelX + 202, panelY + panelHeight - 55, 0xFFF2CC60, false);
        }

        if (isMain()) {
            int by = panelY + panelHeight - 34;
            drawButton(graphics, panelX + panelWidth - 196, by, "Save", 0xFF26394B, 0xFFE6EDF3);
            drawButton(graphics, panelX + panelWidth - 132, by, "Run ▶", 0xFF194D36, 0xFF7EE787);
            drawButton(graphics, panelX + panelWidth - 66, by, "Stop ■", 0xFF4B2525, 0xFFFF7B72);
        } else if (!isReadOnly()) {
            drawButton(graphics, panelX + panelWidth - 76, panelY + panelHeight - 34, "Save", 0xFF26394B, 0xFFE6EDF3);
        }

        graphics.text(font, "● " + status, panelX + 12, panelY + panelHeight - 23,
                status.startsWith("ERROR") ? 0xFFFF7B72 : 0xFF3FB950, false);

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
            graphics.text(font, promptMode == 1 ? "Create Python / text file" : "Create folder",
                    dx + 12, dy + 10, 0xFFE6EDF3, false);
            graphics.fill(dx + 12, dy + 28, dx + 238, dy + 48, 0xFF0D1117);
            graphics.text(font, promptText + "_", dx + 18, dy + 34, 0xFF79C0FF, false);
            graphics.text(font, "ENTER to create  •  ESC to cancel", dx + 12, dy + 54, 0xFF8B949E, false);
        }
        graphics.fill(panelX, panelY + panelHeight - 1, panelX + panelWidth, panelY + panelHeight, 0xFF303846);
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

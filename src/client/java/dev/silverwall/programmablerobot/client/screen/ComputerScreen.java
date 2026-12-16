package dev.silverwall.programmablerobot.client.screen;

import dev.silverwall.programmablerobot.network.ComputerActionPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

public final class ComputerScreen extends Screen {
    private final BlockPos computerPos;
    private String currentFile;
    private String source;
    private String status;
    private MultiLineEditBox editor;
    private int panelX, panelY, panelWidth, panelHeight;

    public ComputerScreen(BlockPos computerPos, String file, String content, String status) {
        super(Component.literal("Programmable Robot"));
        this.computerPos = computerPos;
        this.currentFile = file == null ? "robot/main.py" : file;
        this.source = content == null ? "" : content;
        this.status = status == null ? "UNKNOWN" : status;
    }

    @Override
    protected void init() {
        panelWidth = Math.min(760, width - 20);
        panelHeight = Math.min(440, height - 20);
        panelX = (width - panelWidth) / 2;
        panelY = (height - panelHeight) / 2;

        int sidebarWidth = 154;
        int editorX = panelX + sidebarWidth + 14;
        int editorY = panelY + 76;
        int editorWidth = Math.max(120, panelWidth - sidebarWidth - 28);
        int editorHeight = Math.max(90, panelHeight - 126);

        // info.txt and logs are rendered as plain text, not as an editable widget.
        if (isEditableFile()) {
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
            editor.setFocused(true);
            addRenderableWidget(editor);
        } else {
            editor = null;
        }

        int fileX = panelX + 14;
        addRenderableWidget(Button.builder(Component.literal("main.py"), b -> openFile("robot/main.py"))
                .bounds(fileX, panelY + 80, 126, 22).build());
        addRenderableWidget(Button.builder(Component.literal("info.txt  •  READ ONLY"), b -> openFile("info.txt"))
                .bounds(fileX, panelY + 108, 126, 22).build());
        addRenderableWidget(Button.builder(Component.literal("latest.log"), b -> openFile("logs/latest.log"))
                .bounds(fileX, panelY + 136, 126, 22).build());

        int buttonY = panelY + panelHeight - 34;
        int right = panelX + panelWidth - 12;
        if (isEditableFile()) {
            addRenderableWidget(Button.builder(Component.literal("Save"), b -> send("save"))
                    .bounds(right - 178, buttonY, 54, 22).build());
            addRenderableWidget(Button.builder(Component.literal("Run ▶"), b -> send("run"))
                    .bounds(right - 118, buttonY, 56, 22).build());
            addRenderableWidget(Button.builder(Component.literal("Stop ■"), b -> send("stop"))
                    .bounds(right - 56, buttonY, 56, 22).build());
        }
    }

    private boolean isEditableFile() {
        return "robot/main.py".equals(currentFile);
    }

    private void openFile(String file) {
        if (isEditableFile() && editor != null) source = editor.getValue();
        currentFile = file;
        status = "OPENING " + file;
        ClientPlayNetworking.send(new ComputerActionPayload(computerPos, "open", file, ""));
    }

    private void send(String action) {
        if (!isEditableFile() || editor == null) return;
        source = editor.getValue();
        status = switch (action) {
            case "run" -> "STARTING...";
            case "stop" -> "STOPPING...";
            default -> "SAVING...";
        };
        ClientPlayNetworking.send(new ComputerActionPayload(computerPos, action, currentFile, source));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        graphics.fill(0, 0, width, height, 0xA9000000);
        graphics.fill(panelX, panelY, panelX + panelWidth, panelY + panelHeight, 0xFF171A21);
        graphics.fill(panelX, panelY, panelX + panelWidth, panelY + 28, 0xFF202631);
        graphics.fill(panelX, panelY + 28, panelX + panelWidth, panelY + 29, 0xFF343B48);
        graphics.fill(panelX + 8, panelY + 38, panelX + 144, panelY + panelHeight - 44, 0xFF202630);
        graphics.fill(panelX + 154, panelY + 66, panelX + panelWidth - 10, panelY + panelHeight - 44, 0xFF0D1117);
        super.extractRenderState(graphics);

        graphics.text(font, "◈  ROBOT WORKSPACE", panelX + 12, panelY + 9, 0xFFE6EDF3, false);
        graphics.text(font, "C:\\PROGRAMMABLE_ROBOT", panelX + 14, panelY + 51, 0xFF8B949E, false);
        graphics.text(font, "EXPLORER", panelX + 16, panelY + 69, 0xFF58A6FF, false);
        graphics.text(font, currentFile, panelX + 166, panelY + 51, 0xFFE6EDF3, false);
        if (!isEditableFile()) {
            String[] lines = source.split("\\R", -1);
            int maxLines = Math.max(1, (panelHeight - 112) / 10);
            for (int i = 0; i < Math.min(lines.length, maxLines); i++) {
                String line = lines[i];
                if (line.length() > 90) line = line.substring(0, 87) + "...";
                graphics.text(font, line, panelX + 166, panelY + 76 + i * 10, 0xFFB7C5D3, false);
            }
            graphics.text(font, "READ ONLY", panelX + 166, panelY + panelHeight - 54, 0xFFF2CC60, false);
        }
        graphics.text(font, "● " + status, panelX + 12, panelY + panelHeight - 24,
                status.startsWith("ERROR") ? 0xFFFF7B72 : 0xFF3FB950, false);
        graphics.fill(panelX, panelY + panelHeight - 1, panelX + panelWidth, panelY + panelHeight, 0xFF303846);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}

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

    private int panelX;
    private int panelY;
    private int panelWidth;
    private int panelHeight;

    public ComputerScreen(BlockPos computerPos, String file, String content, String status) {
        super(Component.literal("Programmable Robot"));
        this.computerPos = computerPos;
        this.currentFile = file == null ? "robot/main.py" : file;
        this.source = content == null ? "" : content;
        this.status = status == null ? "UNKNOWN" : status;
    }

    @Override
    protected void init() {
        panelWidth = Math.min(660, width - 16);
        panelHeight = Math.min(390, height - 24);
        panelX = (width - panelWidth) / 2;
        panelY = (height - panelHeight) / 2;

        int sidebarWidth = 118;
        int editorX = panelX + sidebarWidth + 12;
        int editorY = panelY + 61;
        int editorWidth = Math.max(120, panelWidth - sidebarWidth - 25);
        int editorHeight = Math.max(90, panelHeight - 105);

        editor = MultiLineEditBox.builder()
                .setX(editorX)
                .setY(editorY)
                .setTextColor(0xFFE4F7F0)
                .setTextShadow(false)
                .setCursorColor(0xFF47FFB0)
                .setShowBackground(false)
                .setShowDecorations(true)
                .build(font, editorWidth, editorHeight, Component.literal(currentFile));
        editor.setCharacterLimit(32_768);
        editor.setLineLimit(900);
        editor.setValue(source);
        editor.setFocused(true);
        addRenderableWidget(editor);

        int fileX = panelX + 12;
        addRenderableWidget(Button.builder(Component.literal("main.py"),
                        button -> openFile("robot/main.py"))
                .bounds(fileX, panelY + 57, 101, 20).build());
        addRenderableWidget(Button.builder(Component.literal("info.txt"),
                        button -> openFile("info.txt"))
                .bounds(fileX, panelY + 82, 101, 20).build());
        addRenderableWidget(Button.builder(Component.literal("latest.log"),
                        button -> openFile("logs/latest.log"))
                .bounds(fileX, panelY + 107, 101, 20).build());

        int buttonY = panelY + panelHeight - 31;
        int right = panelX + panelWidth - 10;
        addRenderableWidget(Button.builder(Component.literal("SAVE"), button -> send("save"))
                .bounds(right - 166, buttonY, 50, 20).build());
        addRenderableWidget(Button.builder(Component.literal("RUN"), button -> send("run"))
                .bounds(right - 110, buttonY, 48, 20).build());
        addRenderableWidget(Button.builder(Component.literal("STOP"), button -> send("stop"))
                .bounds(right - 56, buttonY, 48, 20).build());
    }

    private void openFile(String file) {
        if (currentFile.equals("robot/main.py") && editor != null) {
            source = editor.getValue();
        }
        currentFile = file;
        status = "OPENING " + file;
        ClientPlayNetworking.send(new ComputerActionPayload(computerPos, "open", file, ""));
    }

    private void send(String action) {
        if (!currentFile.equals("robot/main.py")) {
            status = "READ-ONLY FILE";
            return;
        }
        source = editor == null ? source : editor.getValue();
        status = switch (action) {
            case "run" -> "STARTING...";
            case "stop" -> "STOPPING...";
            default -> "SAVING...";
        };
        ClientPlayNetworking.send(new ComputerActionPayload(computerPos, action, currentFile, source));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        graphics.fill(panelX, panelY, panelX + panelWidth, panelY + panelHeight, 0xF20A1016);
        graphics.fill(panelX, panelY, panelX + panelWidth, panelY + 27, 0xFF101E28);
        graphics.fill(panelX + 8, panelY + 37, panelX + 8 + 104, panelY + panelHeight - 40, 0xFF111B23);
        graphics.fill(panelX + 122, panelY + 37, panelX + panelWidth - 8, panelY + panelHeight - 40, 0xFF080D12);

        super.extractRenderState(graphics);

        graphics.text(font, "PROGRAMMABLE ROBOT  //  SYSTEM CONSOLE",
                panelX + 10, panelY + 9, 0xFF55F5B5, false);
        graphics.text(font, "C:\\PROGRAMMABLE_ROBOT", panelX + 17, panelY + 45, 0xFF8AB8AA, false);
        graphics.text(font, "FILES", panelX + 17, panelY + 138, 0xFF547E72, false);
        graphics.text(font, currentFile, panelX + 132, panelY + 44, 0xFF82C9AE, false);
        graphics.text(font, "LINK: " + status, panelX + 10, panelY + panelHeight - 23,
                status.startsWith("ERROR") ? 0xFFFF7777 : 0xFF70DFAA, false);
        graphics.fill(panelX, panelY, panelX + panelWidth, panelY + 1, 0xFF36DFA0);
        graphics.fill(panelX, panelY + panelHeight - 1, panelX + panelWidth, panelY + panelHeight, 0xFF1E6C55);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}

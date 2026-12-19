package dev.silverwall.programmablerobot.client.robos;

import dev.silverwall.programmablerobot.client.ProgrammableRobotClient;
import dev.silverwall.programmablerobot.network.ComputerActionPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import com.mojang.blaze3d.platform.InputConstants;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * RobOS desktop and Robot Hub.
 *
 * This first milestone replaces the old first-open screen with the OS desktop.
 * Robot files are still opened through the existing server-authoritative
 * ComputerActionPayload path, so the filesystem and Python runtime are unchanged.
 */
public final class RobOSScreen extends Screen {
    private record RobotCard(String root, String name, String color,
                             boolean running, boolean charging, int battery) {}

    private final BlockPos computerPos;
    private final List<RobotCard> robots = new ArrayList<>();
    private String status;
    private String entriesText;
    private String pendingOpenFile;
    private String selectedRobotRoot;
    private int bootTicks;
    private int helpX, helpY;

    public RobOSScreen(BlockPos computerPos, String status, String entries) {
        super(Component.literal("RobOS — Programmable Robot"));
        this.computerPos = computerPos;
        this.status = status == null ? "SYSTEM READY" : status;
        this.entriesText = entries == null ? "" : entries;
        parseRobots();
    }

    public boolean belongsTo(BlockPos pos) {
        return computerPos.equals(pos);
    }

    public boolean matchesPendingOpen(BlockPos pos, String file) {
        return computerPos.equals(pos) && pendingOpenFile != null && pendingOpenFile.equals(file);
    }

    public void acceptInitialData(String file, String content, String newStatus, String newEntries) {
        if (newStatus != null && !newStatus.isBlank()) status = newStatus;
        if (newEntries != null && !newEntries.equals(entriesText)) {
            entriesText = newEntries;
            parseRobots();
        }
    }

    public void acceptExplorerUpdate(String newEntries) {
        if (newEntries == null || newEntries.equals(entriesText)) return;
        entriesText = newEntries;
        parseRobots();
    }

    public void acceptRobotStatus(String newStatus) {
        if (newStatus != null && !newStatus.isBlank()) status = newStatus;
    }

    private void parseRobots() {
        robots.clear();
        for (String line : entriesText.split("\\R")) {
            String[] parts = line.split("\\|", -1);
            if (parts.length < 2 || !parts[0].equals("D") || !parts[1].startsWith("@")) continue;
            String root = parts[1];
            // Robot roots have no path suffix; subfolders live below @UUID/.
            if (root.indexOf('/') >= 0) continue;

            String name = parts.length > 2 && !parts[2].isBlank()
                    ? parts[2] : "Unknown Robot";
            String color = parts.length > 3 ? parts[3] : "light_blue";
            boolean running = parts.length > 4 && (parts[4].equals("1") || parts[4].equalsIgnoreCase("true"));
            int battery = 100;
            if (parts.length > 5) {
                try { battery = Math.max(0, Math.min(100, Integer.parseInt(parts[5]))); }
                catch (NumberFormatException ignored) { battery = 100; }
            }
            boolean charging = parts.length > 6 && (parts[6].equals("1") || parts[6].equalsIgnoreCase("true"));
            robots.add(new RobotCard(root, name, color, running, charging, battery));
        }
        robots.sort((a, b) -> a.name().compareToIgnoreCase(b.name()));
        if (selectedRobotRoot != null && robots.stream().noneMatch(r -> r.root().equals(selectedRobotRoot))) {
            selectedRobotRoot = null;
        }
    }

    @Override
    protected void init() {
        helpX = 10;
        helpY = height - 24;
    }

    @Override
    public void tick() {
        super.tick();
        if (bootTicks < 42) bootTicks++;
    }

    private boolean isBooting() {
        return bootTicks < 42;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        if (isBooting()) {
            drawBootScreen(graphics);
            return;
        }
        drawDesktop(graphics);
    }

    private void drawBootScreen(GuiGraphicsExtractor graphics) {
        graphics.fill(0, 0, width, height, 0xFF050D18);
        int centerX = width / 2;
        int centerY = height / 2;
        drawPixelLogo(graphics, centerX - 18, centerY - 56, 2);
        graphics.text(font, "ROBOS", centerX - font.width("ROBOS") / 2, centerY - 10,
                RobOSTheme.CYAN, false);
        graphics.text(font, "PROGRAMMABLE ROBOT OPERATING ENVIRONMENT",
                centerX - font.width("PROGRAMMABLE ROBOT OPERATING ENVIRONMENT") / 2,
                centerY + 5, RobOSTheme.MUTED, false);

        String[] lines = {
                "INITIALIZING DISPLAY DRIVER",
                "CONNECTING ROBOT NETWORK",
                "MOUNTING ROBOT FILE SYSTEM",
                "STARTING DESKTOP SERVICES"
        };
        int active = Math.min(lines.length - 1, bootTicks / 10);
        for (int i = 0; i < lines.length; i++) {
            int color = i <= active ? RobOSTheme.TEXT : 0xFF355064;
            graphics.text(font, (i <= active ? "> " : "  ") + lines[i],
                    centerX - 90, centerY + 34 + i * 11, color, false);
        }

        int barWidth = Math.min(220, Math.max(120, width - 50));
        int barX = centerX - barWidth / 2;
        int barY = centerY + 88;
        graphics.fill(barX, barY, barX + barWidth, barY + 5, RobOSTheme.BORDER);
        int progress = Math.min(barWidth - 2, (barWidth - 2) * bootTicks / 42);
        graphics.fill(barX + 1, barY + 1, barX + 1 + progress, barY + 4, RobOSTheme.CYAN);
        graphics.text(font, "BUILD 2.1.8  /  FABRIC 26.4",
                centerX - font.width("BUILD 2.1.8  /  FABRIC 26.4") / 2,
                barY + 14, RobOSTheme.MUTED, false);
    }

    private void drawDesktop(GuiGraphicsExtractor graphics) {
        graphics.fill(0, 0, width, height, RobOSTheme.BACKGROUND);
        for (int x = 0; x < width; x += 24) {
            graphics.fill(x, 0, x + 1, height, 0x180F8FB0);
        }
        for (int y = 0; y < height; y += 24) {
            graphics.fill(0, y, width, y + 1, 0x180F8FB0);
        }

        // Top system bar.
        graphics.fill(0, 0, width, 30, 0xFF091827);
        graphics.fill(0, 29, width, 30, RobOSTheme.CYAN_DIM);
        drawPixelLogo(graphics, 10, 7, 1);
        graphics.text(font, "ROBOS", 31, 10, RobOSTheme.CYAN, false);
        graphics.text(font, "SYSTEM DESKTOP", 83, 10, RobOSTheme.MUTED, false);
        String online = "● " + (robots.isEmpty() ? "NO ROBOTS" : robots.size() + " ROBOT" + (robots.size() == 1 ? "" : "S"));
        graphics.text(font, online, Math.max(135, width - font.width(online) - 12), 10,
                robots.isEmpty() ? RobOSTheme.AMBER : RobOSTheme.GREEN, false);

        // Left application dock.
        graphics.fill(0, 30, 56, height - 24, 0xE8091929);
        graphics.fill(55, 30, 56, height - 24, RobOSTheme.BORDER);
        drawDockIcon(graphics, 14, 48, "H", RobOSTheme.CYAN, true);
        drawDockIcon(graphics, 14, 91, "F", 0xFFFFC76A, false);
        drawDockIcon(graphics, 14, 134, "L", 0xFF94A8FF, false);
        graphics.text(font, "HUB", 17, 75, RobOSTheme.MUTED, false);
        graphics.text(font, "FILES", 12, 118, RobOSTheme.MUTED, false);
        graphics.text(font, "LOGS", 15, 161, RobOSTheme.MUTED, false);

        int contentX = 72;
        int contentRight = width - 14;
        graphics.text(font, "ROBOT HUB", contentX, 43, RobOSTheme.TEXT, false);
        graphics.text(font, "SELECT A UNIT TO ACCESS ITS WORKSPACE",
                contentX, 57, RobOSTheme.MUTED, false);
        graphics.fill(contentX, 72, contentRight, 73, RobOSTheme.BORDER);
        graphics.text(font, shorten(status == null ? "SYSTEM READY" : status, contentRight - contentX),
                contentX, 88, pendingOpenFile == null ? RobOSTheme.MUTED : RobOSTheme.AMBER, false);

        String countText = String.format("%02d CONNECTED", robots.size());
        graphics.text(font, countText, Math.max(contentX, contentRight - font.width(countText)),
                80, RobOSTheme.CYAN_DIM, false);

        if (robots.isEmpty()) {
            drawEmptyState(graphics, contentX, 106, contentRight - contentX);
        } else {
            drawRobotCards(graphics, contentX, 104, contentRight - contentX);
        }

        // Bottom taskbar.
        graphics.fill(0, height - 24, width, height, 0xFF091827);
        graphics.fill(0, height - 25, width, height - 24, RobOSTheme.CYAN_DIM);
        graphics.fill(8, height - 19, 18, height - 9, RobOSTheme.CYAN);
        graphics.fill(11, height - 22, 15, height - 17, RobOSTheme.CYAN);
        graphics.text(font, "RobOS", 24, height - 17, RobOSTheme.TEXT, false);
        graphics.fill(71, height - 20, 72, height - 7, RobOSTheme.BORDER);
        graphics.text(font, "ROBOT HUB", 82, height - 17, RobOSTheme.CYAN, false);
        String help = "HELP";
        graphics.text(font, help, helpX, helpY + 3, RobOSTheme.MUTED, false);
        String clock = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"));
        graphics.text(font, clock, Math.max(0, width - font.width(clock) - 12),
                height - 17, RobOSTheme.TEXT, false);
        if (pendingOpenFile != null) {
            graphics.text(font, "OPENING WORKSPACE...", contentX, height - 42,
                    RobOSTheme.AMBER, false);
        }
    }

    private void drawRobotCards(GuiGraphicsExtractor graphics, int startX, int startY, int availableWidth) {
        int gap = 10;
        int columns = Math.max(1, Math.min(4, (availableWidth + gap) / 142));
        int cardWidth = Math.max(104, Math.min(156, (availableWidth - gap * (columns - 1)) / columns));
        int cardHeight = 88;
        int visibleRows = Math.max(1, (height - startY - 48) / (cardHeight + gap));
        int visibleCount = Math.min(robots.size(), columns * visibleRows);

        for (int i = 0; i < visibleCount; i++) {
            RobotCard robot = robots.get(i);
            int column = i % columns;
            int row = i / columns;
            int x = startX + column * (cardWidth + gap);
            int y = startY + row * (cardHeight + gap);
            boolean selected = robot.root().equals(selectedRobotRoot);
            int accent = RobOSTheme.accent(robot.color());

            graphics.fill(x, y, x + cardWidth, y + cardHeight,
                    selected ? RobOSTheme.PANEL_HOVER : RobOSTheme.PANEL);
            graphics.fill(x, y, x + cardWidth, y + 1, selected ? RobOSTheme.CYAN : RobOSTheme.BORDER);
            graphics.fill(x, y + cardHeight - 1, x + cardWidth, y + cardHeight, RobOSTheme.BORDER);
            graphics.fill(x, y, x + 1, y + cardHeight, RobOSTheme.BORDER);
            graphics.fill(x + cardWidth - 1, y, x + cardWidth, y + cardHeight, RobOSTheme.BORDER);

            drawRobotAvatar(graphics, x + 10, y + 17, accent);
            int textX = x + 58;
            graphics.text(font, shorten(robot.name(), cardWidth - 66), textX, y + 17,
                    RobOSTheme.TEXT, false);
            String state = robot.running() ? "RUNNING" : "IDLE";
            int stateColor = robot.running() ? RobOSTheme.GREEN : RobOSTheme.MUTED;
            if (robot.charging()) {
                state = "CHARGING";
                stateColor = RobOSTheme.CYAN;
            }
            graphics.text(font, state, textX, y + 31, stateColor, false);
            graphics.text(font, "BAT " + robot.battery() + "%", textX, y + 47,
                    robot.battery() <= 20 ? RobOSTheme.AMBER : RobOSTheme.MUTED, false);
            int batteryWidth = Math.max(30, cardWidth - 70);
            graphics.fill(textX, y + 63, textX + batteryWidth, y + 67, 0xFF1B3448);
            int fill = batteryWidth * robot.battery() / 100;
            if (fill > 0) graphics.fill(textX, y + 63, textX + fill, y + 67,
                    robot.battery() <= 20 ? RobOSTheme.AMBER : accent);
            graphics.text(font, "DOUBLE CLICK TO OPEN", x + 10, y + 75,
                    0xFF64869A, false);
        }
        if (robots.size() > visibleCount) {
            graphics.text(font, "+" + (robots.size() - visibleCount) + " MORE UNITS",
                    startX, startY + visibleRows * (cardHeight + gap), RobOSTheme.MUTED, false);
        }
    }

    private void drawRobotAvatar(GuiGraphicsExtractor graphics, int x, int y, int accent) {
        // A compact pixel-art face, tinted with the robot's actual dye color.
        graphics.fill(x + 9, y, x + 15, y + 5, accent);
        graphics.fill(x + 11, y - 4, x + 13, y + 1, RobOSTheme.CYAN);
        graphics.fill(x + 3, y + 7, x + 29, y + 31, 0xFF06111D);
        graphics.fill(x + 5, y + 5, x + 27, y + 29, accent);
        graphics.fill(x + 8, y + 8, x + 24, y + 25, 0xFF0A1A2A);
        graphics.fill(x + 10, y + 12, x + 13, y + 17, RobOSTheme.CYAN);
        graphics.fill(x + 19, y + 12, x + 22, y + 17, RobOSTheme.CYAN);
        graphics.fill(x + 13, y + 21, x + 19, y + 23, 0xFFB3F7FF);
        graphics.fill(x, y + 13, x + 4, y + 22, accent);
        graphics.fill(x + 28, y + 13, x + 32, y + 22, accent);
    }

    private void drawDockIcon(GuiGraphicsExtractor graphics, int x, int y, String label,
                              int accent, boolean active) {
        graphics.fill(x, y, x + 28, y + 24, active ? RobOSTheme.PANEL_HOVER : RobOSTheme.PANEL);
        graphics.fill(x, y, x + 28, y + 1, active ? RobOSTheme.CYAN : RobOSTheme.BORDER);
        graphics.fill(x, y + 23, x + 28, y + 24, RobOSTheme.BORDER);
        graphics.text(font, label, x + 10, y + 8, accent, false);
    }

    private void drawEmptyState(GuiGraphicsExtractor graphics, int x, int y, int w) {
        int panelWidth = Math.max(100, Math.min(250, w - 12));
        int panelX = x + Math.max(0, (w - panelWidth) / 2);
        graphics.fill(panelX, y + 20, panelX + panelWidth, y + 116, 0xC80C1D2E);
        graphics.fill(panelX, y + 20, panelX + panelWidth, y + 21, RobOSTheme.BORDER);
        drawRobotAvatar(graphics, panelX + panelWidth / 2 - 16, y + 34, RobOSTheme.CYAN_DIM);
        String title = "NO ROBOTS DETECTED";
        graphics.text(font, title, panelX + (panelWidth - font.width(title)) / 2,
                y + 76, RobOSTheme.TEXT, false);
        String hint = "PLACE A ROBOT NEAR THE COMPUTER";
        graphics.text(font, hint, panelX + (panelWidth - font.width(hint)) / 2,
                y + 91, RobOSTheme.MUTED, false);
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
        String result = value == null ? "Robot" : value;
        while (result.length() > 3 && font.width(result) > maxWidth) {
            result = result.substring(0, result.length() - 2) + "…";
        }
        return result;
    }

    private void openRobot(RobotCard robot) {
        openRobotFile(robot, "main.py");
    }

    private void openRobotFile(RobotCard robot, String relativePath) {
        if (robot == null || pendingOpenFile != null) return;
        selectedRobotRoot = robot.root();
        pendingOpenFile = robot.root() + "/" + relativePath;
        status = "OPENING " + robot.name();
        ClientPlayNetworking.send(new ComputerActionPayload(
                computerPos, "open", pendingOpenFile, ""
        ));
    }

    private void openHelp() {
        if (pendingOpenFile != null) return;
        pendingOpenFile = "help/info.rtf";
        ClientPlayNetworking.send(new ComputerActionPayload(
                computerPos, "open", pendingOpenFile, ""
        ));
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (isBooting()) return true;
        if (event.buttonInfo().button() != InputConstants.MOUSE_BUTTON_LEFT) {
            return super.mouseClicked(event, doubleClick);
        }

        double mouseX = event.x();
        double mouseY = event.y();
        if (mouseY >= height - 24 && mouseX >= helpX - 4 && mouseX <= helpX + 36) {
            openHelp();
            return true;
        }

        if (mouseX >= 0 && mouseX < 56) {
            if ((mouseY >= 86 && mouseY < 126) || (mouseY >= 129 && mouseY < 174)) {
                if (selectedRobotRoot == null) {
                    status = "SELECT A ROBOT FIRST";
                    return true;
                }
                RobotCard selected = robots.stream()
                        .filter(r -> r.root().equals(selectedRobotRoot)).findFirst().orElse(null);
                if (mouseY < 126) openRobotFile(selected, "main.py");
                else openRobotFile(selected, "logs/latest.log");
                return true;
            }
            return true;
        }

        int startX = 72;
        int startY = 104;
        int availableWidth = width - startX - 14;
        int gap = 10;
        int columns = Math.max(1, Math.min(4, (availableWidth + gap) / 142));
        int cardWidth = Math.max(104, Math.min(156, (availableWidth - gap * (columns - 1)) / columns));
        int cardHeight = 88;
        for (int i = 0; i < robots.size(); i++) {
            int column = i % columns;
            int row = i / columns;
            int x = startX + column * (cardWidth + gap);
            int y = startY + row * (cardHeight + gap);
            if (mouseX >= x && mouseX < x + cardWidth && mouseY >= y && mouseY < y + cardHeight) {
                RobotCard robot = robots.get(i);
                selectedRobotRoot = robot.root();
                if (doubleClick) openRobot(robot);
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (isBooting()) return true;
        if (event.isEscape()) {
            onClose();
            return true;
        }
        if (event.isConfirmation() && selectedRobotRoot != null) {
            robots.stream().filter(r -> r.root().equals(selectedRobotRoot)).findFirst().ifPresent(this::openRobot);
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void onClose() {
        ProgrammableRobotClient.clearRobOSScreen(this);
        super.onClose();
    }
}

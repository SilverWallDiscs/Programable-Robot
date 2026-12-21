package dev.silverwall.programmablerobot.client.robos;

import dev.silverwall.programmablerobot.robos.RobOSFlowZoom;
import dev.silverwall.programmablerobot.flow.model.Comment;
import dev.silverwall.programmablerobot.flow.model.Connection;
import dev.silverwall.programmablerobot.flow.model.Frame;
import dev.silverwall.programmablerobot.flow.model.Port;
import dev.silverwall.programmablerobot.flow.model.PortDirection;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeType;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.List;

/** Canvas rendering, view transforms, hit-testing, ports and typed bezier wires. */
final class FlowCanvas {
    private static final double PORT_HIT_RADIUS = 18.0D;

    private FlowCanvas() { }

    static int[] bounds(RobOSWindow window) {
        return new int[]{window.x + 12, window.y + 80,
                Math.max(120, window.width - 222), Math.max(80, window.height - 170)};
    }

    static int[] screenToWorld(RobOSWindow window, double mouseX, double mouseY) {
        int[] bounds = bounds(window);
        double zoom = Math.max(RobOSFlowZoom.MIN_ZOOM, Math.min(RobOSFlowZoom.MAX_ZOOM, window.flowZoom));
        return new int[]{
                (int) Math.floor((mouseX - bounds[0]) / zoom - window.flowPanX),
                (int) Math.floor((mouseY - bounds[1]) / zoom - window.flowPanY)
        };
    }

    static int[] worldToScreen(RobOSWindow window, double worldX, double worldY) {
        int[] bounds = bounds(window);
        return new int[]{
                bounds[0] + (int) Math.round((worldX + window.flowPanX) * window.flowZoom),
                bounds[1] + (int) Math.round((worldY + window.flowPanY) * window.flowZoom)
        };
    }

    static RobOSFlowGraph.PortHit portAtScreen(RobOSWindow window, double mouseX, double mouseY) {
        if (window == null || window.flowGraph == null) return null;
        int[] bounds = bounds(window);
        if (mouseX < bounds[0] || mouseX >= bounds[0] + bounds[2]
                || mouseY < bounds[1] || mouseY >= bounds[1] + bounds[3]) return null;

        // Hit-test in screen pixels so zoom and pan never introduce world-space rounding errors.
        List<RobOSFlowGraph.Node> nodes = window.flowGraph.nodes();
        for (int nodeIndex = nodes.size() - 1; nodeIndex >= 0; nodeIndex--) {
            RobOSFlowGraph.Node node = nodes.get(nodeIndex);
            List<Port> ports = node.ports;
            for (int portIndex = ports.size() - 1; portIndex >= 0; portIndex--) {
                Port port = ports.get(portIndex);
                RobOSFlowGraph.PortPosition local = window.flowGraph.portPosition(node, port);
                int[] position = worldToScreen(window, node.x + local.x(), node.y + local.y());
                double dx = mouseX - position[0];
                double dy = mouseY - position[1];
                double radius = Math.max(PORT_HIT_RADIUS, 10.0D * window.flowZoom);
                if (dx * dx + dy * dy <= radius * radius) return new RobOSFlowGraph.PortHit(node, port);
            }
        }
        return null;
    }

    static int[] portScreenPosition(RobOSWindow window, RobOSFlowGraph graph,
                                    RobOSFlowGraph.Node node, Port port) {
        RobOSFlowGraph.PortPosition local = graph.portPosition(node, port);
        return worldToScreen(window, node.x + local.x(), node.y + local.y());
    }

    static void draw(GuiGraphicsExtractor graphics, Font font, RobOSWindow window,
                     boolean selecting, int selectionStartX, int selectionStartY,
                     int selectionCurrentX, int selectionCurrentY,
                     double dragMouseX, double dragMouseY, boolean drawingConnection) {
        if (window == null || window.flowGraph == null) return;
        int[] bounds = bounds(window);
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

        for (Frame frame : window.flowGraph.frames()) {
            int[] position = worldToScreen(window, frame.x(), frame.y());
            int fx = position[0], fy = position[1];
            int fw = Math.max(16, (int) Math.round(frame.width() * window.flowZoom));
            int fh = Math.max(16, (int) Math.round(frame.height() * window.flowZoom));
            if (fx + fw < canvasX || fx > canvasX + canvasW || fy + fh < canvasY || fy > canvasY + canvasH) continue;
            graphics.fill(fx, fy, fx + fw, fy + fh, frame.colorArgb());
            graphics.fill(fx, fy, fx + fw, fy + 2, 0xFF8DB6D1);
            graphics.text(font, shorten(font, frame.title(), fw - 12), fx + 6, fy + 6, RobOSTheme.TEXT, false);
        }
        for (Comment comment : window.flowGraph.comments()) {
            int[] position = worldToScreen(window, comment.x(), comment.y());
            int cx = position[0], cy = position[1];
            int cw = Math.max(36, (int) Math.round(comment.width() * window.flowZoom));
            int ch = Math.max(24, (int) Math.round(comment.height() * window.flowZoom));
            if (cx + cw < canvasX || cx > canvasX + canvasW || cy + ch < canvasY || cy > canvasY + canvasH) continue;
            graphics.fill(cx, cy, cx + cw, cy + ch, 0xD91B2533);
            graphics.fill(cx, cy, cx + cw, cy + 2, comment.colorArgb());
            graphics.text(font, shorten(font, comment.text().replace('\n', ' '), cw - 12),
                    cx + 6, cy + 8, 0xFFFFDFA0, false);
        }

        int nodeW = Math.max(48, (int) Math.round(RobOSFlowGraph.NODE_WIDTH * window.flowZoom));
        int nodeH = Math.max(32, (int) Math.round(RobOSFlowGraph.NODE_HEIGHT * window.flowZoom));
        for (Connection edge : window.flowGraph.connections()) {
            RobOSFlowGraph.Node source = window.flowGraph.find(edge.fromNodeId());
            RobOSFlowGraph.Node target = window.flowGraph.find(edge.toNodeId());
            if (source == null || target == null) continue;
            Port output = source.findPort(edge.outputPortId());
            Port input = target.findPort(edge.inputPortId());
            if (output == null || input == null) continue;
            int[] from = portScreenPosition(window, window.flowGraph, source, output);
            int[] to = portScreenPosition(window, window.flowGraph, target, input);
            if (Math.max(from[0], to[0]) < canvasX || Math.min(from[0], to[0]) > canvasX + canvasW
                    || Math.max(from[1], to[1]) < canvasY || Math.min(from[1], to[1]) > canvasY + canvasH) continue;
            String traceTarget = "FAILED".equals(window.flowTraceState)
                    ? window.failedFlowNodeId : window.activeFlowNodeId;
            boolean activeRoute = ("RUNNING".equals(window.flowTraceState)
                    || "STEPPING".equals(window.flowTraceState)
                    || "PAUSE PENDING".equals(window.flowTraceState)
                    || "PAUSED".equals(window.flowTraceState)
                    || "FAILED".equals(window.flowTraceState))
                    && edge.fromNodeId().equals(window.previousFlowNodeId)
                    && edge.toNodeId().equals(traceTarget);
            int wireColor = activeRoute ? 0xFF4DA3FF : output.dataType().colorArgb();
            drawWire(graphics, from[0], from[1], to[0], to[1], wireColor);
        }

        for (RobOSFlowGraph.Node node : window.flowGraph.nodes()) {
            int[] nodePosition = worldToScreen(window, node.x, node.y);
            int nx = nodePosition[0], ny = nodePosition[1];
            if (nx + nodeW < canvasX || nx > canvasX + canvasW
                    || ny + nodeH < canvasY || ny > canvasY + canvasH) continue;
            FlowNodeType definition = node.definition();
            int accent = accent(node.type);
            boolean selected = window.selectedFlowNodeIds.contains(node.id)
                    || node.id.equals(window.selectedFlowNodeId);
            boolean runningNode = ("RUNNING".equals(window.flowTraceState)
                    || "STEPPING".equals(window.flowTraceState)
                    || "PAUSE PENDING".equals(window.flowTraceState))
                    && node.id.equals(window.activeFlowNodeId);
            boolean failedNode = "FAILED".equals(window.flowTraceState)
                    && node.id.equals(window.failedFlowNodeId);
            boolean pausedNode = "PAUSED".equals(window.flowTraceState)
                    && node.id.equals(window.activeFlowNodeId);
            boolean breakpoint = window.flowBreakpoints.contains(node.id);
            int debugBorder = failedNode ? RobOSTheme.RED
                    : (pausedNode ? RobOSTheme.AMBER : (runningNode ? 0xFF4DA3FF : 0));
            graphics.fill(nx - 4, ny - 4, nx + nodeW + 4, ny + nodeH + 4,
                    selected ? 0xB04DEBFF : 0x90000000);
            if (debugBorder != 0) {
                graphics.fill(nx - 2, ny - 2, nx + nodeW + 2, ny + nodeH + 2, debugBorder);
            }
            graphics.fill(nx, ny, nx + nodeW, ny + nodeH, 0xFF10273A);
            graphics.fill(nx, ny, nx + nodeW, ny + 2, selected ? RobOSTheme.CYAN : accent);
            graphics.fill(nx, ny + 2, nx + nodeW, ny + 24, 0xFF18364C);
            if (breakpoint) graphics.fill(nx + nodeW - 10, ny + 7, nx + nodeW - 5, ny + 12, RobOSTheme.RED);
            String title = definition == null ? node.type : definition.title().toUpperCase(java.util.Locale.ROOT);
            String traceLabel = runningNode ? "RUNNING"
                    : (failedNode ? "FAILED" : (pausedNode ? "PAUSED" : ""));
            int titleWidth = nodeW - 16 - (traceLabel.isEmpty() ? 0 : font.width(traceLabel) + 12);
            graphics.text(font, shorten(font, title, titleWidth), nx + 8, ny + 7, accent, false);
            if (!traceLabel.isEmpty()) {
                graphics.text(font, traceLabel, nx + nodeW - font.width(traceLabel) - 7, ny + 7,
                        failedNode ? RobOSTheme.RED : 0xFF78BCFF, false);
            }
            String summary = definition == null ? node.type : definition.summary();
            graphics.text(font, shorten(font, summary, nodeW - 16), nx + 8, ny + 33, RobOSTheme.MUTED, false);
            graphics.fill(nx + 7, ny + nodeH - 27, nx + nodeW - 7, ny + nodeH - 26, 0xFF29475C);
            graphics.text(font, shorten(font, node.displayValue(), nodeW - 16),
                    nx + 8, ny + nodeH - 19, RobOSTheme.TEXT, false);

            for (Port port : node.ports) {
                int[] position = portScreenPosition(window, window.flowGraph, node, port);
                int radius = Math.max(4, (int) Math.round(5 * window.flowZoom));
                boolean armedPort = node.id.equals(window.connectingFlowNodeId)
                        && port.id().equals(window.connectingFlowPortId);
                if (armedPort) {
                    graphics.fill(position[0] - radius - 6, position[1] - radius - 6,
                            position[0] + radius + 6, position[1] + radius + 6, RobOSTheme.CYAN);
                }
                graphics.fill(position[0] - radius - 2, position[1] - radius - 2,
                        position[0] + radius + 2, position[1] + radius + 2, 0xFF06121D);
                graphics.fill(position[0] - radius, position[1] - radius,
                        position[0] + radius, position[1] + radius, port.dataType().colorArgb());
                if (window.flowZoom >= 0.78D) {
                    String portLabel = shorten(font, port.name(), 45);
                    int labelX = port.direction() == PortDirection.INPUT
                            ? position[0] + 7 : position[0] - font.width(portLabel) - 7;
                    graphics.text(font, portLabel, labelX, position[1] - 3,
                            port.dataType().colorArgb(), false);
                }
            }
        }

        if (window.connectingFlowNodeId != null && drawingConnection) {
            RobOSFlowGraph.Node source = window.flowGraph.find(window.connectingFlowNodeId);
            Port port = source == null ? null : source.findPort(window.connectingFlowPortId);
            if (source != null && port != null) {
                int[] start = portScreenPosition(window, window.flowGraph, source, port);
                drawWire(graphics, start[0], start[1], (int) dragMouseX, (int) dragMouseY,
                        port.dataType().colorArgb());
            }
        }
        if (selecting) {
            int left = Math.min(selectionStartX, selectionCurrentX);
            int top = Math.min(selectionStartY, selectionCurrentY);
            int right = Math.max(selectionStartX, selectionCurrentX);
            int bottom = Math.max(selectionStartY, selectionCurrentY);
            graphics.fill(left, top, right, top + 1, RobOSTheme.CYAN);
            graphics.fill(left, bottom, right, bottom + 1, RobOSTheme.CYAN);
            graphics.fill(left, top, left + 1, bottom, RobOSTheme.CYAN);
            graphics.fill(right, top, right + 1, bottom, RobOSTheme.CYAN);
        }
        graphics.disableScissor();

        if (canvasW > 180) {
            int miniX = canvasX + canvasW - 104, miniY = canvasY + 8;
            graphics.fill(miniX, miniY, miniX + 96, miniY + 62, 0xE8102435);
            graphics.fill(miniX, miniY, miniX + 96, miniY + 1, RobOSTheme.CYAN_DIM);
            List<RobOSFlowGraph.Node> nodes = window.flowGraph.nodes();
            if (!nodes.isEmpty()) {
                int minX = nodes.stream().mapToInt(node -> node.x).min().orElse(0);
                int minY = nodes.stream().mapToInt(node -> node.y).min().orElse(0);
                int maxX = nodes.stream().mapToInt(node -> node.x + RobOSFlowGraph.NODE_WIDTH).max().orElse(1);
                int maxY = nodes.stream().mapToInt(node -> node.y + RobOSFlowGraph.NODE_HEIGHT).max().orElse(1);
                double scale = Math.min(82.0D / Math.max(1, maxX - minX),
                        48.0D / Math.max(1, maxY - minY));
                for (RobOSFlowGraph.Node node : nodes) {
                    int px = miniX + 7 + (int) Math.round((node.x - minX) * scale);
                    int py = miniY + 7 + (int) Math.round((node.y - minY) * scale);
                    graphics.fill(px, py, px + 3, py + 3, accent(node.type));
                }
            }
            graphics.text(font, "MAP", miniX + 5, miniY + 49, RobOSTheme.MUTED, false);
        }

        graphics.text(font, String.format(java.util.Locale.ROOT, "ZOOM %.0f%%", window.flowZoom * 100.0D),
                canvasX + 8, canvasY + canvasH - 16, RobOSTheme.MUTED, false);
        String hint = window.connectingFlowNodeId == null
                ? "SHIFT SELECT  ·  CTRL+C/X/V  ·  MIDDLE PAN  ·  SCROLL ZOOM  ·  DRAG OR CLICK PORTS"
                : "CONNECTION ARMED  ·  CLICK OR DROP ON A COMPATIBLE PORT";
        graphics.text(font, shorten(font, hint, canvasW - 16), canvasX + 8, canvasY + canvasH - 30,
                RobOSTheme.MUTED, false);
        graphics.text(font, shorten(font, window.flowDirty ? "UNSAVED CHANGES" : window.status,
                canvasW - 24), window.x + 12, window.y + window.height - 17,
                ("FAILED".equals(window.flowTraceState) || window.status.startsWith("ERROR"))
                        ? RobOSTheme.RED : RobOSTheme.MUTED, false);
    }

    static int accent(String type) {
        FlowNodeType definition = dev.silverwall.programmablerobot.flow.registry.FlowNodeRegistry.builtIns()
                .find(type).orElse(null);
        if (definition == null) return RobOSTheme.TEXT;
        return switch (definition.category()) {
            case TRIGGER -> RobOSTheme.GREEN;
            case MOVEMENT -> RobOSTheme.CYAN;
            case ACTION -> 0xFFFF9E70;
            case SENSOR -> 0xFFB58BFF;
            case FLOW -> RobOSTheme.AMBER;
            case DATA -> 0xFF79D6A6;
            case SYSTEM -> 0xFFFFC76A;
        };
    }

    private static void drawWire(GuiGraphicsExtractor graphics, int x1, int y1, int x2, int y2, int color) {
        double bend = Math.max(24.0D, Math.abs(x2 - x1) * 0.48D);
        double c1x = x1 + (x2 >= x1 ? bend : -bend);
        double c2x = x2 - (x2 >= x1 ? bend : -bend);
        int previousX = x1, previousY = y1;
        for (int step = 1; step <= 28; step++) {
            double t = step / 28.0D;
            double oneMinus = 1.0D - t;
            double px = oneMinus * oneMinus * oneMinus * x1
                    + 3 * oneMinus * oneMinus * t * c1x
                    + 3 * oneMinus * t * t * c2x + t * t * t * x2;
            double py = oneMinus * oneMinus * oneMinus * y1
                    + 3 * oneMinus * oneMinus * t * y1
                    + 3 * oneMinus * t * t * y2 + t * t * t * y2;
            int nextX = (int) Math.round(px), nextY = (int) Math.round(py);
            int steps = Math.max(Math.abs(nextX - previousX), Math.abs(nextY - previousY));
            for (int index = 0; index <= steps; index++) {
                double ratio = steps == 0 ? 0.0D : index / (double) steps;
                int lx = (int) Math.round(previousX + (nextX - previousX) * ratio);
                int ly = (int) Math.round(previousY + (nextY - previousY) * ratio);
                graphics.fill(lx - 1, ly - 1, lx + 2, ly + 2, color);
            }
            previousX = nextX;
            previousY = nextY;
        }
    }

    static String shorten(Font font, String value, int maxWidth) {
        if (value == null) return "";
        String result = value;
        while (result.length() > 2 && font.width(result) > maxWidth) {
            result = result.substring(0, result.length() - 2) + "…";
        }
        return result;
    }
}

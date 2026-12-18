package dev.silverwall.programmablerobot.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/**
 * Small Blockbench free-format mesh renderer for the stasis pod.
 * It keeps per-face UVs (the source model uses box_uv=false), the two texture
 * atlases and the Glass/VR_Headset open-close movement from the BB animation.
 */
public final class StasisPodModel {
    private static final Identifier BASE_TEXTURE =
            Identifier.fromNamespaceAndPath("programmable_robot", "textures/block/stasis_pod.png");
    private static final Identifier GLASS_TEXTURE =
            Identifier.fromNamespaceAndPath("programmable_robot", "textures/block/stasis_pod_glass.png");

    private record Group(String name, float ox, float oy, float oz,
                         float rx, float ry, float rz) {}
    private record Quad(float[] xyz, float[] uv, float nx, float ny, float nz) {}

    private static final Map<String, Group> GROUPS;
    private static final Map<String, List<Quad>> BASE_QUADS;
    private static final Map<String, List<Quad>> GLASS_QUADS;
    private static final float TEXTURE_WIDTH;
    private static final float TEXTURE_HEIGHT;

    static {
        JsonObject source = loadSource();
        JsonObject resolution = source.getAsJsonObject("resolution");
        TEXTURE_WIDTH = resolution.get("width").getAsFloat();
        TEXTURE_HEIGHT = resolution.get("height").getAsFloat();

        Map<String, Group> groups = new LinkedHashMap<>();
        for (JsonElement element : source.getAsJsonArray("groups")) {
            JsonObject g = element.getAsJsonObject();
            String id = g.get("uuid").getAsString();
            JsonArray o = g.getAsJsonArray("origin");
            JsonArray r = g.has("rotation") ? g.getAsJsonArray("rotation") : new JsonArray();
            groups.put(id, new Group(
                    g.get("name").getAsString(),
                    at(o, 0), at(o, 1), at(o, 2),
                    at(r, 0), at(r, 1), at(r, 2)));
        }
        GROUPS = Map.copyOf(groups);

        Map<String, List<Quad>> base = new LinkedHashMap<>();
        Map<String, List<Quad>> glass = new LinkedHashMap<>();
        Map<String, JsonObject> elements = new LinkedHashMap<>();
        for (JsonElement element : source.getAsJsonArray("elements")) {
            JsonObject cube = element.getAsJsonObject();
            elements.put(cube.get("uuid").getAsString(), cube);
        }
        // Blockbench stores element/group ownership only in the outliner tree,
        // not in a "group" field on each cube. Walk that tree and attach every
        // face to its actual group before rendering.
        collectGroupGeometry(source.getAsJsonArray("outliner"), elements, groups, base, glass);
        BASE_QUADS = immutable(base);
        GLASS_QUADS = immutable(glass);
    }

    private static void collectGroupGeometry(JsonArray nodes,
                                              Map<String, JsonObject> elements,
                                              Map<String, Group> groups,
                                              Map<String, List<Quad>> base,
                                              Map<String, List<Quad>> glass) {
        for (JsonElement nodeElement : nodes) {
            if (!nodeElement.isJsonObject()) continue;
            JsonObject node = nodeElement.getAsJsonObject();
            String groupId = node.get("uuid").getAsString();
            Group group = groups.get(groupId);
            if (group == null || "Steve_Position".equals(group.name())) continue;
            JsonArray children = node.getAsJsonArray("children");
            if (children == null) continue;
            for (JsonElement child : children) {
                if (child.isJsonObject()) {
                    JsonArray nestedNode = new JsonArray();
                    nestedNode.add(child);
                    collectGroupGeometry(nestedNode, elements, groups, base, glass);
                    continue;
                }
                if (!child.isJsonPrimitive()) continue;
                JsonObject cube = elements.get(child.getAsString());
                if (cube == null || (cube.has("export") && !cube.get("export").getAsBoolean())) continue;
                if (!"cube".equals(cube.has("type") ? cube.get("type").getAsString() : "cube")) continue;

                JsonArray from = cube.getAsJsonArray("from");
                JsonArray to = cube.getAsJsonArray("to");
                JsonArray origin = cube.has("origin") ? cube.getAsJsonArray("origin") : from;
                JsonArray rotation = cube.has("rotation") ? cube.getAsJsonArray("rotation") : new JsonArray();
                Matrix4f transform = new Matrix4f()
                        .translate(at(origin, 0), at(origin, 1), at(origin, 2))
                        .rotateXYZ((float) Math.toRadians(at(rotation, 0)),
                                (float) Math.toRadians(at(rotation, 1)),
                                (float) Math.toRadians(at(rotation, 2)))
                        .translate(-at(origin, 0), -at(origin, 1), -at(origin, 2));

                JsonObject faces = cube.getAsJsonObject("faces");
                for (Map.Entry<String, JsonElement> faceEntry : faces.entrySet()) {
                    JsonObject face = faceEntry.getValue().getAsJsonObject();
                    if (!face.has("texture") || face.get("texture").isJsonNull() || !face.has("uv")) continue;
                    int texture = face.get("texture").getAsInt();
                    Quad quad = makeQuad(faceEntry.getKey(), from, to,
                            face.getAsJsonArray("uv"),
                            face.has("rotation") ? face.get("rotation").getAsInt() : 0,
                            transform);
                    (texture == 1 ? glass : base)
                            .computeIfAbsent(groupId, ignored -> new ArrayList<>()).add(quad);
                }
            }
        }
    }

    private StasisPodModel() {}

    public static void submit(StasisPodRenderState state, PoseStack poseStack, SubmitNodeCollector queue) {
        poseStack.pushPose();
        poseStack.translate(0.5D, 0.0D, 0.5D);
        poseStack.mulPose(Axis.YP.rotationDegrees(-state.facingY));
        poseStack.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);

        for (Group group : GROUPS.values()) {
            if ("Steve_Position".equals(group.name())) continue;
            List<Quad> base = BASE_QUADS.get(group.name().isEmpty() ? "" : groupId(group));
            List<Quad> glass = GLASS_QUADS.get(groupId(group));
            if ((base == null || base.isEmpty()) && (glass == null || glass.isEmpty())) continue;

            poseStack.pushPose();
            poseStack.translate(group.ox(), group.oy(), group.oz());
            if (group.rx() != 0.0F) poseStack.mulPose(Axis.XP.rotationDegrees(group.rx()));
            if (group.ry() != 0.0F) poseStack.mulPose(Axis.YP.rotationDegrees(group.ry()));
            if (group.rz() != 0.0F) poseStack.mulPose(Axis.ZP.rotationDegrees(group.rz()));
            poseStack.translate(-group.ox(), -group.oy(), -group.oz());

            if ("Glass".equals(group.name())) {
                poseStack.translate(0.0D, 5.0D * state.openProgress, 0.0D);
                poseStack.scale(1.0F, Math.max(0.0F, 1.0F - state.openProgress), 1.0F);
            } else if ("VR_Headset".equals(group.name())) {
                poseStack.translate(0.0D, -6.75D * (1.0F - state.openProgress), 0.0D);
            }

            if (base != null && !base.isEmpty()) {
                List<Quad> quads = base;
                queue.submitCustomGeometry(poseStack, RenderType.entityCutoutNoCull(BASE_TEXTURE),
                        (pose, buffer) -> draw(quads, pose, buffer, state.lightCoords));
            }
            if (glass != null && !glass.isEmpty()) {
                List<Quad> quads = glass;
                queue.submitCustomGeometry(poseStack, RenderType.entityTranslucent(GLASS_TEXTURE),
                        (pose, buffer) -> draw(quads, pose, buffer, state.lightCoords));
            }
            poseStack.popPose();
        }
        poseStack.popPose();
    }

    // Group UUID lookup by its stable Blockbench name.
    private static String groupId(Group group) {
        for (Map.Entry<String, Group> entry : GROUPS.entrySet()) {
            if (entry.getValue() == group) return entry.getKey();
        }
        return "";
    }

    private static void draw(List<Quad> quads, PoseStack.Pose pose,
                             VertexConsumer buffer, int light) {
        for (Quad quad : quads) {
            for (int i = 0; i < 4; i++) {
                int p = i * 3;
                int t = i * 2;
                buffer.addVertex(pose, quad.xyz()[p], quad.xyz()[p + 1], quad.xyz()[p + 2])
                        .setColor(255, 255, 255, 255)
                        .setUv(quad.uv()[t], quad.uv()[t + 1])
                        .setOverlay(0)
                        .setLight(light)
                        .setNormal(pose, quad.nx(), quad.ny(), quad.nz());
            }
        }
    }

    private static Quad makeQuad(String face, JsonArray from, JsonArray to,
                                 JsonArray uv, int rotation, Matrix4f transform) {
        float x1 = at(from, 0), y1 = at(from, 1), z1 = at(from, 2);
        float x2 = at(to, 0), y2 = at(to, 1), z2 = at(to, 2);
        float[][] points = switch (face) {
            case "north" -> new float[][]{{x1,y1,z1},{x2,y1,z1},{x2,y2,z1},{x1,y2,z1}};
            case "south" -> new float[][]{{x2,y1,z2},{x1,y1,z2},{x1,y2,z2},{x2,y2,z2}};
            case "east" -> new float[][]{{x2,y1,z1},{x2,y1,z2},{x2,y2,z2},{x2,y2,z1}};
            case "west" -> new float[][]{{x1,y1,z2},{x1,y1,z1},{x1,y2,z1},{x1,y2,z2}};
            case "up" -> new float[][]{{x1,y2,z1},{x2,y2,z1},{x2,y2,z2},{x1,y2,z2}};
            case "down" -> new float[][]{{x1,y1,z2},{x2,y1,z2},{x2,y1,z1},{x1,y1,z1}};
            default -> new float[][]{{x1,y1,z1},{x2,y1,z1},{x2,y2,z1},{x1,y2,z1}};
        };

        Vector3f[] transformed = new Vector3f[4];
        for (int i = 0; i < 4; i++) {
            transformed[i] = new Vector3f(points[i][0], points[i][1], points[i][2]).mulPosition(transform);
        }

        float u1 = at(uv, 0) / TEXTURE_WIDTH;
        float v1 = at(uv, 1) / TEXTURE_HEIGHT;
        float u2 = at(uv, 2) / TEXTURE_WIDTH;
        float v2 = at(uv, 3) / TEXTURE_HEIGHT;
        float[][] baseUv = {{u1,v2},{u2,v2},{u2,v1},{u1,v1}};
        int turn = Math.floorMod(rotation / 90, 4);
        float[] uvValues = new float[8];
        for (int i = 0; i < 4; i++) {
            float[] value = baseUv[Math.floorMod(i - turn, 4)];
            uvValues[i * 2] = value[0];
            uvValues[i * 2 + 1] = value[1];
        }

        Vector3f a = new Vector3f(transformed[1]).sub(transformed[0]);
        Vector3f b = new Vector3f(transformed[2]).sub(transformed[0]);
        Vector3f normal = a.cross(b).normalize();
        float[] xyz = new float[12];
        for (int i = 0; i < 4; i++) {
            xyz[i * 3] = transformed[i].x;
            xyz[i * 3 + 1] = transformed[i].y;
            xyz[i * 3 + 2] = transformed[i].z;
        }
        return new Quad(xyz, uvValues, normal.x, normal.y, normal.z);
    }

    private static JsonObject expandCompact(JsonObject compact) {
        JsonObject source = new JsonObject();

        JsonArray resolution = compact.getAsJsonArray("r");
        JsonObject size = new JsonObject();
        size.addProperty("width", resolution.get(0).getAsInt());
        size.addProperty("height", resolution.get(1).getAsInt());
        source.add("resolution", size);

        JsonArray packedGroups = compact.getAsJsonArray("g");
        JsonArray groups = new JsonArray();
        for (int i = 0; i < packedGroups.size(); i++) {
            JsonArray packed = packedGroups.get(i).getAsJsonArray();
            JsonObject group = new JsonObject();
            group.addProperty("uuid", "g" + i);
            group.addProperty("name", packed.get(0).getAsString());
            group.add("origin", packed.get(1));
            group.add("rotation", packed.get(2));
            groups.add(group);
        }
        source.add("groups", groups);

        String[] faceNames = {"north", "south", "east", "west", "up", "down"};
        JsonArray packedElements = compact.getAsJsonArray("e");
        JsonArray elements = new JsonArray();
        for (int i = 0; i < packedElements.size(); i++) {
            JsonArray packed = packedElements.get(i).getAsJsonArray();
            JsonObject cube = new JsonObject();
            cube.addProperty("uuid", "e" + i);
            cube.addProperty("type", "cube");
            cube.add("from", packed.get(0));
            cube.add("to", packed.get(1));
            cube.add("origin", packed.get(2));
            cube.add("rotation", packed.get(3));

            JsonObject faces = new JsonObject();
            JsonArray packedFaces = packed.get(4).getAsJsonArray();
            for (int faceIndex = 0; faceIndex < faceNames.length; faceIndex++) {
                JsonElement packedFace = packedFaces.get(faceIndex);
                if (packedFace == null || packedFace.isJsonNull()) continue;
                JsonArray faceData = packedFace.getAsJsonArray();
                JsonObject face = new JsonObject();
                face.add("texture", faceData.get(0));
                face.add("uv", faceData.get(1));
                face.add("rotation", faceData.get(2));
                faces.add(faceNames[faceIndex], face);
            }
            cube.add("faces", faces);
            elements.add(cube);
        }
        source.add("elements", elements);

        JsonArray outliner = new JsonArray();
        for (JsonElement node : compact.getAsJsonArray("o")) {
            outliner.add(expandCompactNode(node));
        }
        source.add("outliner", outliner);

        JsonArray animations = new JsonArray();
        for (JsonElement entry : compact.getAsJsonArray("a")) {
            JsonArray packed = entry.getAsJsonArray();
            JsonObject clip = new JsonObject();
            clip.addProperty("name", packed.get(0).getAsString());
            clip.addProperty("length", packed.get(1).getAsFloat());
            clip.addProperty("loop", "hold");
            clip.add("animators", new JsonObject());
            animations.add(clip);
        }
        source.add("animations", animations);
        return source;
    }

    private static JsonElement expandCompactNode(JsonElement node) {
        if (node.isJsonPrimitive()) {
            int elementIndex = -node.getAsInt() - 1;
            return new com.google.gson.JsonPrimitive("e" + elementIndex);
        }
        JsonArray packed = node.getAsJsonArray();
        int groupIndex = packed.get(0).getAsInt();
        JsonObject expanded = new JsonObject();
        expanded.addProperty("uuid", "g" + groupIndex);
        JsonArray children = new JsonArray();
        for (JsonElement child : packed.get(1).getAsJsonArray()) {
            children.add(expandCompactNode(child));
        }
        expanded.add("children", children);
        return expanded;
    }

    private static Map<String, List<Quad>> immutable(Map<String, List<Quad>> source) {
        Map<String, List<Quad>> result = new LinkedHashMap<>();
        source.forEach((key, value) -> result.put(key, List.copyOf(value)));
        return Map.copyOf(result);
    }

    private static float at(JsonArray array, int index) {
        return array != null && array.size() > index ? array.get(index).getAsFloat() : 0.0F;
    }

    private static JsonObject loadSource() {
        StringBuilder encoded = new StringBuilder(24_000);
        try {
            for (int index = 0; index < 16; index++) {
                String resource = "/assets/programmable_robot/stasis_pod_model_data_" + index + ".b64";
                try (InputStream stream = StasisPodModel.class.getResourceAsStream(resource)) {
                    if (stream == null) {
                        if (index == 0) throw new IllegalStateException("Missing stasis pod mesh " + resource);
                        break;
                    }
                    encoded.append(new String(stream.readAllBytes(), StandardCharsets.US_ASCII).trim());
                }
            }
            byte[] compressed = Base64.getDecoder().decode(encoded.toString());
            try (GZIPInputStream gzip = new GZIPInputStream(new ByteArrayInputStream(compressed));
                 InputStreamReader reader = new InputStreamReader(gzip, StandardCharsets.UTF_8)) {
                JsonObject parsed = JsonParser.parseReader(reader).getAsJsonObject();
                return parsed.has("r") ? expandCompact(parsed) : parsed;
            }
        } catch (IOException exception) {
            throw new ExceptionInInitializerError(exception);
        }
    }
}

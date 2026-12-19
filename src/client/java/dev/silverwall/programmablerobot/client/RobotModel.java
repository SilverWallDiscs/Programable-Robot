package dev.silverwall.programmablerobot.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.util.Mth;
import dev.silverwall.programmablerobot.upgrade.RobotUpgrade;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/** Runtime loader and animation player for the supplied Blockbench robot model. */
public final class RobotModel extends EntityModel<RobotRenderState> {
    private static final float MODEL_BASE_Y = 24.0F;
    private static final float PIXEL_TO_MODEL = 1.0F;
    private static final JsonObject SOURCE = loadSource();
    private static final Map<String, JsonObject> GROUPS = index(SOURCE.getAsJsonArray("groups"));
    private static final Map<String, JsonObject> ELEMENTS = index(SOURCE.getAsJsonArray("elements"));
    private static final Map<String, List<String>> GROUP_PATHS = buildGroupPaths();
    private static final List<String> RIGHT_ITEM_PATH = findGroupPath("right_item");
    private static final List<String> RIGHT_HAND_PATH = findGroupPath("right_hand");
    private static final List<String> RIGHT_TOOL_PATH = findGroupPath("right_tool");
    private static final Map<String, AnimationClip> CLIPS = loadClips();
    private static final Map<String, List<String>> UPGRADE_GROUPS = loadUpgradeGroups();

    private record Vector(float x, float y, float z) {
        static Vector from(JsonArray array) {
            return new Vector(array.get(0).getAsFloat(), array.get(1).getAsFloat(), array.get(2).getAsFloat());
        }
    }

    private record Transform(float x, float y, float z, float xRot, float yRot, float zRot) {}
    private record Keyframe(float time, String interpolation, Vector value) {}

    private static final class AnimatorTrack {
        private final List<Keyframe> rotations = new ArrayList<>();
        private final List<Keyframe> positions = new ArrayList<>();
    }

    private static final class AnimationClip {
        private final float length;
        private final boolean looping;
        private final Map<String, AnimatorTrack> tracks;

        private AnimationClip(float length, boolean looping, Map<String, AnimatorTrack> tracks) {
            this.length = length;
            this.looping = looping;
            this.tracks = tracks;
        }
    }

    private final Map<String, ModelPart> bones = new HashMap<>();
    private final Map<String, Transform> baseTransforms = new HashMap<>();
    private final Map<String, ModelPart> bonesByName = new HashMap<>();
    private final Map<String, Transform> baseTransformsByName = new HashMap<>();
    private final Map<String, List<ModelPart>> upgradeParts = new LinkedHashMap<>();

    public RobotModel(ModelPart root) {
        super(root);
        for (Map.Entry<String, List<String>> entry : GROUP_PATHS.entrySet()) {
            ModelPart part = root;
            for (String name : entry.getValue()) {
                part = part.getChild(name);
            }
            bones.put(entry.getKey(), part);
            Transform base = new Transform(part.x, part.y, part.z, part.xRot, part.yRot, part.zRot);
            baseTransforms.put(entry.getKey(), base);
            String groupName = GROUPS.get(entry.getKey()).get("name").getAsString();
            bonesByName.put(groupName, part);
            baseTransformsByName.put(groupName, base);
        }
        for (RobotUpgrade upgrade : RobotUpgrade.values()) {
            List<ModelPart> parts = new ArrayList<>();
            for (String groupName : UPGRADE_GROUPS.get(upgrade.id())) {
                ModelPart part = bonesByName.get(groupName);
                if (part == null) throw new IllegalStateException("Upgrade model group is missing: " + groupName);
                part.visible = false;
                parts.add(part);
            }
            upgradeParts.put(upgrade.id(), List.copyOf(parts));
        }
    }

    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        int[] cubeIndex = {0};
        for (JsonElement node : SOURCE.getAsJsonArray("outliner")) {
            addGroup(root, node.getAsJsonObject(), null, cubeIndex);
        }
        JsonObject resolution = SOURCE.getAsJsonObject("resolution");
        return LayerDefinition.create(mesh,
                resolution.get("width").getAsInt(), resolution.get("height").getAsInt());
    }

    private static void addGroup(PartDefinition parent, JsonObject node, Vector parentOrigin, int[] cubeIndex) {
        String uuid = node.get("uuid").getAsString();
        JsonObject group = GROUPS.get(uuid);
        if (group == null) return;

        String name = group.get("name").getAsString();
        Vector origin = Vector.from(group.getAsJsonArray("origin"));
        Vector rotation = group.has("rotation")
                ? Vector.from(group.getAsJsonArray("rotation")) : new Vector(0, 0, 0);

        float x = parentOrigin == null ? origin.x() : origin.x() - parentOrigin.x();
        float y = parentOrigin == null ? MODEL_BASE_Y - origin.y() : parentOrigin.y() - origin.y();
        float z = parentOrigin == null ? origin.z() : origin.z() - parentOrigin.z();
        PartPose pose = PartPose.offsetAndRotation(
                x, y, z,
                (float) Math.toRadians(-rotation.x()),
                (float) Math.toRadians(rotation.y()),
                (float) Math.toRadians(-rotation.z()));
        PartDefinition part = parent.addOrReplaceChild(name, CubeListBuilder.create(), pose);

        JsonArray children = node.getAsJsonArray("children");
        if (children == null) return;
        for (JsonElement child : children) {
            if (child.isJsonObject()) {
                addGroup(part, child.getAsJsonObject(), origin, cubeIndex);
            } else if (child.isJsonPrimitive()) {
                JsonObject element = ELEMENTS.get(child.getAsString());
                if (element != null && (!element.has("export") || element.get("export").getAsBoolean())) {
                    addCube(part, element, origin, cubeIndex[0]++);
                }
            }
        }
    }

    private static void addCube(PartDefinition parent, JsonObject element, Vector groupOrigin, int index) {
        if (!"cube".equals(element.has("type") ? element.get("type").getAsString() : "cube")) return;
        Vector from = Vector.from(element.getAsJsonArray("from"));
        Vector to = Vector.from(element.getAsJsonArray("to"));
        JsonObject faces = element.getAsJsonObject("faces");

        int u;
        int v;
        if (element.has("uv_offset")) {
            JsonArray uv = element.getAsJsonArray("uv_offset");
            u = Math.round(uv.get(0).getAsFloat());
            v = Math.round(uv.get(1).getAsFloat());
        } else {
            // Blockbench stores the north/front face rectangle, not the
            // top-left origin expected by Minecraft's unfolded box UV layout.
            // Subtract the cube depth to recover the actual box UV origin.
            JsonArray northUv = faces.getAsJsonObject("north").getAsJsonArray("uv");
            float depth = to.z() - from.z();
            u = Math.round(northUv.get(0).getAsFloat() - depth);
            v = Math.round(northUv.get(1).getAsFloat() - depth);
        }

        float x = (from.x() - groupOrigin.x()) * PIXEL_TO_MODEL;
        float y = (groupOrigin.y() - to.y()) * PIXEL_TO_MODEL;
        float z = (from.z() - groupOrigin.z()) * PIXEL_TO_MODEL;
        float dx = (to.x() - from.x()) * PIXEL_TO_MODEL;
        float dy = (to.y() - from.y()) * PIXEL_TO_MODEL;
        float dz = (to.z() - from.z()) * PIXEL_TO_MODEL;
        if (dx <= 0 || dy <= 0 || dz <= 0) return;

        String name = "cube_" + index;
        parent.addOrReplaceChild(name,
                CubeListBuilder.create().texOffs(u, v).addBox(x, y, z, dx, dy, dz),
                PartPose.offset(0.0F, 0.0F, 0.0F));
    }

    /**
     * Applies the animated bone chain ending at the Blockbench right_item
     * attachment point for ordinary, non-tool items.
     */
    public void translateToRightItem(PoseStack poseStack) {
        translateToAttachment(poseStack, RIGHT_ITEM_PATH);
    }

    /**
     * Applies the dedicated Blockbench right_tool socket for handheld tools.
     * Older packed models without that group safely fall back to right_item.
     */
    public void translateToRightTool(PoseStack poseStack) {
        if (!RIGHT_TOOL_PATH.isEmpty()) {
            translateToAttachment(poseStack, RIGHT_TOOL_PATH);
        } else if (!RIGHT_HAND_PATH.isEmpty()) {
            // This model has a small right_tool_socket cube inside the grippers,
            // but no separate right_tool bone. Its center is 2.5 pixels outward
            // from the right_hand origin (19.5, 19, 0), not at right_item's
            // outer edge (20, 19, 0). Anchor tools at the actual socket center.
            translateToAttachment(poseStack, RIGHT_HAND_PATH);
            poseStack.translate(2.5F / 16.0F, 0.0F, 0.0F);
        } else {
            translateToAttachment(poseStack, RIGHT_ITEM_PATH);
        }
    }

    public boolean hasDedicatedToolAttachment() {
        return !RIGHT_TOOL_PATH.isEmpty();
    }

    private void translateToAttachment(PoseStack poseStack, List<String> path) {
        if (path.isEmpty()) return;
        ModelPart part = root();
        part.translateAndRotate(poseStack);
        for (String name : path) {
            part = part.getChild(name);
            part.translateAndRotate(poseStack);
        }
    }

    @Override
    public void setupAnim(RobotRenderState state) {
        applyUpgradeVisibility(state.upgradeMask);
        for (Map.Entry<String, Transform> entry : baseTransforms.entrySet()) {
            ModelPart part = bones.get(entry.getKey());
            Transform base = entry.getValue();
            part.x = base.x();
            part.y = base.y();
            part.z = base.z();
            part.xRot = base.xRot();
            part.yRot = base.yRot();
            part.zRot = base.zRot();
        }

        AnimationClip clip = CLIPS.get(state.animationName);
        if (clip == null) {
            applyFallbackPose(state);
            return;
        }
        float time = clip.looping
                ? positiveModulo(state.animationTime, clip.length)
                : Math.max(0.0F, Math.min(clip.length, state.animationTime));

        for (Map.Entry<String, AnimatorTrack> entry : clip.tracks.entrySet()) {
            ModelPart part = bones.get(entry.getKey());
            Transform base = baseTransforms.get(entry.getKey());
            if (part == null || base == null) continue;
            AnimatorTrack track = entry.getValue();

            if (!track.rotations.isEmpty()) {
                Vector value = sample(track.rotations, time);
                part.xRot = base.xRot() - (float) Math.toRadians(value.x());
                part.yRot = base.yRot() + (float) Math.toRadians(value.y());
                part.zRot = base.zRot() - (float) Math.toRadians(value.z());
            }
            if (!track.positions.isEmpty()) {
                Vector value = sample(track.positions, time);
                part.x = base.x() + value.x();
                part.y = base.y() - value.y();
                part.z = base.z() + value.z();
            }
        }
    }

    private void applyUpgradeVisibility(int installedMask) {
        for (RobotUpgrade upgrade : RobotUpgrade.values()) {
            boolean installed = (installedMask & upgrade.maskBit()) != 0;
            for (ModelPart part : upgradeParts.get(upgrade.id())) part.visible = installed;
        }
    }

    private void applyFallbackPose(RobotRenderState state) {
        float time = state.animationTime;
        if ("animation.robot.sit_idle".equals(state.animationName)) {
            rotateBone("left_leg", -1.05F, 0.0F, 0.0F);
            rotateBone("right_leg", -1.05F, 0.0F, 0.0F);
            rotateBone("left_arm", 0.20F, 0.0F, -0.10F);
            rotateBone("right_arm", 0.20F, 0.0F, 0.10F);
            rotateBone("body", 0.10F, 0.0F, 0.0F);
        } else if ("animation.robot.dance".equals(state.animationName)) {
            float swing = Mth.sin(time * 8.0F) * 0.65F;
            float bob = Mth.sin(time * 16.0F) * 0.12F;
            rotateBone("left_arm", -0.65F + swing, 0.0F, -0.30F);
            rotateBone("right_arm", -0.65F - swing, 0.0F, 0.30F);
            rotateBone("left_leg", swing * 0.35F, 0.0F, 0.0F);
            rotateBone("right_leg", -swing * 0.35F, 0.0F, 0.0F);
            rotateBone("body", bob, 0.0F, swing * 0.12F);
        }
    }

    private void rotateBone(String name, float x, float y, float z) {
        // Animation maps use Blockbench UUIDs; fallback poses use group names.
        ModelPart part = bonesByName.get(name);
        Transform base = baseTransformsByName.get(name);
        if (part == null || base == null) return;
        part.xRot = base.xRot() + x;
        part.yRot = base.yRot() + y;
        part.zRot = base.zRot() + z;
    }

    private static Vector sample(List<Keyframe> frames, float time) {
        if (frames.size() == 1 || time <= frames.get(0).time()) return frames.get(0).value();
        int last = frames.size() - 1;
        if (time >= frames.get(last).time()) return frames.get(last).value();

        int nextIndex = 1;
        while (nextIndex < frames.size() && time > frames.get(nextIndex).time()) nextIndex++;
        Keyframe a = frames.get(nextIndex - 1);
        Keyframe b = frames.get(nextIndex);
        float span = b.time() - a.time();
        float t = span <= 0.0F ? 0.0F : (time - a.time()) / span;
        if (!"catmullrom".equalsIgnoreCase(a.interpolation())) {
            return lerp(a.value(), b.value(), t);
        }

        Vector p0 = frames.get(Math.max(0, nextIndex - 2)).value();
        Vector p1 = a.value();
        Vector p2 = b.value();
        Vector p3 = frames.get(Math.min(last, nextIndex + 1)).value();
        return new Vector(
                catmull(p0.x(), p1.x(), p2.x(), p3.x(), t),
                catmull(p0.y(), p1.y(), p2.y(), p3.y(), t),
                catmull(p0.z(), p1.z(), p2.z(), p3.z(), t));
    }

    private static Vector lerp(Vector a, Vector b, float t) {
        return new Vector(Mth.lerp(t, a.x(), b.x()), Mth.lerp(t, a.y(), b.y()), Mth.lerp(t, a.z(), b.z()));
    }

    private static float catmull(float p0, float p1, float p2, float p3, float t) {
        float t2 = t * t;
        float t3 = t2 * t;
        return 0.5F * ((2.0F * p1) + (-p0 + p2) * t +
                (2.0F * p0 - 5.0F * p1 + 4.0F * p2 - p3) * t2 +
                (-p0 + 3.0F * p1 - 3.0F * p2 + p3) * t3);
    }

    private static float positiveModulo(float value, float length) {
        if (length <= 0.0F) return 0.0F;
        float result = value % length;
        return result < 0.0F ? result + length : result;
    }

    private static JsonObject loadSource() {
        String base = "/assets/programmable_robot/robot_model_data_";
        StringBuilder encoded = new StringBuilder(25_000);
        try {
            for (int index = 0; index < 64; index++) {
                String resource = base + index + ".b64";
                try (InputStream stream = RobotModel.class.getResourceAsStream(resource)) {
                    if (stream == null) {
                        if (index == 0) throw new IllegalStateException("Missing Blockbench model data: " + resource);
                        break;
                    }
                    encoded.append(new String(stream.readAllBytes(), StandardCharsets.US_ASCII).trim());
                }
            }
            byte[] compressed = Base64.getDecoder().decode(encoded.toString());
            try (GZIPInputStream gzip = new GZIPInputStream(new ByteArrayInputStream(compressed));
                 InputStreamReader reader = new InputStreamReader(gzip, StandardCharsets.UTF_8)) {
                return JsonParser.parseReader(reader).getAsJsonObject();
            }
        } catch (IOException exception) {
            throw new ExceptionInInitializerError(exception);
        }
    }

    private static Map<String, List<String>> loadUpgradeGroups() {
        String resource = "/assets/programmable_robot/blockbench/upgrade_manifest.json";
        try (InputStream stream = RobotModel.class.getResourceAsStream(resource)) {
            if (stream == null) throw new IllegalStateException("Missing robot upgrade manifest: " + resource);
            try (InputStreamReader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                JsonObject manifest = JsonParser.parseReader(reader).getAsJsonObject();
                Map<String, List<String>> result = new LinkedHashMap<>();
                for (RobotUpgrade upgrade : RobotUpgrade.values()) {
                    JsonObject definition = manifest.getAsJsonObject(upgrade.id());
                    if (definition == null || !definition.has("groups")) {
                        throw new IllegalStateException("Upgrade manifest entry is missing: " + upgrade.id());
                    }
                    List<String> groupNames = new ArrayList<>();
                    for (JsonElement element : definition.getAsJsonArray("groups")) groupNames.add(element.getAsString());
                    if (groupNames.isEmpty()) throw new IllegalStateException("Upgrade has no model groups: " + upgrade.id());
                    result.put(upgrade.id(), List.copyOf(groupNames));
                }
                return Map.copyOf(result);
            }
        } catch (IOException exception) {
            throw new ExceptionInInitializerError(exception);
        }
    }

    private static Map<String, JsonObject> index(JsonArray items) {
        Map<String, JsonObject> result = new LinkedHashMap<>();
        for (JsonElement item : items) {
            JsonObject object = item.getAsJsonObject();
            result.put(object.get("uuid").getAsString(), object);
        }
        return result;
    }

    private static Map<String, List<String>> buildGroupPaths() {
        Map<String, List<String>> result = new LinkedHashMap<>();
        collectGroupPaths(SOURCE.getAsJsonArray("outliner"), List.of(), result);
        return result;
    }

    private static void collectGroupPaths(JsonArray nodes, List<String> parentPath,
                                          Map<String, List<String>> result) {
        for (JsonElement nodeElement : nodes) {
            if (!nodeElement.isJsonObject()) continue;
            JsonObject node = nodeElement.getAsJsonObject();
            String uuid = node.get("uuid").getAsString();
            JsonObject group = GROUPS.get(uuid);
            if (group == null) continue;
            List<String> path = new ArrayList<>(parentPath);
            path.add(group.get("name").getAsString());
            result.put(uuid, List.copyOf(path));
            JsonArray children = node.getAsJsonArray("children");
            if (children != null) collectGroupPaths(children, path, result);
        }
    }

    private static List<String> findGroupPath(String groupName) {
        for (Map.Entry<String, JsonObject> entry : GROUPS.entrySet()) {
            if (groupName.equals(entry.getValue().get("name").getAsString())) {
                return GROUP_PATHS.getOrDefault(entry.getKey(), List.of());
            }
        }
        return List.of();
    }

    private static Map<String, AnimationClip> loadClips() {
        Map<String, AnimationClip> result = new LinkedHashMap<>();
        for (JsonElement clipElement : SOURCE.getAsJsonArray("animations")) {
            JsonObject clipObject = clipElement.getAsJsonObject();
            String name = clipObject.get("name").getAsString();
            float length = clipObject.get("length").getAsFloat();
            boolean looping = "loop".equalsIgnoreCase(clipObject.get("loop").getAsString());
            Map<String, AnimatorTrack> tracks = new LinkedHashMap<>();
            JsonObject animators = clipObject.getAsJsonObject("animators");
            for (Map.Entry<String, JsonElement> animatorEntry : animators.entrySet()) {
                JsonObject animator = animatorEntry.getValue().getAsJsonObject();
                AnimatorTrack track = new AnimatorTrack();
                for (JsonElement keyElement : animator.getAsJsonArray("keyframes")) {
                    JsonObject key = keyElement.getAsJsonObject();
                    JsonArray points = key.getAsJsonArray("data_points");
                    if (points == null || points.isEmpty()) continue;
                    JsonObject point = points.get(0).getAsJsonObject();
                    Vector value = new Vector(parseFloat(point, "x"), parseFloat(point, "y"), parseFloat(point, "z"));
                    Keyframe frame = new Keyframe(key.get("time").getAsFloat(),
                            key.has("interpolation") ? key.get("interpolation").getAsString() : "linear", value);
                    if ("rotation".equals(key.get("channel").getAsString())) track.rotations.add(frame);
                    else if ("position".equals(key.get("channel").getAsString())) track.positions.add(frame);
                }
                track.rotations.sort(Comparator.comparingDouble(Keyframe::time));
                track.positions.sort(Comparator.comparingDouble(Keyframe::time));
                tracks.put(animatorEntry.getKey(), track);
            }
            result.put(name, new AnimationClip(length, looping, tracks));
        }
        return result;
    }

    private static float parseFloat(JsonObject object, String key) {
        JsonElement value = object.get(key);
        if (value == null || value.isJsonNull()) return 0.0F;
        return Float.parseFloat(value.getAsString());
    }
}

package dev.silverwall.programmablerobot.client.render;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.mojang.math.Quadrant;
import dev.silverwall.programmablerobot.block.StasisPodBlock;
import dev.silverwall.programmablerobot.block.StasisPodBlockEntity;
import net.minecraft.client.renderer.FaceInfo;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.resources.model.cuboid.CuboidFace;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.core.Direction;
import org.joml.Vector3f;
import net.minecraft.world.phys.Vec3;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Renders the full Blockbench geometry without vanilla block-model clipping. */
public final class StasisPodRenderer implements BlockEntityRenderer<StasisPodBlockEntity, StasisPodRenderState> {
    private static final Identifier POD_TEXTURE =
            Identifier.fromNamespaceAndPath("programmable_robot", "textures/block/stasis_pod.png");
    private static final Identifier GLASS_TEXTURE =
            Identifier.fromNamespaceAndPath("programmable_robot", "textures/block/stasis_pod_glass.png");
    private static final Geometry OPEN_GEOMETRY =
            loadGeometry("/assets/programmable_robot/blockbench_runtime/stasis_pod_open.json");
    private static final Geometry CLOSED_GEOMETRY =
            loadGeometry("/assets/programmable_robot/blockbench_runtime/stasis_pod_closed.json");

    public StasisPodRenderer(BlockEntityRendererProvider.Context context) { }

    @Override
    public StasisPodRenderState createRenderState() { return new StasisPodRenderState(); }

    @Override
    public void extractRenderState(StasisPodBlockEntity be, StasisPodRenderState state,
                                   float partialTick, Vec3 cameraPosition,
                                   ModelFeatureRenderer.CrumblingOverlay breakProgress) {
        BlockEntityRenderer.super.extractRenderState(be, state, partialTick, cameraPosition, breakProgress);
        boolean open = be.getBlockState().getValue(StasisPodBlock.OPEN);
        state.facing = be.getBlockState().getValue(StasisPodBlock.FACING);

        double animationTime = be.getLevel() == null
                ? 0.0D
                : be.getLevel().getGameTime() + partialTick;

        if (!state.animationInitialized) {
            state.animationInitialized = true;
            state.open = open;
            state.openProgress = open ? 1.0F : 0.0F;
            state.animationStartProgress = state.openProgress;
            state.animationTargetProgress = state.openProgress;
            state.animationStartTime = animationTime;
        } else if (state.open != open) {
            state.open = open;
            state.animationStartProgress = state.openProgress;
            state.animationTargetProgress = open ? 1.0F : 0.0F;
            state.animationStartTime = animationTime;
        }

        // The supplied Blockbench Open/Close clips are 0.5 seconds (10 game ticks).
        float t = (float) Math.max(0.0D, Math.min(1.0D,
                (animationTime - state.animationStartTime) / 10.0D));
        state.openProgress = state.animationStartProgress
                + (state.animationTargetProgress - state.animationStartProgress) * t;
    }

    @Override
    public void submit(StasisPodRenderState state, PoseStack poseStack,
                       SubmitNodeCollector collector, CameraRenderState camera) {
        float openProgress = Math.max(0.0F, Math.min(1.0F, state.openProgress));
        poseStack.pushPose();
        poseStack.translate(0.5D, 0.0D, 0.5D);
        poseStack.rotateDegrees(Axis.YP, switch (state.facing) {
            case EAST -> 90.0F;
            case SOUTH -> 180.0F;
            case WEST -> 270.0F;
            default -> 0.0F;
        });
        poseStack.translate(-0.5D, 0.0D, -0.5D);

        if (!OPEN_GEOMETRY.podFaces.isEmpty()) {
            RenderType cutout = RenderTypes.entityTranslucent(POD_TEXTURE);
            collector.submitCustomGeometry(poseStack, cutout, (pose, vertices) -> {
                if (OPEN_GEOMETRY.podFaces.size() == CLOSED_GEOMETRY.podFaces.size()) {
                    renderInterpolatedFaces(CLOSED_GEOMETRY.podFaces, OPEN_GEOMETRY.podFaces,
                            openProgress, pose, vertices, state.lightCoords);
                } else {
                    Geometry endpoint = openProgress >= 0.5F ? OPEN_GEOMETRY : CLOSED_GEOMETRY;
                    renderFaces(endpoint.podFaces, pose, vertices, state.lightCoords);
                }
            });
        }

        if (openProgress > 0.001F && !CLOSED_GEOMETRY.glassFaces.isEmpty()) {
            RenderType translucent = RenderTypes.entityTranslucent(GLASS_TEXTURE);
            collector.submitCustomGeometry(poseStack, translucent,
                    (pose, vertices) -> renderAnimatedGlass(CLOSED_GEOMETRY.glassFaces,
                            openProgress, pose, vertices, state.lightCoords));
        }
        poseStack.popPose();
    }

    @Override public boolean shouldRenderOffScreen() { return true; }
    @Override public int getViewDistance() { return 128; }

    private static void renderInterpolatedFaces(List<Face> openFaces, List<Face> closedFaces, float progress,
                                                PoseStack.Pose pose, VertexConsumer vertices, int light) {
        for (int faceIndex = 0; faceIndex < openFaces.size(); faceIndex++) {
            Face open = openFaces.get(faceIndex);
            Face closed = closedFaces.get(faceIndex);
            for (int vertex = 0; vertex < 4; vertex++) {
                float[] from = open.vertices[vertex];
                float[] to = closed.vertices[vertex];
                float x = from[0] + (to[0] - from[0]) * progress;
                float y = from[1] + (to[1] - from[1]) * progress;
                float z = from[2] + (to[2] - from[2]) * progress;
                float[] uv = open.uv[vertex];
                vertices.addVertex(pose.pose(), x / 16.0F, y / 16.0F, z / 16.0F)
                        .setColor(255, 255, 255, 255).setUv(uv[0], uv[1])
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                        .setNormal(pose, open.normal[0], open.normal[1], open.normal[2]);
            }
        }
    }

    private static void renderAnimatedGlass(List<Face> faces, float openProgress,
                                            PoseStack.Pose pose, VertexConsumer vertices, int light) {
        // The Blockbench glass is fully visible when closed and raised/invisible when open.
        float closedProgress = 1.0F - openProgress;
        int alpha = Math.max(0, Math.min(255, Math.round(closedProgress * 255.0F)));
        for (Face face : faces) {
            for (int vertex = 0; vertex < 4; vertex++) {
                float[] point = face.vertices[vertex], uv = face.uv[vertex];
                float y = point[1] * closedProgress + 5.0F * openProgress;
                vertices.addVertex(pose.pose(), point[0] / 16.0F, y / 16.0F, point[2] / 16.0F)
                        .setColor(255, 255, 255, alpha).setUv(uv[0], uv[1])
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                        .setNormal(pose, face.normal[0], face.normal[1], face.normal[2]);
            }
        }
    }

    private static void renderFaces(List<Face> faces, PoseStack.Pose pose, VertexConsumer vertices, int light) {
        for (Face face : faces) {
            for (int i = 0; i < 4; i++) {
                float[] point = face.vertices[i], uv = face.uv[i];
                vertices.addVertex(pose.pose(), point[0] / 16.0F, point[1] / 16.0F, point[2] / 16.0F)
                        .setColor(255, 255, 255, 255).setUv(uv[0], uv[1])
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                        .setNormal(pose, face.normal[0], face.normal[1], face.normal[2]);
            }
        }
    }

    private static Geometry loadGeometry(String resource) {
        try (InputStream stream = StasisPodRenderer.class.getResourceAsStream(resource)) {
            if (stream == null) throw new IllegalStateException("Missing Stasis Pod geometry: " + resource);
            JsonObject root = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
            List<Face> pod = new ArrayList<>(), glass = new ArrayList<>();
            for (JsonElement element : root.getAsJsonArray("elements")) {
                JsonObject cube = element.getAsJsonObject();
                JsonArray from = cube.getAsJsonArray("from"), to = cube.getAsJsonArray("to");
                float x0=from.get(0).getAsFloat(), y0=from.get(1).getAsFloat(), z0=from.get(2).getAsFloat();
                float x1=to.get(0).getAsFloat(), y1=to.get(1).getAsFloat(), z1=to.get(2).getAsFloat();
                for (Map.Entry<String, JsonElement> entry : cube.getAsJsonObject("faces").entrySet()) {
                    JsonObject def = entry.getValue().getAsJsonObject();
                    JsonArray uv = def.getAsJsonArray("uv");
                    // The packer already converts Blockbench texels to vanilla's 0..16 UV space.
                    // CuboidFace.getU/getV perform the final /16 normalization for VertexConsumer.
                    float u0=uv.get(0).getAsFloat(), v0=uv.get(1).getAsFloat();
                    float u1=uv.get(2).getAsFloat(), v1=uv.get(3).getAsFloat();
                    Face face=createFace(entry.getKey(),x0,y0,z0,x1,y1,z1,u0,v0,u1,v1,
                            def.has("rotation")?def.get("rotation").getAsInt():0);
                    face=applyElementRotation(face,cube);
                    if ("#glass".equals(def.get("texture").getAsString())) glass.add(face); else pod.add(face);
                }
            }
            return new Geometry(List.copyOf(pod),List.copyOf(glass));
        } catch(Exception e) { throw new ExceptionInInitializerError(e); }
    }

    /**
     * The generated model keeps Blockbench element/group pivot rotations.
     * Apply those rotations to the custom renderer's vertices and normals too;
     * otherwise the world model and the inventory model would disagree.
     */
    private static Face applyElementRotation(Face face, JsonObject cube) {
        if (!cube.has("rotation")) return face;
        JsonObject rotation = cube.getAsJsonObject("rotation");
        JsonArray originJson = rotation.getAsJsonArray("origin");
        float[] origin = {
                originJson.get(0).getAsFloat(),
                originJson.get(1).getAsFloat(),
                originJson.get(2).getAsFloat()
        };
        float rx = rotation.has("x") ? rotation.get("x").getAsFloat() : 0.0F;
        float ry = rotation.has("y") ? rotation.get("y").getAsFloat() : 0.0F;
        float rz = rotation.has("z") ? rotation.get("z").getAsFloat() : 0.0F;

        float[][] vertices = new float[face.vertices.length][3];
        for (int i = 0; i < face.vertices.length; i++) {
            vertices[i] = rotatePoint(face.vertices[i], origin, rx, ry, rz);
        }
        float[] normal = rotateVector(face.normal, rx, ry, rz);
        return new Face(vertices, face.uv, normal);
    }

    private static float[] rotatePoint(float[] point, float[] origin,
                                       float rx, float ry, float rz) {
        float[] relative = {
                point[0] - origin[0],
                point[1] - origin[1],
                point[2] - origin[2]
        };
        float[] rotated = rotateVector(relative, rx, ry, rz);
        return new float[] {
                rotated[0] + origin[0],
                rotated[1] + origin[1],
                rotated[2] + origin[2]
        };
    }

    /** Blockbench's XYZ Euler rotation order, matching the packed pivot values. */
    private static float[] rotateVector(float[] vector, float rx, float ry, float rz) {
        float x = vector[0], y = vector[1], z = vector[2];
        if (Math.abs(rx) > 1.0E-6F) {
            float radians = (float) Math.toRadians(rx);
            float cosine = (float) Math.cos(radians);
            float sine = (float) Math.sin(radians);
            float nextY = y * cosine - z * sine;
            float nextZ = y * sine + z * cosine;
            y = nextY;
            z = nextZ;
        }
        if (Math.abs(ry) > 1.0E-6F) {
            float radians = (float) Math.toRadians(ry);
            float cosine = (float) Math.cos(radians);
            float sine = (float) Math.sin(radians);
            float nextX = x * cosine + z * sine;
            float nextZ = -x * sine + z * cosine;
            x = nextX;
            z = nextZ;
        }
        if (Math.abs(rz) > 1.0E-6F) {
            float radians = (float) Math.toRadians(rz);
            float cosine = (float) Math.cos(radians);
            float sine = (float) Math.sin(radians);
            float nextX = x * cosine - y * sine;
            float nextY = x * sine + y * cosine;
            x = nextX;
            y = nextY;
        }
        return new float[] {x, y, z};
    }

    /**
     * Use the same face vertex ordering and UV quadrant mapping as Minecraft's
     * 26.4 model baker. Hand-written corner order is easy to get wrong for UP/DOWN
     * faces and causes otherwise-correct Blockbench textures to appear rotated.
     */
    private static Face createFace(String direction,float x0,float y0,float z0,float x1,float y1,float z1,
                                   float u0,float v0,float u1,float v1,int rotation) {
        Direction facing = switch (direction) {
            case "down" -> Direction.DOWN;
            case "up" -> Direction.UP;
            case "north" -> Direction.NORTH;
            case "south" -> Direction.SOUTH;
            case "west" -> Direction.WEST;
            case "east" -> Direction.EAST;
            default -> throw new IllegalArgumentException("Unknown face " + direction);
        };

        int normalizedRotation = Math.floorMod(rotation, 360);
        if (normalizedRotation % 90 != 0) {
            throw new IllegalArgumentException("Unsupported Blockbench face rotation " + rotation);
        }
        Quadrant uvRotation = Quadrant.valueOf("R" + normalizedRotation);
        CuboidFace.UVs uvRect = new CuboidFace.UVs(u0, v0, u1, v1);
        Vector3f minimum = new Vector3f(x0, y0, z0);
        Vector3f maximum = new Vector3f(x1, y1, z1);
        FaceInfo faceInfo = FaceInfo.fromFacing(facing);

        float[][] points = new float[4][3];
        float[][] uv = new float[4][2];
        for (int vertex = 0; vertex < 4; vertex++) {
            Vector3f point = faceInfo.getVertexInfo(vertex).select(minimum, maximum);
            points[vertex] = new float[] {point.x(), point.y(), point.z()};
            uv[vertex] = new float[] {
                    CuboidFace.getU(uvRect, uvRotation, vertex),
                    CuboidFace.getV(uvRect, uvRotation, vertex)
            };
        }

        float[] normal = new float[] {
                facing.getStepX(), facing.getStepY(), facing.getStepZ()
        };
        return new Face(points, uv, normal);
    }

    private record Face(float[][] vertices,float[][] uv,float[] normal) { }
    private record Geometry(List<Face> podFaces,List<Face> glassFaces) { }
}

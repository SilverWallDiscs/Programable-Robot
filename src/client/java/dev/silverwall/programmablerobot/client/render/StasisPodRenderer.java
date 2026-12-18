package dev.silverwall.programmablerobot.client.render;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.silverwall.programmablerobot.block.StasisPodBlock;
import dev.silverwall.programmablerobot.block.StasisPodBlockEntity;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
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
            Identifier.fromNamespaceAndPath("programmable_robot", "block/stasis_pod");
    private static final Identifier GLASS_TEXTURE =
            Identifier.fromNamespaceAndPath("programmable_robot", "block/stasis_pod_glass");
    private static final Geometry OPEN_GEOMETRY =
            loadGeometry("/assets/programmable_robot/models/block/stasis_pod_open.json");
    private static final Geometry CLOSED_GEOMETRY =
            loadGeometry("/assets/programmable_robot/models/block/stasis_pod_closed.json");

    public StasisPodRenderer(BlockEntityRendererProvider.Context context) { }

    @Override
    public StasisPodRenderState createRenderState() { return new StasisPodRenderState(); }

    @Override
    public void extractRenderState(StasisPodBlockEntity be, StasisPodRenderState state,
                                   float partialTick, Vec3 cameraPosition,
                                   ModelFeatureRenderer.CrumblingOverlay breakProgress) {
        BlockEntityRenderer.super.extractRenderState(be, state, partialTick, cameraPosition, breakProgress);
        state.open = be.getBlockState().getValue(StasisPodBlock.OPEN);
        state.facing = be.getBlockState().getValue(StasisPodBlock.FACING);
    }

    @Override
    public void submit(StasisPodRenderState state, PoseStack poseStack,
                       SubmitNodeCollector collector, CameraRenderState camera) {
        Geometry geometry = state.open ? OPEN_GEOMETRY : CLOSED_GEOMETRY;
        poseStack.pushPose();
        poseStack.translate(0.5D, 0.0D, 0.5D);
        poseStack.rotateDegrees(Axis.YP, switch (state.facing) {
            case EAST -> 90.0F;
            case SOUTH -> 180.0F;
            case WEST -> 270.0F;
            default -> 0.0F;
        });
        poseStack.translate(-0.5D, 0.0D, -0.5D);

        if (!geometry.podFaces.isEmpty()) {
            RenderType cutout = RenderTypes.entityCutout(POD_TEXTURE);
            collector.submitCustomGeometry(poseStack, cutout,
                    (pose, vertices) -> renderFaces(geometry.podFaces, pose, vertices, state.lightCoords));
        }
        if (!geometry.glassFaces.isEmpty()) {
            RenderType translucent = RenderTypes.entityTranslucent(GLASS_TEXTURE);
            collector.submitCustomGeometry(poseStack, translucent,
                    (pose, vertices) -> renderFaces(geometry.glassFaces, pose, vertices, state.lightCoords));
        }
        poseStack.popPose();
    }

    @Override public boolean shouldRenderOffScreen() { return true; }
    @Override public int getViewDistance() { return 128; }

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
                    float u0=uv.get(0).getAsFloat()/16.0F, v0=uv.get(1).getAsFloat()/16.0F;
                    float u1=uv.get(2).getAsFloat()/16.0F, v1=uv.get(3).getAsFloat()/16.0F;
                    Face face=createFace(entry.getKey(),x0,y0,z0,x1,y1,z1,u0,v0,u1,v1,
                            def.has("rotation")?def.get("rotation").getAsInt():0);
                    if ("#glass".equals(def.get("texture").getAsString())) glass.add(face); else pod.add(face);
                }
            }
            return new Geometry(List.copyOf(pod),List.copyOf(glass));
        } catch(Exception e) { throw new ExceptionInInitializerError(e); }
    }

    private static Face createFace(String direction,float x0,float y0,float z0,float x1,float y1,float z1,
                                   float u0,float v0,float u1,float v1,int rotation) {
        float[][] points; float[] normal;
        switch(direction) {
            case "down" -> { points=new float[][]{{x0,y0,z0},{x1,y0,z0},{x1,y0,z1},{x0,y0,z1}}; normal=new float[]{0,-1,0}; }
            case "up" -> { points=new float[][]{{x0,y1,z1},{x1,y1,z1},{x1,y1,z0},{x0,y1,z0}}; normal=new float[]{0,1,0}; }
            case "north" -> { points=new float[][]{{x1,y1,z0},{x1,y0,z0},{x0,y0,z0},{x0,y1,z0}}; normal=new float[]{0,0,-1}; }
            case "south" -> { points=new float[][]{{x0,y1,z1},{x0,y0,z1},{x1,y0,z1},{x1,y1,z1}}; normal=new float[]{0,0,1}; }
            case "west" -> { points=new float[][]{{x0,y1,z0},{x0,y0,z0},{x0,y0,z1},{x0,y1,z1}}; normal=new float[]{-1,0,0}; }
            case "east" -> { points=new float[][]{{x1,y1,z1},{x1,y0,z1},{x1,y0,z0},{x1,y1,z0}}; normal=new float[]{1,0,0}; }
            default -> throw new IllegalArgumentException("Unknown face "+direction);
        }
        float[][] corners={{u0,v0},{u1,v0},{u1,v1},{u0,v1}}, rotated=new float[4][2];
        int turns=Math.floorMod(rotation/90,4);
        for(int i=0;i<4;i++) rotated[i]=corners[(i+turns)&3];
        return new Face(points,rotated,normal);
    }

    private record Face(float[][] vertices,float[][] uv,float[] normal) { }
    private record Geometry(List<Face> podFaces,List<Face> glassFaces) { }
}

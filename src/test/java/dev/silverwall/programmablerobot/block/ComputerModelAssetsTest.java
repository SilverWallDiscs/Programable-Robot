package dev.silverwall.programmablerobot.block;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

final class ComputerModelAssetsTest {
    @Test
    void migratedModelUsesBothPermanentTexturesAndFullTwoBlockGeometry() throws Exception {
        JsonObject model = json("/assets/programmable_robot/models/block/computer.json");
        JsonObject textures = model.getAsJsonObject("textures");
        assertEquals("programmable_robot:block/computer", textures.get("main").getAsString());
        assertEquals("programmable_robot:block/computer_screen", textures.get("screen").getAsString());
        assertEquals("programmable_robot:block/computer", textures.get("particle").getAsString());
        assertEquals(25, model.getAsJsonArray("elements").size());
        assertEquals(0.0, minY(model.getAsJsonArray("elements")));
        assertEquals(32.0, maxY(model.getAsJsonArray("elements")));
    }

    @Test
    void eachBlockHalfRendersOnlyGeometryInsideItsOwnSixteenBlockHighSection() throws Exception {
        JsonObject lower = json("/assets/programmable_robot/models/block/computer_lower.json");
        JsonObject upper = json("/assets/programmable_robot/models/block/computer_upper.json");
        assertLocalHeight(lower.getAsJsonArray("elements"));
        assertLocalHeight(upper.getAsJsonArray("elements"));
        assertTrue(lower.getAsJsonArray("elements").size() >= 10);
        assertTrue(upper.getAsJsonArray("elements").size() >= 10);
        assertFalse(hasScreenFace(lower.getAsJsonArray("elements")));
        assertTrue(hasScreenFace(upper.getAsJsonArray("elements")));
    }

    @Test
    void blockstateRendersTheMatchingHalfWithAllFourHorizontalFacings() throws Exception {
        JsonObject blockstate = json("/assets/programmable_robot/blockstates/computer.json");
        JsonObject variants = blockstate.getAsJsonObject("variants");
        int[] rotations = {0, 90, 180, 270};
        String[] facings = {"north", "east", "south", "west"};
        for (int i = 0; i < facings.length; i++) {
            JsonObject lower = variants.get("facing=" + facings[i] + ",half=lower").getAsJsonObject();
            JsonObject upper = variants.get("facing=" + facings[i] + ",half=upper").getAsJsonObject();
            assertEquals("programmable_robot:block/computer_lower", lower.get("model").getAsString());
            assertEquals("programmable_robot:block/computer_upper", upper.get("model").getAsString());
            assertEquals(rotations[i], lower.get("y").getAsInt());
            assertEquals(rotations[i], upper.get("y").getAsInt());
        }
    }

    @Test
    void itemModelUsesTheFullComputerWithCompactDisplayTransforms() throws Exception {
        JsonObject item = json("/assets/programmable_robot/models/item/computer.json");
        assertEquals("programmable_robot:block/computer", item.get("parent").getAsString());
        assertTrue(item.getAsJsonObject("display").getAsJsonObject("gui")
                .getAsJsonArray("scale").get(0).getAsDouble() < 0.5);
    }

    @Test
    void screenTextureUsesEighteenSquareFramesAndKeepsTheMonitorCropCentered() throws Exception {
        JsonObject metadata = json("/assets/programmable_robot/textures/block/computer_screen.png.mcmeta");
        JsonObject animation = metadata.getAsJsonObject("animation");
        assertEquals(32, animation.get("width").getAsInt());
        assertEquals(32, animation.get("height").getAsInt());
        assertEquals(6, animation.get("frametime").getAsInt());

        BufferedImage main = image("/assets/programmable_robot/textures/block/computer.png");
        BufferedImage screen = image("/assets/programmable_robot/textures/block/computer_screen.png");
        assertEquals(128, main.getWidth());
        assertEquals(128, main.getHeight());
        assertEquals(32, screen.getWidth());
        assertEquals(576, screen.getHeight());
        assertEquals(18, screen.getHeight() / animation.get("height").getAsInt());

        JsonObject upper = json("/assets/programmable_robot/models/block/computer_upper.json");
        JsonArray uv = screenFrontUv(upper.getAsJsonArray("elements"));
        // Minecraft model UVs use a 0..16 sprite coordinate space. At 32 px/frame,
        // [2, 4, 14, 12] samples the centered 24x16 screen image from each square frame.
        assertEquals(2.0, uv.get(0).getAsDouble());
        assertEquals(4.0, uv.get(1).getAsDouble());
        assertEquals(14.0, uv.get(2).getAsDouble());
        assertEquals(12.0, uv.get(3).getAsDouble());
        assertEquals(4.0, uv.get(0).getAsDouble() * 2.0);
        assertEquals(8.0, uv.get(1).getAsDouble() * 2.0);
        assertEquals(28.0, uv.get(2).getAsDouble() * 2.0);
        assertEquals(24.0, uv.get(3).getAsDouble() * 2.0);
    }

    private static JsonArray screenFrontUv(JsonArray elements) {
        for (var element : elements) {
            JsonObject faces = element.getAsJsonObject().getAsJsonObject("faces");
            if (faces == null || !faces.has("north")) continue;
            JsonObject north = faces.getAsJsonObject("north");
            if (north.has("texture") && "#screen".equals(north.get("texture").getAsString())) {
                return north.getAsJsonArray("uv");
            }
        }
        throw new AssertionError("Computer upper model has no north-facing screen texture");
    }

    private static double minY(JsonArray elements) {
        return elements.asList().stream().mapToDouble(element ->
                element.getAsJsonObject().getAsJsonArray("from").get(1).getAsDouble())
                .min().orElseThrow();
    }

    private static double maxY(JsonArray elements) {
        return elements.asList().stream().mapToDouble(element ->
                element.getAsJsonObject().getAsJsonArray("to").get(1).getAsDouble())
                .max().orElseThrow();
    }

    private static void assertLocalHeight(JsonArray elements) {
        assertTrue(minY(elements) >= 0.0);
        assertTrue(maxY(elements) <= 16.0);
    }

    private static boolean hasScreenFace(JsonArray elements) {
        return elements.asList().stream()
                .map(element -> element.getAsJsonObject().getAsJsonObject("faces"))
                .filter(faces -> faces != null)
                .flatMap(faces -> faces.entrySet().stream())
                .anyMatch(face -> "#screen".equals(face.getValue().getAsJsonObject()
                        .get("texture").getAsString()));
    }

    private static JsonObject json(String path) throws Exception {
        try (InputStream stream = ComputerModelAssetsTest.class.getResourceAsStream(path)) {
            assertNotNull(stream, path);
            try (InputStreamReader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                return JsonParser.parseReader(reader).getAsJsonObject();
            }
        }
    }

    private static BufferedImage image(String path) throws Exception {
        try (InputStream stream = ComputerModelAssetsTest.class.getResourceAsStream(path)) {
            assertNotNull(stream, path);
            BufferedImage image = ImageIO.read(stream);
            assertNotNull(image, path);
            return image;
        }
    }
}

package dev.silverwall.programmablerobot.python;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RobotNavigationProfileTest {
    @Test
    void markersAreNamedDimensionScopedAndBounded() {
        RobotNavigationProfile profile = new RobotNavigationProfile();
        assertTrue(profile.saveMarker("base", "minecraft:overworld", 10, 64, -4));
        assertEquals(new RobotNavigationProfile.Position("minecraft:overworld", 10, 64, -4),
                profile.marker("base"));
        assertFalse(profile.saveMarker("../base", "minecraft:overworld", 10, 64, -4));
        assertFalse(profile.saveMarker("bad", "overworld", 10, 64, -4));
        assertFalse(profile.saveMarker("bad", "minecraft:overworld", 30_000_001, 64, 0));
        for (int i = 0; i < RobotNavigationProfile.MAX_MARKERS - 1; i++) {
            assertTrue(profile.saveMarker("m" + i, "minecraft:overworld", i, 64, i));
        }
        assertFalse(profile.saveMarker("overflow", "minecraft:overworld", 0, 64, 0));
    }

    @Test
    void routesRejectCrossDimensionAndDifferentHeightPoints() {
        RobotNavigationProfile profile = new RobotNavigationProfile();
        assertTrue(profile.beginRoute("mine", "minecraft:overworld", 0, 64, 0));
        assertTrue(profile.appendRoutePoint("mine", "minecraft:overworld", 8, 64, 0));
        assertFalse(profile.appendRoutePoint("mine", "minecraft:the_nether", 9, 64, 0));
        assertFalse(profile.appendRoutePoint("mine", "minecraft:overworld", 9, 65, 0));
        assertEquals(2, profile.route("mine").points().size());
    }

    @Test
    void routePointAndRouteCountsAreBounded() {
        RobotNavigationProfile profile = new RobotNavigationProfile();
        assertTrue(profile.beginRoute("r", "minecraft:overworld", 0, 64, 0));
        for (int i = 1; i < RobotNavigationProfile.MAX_ROUTE_POINTS; i++) {
            assertTrue(profile.appendRoutePoint("r", "minecraft:overworld", i, 64, 0));
        }
        assertFalse(profile.appendRoutePoint("r", "minecraft:overworld", 99, 64, 0));

        for (int i = 0; i < RobotNavigationProfile.MAX_ROUTES - 1; i++) {
            assertTrue(profile.beginRoute("r" + i, "minecraft:overworld", 0, 64, 0));
        }
        assertFalse(profile.beginRoute("overflow", "minecraft:overworld", 0, 64, 0));
    }

    @Test
    void serializedProfilesRoundTripAndMalformedInputResetsSafely() {
        RobotNavigationProfile profile = new RobotNavigationProfile();
        assertTrue(profile.saveMarker("home", "minecraft:overworld", 3, 70, 9));
        assertTrue(profile.beginRoute("loop", "minecraft:overworld", 3, 70, 9));
        assertTrue(profile.appendRoutePoint("loop", "minecraft:overworld", 7, 70, 9));

        RobotNavigationProfile loaded = RobotNavigationProfile.parse(profile.toJson());
        assertEquals(profile.marker("home"), loaded.marker("home"));
        assertEquals(2, loaded.route("loop").points().size());
        assertTrue(RobotNavigationProfile.parse("{broken").markerNames().isEmpty());
        assertTrue(RobotNavigationProfile.parse("x".repeat(16_385)).routeNames().isEmpty());
    }
}

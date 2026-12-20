package dev.silverwall.programmablerobot.python;

import com.google.gson.Gson;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Small, versioned, bounded navigation profile stored in each robot workspace.
 * All coordinates are absolute block coordinates and are scoped to a dimension.
 */
public final class RobotNavigationProfile {
    public static final int VERSION = 1;
    public static final int MAX_MARKERS = 16;
    public static final int MAX_ROUTES = 8;
    public static final int MAX_ROUTE_POINTS = 32;
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_-]{1,32}");
    private static final Pattern DIMENSION = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");
    private static final Gson GSON = new Gson();

    private int version = VERSION;
    private Map<String, Position> markers = new LinkedHashMap<>();
    private Map<String, Route> routes = new LinkedHashMap<>();

    public record Position(String dimension, int x, int y, int z) { }

    public static final class Route {
        private String dimension;
        private List<Position> points = new ArrayList<>();

        public Route() { }

        private Route(String dimension, Position first) {
            this.dimension = dimension;
            this.points.add(first);
        }

        public String dimension() { return dimension; }
        public List<Position> points() { return List.copyOf(points); }
    }

    public static RobotNavigationProfile parse(String json) {
        if (json == null || json.isBlank() || json.length() > 16_384) return new RobotNavigationProfile();
        try {
            RobotNavigationProfile profile = GSON.fromJson(json, RobotNavigationProfile.class);
            if (profile == null) return new RobotNavigationProfile();
            profile.sanitize();
            return profile;
        } catch (RuntimeException exception) {
            return new RobotNavigationProfile();
        }
    }

    public String toJson() {
        sanitize();
        return GSON.toJson(this);
    }

    public boolean saveMarker(String name, String dimension, int x, int y, int z) {
        String safe = normalizeName(name);
        Position position = position(dimension, x, y, z);
        if (safe == null || position == null) return false;
        if (!markers.containsKey(safe) && markers.size() >= MAX_MARKERS) return false;
        markers.put(safe, position);
        return true;
    }

    public Position marker(String name) {
        String safe = normalizeName(name);
        return safe == null ? null : markers.get(safe);
    }

    public List<String> markerNames() {
        return List.copyOf(markers.keySet());
    }

    public boolean beginRoute(String name, String dimension, int x, int y, int z) {
        String safe = normalizeName(name);
        Position first = position(dimension, x, y, z);
        if (safe == null || first == null) return false;
        if (!routes.containsKey(safe) && routes.size() >= MAX_ROUTES) return false;
        routes.put(safe, new Route(first.dimension(), first));
        return true;
    }

    public boolean appendRoutePoint(String name, String dimension, int x, int y, int z) {
        String safe = normalizeName(name);
        Position next = position(dimension, x, y, z);
        if (safe == null || next == null) return false;
        Route route = routes.get(safe);
        if (route == null || !route.dimension.equals(next.dimension())
                || route.points.size() >= MAX_ROUTE_POINTS) return false;
        Position previous = route.points.get(route.points.size() - 1);
        if (previous.y() != next.y()) return false;
        if (previous.x() == next.x() && previous.z() == next.z()) return true;
        route.points.add(next);
        return true;
    }

    public Route route(String name) {
        String safe = normalizeName(name);
        Route route = safe == null ? null : routes.get(safe);
        if (route == null) return null;
        Route copy = new Route(route.dimension, route.points.getFirst());
        copy.points.clear();
        copy.points.addAll(route.points);
        return copy;
    }

    public boolean clearRoute(String name) {
        String safe = normalizeName(name);
        return safe != null && routes.remove(safe) != null;
    }

    public List<String> routeNames() {
        return List.copyOf(routes.keySet());
    }

    private void sanitize() {
        Map<String, Position> safeMarkers = new LinkedHashMap<>();
        if (markers != null) {
            for (Map.Entry<String, Position> entry : markers.entrySet()) {
                String name = normalizeName(entry.getKey());
                Position p = entry.getValue();
                if (name != null && p != null && position(p.dimension(), p.x(), p.y(), p.z()) != null
                        && safeMarkers.size() < MAX_MARKERS) safeMarkers.put(name, p);
            }
        }

        Map<String, Route> safeRoutes = new LinkedHashMap<>();
        if (routes != null) {
            for (Map.Entry<String, Route> entry : routes.entrySet()) {
                String name = normalizeName(entry.getKey());
                Route route = entry.getValue();
                if (name == null || route == null || route.dimension == null || route.points == null
                        || route.points.isEmpty() || route.points.size() > MAX_ROUTE_POINTS
                        || safeRoutes.size() >= MAX_ROUTES) continue;
                List<Position> points = new ArrayList<>();
                boolean valid = true;
                for (Position p : route.points) {
                    if (p == null || position(p.dimension(), p.x(), p.y(), p.z()) == null
                            || !route.dimension.equals(p.dimension())) {
                        valid = false;
                        break;
                    }
                    if (!points.isEmpty() && points.getLast().y() != p.y()) {
                        valid = false;
                        break;
                    }
                    points.add(p);
                }
                if (valid) {
                    Route safe = new Route(route.dimension, points.getFirst());
                    safe.points.clear();
                    safe.points.addAll(points);
                    safeRoutes.put(name, safe);
                }
            }
        }
        markers = safeMarkers;
        routes = safeRoutes;
        version = VERSION;
    }

    private static String normalizeName(String value) {
        if (value == null) return null;
        String normalized = value.strip();
        return NAME.matcher(normalized).matches() ? normalized : null;
    }

    private static Position position(String dimension, int x, int y, int z) {
        if (dimension == null || !DIMENSION.matcher(dimension).matches()
                || x < -30_000_000 || x > 30_000_000
                || z < -30_000_000 || z > 30_000_000
                || y < -2048 || y > 2048) return null;
        return new Position(dimension, x, y, z);
    }
}

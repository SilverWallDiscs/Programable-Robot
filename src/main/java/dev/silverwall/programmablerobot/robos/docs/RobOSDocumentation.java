package dev.silverwall.programmablerobot.robos.docs;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.silverwall.programmablerobot.flow.docs.FlowNodeDocumentation;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeRegistry;
import dev.silverwall.programmablerobot.python.RobotApi;
import org.graalvm.polyglot.HostAccess;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Bundled, offline RobOS documentation catalog with live API and Flow registry sections. */
public final class RobOSDocumentation {
    public record Page(String id, String title, String category, String summary, String content) { }

    private static final String CATALOG_RESOURCE =
            "/assets/programmable_robot/computer/docs/catalog.json";
    private static final Pattern PAGE_ID = Pattern.compile("[a-z0-9]+(?:-[a-z0-9]+)*");
    private static final Pattern INTERNAL_LINK = Pattern.compile("\\]\\(([a-z0-9-]+)(?:#[^)]+)?\\)");
    private static final List<Method> EXPORTED_API = discoverExportedApiMethods();
    private static final List<Page> PAGES = loadPages();
    private static final Map<String, Page> BY_ID = index(PAGES);

    private RobOSDocumentation() { }

    public static List<Page> all() {
        return PAGES;
    }

    public static Page find(String id) {
        return id == null ? null : BY_ID.get(id);
    }

    public static List<Method> exportedApiMethods() {
        return EXPORTED_API;
    }

    public static List<Page> search(String query) {
        String needle = normalizeSearchText(query);
        if (needle.isEmpty()) return List.of();
        String[] terms = needle.split("\\s+");
        List<Page> matches = new ArrayList<>();
        for (Page page : PAGES) {
            String searchable = normalizeSearchText(page.title() + " " + page.category()
                    + " " + page.summary() + " " + page.content());
            boolean containsAll = true;
            for (String term : terms) {
                if (!searchable.contains(term)) {
                    containsAll = false;
                    break;
                }
            }
            if (containsAll) matches.add(page);
        }
        return List.copyOf(matches.subList(0, Math.min(24, matches.size())));
    }

    static String normalizeSearchText(String value) {
        if (value == null || value.isBlank()) return "";
        return java.text.Normalizer.normalize(value, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{L}\\p{N}_]+", " ")
                .strip();
    }

    public static int validate() {
        if (PAGES.size() < 30) {
            throw new IllegalStateException("RobOS documentation catalog is incomplete: " + PAGES.size());
        }
        if (!BY_ID.containsKey("overview") || !BY_ID.containsKey("api-reference")
                || !BY_ID.containsKey("tutorial-index") || !BY_ID.containsKey("examples-index")
                || !BY_ID.containsKey("flow-nodes") || !BY_ID.containsKey("mcp-guide")
                || !BY_ID.containsKey("fleet-guide") || !BY_ID.containsKey("administration")
                || !BY_ID.containsKey("troubleshooting")) {
            throw new IllegalStateException("RobOS documentation is missing a required index or subsystem page");
        }

        for (Page page : PAGES) {
            Matcher links = INTERNAL_LINK.matcher(page.content());
            while (links.find()) {
                String target = links.group(1);
                if (!BY_ID.containsKey(target)) {
                    throw new IllegalStateException("Broken RobOS documentation link in "
                            + page.id() + ": " + target);
                }
            }
        }

        String apiContent = BY_ID.get("api-signatures").content();
        for (Method method : EXPORTED_API) {
            if (!apiContent.contains(formatSignature(method))) {
                throw new IllegalStateException("Exported Robot API method is undocumented: "
                        + formatSignature(method));
            }
        }

        String flowContent = BY_ID.get("flow-nodes").content();
        for (var node : FlowNodeRegistry.builtIns().all()) {
            if (!flowContent.contains("### " + node.id() + " — ")) {
                throw new IllegalStateException("Flow node documentation is missing: " + node.id());
            }
        }

        return PAGES.size();
    }

    public static String formatSignature(Method method) {
        StringBuilder out = new StringBuilder();
        out.append(simpleType(method.getReturnType())).append(' ')
                .append(method.getName()).append('(');
        Class<?>[] parameters = method.getParameterTypes();
        for (int i = 0; i < parameters.length; i++) {
            if (i > 0) out.append(", ");
            out.append(simpleType(parameters[i]));
        }
        return out.append(')').toString();
    }

    public static String apiSignatureMarkdown() {
        StringBuilder out = new StringBuilder();
        out.append("# Exact exported RobotApi signatures\n\n")
                .append("Generated from methods annotated with `@HostAccess.Export` on ")
                .append("`RobotApi`. Every overload is included. The Python runtime may expose a ")
                .append("snake_case wrapper or alias; see the API group pages for usage.\n\n")
                .append("| Return type | Exported method signature |\n")
                .append("|---|---|\n");
        for (Method method : EXPORTED_API) {
            out.append("| `").append(simpleType(method.getReturnType())).append("` | `")
                    .append(escapeTable(formatSignature(method))).append("` |\n");
        }
        return out.toString();
    }

    private static String simpleType(Class<?> type) {
        if (type.isArray()) return simpleType(type.getComponentType()) + "[]";
        return type.getSimpleName();
    }

    private static String escapeTable(String value) {
        return value.replace("|", "\\|");
    }

    private static List<Method> discoverExportedApiMethods() {
        return java.util.Arrays.stream(RobotApi.class.getDeclaredMethods())
                .filter(method -> Modifier.isPublic(method.getModifiers()))
                .filter(method -> method.isAnnotationPresent(HostAccess.Export.class))
                .sorted(Comparator.comparing(Method::getName)
                        .thenComparing(RobOSDocumentation::formatSignature))
                .toList();
    }

    private static List<Page> loadPages() {
        JsonObject catalog;
        try (InputStream stream = RobOSDocumentation.class.getResourceAsStream(CATALOG_RESOURCE)) {
            if (stream == null) throw new IllegalStateException("Missing bundled docs catalog: " + CATALOG_RESOURCE);
            try (InputStreamReader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                catalog = JsonParser.parseReader(reader).getAsJsonObject();
            }
        } catch (Exception exception) {
            throw new IllegalStateException("Unable to load bundled RobOS docs catalog", exception);
        }

        if (!catalog.has("version") || catalog.get("version").getAsInt() != 1
                || !catalog.has("pages") || !catalog.get("pages").isJsonArray()) {
            throw new IllegalStateException("Unsupported or malformed RobOS docs catalog");
        }

        JsonArray entries = catalog.getAsJsonArray("pages");
        if (entries.size() > 64) throw new IllegalStateException("RobOS docs catalog exceeds 64 pages");
        Map<String, Page> pages = new LinkedHashMap<>();
        for (JsonElement element : entries) {
            if (!element.isJsonObject()) throw new IllegalStateException("RobOS docs page entry must be an object");
            JsonObject object = element.getAsJsonObject();
            String id = requiredString(object, "id");
            String title = requiredString(object, "title");
            String category = requiredString(object, "category");
            String summary = requiredString(object, "summary");
            String content = requiredString(object, "content");
            if (!PAGE_ID.matcher(id).matches() || title.length() > 96 || summary.length() > 240
                    || content.length() > 48_000) {
                throw new IllegalStateException("Invalid or oversized RobOS documentation page: " + id);
            }
            if (pages.putIfAbsent(id, new Page(id, title, category, summary, content)) != null) {
                throw new IllegalStateException("Duplicate RobOS documentation page ID: " + id);
            }
        }

        Page api = pages.get("api-signatures");
        Page flow = pages.get("flow-guide");
        if (api == null || flow == null) throw new IllegalStateException("Missing API or Flow root page");
        pages.put(api.id(), new Page(api.id(), api.title(), api.category(), api.summary(),
                api.content() + "\n\n" + apiSignatureMarkdown()));
        String flowMarkdown = FlowNodeDocumentation.renderMarkdown(FlowNodeRegistry.builtIns());
        pages.put("flow-nodes", new Page("flow-nodes", "Generated Flow node catalog",
                "RobOS Flow", "Node IDs, ports, parameters, upgrade gates and descriptions generated from FlowNodeRegistry.",
                flowMarkdown));
        return List.copyOf(pages.values());
    }

    private static String requiredString(JsonObject object, String key) {
        if (!object.has(key) || !object.get(key).isJsonPrimitive()
                || !object.getAsJsonPrimitive(key).isString()) {
            throw new IllegalStateException("RobOS documentation page field is missing or not text: " + key);
        }
        return object.get(key).getAsString();
    }

    private static Map<String, Page> index(List<Page> pages) {
        Map<String, Page> result = new LinkedHashMap<>();
        for (Page page : pages) result.put(page.id(), page);
        return Map.copyOf(result);
    }
}

package com.fixmer.mared.technology.scripts;

import com.fixmer.genesis.technology.creation.ModSectionTemplates;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.util.*;
import java.util.regex.Pattern;

/** Static checks for the current source tree. Never runs the project's Gradle scripts. */
final class ModProjectAudit {
    interface Source { String read(String path) throws IOException; }
    record Issue(String path, String reason, String detail) {}
    record Report(int checked, boolean partial, List<Issue> issues) {}
    private static final String RES = "src/main/resources/";
    private static final String ASSETS = RES + "assets/";
    private static final Pattern PROPERTY = Pattern.compile("(?m)^\\s*mod_id\\s*[=:]\\s*([a-z][a-z0-9_]{1,63})\\s*$");
    private static final Pattern DECLARATION = Pattern.compile("(?m)^\\s*modId\\s*=\\s*[\"']([a-z][a-z0-9_]{1,63})[\"']");
    private static final Pattern TABLE = Pattern.compile("(?m)^\\s*\\[\\[mods]]\\s*(?:#.*)?$");
    private static final Pattern NEXT = Pattern.compile("(?m)^\\s*\\[");
    private static final Pattern ENTRY = Pattern.compile("@(?:net\\.neoforged\\.fml\\.common\\.)?Mod\\(\\s*\"([a-z][a-z0-9_]+)\"\\s*\\)");

    static Set<String> namespaces(Collection<String> files, Source source) throws IOException {
        var ids = new LinkedHashSet<String>();
        for (String file : List.of(RES + "META-INF/neoforge.mods.toml", "src/main/templates/META-INF/neoforge.mods.toml")) {
            if (!files.contains(file)) continue;
            String toml = source.read(file);
            var tables = TABLE.matcher(toml);
            while (tables.find()) {
                int start = tables.end();
                var next = NEXT.matcher(toml);
                var id = DECLARATION.matcher(toml).region(start, next.find(start) ? next.start() : toml.length());
                if (id.find()) ids.add(id.group(1));
            }
        }
        if (ids.isEmpty() && files.contains("gradle.properties")) {
            var id = PROPERTY.matcher(source.read("gradle.properties"));
            if (id.find()) ids.add(id.group(1));
        }
        return Set.copyOf(ids);
    }

    private static final Pattern MARKER = Pattern.compile("(?m)^// MaRed: ([a-z0-9_]+:[a-z0-9_]+)$");
    private static final Pattern LOCAL_ASSET = Pattern.compile(
            "src/(?:main|generated)/resources/(?:assets|data)/([a-z0-9_]+)/"
            + "(?:blockstates|models/(?:item|block)|loot_table/blocks|textures/(?:item|block))/([^/]+)\\.(?:json|png)");

    /** Match a registry name across code, item/block assets, recipes and tags. */
    static String resourceId(String path, String content) {
        var match = LOCAL_ASSET.matcher(path);
        if (match.matches()) return match.group(1) + ":" + match.group(2);
        var marker = MARKER.matcher(content);
        return marker.find() ? marker.group(1) : "";
    }

    static List<String> related(String active, String id, Collection<String> paths, Source source) throws IOException {
        var matches = new TreeSet<String>();
        if (id.isEmpty()) return List.of();
        String quoted = "\"" + id + "\"";
        String tagged = "\"#" + id + "\"";
        long remaining = 32 * 1024 * 1024;
        for (String path : paths) {
            if (path.equals(active)) continue;
            if (id.equals(resourceId(path, ""))) {
                matches.add(path);
            } else if (path.endsWith(".json") || path.endsWith(".java")) {
                if (Thread.currentThread().isInterrupted()) throw new IOException("Cancelled");
                String text = source.read(path);
                if ((remaining -= text.length()) < 0) throw new IOException("32 MiB");
                if (id.equals(resourceId(path, text)) || text.contains(quoted) || text.contains(tagged))
                    matches.add(path);
            }
        }
        return List.copyOf(matches);
    }

    private final Set<String> files;
    private final List<Issue> issues = new ArrayList<>();
    private boolean partial;

    private ModProjectAudit(Collection<String> paths) { files = new HashSet<>(paths); }

    static Report inspect(Collection<String> paths, Source source) throws IOException {
        var audit = new ModProjectAudit(paths);
        var ids = namespaces(audit.files, source);
        int checked = 0;
        long remaining = 32 * 1024 * 1024;
        for (var path : paths) {
            boolean generated = path.startsWith("src/main/java/mared/generated/") && path.endsWith(".java");
            if (!generated && !(path.startsWith(RES) && (path.endsWith(".json") || path.endsWith(".mcmeta")))) continue;
            if (Thread.currentThread().isInterrupted() || checked >= 2000 || audit.issues.size() >= 128) {
                audit.partial = true;
                break;
            }
            try {
                String text = source.read(path);
                if ((remaining -= text.length()) < 0) { audit.partial = true; break; }
                checked++;
                if (generated) {
                    var match = ENTRY.matcher(text);
                    if (match.find() && !ids.isEmpty() && !ids.contains(match.group(1)))
                        audit.issue(path, "namespace", match.group(1));
                    else if (text.contains("public static void register(") && !text.contains("@net.neoforged.fml.common.Mod("))
                        audit.issue(path, "manual", "");
                } else audit.checkResource(path, text);
            } catch (IOException failure) {
                audit.issue(path, "unreadable", "");
            } catch (IllegalArgumentException | StackOverflowError malformed) {
                audit.issue(path, "syntax", "");
            }
        }
        return new Report(checked, audit.partial, List.copyOf(audit.issues));
    }

    private void issue(String path, String reason, String detail) {
        if (issues.size() < 128) issues.add(new Issue(path, reason, detail));
        else partial = true;
    }

    private void checkResource(String path, String text) {
        var json = ProjectAssetPreview.parseJson(text);
        if (!path.startsWith(ASSETS) && !path.startsWith(RES + "data/")) return;
        String[] parts = path.substring(RES.length()).split("/", 4);
        if (parts.length != 4) return;
        String ns = parts[1], kind = parts[2];
        if (!ModSectionTemplates.validResource(ns + ":" + parts[3])) issue(path, "path", "");
        if (!Set.of("models", "blockstates", "story_assemblies", "recipe", "tags", "lang").contains(kind)) return;
        if (!json.isJsonObject()) { issue(path, "object", ""); return; }
        JsonObject obj = json.getAsJsonObject();
        switch (kind) {
            case "models" -> {
                link(path, ns, obj.get("parent"), "models/", ".json");
                if (obj.has("textures") && obj.get("textures").isJsonObject())
                    for (var entry : obj.getAsJsonObject("textures").entrySet())
                        link(path, ns, entry.getValue(), "textures/", ".png");
            }
            case "blockstates" -> {
                if (!obj.has("variants") && !obj.has("multipart")) issue(path, "field", "variants / multipart");
                if (obj.has("variants") && obj.get("variants").isJsonObject())
                    for (var entry : obj.getAsJsonObject("variants").entrySet()) models(path, ns, entry.getValue());
                if (obj.has("multipart") && obj.get("multipart").isJsonArray())
                    for (var part : obj.getAsJsonArray("multipart"))
                        if (part.isJsonObject()) models(path, ns, part.getAsJsonObject().get("apply"));
            }
            case "story_assemblies" -> {
                if (!obj.has("pieces") || !obj.get("pieces").isJsonArray() || obj.getAsJsonArray("pieces").isEmpty())
                    issue(path, "field", "pieces");
                else for (var part : obj.getAsJsonArray("pieces")) {
                    if (!part.isJsonObject() || !part.getAsJsonObject().has("template")) issue(path, "field", "template");
                    else link(path, ns, part.getAsJsonObject().get("template"), "structure/", ".nbt");
                }
            }
            case "recipe" -> { if (!obj.has("type")) issue(path, "field", "type"); }
            case "tags" -> {
                if (!obj.has("values") || !obj.get("values").isJsonArray()) issue(path, "field", "values");
            }
        }
    }

    private void models(String path, String ns, JsonElement value) {
        if (value != null && value.isJsonArray()) {
            for (var option : value.getAsJsonArray()) model(path, ns, option);
        } else model(path, ns, value);
    }

    private void model(String path, String ns, JsonElement obj) {
        if (obj == null || !obj.isJsonObject() || !obj.getAsJsonObject().has("model")) issue(path, "field", "model");
        else link(path, ns, obj.getAsJsonObject().get("model"), "models/", ".json");
    }

    private void link(String path, String ns, JsonElement value, String folder, String suffix) {
        if (value == null) return;
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
            issue(path, "field", folder);
            return;
        }
        String id = value.getAsString();
        if (!id.startsWith(ns + ":")) return; // A dependency may supply external assets.
        String target = (suffix.equals(".nbt") ? "data/" : "assets/") + ns + "/" + folder
                + id.substring(ns.length() + 1) + suffix;
        if (!files.contains(RES + target) && !files.contains("src/generated/resources/" + target))
            issue(path, "missing", target);
    }
}

package com.fixmer.mared.technology.scripts;

import com.fixmer.genesis.technology.editor.EditorLayout.Rect;
import com.fixmer.mared.MaredLang;
import com.fixmer.mared.gui2.framework.overlay.Overlay;
import com.fixmer.mared.gui2.framework.overlay.OverlayLayer;
import com.fixmer.mared.gui2.framework.render.TextUtils;
import com.fixmer.mared.gui2.framework.theme.MaredThemeRegistry;
import com.fixmer.mared.technology.editor.EditorDialogStyle;
import com.mojang.blaze3d.platform.NativeImage;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.io.StringReader;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

final class ProjectAssetPreview implements Overlay {
    private static final Gson JSON = new Gson();
    private static final int[][] EDGES = {{0, 1}, {0, 2}, {0, 4}, {1, 3}, {1, 5}, {2, 3}, {2, 6}, {3, 7},
            {4, 5}, {4, 6}, {5, 7}, {6, 7}};
    private static final long PNG = 0x89504E470D0A1A0AL;

    private record Point(double x, double y, double z) {}
    private record Box(Point from, Point to, Point origin, Point rotation) {
        Box(Point from, Point to) { this(from, to, new Point(8, 8, 8), null); }
    }
    private record Key(double time, Point rotation) {}
    private record Clip(String label, double duration, List<Key> keys) {
        Point at(double time) {
            for (int i = 1; i < keys.size(); i++) {
                var previous = keys.get(i - 1);
                var next = keys.get(i);
                if (time > next.time()) continue;
                double share = Math.clamp((time - previous.time()) / (next.time() - previous.time()), 0, 1);
                return new Point(mix(previous.rotation().x(), next.rotation().x(), share),
                        mix(previous.rotation().y(), next.rotation().y(), share),
                        mix(previous.rotation().z(), next.rotation().z(), share));
            }
            return keys.getLast().rotation();
        }
    }
    private final String name;
    private final int accent, imageWidth, imageHeight;
    private final List<Box> boxes;
    private final ResourceLocation texture;
    private Clip clip;
    private long lastFrame;
    private double time;
    private boolean playing = !com.fixmer.mared.MaredSettings.isReducedMotion();
    private Rect timeline = new Rect(0, 0, 0, 0);
    private Rect close = new Rect(0, 0, 0, 0);
    private boolean closed;
    private double yaw = .62, pitch = .52, zoom = 1;

    private ProjectAssetPreview(String name, int accent, List<Box> boxes, ResourceLocation texture,
                                int imageWidth, int imageHeight) {
        this.name = name;
        this.accent = accent;
        this.boxes = boxes;
        this.texture = texture;
        this.imageWidth = imageWidth;
        this.imageHeight = imageHeight;
    }

    static JsonElement parseJson(String text) {
        try (var reader = new JsonReader(new StringReader(text))) {
            reader.setLenient(false);
            var value = JSON.getAdapter(JsonElement.class).read(reader);
            if (value == null || reader.peek() != JsonToken.END_DOCUMENT) throw new IOException("Incomplete JSON");
            return value;
        } catch (IOException | RuntimeException error) {
            throw new IllegalArgumentException(error.getMessage(), error);
        }
    }

    static ProjectAssetPreview model(String name, String text, int accent) {
        JsonElement json = parseJson(text);
        try {
            var root = json.getAsJsonObject();
            var boxes = new ArrayList<Box>();
            if (root.has("elements")) {
                var elements = root.getAsJsonArray("elements");
                if (elements.size() > 256) throw new IllegalArgumentException("Only 256 elements can be previewed");
                for (var value : elements) {
                    if (!value.isJsonObject()) continue;
                    var element = value.getAsJsonObject();
                    if (element.has("from") && element.has("to")) {
                        Point from = point(element.get("from")), to = point(element.get("to"));
                        var rawRotation = element.get("rotation");
                        if (rawRotation == null) {
                            boxes.add(new Box(from, to));
                        } else if (rawRotation.isJsonObject()) {
                            var rotation = rawRotation.getAsJsonObject();
                            double angle = coordinate(rotation.get("angle"));
                            String axis = rotation.get("axis").getAsString();
                            boxes.add(new Box(from, to, point(rotation.get("origin")),
                                    new Point(axis.equals("x") ? angle : 0, axis.equals("y") ? angle : 0,
                                            axis.equals("z") ? angle : 0)));
                        } else if (rawRotation.isJsonArray()) {
                            Point origin = element.has("origin") ? point(element.get("origin")) : new Point(8, 8, 8);
                            boxes.add(new Box(from, to, origin, point(rawRotation)));
                        }
                    }
                }
            } else if (root.has("parent") && root.get("parent").getAsString().startsWith("minecraft:block/cube")) {
                boxes.add(new Box(new Point(0, 0, 0), new Point(16, 16, 16)));
            }
            if (boxes.isEmpty()) throw new IllegalArgumentException(MaredLang.get("mared.mods.model_empty"));
            return new ProjectAssetPreview(name, accent, List.copyOf(boxes), null, 0, 0);
        } catch (IllegalStateException | UnsupportedOperationException error) {
            throw new IllegalArgumentException(MaredLang.get("mared.mods.model_empty"), error);
        }
    }

    static ProjectAssetPreview animation(String name, String text, int accent) {
        JsonElement json = parseJson(text);
        try {
            var clips = json.getAsJsonObject().getAsJsonObject("animations");
            for (var entry : clips.entrySet()) {
                var source = entry.getValue().getAsJsonObject();
                for (var bone : source.getAsJsonObject("bones").entrySet()) {
                    var value = bone.getValue().getAsJsonObject().get("rotation");
                    if (value == null || !value.isJsonObject()) continue;
                    var keys = new java.util.TreeMap<Double, Point>();
                    for (var key : value.getAsJsonObject().entrySet()) {
                        double timestamp = Double.parseDouble(key.getKey());
                        if (!Double.isFinite(timestamp) || timestamp < 0 || timestamp > 3600 || keys.size() >= 512) {
                            throw new IllegalArgumentException("Invalid animation timestamp");
                        }
                        var vector = key.getValue();
                        if (vector.isJsonObject()) vector = vector.getAsJsonObject().get("post");
                        if (vector != null && vector.isJsonArray()) keys.put(timestamp, point(vector));
                    }
                    if (keys.size() < 2) continue;
                    double duration = source.has("animation_length") ? source.get("animation_length").getAsDouble() : keys.lastKey();
                    if (!Double.isFinite(duration) || duration <= 0 || duration > 3600) continue;
                    var result = new ProjectAssetPreview(name, accent,
                            List.of(new Box(new Point(5, 0, 5), new Point(11, 16, 11))), null, 0, 0);
                    result.clip = new Clip(entry.getKey() + " · " + bone.getKey(), duration, keys.entrySet().stream()
                            .map(key -> new Key(key.getKey(), key.getValue())).toList());
                    return result;
                }
            }
        } catch (IllegalStateException | UnsupportedOperationException | NullPointerException error) {
            throw new IllegalArgumentException(MaredLang.get("mared.mods.animation_empty"), error);
        }
        throw new IllegalArgumentException(MaredLang.get("mared.mods.animation_empty"));
    }

    private static Point point(JsonElement value) {
        var xyz = value.getAsJsonArray();
        if (xyz.size() != 3) throw new IllegalArgumentException("Model element needs three coordinates");
        return new Point(coordinate(xyz.get(0)), coordinate(xyz.get(1)), coordinate(xyz.get(2)));
    }

    private static double coordinate(JsonElement value) {
        double position = value.getAsDouble();
        if (!Double.isFinite(position) || Math.abs(position) > 1024) throw new IllegalArgumentException("Invalid model coordinate");
        return position;
    }

    static ProjectAssetPreview texture(String name, byte[] png, int accent) throws IOException {
        var header = ByteBuffer.wrap(png);
        if (png.length < 24 || header.getLong(0) != PNG) throw new IOException("Invalid PNG");
        int width = header.getInt(16), height = header.getInt(20);
        if (width < 1 || height < 1 || width > 2048 || height > 2048) throw new IOException("PNG dimensions must be at most 2048 × 2048");
        var image = NativeImage.read(png);
        var texture = new DynamicTexture(image);
        try {
            var id = Minecraft.getInstance().getTextureManager().register("mared_project_asset", texture);
            return new ProjectAssetPreview(name, accent, List.of(), id, width, height);
        } catch (RuntimeException error) {
            texture.close();
            throw error;
        }
    }

    @Override public OverlayLayer layer() { return OverlayLayer.MODAL; }
    @Override public boolean isInputBarrier() { return true; }
    @Override public boolean consumeCloseRequest() { return closed; }
    @Override public void onClose() {
        if (texture != null) Minecraft.getInstance().getTextureManager().release(texture);
    }

    @Override public void render(GuiGraphics g, Font font, int width, int height, int mx, int my) {
        int w = Math.max(0, Math.min(560, width - 18)), h = Math.max(0, Math.min(390, height - 18));
        if (w < 20 || h < 60) return;
        int x = (width - w) / 2, y = (height - h) / 2;
        var style = EditorDialogStyle.from(MaredThemeRegistry.active(), accent);
        g.fill(0, 0, width, height, 0x88000000);
        style.panel(g, x, y, w, h);
        g.drawString(font, TextUtils.ellipsize(font, name, w - 20), x + 10, y + 9, style.text(), false);
        var view = new Rect(x + 10, y + 22, w - 20, h - 58);
        g.enableScissor(view.x(), view.y(), view.right(), view.bottom());
        try {
            if (texture != null) drawImage(g, view);
            else drawModel(g, view, style.accent());
        } finally {
            g.disableScissor();
        }
        String details = clip != null ? MaredLang.get("mared.mods.animation_controls") + " · " + clip.label()
                : texture == null ? MaredLang.format("mared.mods.model_controls", boxes.size())
                : imageWidth + " × " + imageHeight;
        g.drawString(font, TextUtils.ellipsize(font, details, Math.max(0, w - 20)), x + 10, view.bottom() + 4, style.muted(), false);
        if (clip != null) {
            int progress = (int) (view.width() * time / clip.duration());
            timeline = new Rect(view.x(), view.bottom() - 9, view.width(), 9);
            g.fill(view.x(), view.bottom() - 3, view.right(), view.bottom() - 1, style.muted());
            if (progress > 0) g.fill(view.x(), view.bottom() - 3, view.x() + progress, view.bottom() - 1, accent);
        }
        close = new Rect(x + w - 94, y + h - 22, 84, 16);
        style.button(g, font, close.x(), close.y(), close.width(), close.height(),
                MaredLang.get("mared.scripts.report_close"), close.contains(mx, my), true, false);
    }

    private void drawImage(GuiGraphics g, Rect view) {
        for (int y = view.y(); y < view.bottom(); y += 8) {
            for (int x = view.x(); x < view.right(); x += 8) {
                g.fill(x, y, x + 8, y + 8, ((x - view.x() + y - view.y()) / 8 & 1) == 0 ? 0xff20212a : 0xff2e303c);
            }
        }
        double scale = Math.min((double) view.width() / imageWidth, (double) view.height() / imageHeight) * zoom;
        int w = Math.max(1, (int) (imageWidth * scale)), h = Math.max(1, (int) (imageHeight * scale));
        g.blit(texture, view.x() + (view.width() - w) / 2, view.y() + (view.height() - h) / 2,
                w, h, 0f, 0f, imageWidth, imageHeight, imageWidth, imageHeight);
    }

    private void drawModel(GuiGraphics g, Rect view, int color) {
        double extent = 8;
        for (Box box : boxes) {
            for (Point point : List.of(box.from(), box.to())) {
                extent = Math.max(extent, Math.max(Math.abs(point.x() - 8), Math.max(Math.abs(point.y() - 8), Math.abs(point.z() - 8))));
            }
        }
        double scale = Math.min(view.width(), view.height()) / (4 * extent) * zoom;
        double cy = Math.cos(yaw), sy = Math.sin(yaw), cp = Math.cos(pitch), sp = Math.sin(pitch);
        Point rotation = null;
        if (clip != null) {
            long now = System.nanoTime();
            if (playing && lastFrame != 0) {
                time = (time + Math.min(.1, (now - lastFrame) / 1e9)) % clip.duration();
            }
            lastFrame = now;
            rotation = clip.at(time);
        }
        for (Box box : boxes) {
            int[] xs = new int[8], ys = new int[8];
            for (int index = 0; index < 8; index++) {
                double x = ((index & 1) == 0 ? box.from().x() : box.to().x()) - 8;
                double y = ((index & 2) == 0 ? box.from().y() : box.to().y()) - 8;
                double z = ((index & 4) == 0 ? box.from().z() : box.to().z()) - 8;
                if (box.rotation() != null) {
                    double ox = box.origin().x() - 8, oy = box.origin().y() - 8, oz = box.origin().z() - 8;
                    var rotated = rotate(x - ox, y - oy, z - oz, box.rotation());
                    x = rotated.x() + ox;
                    y = rotated.y() + oy;
                    z = rotated.z() + oz;
                }
                if (rotation != null) {
                    var rotated = rotate(x, y, z, rotation);
                    x = rotated.x();
                    y = rotated.y();
                    z = rotated.z();
                }
                xs[index] = (int) (view.x() + view.width() * .5 + (x * cy - z * sy) * scale);
                ys[index] = (int) (view.y() + view.height() * .5 + ((x * sy + z * cy) * sp - y * cp) * scale);
            }
            for (int[] edge : EDGES) line(g, xs[edge[0]], ys[edge[0]], xs[edge[1]], ys[edge[1]], color);
        }
    }

    private static Point rotate(double x, double y, double z, Point rotation) {
        double rx = Math.toRadians(rotation.x()), ry = Math.toRadians(rotation.y()), rz = Math.toRadians(rotation.z());
        double y1 = y * Math.cos(rx) - z * Math.sin(rx), z1 = y * Math.sin(rx) + z * Math.cos(rx);
        double x2 = x * Math.cos(ry) + z1 * Math.sin(ry), z2 = z1 * Math.cos(ry) - x * Math.sin(ry);
        return new Point(x2 * Math.cos(rz) - y1 * Math.sin(rz), x2 * Math.sin(rz) + y1 * Math.cos(rz), z2);
    }

    private static double mix(double from, double to, double share) { return from + (to - from) * share; }

    private static void line(GuiGraphics g, int x, int y, int endX, int endY, int color) {
        int steps = Math.max(Math.abs(endX - x), Math.abs(endY - y));
        for (int i = 0; i <= steps; i++) {
            int px = x + (endX - x) * i / Math.max(1, steps);
            int py = y + (endY - y) * i / Math.max(1, steps);
            g.fill(px, py, px + 1, py + 1, color);
        }
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            if (close.contains(x, y)) closed = true;
            else if (clip != null && timeline.contains(x, y)) {
                time = clip.duration() * (x - timeline.x()) / timeline.width();
                playing = false;
            }
        }
        return true;
    }

    @Override public boolean mouseScrolled(double x, double y, double dx, double dy) {
        zoom = Math.clamp(zoom * Math.pow(1.18, dy), .4, 4);
        return true;
    }

    @Override public boolean keyPressed(int key, int scan, int mods) {
        switch (key) {
            case GLFW.GLFW_KEY_ESCAPE, GLFW.GLFW_KEY_ENTER -> closed = true;
            case GLFW.GLFW_KEY_LEFT -> yaw -= .12;
            case GLFW.GLFW_KEY_RIGHT -> yaw += .12;
            case GLFW.GLFW_KEY_UP -> pitch = Math.min(pitch + .09, 1.57);
            case GLFW.GLFW_KEY_DOWN -> pitch = Math.max(pitch - .09, -1.57);
            case GLFW.GLFW_KEY_SPACE -> playing = !playing;
            case GLFW.GLFW_KEY_PAGE_UP -> { if (clip != null) time = Math.min(clip.duration(), time + .1); }
            case GLFW.GLFW_KEY_PAGE_DOWN -> { if (clip != null) time = Math.max(0, time - .1); }
            case GLFW.GLFW_KEY_HOME -> { yaw = .62; pitch = .52; zoom = 1; time = 0; }
        }
        return true;
    }
}

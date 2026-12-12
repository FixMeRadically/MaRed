package com.fixmer.mared.gui2.spaces;

import com.fixmer.genesis.technology.creation.CreationCatalog145.Direction;
import com.fixmer.genesis.technology.editor.EditorLayout.Rect;
import com.fixmer.genesis.technology.editor.WorkbenchTheme;
import com.fixmer.genesis.technology.editor.WorkbenchTheme.Role;
import com.fixmer.genesis.technology.world.WorldSurvey;
import com.fixmer.genesis.technology.world.WorldTerrain;
import com.fixmer.mared.Mared;
import com.fixmer.mared.MaredLang;
import com.fixmer.mared.gui2.framework.core.MaredRenderContext;
import com.fixmer.mared.gui2.framework.render.TextUtils;
import com.fixmer.mared.gui2.genesis.render.GenesisSceneRenderer;
import com.fixmer.mared.gui2.genesis.render.WorldTerrainRenderer;
import com.fixmer.mared.gui2.navigation.MaredNavigation;
import com.fixmer.mared.gui2.navigation.MaredSpace;
import com.fixmer.mared.gui2.navigation.SpaceCameraState;
import com.fixmer.mared.gui2.navigation.SpaceId;
import com.fixmer.mared.technology.editor.WorkbenchPaint;
import com.fixmer.mared.technology.editor.WorkbenchPreferences;
import com.fixmer.mared.technology.world.ClientWorldSurvey;
import com.fixmer.mared.technology.world.WorldPreviewData;
import com.fixmer.mared.technology.world.WorldPreviewLauncher;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import org.lwjgl.glfw.GLFW;

import static com.fixmer.mared.technology.editor.GenesisEditorVisuals.*;

/** The world, its analysis and the inspection tools all use the same published snapshot. */
public final class WorldSpace implements MaredSpace {
    private enum Action { PROJECTS, REFRESH, VIEW, LAYER, CSV, COPY }
    private enum Layer { BLOCKS, ELEVATION, STRUCTURES }
    private static final Action[] ACTIONS = Action.values();
    private static final int COLUMNS_PER_TICK = WorldSurvey.SIDE * 4;

    private final MaredNavigation navigation;
    private final WorkbenchPreferences preferences;
    private final Rect[] buttons = new Rect[ACTIONS.length];
    private ClientLevel level;
    private WorldSurvey.Scan scan;
    private WorldSurvey.Snapshot snapshot;
    private WorldPreviewLauncher.Job preview;
    private WorldPreviewData.Report structureReport;
    private String[] footprints;
    private WorldTerrain.Camera camera = WorldTerrain.Camera.home();
    private WorldTerrain.Frame frame;
    private Rect viewport = new Rect(0, 0, 0, 0);
    private Layer layer = Layer.BLOCKS;
    private boolean moved;
    private int heldButton = -1;
    private int selection = -1;
    private Action focused;
    private String feedback = "";

    public WorldSpace(MaredNavigation navigation, WorkbenchPreferences preferences) {
        this.navigation = navigation;
        this.preferences = preferences;
    }

    @Override public SpaceId id() { return SpaceId.WORLD; }
    @Override public String titleKey() { return "mared.world.title"; }
    @Override public int accentColor() { return GenesisSceneRenderer.color(Direction.MAPS); }

    @Override public void onEnter(SpaceCameraState previous) { refresh(); }

    public void showPreview(WorldPreviewLauncher.Job job) {
        preview = job;
        level = null;
        scan = null;
        snapshot = null;
        frame = null;
        selection = -1;
        discardStructures();
        feedback = "";
    }

    @Override public void onExit() {
        level = null;
        scan = null;
        snapshot = null;
        discardStructures();
        frame = null;
        selection = -1;
        heldButton = -1;
        focused = null;
    }

    @Override public void tick(float dt) {
        if (preview != null) {
            if (structureReport == null && feedback.isEmpty() && preview.result().isDone()) {
                try {
                    structureReport = preview.result().join();
                    snapshot = structureReport.snapshot();
                    mapFootprints();
                    selectCenter();
                } catch (RuntimeException error) {
                    snapshot = null;
                    Mared.LOGGER.warn("Could not display generated world preview", error);
                    feedback = "preview.failed";
                }
            }
            return;
        }
        if (level != activeLevel()) refresh();
        if (scan == null) return;
        try {
            snapshot = scan.advance(COLUMNS_PER_TICK, (x, z) -> ClientWorldSurvey.read(level, x, z));
        } catch (RuntimeException error) {
            Mared.LOGGER.warn("Could not read the client terrain snapshot", error);
            scan = null;
            feedback = "scan_failed";
            return;
        }
        if (snapshot != null) {
            scan = null;
            selectCenter();
        }
    }

    private void selectCenter() {
        int center = WorldSurvey.SIDE / 2 * (WorldSurvey.SIDE + 1);
        if (snapshot.at(center) != null) selection = center;
    }

    private void discardStructures() {
        structureReport = null;
        footprints = null;
        if (layer == Layer.STRUCTURES) layer = Layer.BLOCKS;
    }

    private void mapFootprints() {
        footprints = new String[WorldSurvey.TOTAL];
        for (int i = 0; i < footprints.length; i++) {
            var point = snapshot.at(i);
            if (point == null) continue;
            for (var structure : structureReport.structures()) {
                if (structure.contains(point.x(), point.z())) {
                    footprints[i] = structure.id();
                    break;
                }
            }
        }
    }

    private static ClientLevel activeLevel() {
        Minecraft client = Minecraft.getInstance();
        return client.player == null ? null : client.level;
    }

    private void refresh() {
        level = activeLevel();
        snapshot = null;
        discardStructures();
        frame = null;
        selection = -1;
        feedback = "";
        heldButton = -1;
        if (level == null) {
            scan = null;
            return;
        }
        var player = Minecraft.getInstance().player;
        scan = new WorldSurvey.Scan(WorldSurvey.Region.centered(level.dimension().location().toString(),
                player.getBlockX(), player.getBlockZ()));
    }

    @Override public void render(MaredRenderContext ctx) {
        if (preview == null && level != activeLevel()) refresh();
        colors152(preferences, Direction.MAPS);
        var graphics = ctx.graphics();
        graphics.fill(0, 0, ctx.width(), ctx.height(), bg());
        int width = Math.max(0, ctx.width() - 24);
        int height = Math.max(0, ctx.height() - 75);
        var toolbar = new Rect(12, 27, width, 19);
        var body = new Rect(12, 51, width, height);
        var footer = new Rect(12, body.bottom() + 5, width, 13);
        boolean wide = width >= 417 || (width >= 212 && height < 145);
        int sidebar = Math.clamp(width / 3, 92, 196);
        int lower = Math.min(117, height / 2);
        int detailHeight = Math.min(84, height / 2);
        var terrain = wide ? new Rect(body.x(), body.y(), width - sidebar - 6, height)
                : new Rect(body.x(), body.y(), width, Math.max(0, height - lower - 6));
        var overview = wide
                ? new Rect(terrain.right() + 6, body.y(), sidebar, Math.max(0, height - detailHeight - 6))
                : new Rect(body.x(), terrain.bottom() + 6, Math.max(0, width * 55 / 100 - 3),
                        Math.max(0, body.bottom() - terrain.bottom() - 6));
        var details = wide ? new Rect(overview.x(), overview.bottom() + 6, sidebar, detailHeight)
                : new Rect(overview.right() + 6, overview.y(), Math.max(0, body.right() - overview.right() - 6),
                        overview.height());

        drawTerrain(ctx, terrain);
        drawOverview(ctx, overview);
        drawDetails(ctx, details);
        for (int i = 0; i < Action.COPY.ordinal(); i++) {
            int left = toolbar.x() + i * toolbar.width() / Action.COPY.ordinal();
            int right = toolbar.x() + (i + 1) * toolbar.width() / Action.COPY.ordinal();
            button(ctx, ACTIONS[i], new Rect(left, toolbar.y(), Math.max(0, right - left - 3), toolbar.height()));
        }
        String message = feedback.isEmpty() ? tr("controls") : tr(feedback);
        label(ctx, footer, footer.y(), message, dim());
    }

    private void drawTerrain(MaredRenderContext ctx, Rect area) {
        WorkbenchPaint.fill(ctx.graphics(), area, sunken());
        WorkbenchPaint.outline(ctx.graphics(), area, edge());
        Rect inner = area.inset(2);
        if (!inner.equals(viewport)) {
            viewport = inner;
            frame = null;
        }
        if (inner.width() < 24 || inner.height() < 24) return;
        if (snapshot == null || snapshot.summary().surfaces() == 0) {
            String message;
            if (preview != null) {
                message = snapshot != null ? tr("no_surface") : feedback.isEmpty()
                        ? MaredLang.format("mared.world.preview.generating", preview.mod(), preview.target().seed())
                        : tr(feedback);
            } else {
                message = scan == null
                        ? tr(level == null ? "no_world" : "scan_failed".equals(feedback) ? feedback : "no_surface")
                        : MaredLang.format("mared.world.scanning", scan.progress(), WorldSurvey.TOTAL);
            }
            Rect messageArea = inner.inset(7);
            int step = ctx.font().lineHeight + 2;
            var lines = TextUtils.wrapLinesCached(ctx.font(), message, messageArea.width());
            int y = Math.max(messageArea.y(), inner.y() + (inner.height() - lines.size() * step) / 2);
            for (String line : lines) {
                if (y + ctx.font().lineHeight > messageArea.bottom()) break;
                label(ctx, messageArea, y, line, text());
                y += step;
            }
            return;
        }
        if (frame == null) frame = WorldTerrain.project(snapshot, inner.width(), inner.height(), camera);
        var g = ctx.graphics();
        int grid = WorkbenchTheme.blend(sunken(), edge(), .44f);
        for (int x = inner.x() + 8; x < inner.right(); x += 16) {
            g.fill(x, inner.y(), x + 1, inner.bottom(), grid);
        }
        for (int y = inner.y() + 8; y < inner.bottom(); y += 16) {
            g.fill(inner.x(), y, inner.right(), y + 1, grid);
        }
        g.enableScissor(inner.x(), inner.y(), inner.right(), inner.bottom());
        g.pose().pushPose();
        try {
            g.pose().translate(inner.x(), inner.y(), 0);
            WorldTerrainRenderer.render(g, frame, this::cellColor, selection, accent(), sunken());
        } finally {
            g.pose().popPose();
            g.disableScissor();
        }
        Rect labels = inner.inset(6);
        label(ctx, labels, labels.y(), structureReport == null ? snapshot.region().dimension()
                : structureReport.mod() + "@" + structureReport.sha256().substring(0, 8) + " · "
                        + snapshot.region().dimension(), dim());
        if (structureReport != null) {
            label(ctx, labels, labels.y() + 11, MaredLang.format("mared.world.preview.status",
                    structureReport.seed(), structureReport.structures().size()), dim());
        }
    }

    private int cellColor(int index) {
        var point = snapshot.at(index);
        return switch (layer) {
            case BLOCKS -> point.color();
            case ELEVATION -> {
                var summary = snapshot.summary();
                float height = (point.y() - summary.minY()) / (float) Math.max(1, summary.maxY() - summary.minY());
                yield WorldTerrainRenderer.elevationColor(height);
            }
            case STRUCTURES -> footprints[index] == null ? WorkbenchTheme.blend(point.color(), sunken(), .63f)
                    : WorkbenchTheme.blend(accent(), 0xffffe2a8, .57f);
        };
    }

    private void drawOverview(MaredRenderContext ctx, Rect panelBounds) {
        card(ctx, panelBounds);
        Rect bounds = panelBounds.inset(6);
        int y = bounds.y();
        label(ctx, bounds, y, tr("overview"), text());
        if (snapshot == null) return;
        var summary = snapshot.summary();
        y += 13;
        label(ctx, bounds, y, MaredLang.format("mared.world.coverage", summary.available(), WorldSurvey.TOTAL), dim());
        bar(ctx, bounds, y + 11, summary.available(), WorldSurvey.TOTAL, accent());
        if (summary.surfaces() == 0) return;
        y += 19;
        label(ctx, bounds, y, MaredLang.format("mared.world.heights", summary.minY(), summary.maxY()), text());
        y += 12;
        if (summary.minY() != summary.maxY() && y + 20 <= bounds.bottom()) {
            drawElevationChart(ctx, bounds, y, summary);
            y += 24;
        }
        if (y + 22 > bounds.bottom()) return;
        label(ctx, bounds, y, tr("materials"), dim());
        y += 11;
        for (int i = 0; i < Math.min(4, summary.materials().size()); i++) {
            if (y + 14 > bounds.bottom()) break;
            var material = summary.materials().get(i);
            String share = Math.round(material.count() * 100f / summary.surfaces()) + "%";
            int shareWidth = ctx.font().width(share);
            var name = new Rect(bounds.x(), bounds.y(), Math.max(0, bounds.width() - shareWidth - 4), bounds.height());
            label(ctx, name, y, material.id(), text());
            label(ctx, new Rect(bounds.right() - shareWidth, bounds.y(), shareWidth, bounds.height()), y, share, dim());
            bar(ctx, bounds, y + 10, material.count(), summary.surfaces(), material.color());
            y += 17;
        }
    }

    private static void drawElevationChart(MaredRenderContext ctx, Rect bounds, int y, WorldSurvey.Summary summary) {
        var bands = summary.elevations();
        int peak = bands.stream().mapToInt(Integer::intValue).max().orElse(1);
        for (int i = 0; i < bands.size(); i++) {
            int x = bounds.x() + i * bounds.width() / bands.size();
            int end = bounds.x() + (i + 1) * bounds.width() / bands.size() - 1;
            int barHeight = Math.round(19f * bands.get(i) / peak);
            if (end > x && barHeight > 0) {
                ctx.graphics().fill(x, y + 19 - barHeight, end, y + 19,
                        WorldTerrainRenderer.elevationColor((float) i / (bands.size() - 1)));
            }
        }
    }

    private void drawDetails(MaredRenderContext ctx, Rect panelBounds) {
        card(ctx, panelBounds);
        Rect bounds = panelBounds.inset(6);
        label(ctx, bounds, bounds.y(), tr("inspection"), text());
        WorldSurvey.Surface point = selectedPoint();
        if (point == null) {
            label(ctx, bounds, bounds.y() + 13, tr("select"), dim());
        } else {
            label(ctx, bounds, bounds.y() + 12, point.coordinates(), accent());
            label(ctx, bounds, bounds.y() + 23, point.block(), text());
            String structure = footprints == null ? null : footprints[selection];
            boolean showBoth = bounds.height() >= 72;
            boolean showStructure = structure != null && layer == Layer.STRUCTURES;
            label(ctx, bounds, bounds.y() + 34, showStructure && !showBoth ? structure : point.biome(), dim());
            if (showBoth && showStructure) label(ctx, bounds, bounds.y() + 45, structure, accent());
        }
        int buttonHeight = bounds.height() >= 58 ? 16 : 0;
        button(ctx, Action.COPY, new Rect(bounds.x(), bounds.bottom() - buttonHeight, bounds.width(), buttonHeight));
    }

    private static void card(MaredRenderContext ctx, Rect rect) {
        WorkbenchPaint.fill(ctx.graphics(), rect, panel());
        WorkbenchPaint.outline(ctx.graphics(), rect, edge());
    }

    private static void bar(MaredRenderContext ctx, Rect area, int y, int value, int total, int color) {
        if (y + 2 > area.bottom()) return;
        ctx.graphics().fill(area.x(), y, area.right(), y + 2, track());
        int width = Math.round(area.width() * (float) value / total);
        if (width > 0) ctx.graphics().fill(area.x(), y, area.x() + width, y + 2, color);
    }

    private void button(MaredRenderContext ctx, Action action, Rect area) {
        buttons[action.ordinal()] = area;
        String caption = switch (action) {
            case PROJECTS -> tr(preview == null ? "projects" : "preview.mods");
            case REFRESH -> tr(preview == null ? "refresh" : preview.result().isDone() ? "preview.log" : "preview.cancel");
            case VIEW -> tr(camera.pitch() == Math.PI / 2 ? "perspective" : "top");
            case LAYER -> tr(switch (nextLayer()) {
                case BLOCKS -> "surface";
                case ELEVATION -> "elevation";
                case STRUCTURES -> "preview.structures";
            });
            case CSV -> tr("csv");
            case COPY -> tr("copy");
        };
        Role role = action == Action.PROJECTS ? Role.PRIMARY : Role.NORMAL;
        WorkbenchPaint.control(ctx.graphics(), ctx.font(), area, caption, role, enabled(action),
                area.contains(ctx.mouseX(), ctx.mouseY()), focused == action);
    }

    private boolean enabled(Action action) {
        return switch (action) {
            case PROJECTS -> true;
            case REFRESH -> level != null || preview != null;
            case VIEW, LAYER, CSV -> snapshot != null && snapshot.summary().surfaces() > 0;
            case COPY -> selectedPoint() != null;
        };
    }

    private void activate(Action action) {
        if (!enabled(action)) return;
        feedback = "";
        switch (action) {
            case PROJECTS -> navigation.open(preview == null ? SpaceId.MAPS : SpaceId.MODS);
            case REFRESH -> {
                if (preview == null) refresh();
                else if (preview.result().isDone()) {
                    copy(preview.log().toString(), "preview.log_copied");
                    if (snapshot == null) feedback = "preview.failed_log_copied";
                } else {
                    preview.cancel();
                    feedback = "preview.cancelled";
                }
            }
            case VIEW -> setCamera(camera.pitch() == Math.PI / 2 ? WorldTerrain.Camera.home() : camera.topDown());
            case LAYER -> layer = nextLayer();
            case CSV -> copy(snapshot.toCsv(), "copied_csv");
            case COPY -> copy(selectedPoint().coordinates(), "copied_coordinates");
        }
    }

    private Layer nextLayer() {
        return switch (layer) {
            case BLOCKS -> Layer.ELEVATION;
            case ELEVATION -> footprints == null ? Layer.BLOCKS : Layer.STRUCTURES;
            case STRUCTURES -> Layer.BLOCKS;
        };
    }

    private void copy(String value, String message) {
        Minecraft.getInstance().keyboardHandler.setClipboard(value);
        feedback = message;
    }

    private WorldSurvey.Surface selectedPoint() {
        return snapshot == null || selection < 0 ? null : snapshot.at(selection);
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            for (Action action : ACTIONS) {
                Rect bounds = buttons[action.ordinal()];
                if (bounds != null && bounds.contains(x, y)) {
                    focused = action;
                    activate(action);
                    return true;
                }
            }
        } else if (button != GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            return false;
        }
        if (frame == null || !viewport.contains(x, y)) return false;
        focused = null;
        heldButton = button;
        moved = false;
        return true;
    }

    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (heldButton != button) return false;
        moved = true;
        setCamera(button == GLFW.GLFW_MOUSE_BUTTON_RIGHT
                ? camera.pan(dx / Math.max(1, viewport.width()), dy / Math.max(1, viewport.height()))
                : camera.rotate(dx, dy));
        return true;
    }

    @Override public boolean mouseReleased(double x, double y, int button) {
        if (heldButton != button) return false;
        heldButton = -1;
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && !moved && frame != null && viewport.contains(x, y)) {
            selection = frame.pick(x - viewport.x(), y - viewport.y());
            feedback = "";
        }
        return true;
    }

    @Override public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (snapshot == null || !viewport.contains(x, y)) return false;
        setCamera(camera.zoom(dy));
        return true;
    }

    @Override public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (key == GLFW.GLFW_KEY_TAB) {
            int step = (modifiers & GLFW.GLFW_MOD_SHIFT) == 0 ? 1 : -1;
            int position = focused == null ? (step > 0 ? -1 : 0) : focused.ordinal();
            for (int i = 0; i < ACTIONS.length; i++) {
                position = Math.floorMod(position + step, ACTIONS.length);
                if (enabled(ACTIONS[position]) && buttons[position] != null && buttons[position].height() > 0) {
                    focused = ACTIONS[position];
                    return true;
                }
            }
            return false;
        }
        if (key == GLFW.GLFW_KEY_ENTER && focused != null) {
            activate(focused);
            return true;
        }
        if (key == GLFW.GLFW_KEY_R) {
            activate(Action.REFRESH);
            return true;
        }
        if (key == GLFW.GLFW_KEY_C && (modifiers & (GLFW.GLFW_MOD_CONTROL | GLFW.GLFW_MOD_SUPER)) != 0) {
            activate(Action.COPY);
            return true;
        }
        if (!enabled(Action.VIEW)) return false;
        if (key == GLFW.GLFW_KEY_HOME) {
            setCamera(WorldTerrain.Camera.home());
            return true;
        }
        int dx = (key == GLFW.GLFW_KEY_RIGHT ? 1 : 0) - (key == GLFW.GLFW_KEY_LEFT ? 1 : 0);
        int dz = (key == GLFW.GLFW_KEY_DOWN ? 1 : 0) - (key == GLFW.GLFW_KEY_UP ? 1 : 0);
        if (dx == 0 && dz == 0) return false;
        if ((modifiers & GLFW.GLFW_MOD_SHIFT) != 0) {
            selectNearby(dx, dz);
        } else {
            setCamera(camera.rotate(dx * 7, dz * 7));
        }
        return true;
    }

    private void selectNearby(int dx, int dz) {
        if (selection < 0) {
            for (int i = 0; i < WorldSurvey.TOTAL; i++) {
                if (snapshot.at(i) != null) {
                    selection = i;
                    break;
                }
            }
            return;
        }
        int side = WorldSurvey.SIDE;
        int x = selection % side + dx;
        int z = selection / side + dz;
        while (x >= 0 && x < side && z >= 0 && z < side) {
            int index = z * side + x;
            if (snapshot.at(index) != null) {
                selection = index;
                feedback = "";
                return;
            }
            x += dx;
            z += dz;
        }
    }

    private void setCamera(WorldTerrain.Camera next) {
        camera = next;
        frame = null;
    }

    private static String tr(String key) { return MaredLang.get("mared.world." + key); }

    private static void label(MaredRenderContext ctx, Rect bounds, int y, String value, int color) {
        if (y + ctx.font().lineHeight <= bounds.bottom() && bounds.width() > 0) {
            ctx.graphics().drawString(ctx.font(), TextUtils.ellipsize(ctx.font(), value, bounds.width()), bounds.x(),
                    y, color, false);
        }
    }
}

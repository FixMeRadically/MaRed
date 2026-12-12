package com.fixmer.mared.gui2.spaces;

import com.fixmer.genesis.technology.creation.CreationCatalog145.Direction;
import com.fixmer.genesis.technology.editor.EditorLayout.Rect;
import com.fixmer.genesis.technology.editor.GenesisScene;
import com.fixmer.genesis.technology.editor.WorkbenchLayout;
import com.fixmer.genesis.technology.editor.WorkbenchTheme.Role;
import com.fixmer.mared.MaredLang;
import com.fixmer.mared.MaredSettings;
import com.fixmer.mared.gui2.framework.core.MaredRenderContext;
import com.fixmer.mared.gui2.framework.render.TextUtils;
import com.fixmer.mared.gui2.genesis.render.GenesisSceneRenderer;
import com.fixmer.mared.gui2.navigation.MaredNavigation;
import com.fixmer.mared.gui2.navigation.MaredSpace;
import com.fixmer.mared.gui2.navigation.SpaceCameraState;
import com.fixmer.mared.gui2.navigation.SpaceId;
import com.fixmer.mared.technology.editor.WorkbenchPaint;
import com.fixmer.mared.technology.editor.WorkbenchPreferences;
import com.fixmer.mared.welcome.MaredWelcomeStorage;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import org.lwjgl.glfw.GLFW;

import java.util.List;

import static com.fixmer.mared.technology.editor.GenesisEditorVisuals.*;

public final class GenesisSpace implements MaredSpace {
    private static final Direction[] DIRECTIONS = Direction.values();
    private static final List<String> GUIDE = List.of("first", "keys", "workspace");
    private static final int TIPS = DIRECTIONS.length;
    private static final int EDITOR = TIPS + 1;
    private static final GenesisScene.Camera HOME = GenesisScene.Camera.home();

    private final MaredNavigation navigation;
    private WorkbenchLayout.Overview layout;
    private WorkbenchLayout.Rows rows;
    private record Viewport(int width,int height,GenesisScene.Camera camera,double time) {}
    private Viewport projected;
    private GenesisScene.Frame scene;
    private Direction pressed;
    private boolean guide, dragging, moved;
    private int focus = -1, first;
    private GenesisScene.Camera camera = HOME;
    private Rect reset = new Rect(0,0,0,0);
    private double time, dragX, dragY;
    private long lastRender;

    public GenesisSpace(MaredNavigation navigation) {
        this.navigation = navigation;
        WorkbenchPreferences.load();
    }

    @Override public SpaceId id() { return SpaceId.GENESIS; }
    @Override public String titleKey() { return "mared.space.genesis"; }
    @Override public int accentColor() { return accent(); }
    @Override public void onEnter(SpaceCameraState previous) {
        guide = !MaredWelcomeStorage.hasSeen();
        focus = -1;
        lastRender = 0;
    }
    @Override public void onExit() { dragging = false; pressed = null; lastRender = 0; }
    public void showGuide() { guide = true; }
    public void enterEditor() { open(SpaceId.STUDIO); }

    private void open(SpaceId destination) {
        if (navigation.open(destination)) MaredWelcomeStorage.markSeen();
    }

    @Override public void render(MaredRenderContext ctx) {
        var g = ctx.graphics();
        var font = ctx.font();
        layout = WorkbenchLayout.overview(ctx.width(), ctx.height(), guide);
        rows = WorkbenchLayout.rows(layout.navigation().inset(3), DIRECTIONS.length, first);
        first = rows.first();
        boolean overScene = layout.scene().contains(ctx.mouseX(), ctx.mouseY());
        long now = System.nanoTime();
        if (lastRender != 0 && !overScene && !dragging && !MaredSettings.isReducedMotion())
            time += Math.min(.05, (now - lastRender) / 1_000_000_000.0);
        lastRender = now;

        g.fill(0, 0, ctx.width(), ctx.height(), bg());
        var header = layout.heading();
        if (header.height() >= 13) {
            WorkbenchPaint.glyph(g, "genesis", header.x() + 2, header.y() + 3, accent());
            label(g, font, "Genesis", header.x() + 18, header.y() + 2, header.width() - 18, text());
        }
        if (header.height() >= 27) {
            String hint = tr(guide && layout.guide().height() == 0 ? "compact" : "choose");
            label(g, font, hint, header.x(), header.y() + 16, header.width(), dim());
        }

        Direction active = renderScene(ctx, overScene);
        WorkbenchPaint.fill(g, layout.navigation(), panel());
        WorkbenchPaint.outline(g, layout.navigation(), edge());
        for (int i = first; i < first + rows.count(); i++) {
            var direction = DIRECTIONS[i];
            Rect row = rows.at(i);
            WorkbenchPaint.row(g, font, row, MaredLang.get(direction.key()), icon(direction),
                    GenesisSceneRenderer.color(direction), active == direction,
                    row.contains(ctx.mouseX(), ctx.mouseY()), focus == i);
        }
        renderGuide(g, font);
        WorkbenchPaint.control(g, font, layout.tips(), tr(guide ? "hide" : "show"), Role.QUIET, true,
                layout.tips().contains(ctx.mouseX(), ctx.mouseY()), focus == TIPS);
        WorkbenchPaint.control(g, font, layout.editor(), tr("editor") + "  F4", Role.PRIMARY, true,
                layout.editor().contains(ctx.mouseX(), ctx.mouseY()), focus == EDITOR);
    }

    private Direction renderScene(MaredRenderContext ctx, boolean overScene) {
        Rect area = layout.scene();
        reset=new Rect(0,0,0,0);
        if (area.width() < 20 || area.height() < 20) {
            scene = null;
            return null;
        }
        var viewport = new Viewport(area.width(), area.height(), camera, time);
        if (scene == null || !viewport.equals(projected)) {
            scene = GenesisScene.frame(area.width(), area.height(), camera.yaw(), camera.pitch(), camera.zoom(), time);
            projected = viewport;
        }
        Direction active = overScene && !dragging ? directionAt(ctx.mouseX(), ctx.mouseY()) : null;
        if (active == null && !overScene) {
            if (focus >= first && focus < first + rows.count()) active = DIRECTIONS[focus];
            for (int i = first; i < first + rows.count(); i++)
                if (rows.at(i).contains(ctx.mouseX(), ctx.mouseY())) active = DIRECTIONS[i];
        }
        var g = ctx.graphics();
        g.enableScissor(area.x(), area.y(), area.right(), area.bottom());
        g.pose().pushPose();
        try {
            g.pose().translate(area.x(), area.y(), 0);
            GenesisSceneRenderer.render(g, ctx.font(), area.width(), area.height(), scene, active, overScene, LOGIC);
            g.flush();
        } finally {
            g.pose().popPose();
            g.disableScissor();
        }
        WorkbenchPaint.outline(g, area, edge());
        if(area.width()>=118&&area.height()>=65){
            if(!camera.equals(HOME)){
                int w=Math.min(area.width()/3,ctx.font().width(tr("reset"))+13);
                reset=new Rect(area.right()-w-7,area.y()+7,w,17);
                WorkbenchPaint.control(g,ctx.font(),reset,tr("reset"),Role.NORMAL,true,reset.contains(ctx.mouseX(),ctx.mouseY()),false);
            }else if(overScene&&active==null&&!dragging){
                label(g,ctx.font(),tr("drag"),area.x()+8,area.bottom()-17,area.width()-16,dim());
            }
        }
        return active;
    }

    private void renderGuide(GuiGraphics g, Font font) {
        Rect card = layout.guide();
        if (card.height() == 0) return;
        WorkbenchPaint.fill(g, card, panel());
        WorkbenchPaint.outline(g, card, edge());
        Rect inner = card.inset(7);
        label(g, font, tr("guide"), inner.x(), inner.y(), inner.width(), text());
        int y = inner.y() + font.lineHeight + 4;
        for (String key : GUIDE) for (String line : TextUtils.wrapLinesCached(font, tr(key), inner.width())) {
            if (y + font.lineHeight > inner.bottom()) return;
            label(g, font, line, inner.x(), y, inner.width(), dim());
            y += font.lineHeight + 1;
        }
    }

    private Direction directionAt(double x, double y) {
        if (scene == null || !layout.scene().contains(x, y)) return null;
        var hit = scene.pick(x - layout.scene().x(), y - layout.scene().y());
        return hit == null ? null : hit.direction();
    }

    private static void label(GuiGraphics g, Font font, String value, int x, int y, int width, int color) {
        g.drawString(font, TextUtils.ellipsize(font, value, Math.max(0, width)), x, y, color, false);
    }

    private static String icon(Direction direction) {
        return switch (direction) {
            case MODS -> "scripts";
            case DATAPACKS -> "functions";
            case MAPS -> "commands";
            case SERVERS -> "server";
            case SHADERS -> "shader_code";
            case MODPACKS -> "mods";
            case RESOURCEPACKS -> "textures";
        };
    }

    private static String tr(String key) { return MaredLang.get("mared.genesis.home." + key); }

    private void activate(int target) {
        if (target == TIPS) {
            guide = !guide;
            if (!guide) MaredWelcomeStorage.markSeen();
        } else if (target == EDITOR) {
            open(SpaceId.STUDIO);
        } else {
            openDirection(DIRECTIONS[target]);
        }
    }

    private void openDirection(Direction direction) {
        open(direction == Direction.MAPS ? SpaceId.WORLD : SpaceId.forDirection145(direction));
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (button != 0 || layout == null) return false;
        for (int i = first; i < first + rows.count(); i++) if (rows.at(i).contains(x, y)) {
            activate(i);
            return true;
        }
        if (layout.tips().contains(x, y)) { activate(TIPS); return true; }
        if (layout.editor().contains(x, y)) { activate(EDITOR); return true; }
        if (reset.contains(x,y)) { camera=HOME;return true; }
        if (!layout.scene().contains(x, y)) return false;
        pressed = directionAt(x, y);
        dragging = true;
        moved = false;
        dragX=dragY=0;
        focus = -1;
        return true;
    }

    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (button != 0 || !dragging) return false;
        if(!moved){
            dragX+=dx;dragY+=dy;
            if(dragX*dragX+dragY*dragY<9)return true;
            moved=true;
            dx=dragX;dy=dragY;
        }
        camera=camera.drag(dx,dy);
        return true;
    }

    @Override public boolean mouseReleased(double x, double y, int button) {
        if (button != 0 || !dragging) return false;
        dragging = false;
        if (!moved && pressed != null && pressed == directionAt(x, y)) openDirection(pressed);
        pressed = null;
        return true;
    }

    @Override public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (layout == null) return false;
        if (layout.navigation().contains(x, y)) {
            first = Math.clamp(first - (int) Math.signum(dy), 0, DIRECTIONS.length - rows.count());
            focus = -1;
            return true;
        }
        if (!layout.scene().contains(x, y)) return false;
        camera=camera.zoomBy(dy);
        return true;
    }

    @Override public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_F4) { activate(EDITOR); return true; }
        if (key == GLFW.GLFW_KEY_HOME) { camera=HOME;return true; }
        if (key == GLFW.GLFW_KEY_TAB || key == GLFW.GLFW_KEY_UP || key == GLFW.GLFW_KEY_DOWN) {
            boolean reverse = key == GLFW.GLFW_KEY_UP || key == GLFW.GLFW_KEY_TAB && (mods & GLFW.GLFW_MOD_SHIFT) != 0;
            focus = focus < 0 ? (reverse ? EDITOR : 0) : Math.floorMod(focus + (reverse ? -1 : 1), EDITOR + 1);
            if (rows != null && focus < TIPS) first = rows.reveal(focus);
            return true;
        }
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER || key == GLFW.GLFW_KEY_SPACE) {
            activate(focus < 0 ? EDITOR : focus);
            return true;
        }
        return false;
    }
}

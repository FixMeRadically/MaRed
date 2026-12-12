package com.fixmer.mared.gui2.genesis.render;

import com.fixmer.genesis.technology.creation.CreationCatalog145.Direction;
import com.fixmer.genesis.technology.editor.GenesisScene;
import com.fixmer.genesis.technology.editor.GenesisScene.Body;
import com.fixmer.genesis.technology.editor.GenesisScene.Point;
import com.fixmer.genesis.technology.editor.WorkbenchTheme;
import com.fixmer.mared.MaredLang;
import com.fixmer.mared.gui2.framework.render.TextUtils;
import com.fixmer.mared.gui2.genesis.node.GenesisNodeData.NodeType;
import com.fixmer.mared.gui2.genesis.node.NodeRegistry;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

import java.util.List;

/** Minecraft paint adapter for the portable Genesis orbital model. */
public final class GenesisSceneRenderer {
    private static final int SKY = 0xff100f20;
    private static final int GRID = 0xff27243e;
    private static final int TITLE = 0xffe9e3f5;
    private static final int WHITE_CORE = 0xfffbfcff;

    private GenesisSceneRenderer() {}

    public static int color(Direction direction) {
        return NodeRegistry.color152(NodeType.valueOf(direction.name()), direction.color);
    }

    /** The caller keeps the viewport scissor active through the scene's depth pass. */
    public static void render(GuiGraphics g, Font font, int width, int height,
                              GenesisScene.Frame frame, Direction active, boolean onScene, int accent) {
        g.fillGradient(0, 0, width, height, 0xff171527, 0xff090813);
        for (int x = 15; x < width; x += 25)
            for (int y = 15; y < height; y += 25) g.fill(x, y, x + 1, y + 1, GRID);
        corner(g, 8, 8, 1, 1);
        corner(g, width - 8, 8, -1, 1);
        corner(g, 8, height - 8, 1, -1);
        corner(g, width - 8, height - 8, -1, -1);
        g.flush();

        var buffer = g.bufferSource();
        VertexConsumer out = buffer.getBuffer(GenesisRenderTypes.GLOW);
        Matrix4f pose = g.pose().last().pose();
        Body core = null, current = null;
        for (Body body : frame.bodies()) {
            if (body.direction() == null) core = body;
            else if (body.direction() == active) current = body;
        }
        if (core != null) {
            int halo = WorkbenchTheme.blend(accent, 0xffb9b7e4, .50f);
            glow(out, pose, core.center(), Math.min(width, height) * .52f, halo, .17f);
            glow(out, pose, core.center(), core.radius() * 1.95f, WHITE_CORE, .13f);
        }
        for (Body body : frame.bodies()) {
            boolean central = body.direction() == null;
            glow(out, pose, body.center(), body.radius() * (central ? 1.85f : 1.55f),
                    central ? WHITE_CORE : color(body.direction()), body == current ? .35f : central ? .12f : .17f);
        }
        buffer.endBatch(GenesisRenderTypes.GLOW);

        clearSceneDepth();
        try {
            out = buffer.getBuffer(GenesisRenderTypes.SOLIDS);
            for (Body body : frame.bodies()) drawBody(out, pose, body, tint(body), body == current);
            buffer.endBatch(GenesisRenderTypes.SOLIDS);

            out = buffer.getBuffer(GenesisRenderTypes.LINES);
            drawTracks(out, pose, frame, active, current);
            for (Body body : frame.bodies()) drawEdges(out, pose, body, tint(body), body == current);
            buffer.endBatch(GenesisRenderTypes.LINES);
        } finally {
            clearSceneDepth();
        }
        if (current != null) {
            int tint = WorkbenchTheme.readable(color(current.direction()), SKY, 3);
            if (!onScene || frame.pick(current.center().x(), current.center().y()) == current) bracket(g, current, tint);
            if (onScene) caption(g, font, width, height, current, tint);
        }
    }

    static void clearSceneDepth() {
        RenderSystem.depthMask(true);
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
    }

    private static int tint(Body body) { return body.direction() == null ? WHITE_CORE : color(body.direction()); }

    private static void drawTracks(VertexConsumer out, Matrix4f pose, GenesisScene.Frame frame,
                                   Direction active, Body current) {
        for (int i = 0; i < frame.orbits().size(); i++) {
            boolean selected = current != null && current.orbit() == i;
            track(out, pose, frame.orbits().get(i), selected ? color(active) : 0xff8780a9,
                    selected ? .64f : .34f, false);
        }
        track(out, pose, frame.coreRing(), 0xffb5a0e6, .55f, true);
    }

    private static void corner(GuiGraphics g, int x, int y, int dx, int dy) {
        int endX = x + dx * 9, endY = y + dy * 9;
        g.fill(Math.min(x, endX), y, Math.max(x, endX) + 1, y + 1, GRID);
        g.fill(x, Math.min(y, endY), x + 1, Math.max(y, endY) + 1, GRID);
    }

    private static void track(VertexConsumer out, Matrix4f pose, List<Point> points,
                              int color, float alpha, boolean broken) {
        for (int i = 0; i < points.size(); i++) {
            if (broken && i % 7 >= 4) continue;
            Point a = points.get(i), b = points.get((i + 1) % points.size());
            line(out, pose, a, b, broken ? 1f : .7f, color, a.depth() > 0 ? alpha * .62f : alpha, 0);
        }
    }

    private static void drawBody(VertexConsumer out, Matrix4f pose, Body body, int tint, boolean active) {
        boolean core = body.direction() == null;
        for (var face : body.faces()) {
            int dark=core?0xff9297a1:WorkbenchTheme.blend(SKY,tint,switch(face.material()){
                case BODY->.40f;case TRIM->.20f;case LIGHT->.73f;
            });
            int bright=core?WHITE_CORE:WorkbenchTheme.blend(tint,TITLE,switch(face.material()){
                case BODY->.27f;case TRIM->.03f;case LIGHT->.66f;
            });
            float light=Math.clamp(.18f+face.light()*.76f+(active?.06f:0),0,1);
            int material=WorkbenchTheme.blend(dark,bright,light);
            var polygon = face.corners();
            for (int i = 1; i + 1 < polygon.size(); i++) {
                vertex(out, pose, polygon.getFirst(), material);
                vertex(out, pose, polygon.get(i), material);
                vertex(out, pose, polygon.get(i + 1), material);
            }
        }
    }

    private static void drawEdges(VertexConsumer out, Matrix4f pose, Body body, int tint, boolean active) {
        boolean core = body.direction() == null;
        int edge = WorkbenchTheme.blend(tint, TITLE, core || active ? .66f : .33f);
        for (var face : body.faces()) {
            var polygon = face.corners();
            for (int i = 0; i < polygon.size(); i++)
                line(out, pose, polygon.get(i), polygon.get((i + 1) % polygon.size()),
                        core ? 1.25f : .83f, edge, core ? .76f : .59f, .025f);
        }
    }

    private static void bracket(GuiGraphics g, Body body, int tint) {
        int x = Math.round(body.center().x()), y = Math.round(body.center().y());
        int r = Math.max(11, Math.round(body.radius() * 1.12f) + 6);
        for (int dx : new int[] {-1, 1}) for (int dy : new int[] {-1, 1}) {
            int a = x + dx * r, b = y + dy * r;
            int h = a - dx * 6, v = b - dy * 6;
            g.fill(Math.min(a, h), b, Math.max(a, h) + 1, b + 1, tint);
            g.fill(a, Math.min(b, v), a + 1, Math.max(b, v) + 1, tint);
        }
    }

    private static void caption(GuiGraphics g, Font font, int width, int height, Body body, int tint) {
        int h = font.lineHeight + 9;
        if (width < 62 || height < h + 8) return;
        String label = TextUtils.ellipsize(font, MaredLang.get(body.direction().key()), width - 42);
        int w = font.width(label) + 16;
        int x = Math.clamp((int) body.center().x() - w / 2, 4, width - w - 4);
        int y = (int) (body.center().y() + body.radius() + 11);
        if (y + h > height - 4) y = (int) (body.center().y() - body.radius() - h - 11);
        y = Math.clamp(y, 4, height - h - 4);
        g.fill(x, y, x + w, y + h, 0xff18162a);
        g.renderOutline(x, y, w, h, tint);
        g.drawString(font, label, x + 8, y + 4, TITLE, false);
    }

    private static void glow(VertexConsumer out, Matrix4f pose, Point center, float radius, int color, float a) {
        GenesisDraw.glowCircle(out, pose, center.x(), center.y(), radius,
                channel(color >> 16), channel(color >> 8), channel(color), a);
    }

    private static void line(VertexConsumer out, Matrix4f pose, Point a, Point b, float thickness,
                             int color, float alpha, float bias) {
        float dx = b.x() - a.x(), dy = b.y() - a.y();
        float length = (float) Math.hypot(dx, dy);
        if (length < .001f) return;
        float nx = -dy * thickness / (2 * length), ny = dx * thickness / (2 * length);
        float az = z(a) + bias, bz = z(b) + bias;
        vertex(out, pose, a.x() + nx, a.y() + ny, az, color, alpha);
        vertex(out, pose, a.x() - nx, a.y() - ny, az, color, alpha);
        vertex(out, pose, b.x() - nx, b.y() - ny, bz, color, alpha);
        vertex(out, pose, a.x() + nx, a.y() + ny, az, color, alpha);
        vertex(out, pose, b.x() - nx, b.y() - ny, bz, color, alpha);
        vertex(out, pose, b.x() + nx, b.y() + ny, bz, color, alpha);
    }

    // GUI coordinates are orthographic. Reciprocal distance gives the same interpolation as 3D depth.
    private static float z(Point point) { return 40 * point.perspective(); }

    private static void vertex(VertexConsumer out, Matrix4f pose, Point p, int color) {
        vertex(out, pose, p.x(), p.y(), z(p), color, 1f);
    }

    private static void vertex(VertexConsumer out, Matrix4f pose, float x, float y, float z, int color, float alpha) {
        out.addVertex(pose, x, y, z).setColor(channel(color >> 16), channel(color >> 8), channel(color), alpha);
    }

    private static float channel(int value) { return (value & 255) / 255f; }
}

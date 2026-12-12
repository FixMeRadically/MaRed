package com.fixmer.mared.gui2.genesis.render;

import com.fixmer.genesis.technology.editor.WorkbenchTheme;
import com.fixmer.genesis.technology.world.WorldTerrain;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.GuiGraphics;
import org.joml.Matrix4f;
import java.util.function.IntUnaryOperator;

public final class WorldTerrainRenderer {
    private WorldTerrainRenderer() {}

    public static void render(GuiGraphics graphics, WorldTerrain.Frame frame, IntUnaryOperator colors,
                              int selected, int accent, int background) {
        graphics.flush();
        GenesisSceneRenderer.clearSceneDepth();
        try {
            var matrix = graphics.pose().last().pose();
            var buffer = graphics.bufferSource();
            var out = buffer.getBuffer(GenesisRenderTypes.SOLIDS);
            for (WorldTerrain.Face face : frame.faces()) {
                int color = colors.applyAsInt(face.cell());
                if (face.cell() == selected) color = WorkbenchTheme.blend(accent, 0xfff8f6ff, .67f);
                color = WorkbenchTheme.blend(background, color, face.light());
                vertex(out, matrix, face.a(), color);
                vertex(out, matrix, face.b(), color);
                vertex(out, matrix, face.c(), color);
                vertex(out, matrix, face.a(), color);
                vertex(out, matrix, face.c(), color);
                vertex(out, matrix, face.d(), color);
            }
            buffer.endBatch(GenesisRenderTypes.SOLIDS);
        } finally {
            GenesisSceneRenderer.clearSceneDepth();
        }
    }

    public static int elevationColor(float fraction) {
        return WorkbenchTheme.blend(0xff4663a5, 0xfff2d394, fraction);
    }

    private static void vertex(VertexConsumer out, Matrix4f matrix, WorldTerrain.Point point, int color) {
        out.addVertex(matrix, point.x(), point.y(), point.depth()).setColor(color);
    }
}

package com.fixmer.mared.gui2.genesis.render;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;

public final class GenesisRenderTypes {
    private GenesisRenderTypes() {}

    public static final RenderType GLOW = triangles("genesis_glow", false, false);
    public static final RenderType SOLIDS = triangles("genesis_solids", true, true);
    public static final RenderType LINES = triangles("genesis_lines", true, false);

    private static RenderType triangles(String name, boolean depthTest, boolean opaque) {
        return RenderType.create(name, DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.TRIANGLES,
                8192, false, false, RenderType.CompositeState.builder()
                        .setShaderState(new RenderStateShard.ShaderStateShard(GameRenderer::getPositionColorShader))
                        .setTransparencyState(opaque ? RenderStateShard.NO_TRANSPARENCY : RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                        .setDepthTestState(depthTest ? RenderStateShard.LEQUAL_DEPTH_TEST : RenderStateShard.NO_DEPTH_TEST)
                        .setCullState(RenderStateShard.NO_CULL)
                        .setWriteMaskState(opaque ? RenderStateShard.COLOR_DEPTH_WRITE : RenderStateShard.COLOR_WRITE)
                        .createCompositeState(false));
    }
}

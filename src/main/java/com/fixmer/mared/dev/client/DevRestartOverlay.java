package com.fixmer.mared.dev.client;

import com.fixmer.mared.MaredLang;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Overlay;
import net.minecraft.network.chat.Component;

/** Does not replace/close the editor or change the world during checkpointing. Render thread only. */
public final class DevRestartOverlay extends Overlay {
    private static DevRestartOverlay active;
    private final com.fixmer.genesis.supervisor.RestartSurface surface=DevRestartTransition.begin();
    private final long begin=System.nanoTime();
    private String phase;
    private DevRestartOverlay(String phase){this.phase=phase;}
    static void show(String phase){
        Minecraft mc=Minecraft.getInstance();
        if(mc==null)return;
        mc.execute(()->{
            if(mc.getOverlay() instanceof DevRestartOverlay overlay){overlay.phase=phase;return;}
            if(mc.getOverlay()==null){active=new DevRestartOverlay(phase);mc.setOverlay(active);}
        });
    }
    static void clear(){
        Minecraft mc=Minecraft.getInstance();if(mc==null)return;
        mc.execute(()->{if(active!=null&&mc.getOverlay()==active)mc.setOverlay(null);active=null;DevRestartTransition.clear();});
    }
    public static boolean cancelFromKey95(long window,int key,int action){
        Minecraft mc=Minecraft.getInstance();
        if(active==null||mc.getOverlay()!=active||window!=mc.getWindow().getWindow()||key!=256||action!=1)return false;
        return DevRestartService.cancelBeforeExit95();
    }
    @Override public void render(GuiGraphics g,int mouseX,int mouseY,float partialTick){
        Minecraft mc=Minecraft.getInstance();int w=mc.getWindow().getGuiScaledWidth(),h=mc.getWindow().getGuiScaledHeight();
        float seconds=surface==null?(System.nanoTime()-begin)/1_000_000_000f:surface.seconds();
        var receipt=DevIntegratedRestart90.pending95();
        var hint=receipt==null||!receipt.gate().exiting()
                ?Component.literal(MaredLang.get("mared.restart95.cancel_hint")):Component.empty();
        GenesisRestartPainter110.render(g,mc.font,w,h,Component.translatable("mared.return108.title"),
                Component.literal(MaredLang.get(phase)),hint,seconds);
    }
    @Override public boolean isPauseScreen(){return false;}
}

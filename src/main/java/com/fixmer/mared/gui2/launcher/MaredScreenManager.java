package com.fixmer.mared.gui2.launcher;

import com.fixmer.mared.gui2.navigation.SpaceId;
import com.fixmer.mared.gui2.shell.MaredShellScreen;
import com.fixmer.mared.gui2.runtime.RuntimeProvider;
import com.fixmer.mared.gui2.spaces.WorldSpace;
import com.fixmer.mared.technology.world.WorldPreviewLauncher;
import com.fixmer.mared.gui2.studio.MaredStudioScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/** Shared entry points into Genesis and other MaRed screens. */
public final class MaredScreenManager {
    private MaredScreenManager() {}

    public static void openShell() { openGenesis(); }
    public static void openWelcome() { openGenesis(); }
    public static void openGenesis() { openGenesis(false); }

    public static void openGenesis(boolean guide) {
        var client = Minecraft.getInstance();
        if (client.screen instanceof MaredShellScreen shell) shell.openGenesis(guide);
        else {
            var shell = new MaredShellScreen(client.screen);
            shell.openGenesis(guide);
            client.setScreen(shell);
        }
    }

    public static void openStudio() {
        var client = Minecraft.getInstance();
        if (client.screen instanceof MaredShellScreen shell) shell.openEditor();
        else client.setScreen(new MaredShellScreen(client.screen).setInitialSpace(SpaceId.STUDIO));
    }

    public static void openLegacyStudio() { Minecraft.getInstance().setScreen(new MaredStudioScreen()); }
    public static void openWorldPreview(WorldPreviewLauncher.Job job) {
        var client = Minecraft.getInstance();
        if (!(client.screen instanceof MaredShellScreen)) {
            client.setScreen(new MaredShellScreen(client.screen).setInitialSpace(SpaceId.WORLD));
        }
        var runtime = RuntimeProvider.get();
        runtime.navigation().open(SpaceId.WORLD);
        if (runtime.navigation().current() instanceof WorldSpace world) world.showPreview(job);
    }

    public static void open(Screen next) {
        var client = Minecraft.getInstance();
        if (next == client.screen) return;
        if (next != null && client.screen instanceof MaredShellScreen shell) shell.suspendForSettings();
        client.setScreen(next);
    }
}

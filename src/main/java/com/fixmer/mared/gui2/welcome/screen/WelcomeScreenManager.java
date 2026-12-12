package com.fixmer.mared.gui2.welcome.screen;

import com.fixmer.mared.gui2.launcher.MaredScreenManager;

/** Compatibility entry points for the overview and its guide. */
public final class WelcomeScreenManager {
    private WelcomeScreenManager() {}
    public static void open() { MaredScreenManager.openWelcome(); }
    public static void openGenesis() { MaredScreenManager.openGenesis(); }
    public static void openOnboarding() { MaredScreenManager.openGenesis(true); }
    public static void resetAndReplay() {
        com.fixmer.mared.welcome.MaredWelcomeStorage.reset();
        openOnboarding();
    }
}

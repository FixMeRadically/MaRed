package com.fixmer.mared.handbook.providers;

import com.fixmer.mared.MaredLang;
import com.fixmer.mared.handbook.MaredHandbookData;

/** Compatibility provider for the keybinds handbook category. */
public final class MaredKeybindsHandbookData implements MaredHandbookData {
    @Override public String id() { return "keybinds"; }

    @Override public String displayName() { return MaredLang.get("mared.handbook.keybinds"); }
}

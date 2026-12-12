package com.fixmer.mared.handbook.providers;

import com.fixmer.mared.MaredLang;
import com.fixmer.mared.handbook.MaredHandbookData;

/** Compatibility provider for the variables handbook category. */
public final class MaredVariablesHandbookData implements MaredHandbookData {
    @Override public String id() { return "variables"; }

    @Override public String displayName() { return MaredLang.get("mared.handbook.variables"); }
}

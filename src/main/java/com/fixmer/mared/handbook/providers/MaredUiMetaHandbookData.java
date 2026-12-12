package com.fixmer.mared.handbook.providers;

import com.fixmer.mared.MaredLang;
import com.fixmer.mared.handbook.MaredHandbookData;

/** Compatibility provider for the ui_meta handbook category. */
public final class MaredUiMetaHandbookData implements MaredHandbookData {
    @Override public String id() { return "ui_meta"; }

    @Override public String displayName() { return MaredLang.get("mared.handbook.ui_meta"); }
}

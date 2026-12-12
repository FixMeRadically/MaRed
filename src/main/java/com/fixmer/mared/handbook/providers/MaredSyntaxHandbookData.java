package com.fixmer.mared.handbook.providers;

import com.fixmer.mared.MaredLang;
import com.fixmer.mared.handbook.MaredHandbookData;

/** Compatibility provider for the syntax handbook category. */
public final class MaredSyntaxHandbookData implements MaredHandbookData {
    @Override public String id() { return "syntax"; }

    @Override public String displayName() { return MaredLang.get("mared.handbook.syntax"); }
}

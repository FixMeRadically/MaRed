package com.fixmer.mared.handbook.providers;

import com.fixmer.mared.MaredLang;
import com.fixmer.mared.handbook.MaredHandbookData;

/** Compatibility provider for the events handbook category. */
public final class MaredEventsHandbookData implements MaredHandbookData {
    @Override public String id() { return "events"; }

    @Override public String displayName() { return MaredLang.get("mared.handbook.events"); }
}

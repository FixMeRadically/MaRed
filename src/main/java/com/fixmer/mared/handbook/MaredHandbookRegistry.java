package com.fixmer.mared.handbook;

import com.fixmer.mared.commands.handbook.MaredCommandsHandbookData;
import com.fixmer.mared.handbook.providers.MaredEventsHandbookData;
import com.fixmer.mared.handbook.providers.MaredKeybindsHandbookData;
import com.fixmer.mared.handbook.providers.MaredSyntaxHandbookData;
import com.fixmer.mared.handbook.providers.MaredUiMetaHandbookData;
import com.fixmer.mared.handbook.providers.MaredVariablesHandbookData;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Registry for built-in and extension handbook providers, in registration order. */
public final class MaredHandbookRegistry {
    private static final Map<String, MaredHandbookData> providers = new LinkedHashMap<>();
    private static boolean bootstrapped;

    private MaredHandbookRegistry() {}

    public static synchronized void bootstrap() {
        if (bootstrapped) return;
        var defaults = List.of(new MaredCommandsHandbookData(), new MaredSyntaxHandbookData(),
            new MaredVariablesHandbookData(), new MaredEventsHandbookData(),
            new MaredKeybindsHandbookData(), new MaredUiMetaHandbookData());
        for (var provider : defaults) providers.putIfAbsent(provider.id(), provider);
        bootstrapped = true;
    }

    public static void register(MaredHandbookData provider) {
        if (provider == null) return;
        String id = provider.id();
        if (id == null) return;
        synchronized (MaredHandbookRegistry.class) {
            providers.put(id, provider);
        }
    }

    public static synchronized void reset() {
        providers.clear();
        bootstrapped = false;
    }

    public static synchronized MaredHandbookData get(String id) {
        bootstrap();
        return providers.get(id);
    }

    public static synchronized List<MaredHandbookData> all() {
        bootstrap();
        return new ArrayList<>(providers.values());
    }

    public static synchronized List<String> ids() {
        bootstrap();
        return new ArrayList<>(providers.keySet());
    }

    public static MaredHandbookData commands() { return get("commands"); }

    public static synchronized Map<String, MaredHandbookData> raw() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(providers));
    }
}

package com.fixmer.mared.gui2.framework.overlay;

import com.fixmer.mared.MaredLang;
import java.nio.file.Path;
import java.util.function.Consumer;

/** Project folder selection uses the same Explorer as the server and artifact pickers. */
public final class DirectoryPickerOverlay extends FileBrowserOverlay {
    public DirectoryPickerOverlay(OverlayManager overlays, Consumer<Path> selected, int accent) {
        this(overlays,selected,accent,null);
    }

    public DirectoryPickerOverlay(OverlayManager overlays, Consumer<Path> selected, int accent, Path initial) {
        super(overlays, MaredLang.get("mared.files.picker.title"), Selection.FOLDER, initial, selected, accent, true);
    }
}

package com.fixmer.mared.handbook;

import java.util.List;

/** A named collection of handbook sections and entries. */
public interface MaredHandbookData {
    String id();
    String displayName();

    default List<MaredHandbookSection> sections() {
        return List.of();
    }

    default List<MaredHandbookEntry> allEntries() {
        return sections().stream().flatMap(section -> section.entries().stream()).toList();
    }

    default MaredHandbookEntry findById(String id) {
        if (id == null) return null;
        for (var section : sections()) {
            for (var entry : section.entries()) {
                if (id.equals(entry.id)) return entry;
            }
        }
        return null;
    }
}

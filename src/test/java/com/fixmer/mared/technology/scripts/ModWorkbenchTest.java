package com.fixmer.mared.technology.scripts;

import com.fixmer.genesis.technology.creation.CreationCatalog145;
import com.fixmer.genesis.technology.creation.ModSectionTemplates;
import com.fixmer.genesis.technology.scripts.SourceProjects;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ModWorkbenchTest {
    @Test void templatesLandInEachSpecializedModSection() {
        var direction = CreationCatalog145.Direction.MODS;
        for (String section : new String[]{"blocks", "entities", "models", "animations", "configs", "resources"}) {
            var kinds = ModSectionTemplates.forSection(section);
            assertFalse(kinds.isEmpty());
            for (var kind : kinds) {
                var bundle = ModSectionTemplates.create(kind, "fixture:sample");
                assertTrue(CreationCatalog145.section(direction, section).accepts(bundle.mainFile()), bundle.mainFile());
                assertTrue(bundle.files().containsKey(bundle.mainFile()));
                bundle.files().forEach((path, source) -> {
                    if (path.endsWith(".json")) assertTrue(ProjectAssetPreview.parseJson(source).isJsonObject(), path);
                });
            }
        }
        assertThrows(IllegalArgumentException.class,
                () -> ModSectionTemplates.create(ModSectionTemplates.Kind.BLOCK, "fixture:../escape"));
        assertThrows(IllegalArgumentException.class, () -> ProjectAssetPreview.parseJson("{unquoted:1}"));
        assertThrows(IllegalArgumentException.class, () -> ProjectAssetPreview.parseJson("{} {}"));
    }

    @Test void conflictingTemplatePreservesExistingFilesAndDoesNotWriteTheOthers(@TempDir java.nio.file.Path temp)
            throws Exception {
        var storage = new SourceProjects(temp);
        var project = storage.createEmpty("Preview Example");
        storage.createFile(project.id(), "src/Z.java", "existing");
        assertThrows(IOException.class, () -> storage.createTemplateFiles(project.id(),
                Map.of("src/A.java", "new", "src/Z.java", "changed")));
        assertEquals("existing", storage.read(project.id(), "src/Z.java"));
        assertFalse(storage.files(project.id()).contains("src/A.java"));
    }
}

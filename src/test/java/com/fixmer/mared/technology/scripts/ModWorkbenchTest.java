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
        for (String section : new String[]{"scripts", "items", "data", "blocks", "entities", "models", "animations", "configs", "resources"}) {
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

    @Test void projectIdentityUsesModTablesAndIgnoresDependencyIds() throws Exception {
        var toml = "src/main/resources/META-INF/neoforge.mods.toml";
        var files = Map.of("gradle.properties", "mod_id=stale\n", toml, """
                [[mods]]
                modId = "fixture"
                [[dependencies.fixture]]
                modId="minecraft"
                [[mods]]
                modId='second'
                """);
        assertEquals(java.util.Set.of("fixture", "second"), ModProjectAudit.namespaces(files.keySet(), files::get));
        var mdk = com.fixmer.genesis.technology.scripts.NeoForgeProjectTemplate.files("winter");
        assertEquals(java.util.Set.of("winter"), ModProjectAudit.namespaces(mdk.keySet(), mdk::get));
    }

    @Test void inspectGeneratedTreeAndNavigateBrokenReferences() throws Exception {
        var files = new java.util.TreeMap<String,String>();
        files.put("gradle.properties", "mod_id=fixture\n");
        for (var kind : ModSectionTemplates.Kind.values()) {
            var bundle = ModSectionTemplates.create(kind, "fixture:" + kind.name().toLowerCase(java.util.Locale.ROOT));
            files.putAll(bundle.files());
        }
        var report = ModProjectAudit.inspect(files.keySet(), files::get);
        assertFalse(report.partial());
        assertEquals(java.util.List.of(), report.issues());
        files.remove("src/main/resources/assets/fixture/models/block/block.json");
        files.put("src/main/resources/assets/fixture/lang/en_us.json", "[}");
        files.put("gradle.properties", "mod_id=another\n");
        var issues = ModProjectAudit.inspect(files.keySet(), files::get).issues();
        assertTrue(issues.stream().anyMatch(i -> i.path().endsWith("blockstates/block.json") && i.reason().equals("missing")));
        assertTrue(issues.stream().anyMatch(i -> i.path().endsWith("en_us.json") && i.reason().equals("syntax")));
        assertTrue(issues.stream().anyMatch(i -> i.reason().equals("namespace")));
    }

    @Test void materialRecipesShareTheRegisteredIds() throws Exception {
        var kit = ModSectionTemplates.create(ModSectionTemplates.Kind.MATERIAL, "fixture:tin");
        String base = "src/main/resources/data/fixture/recipe/tin_";
        assertEquals(11, kit.files().size());
        String id = ModProjectAudit.resourceId(kit.mainFile(), kit.files().get(kit.mainFile()));
        assertEquals("fixture:tin_ingot", id);
        var links = ModProjectAudit.related(kit.mainFile(), id, kit.files().keySet(), kit.files()::get);
        assertTrue(links.contains(base + "pack.json"));
        assertTrue(links.contains(base + "unpack.json"));
        assertTrue(links.contains("src/main/resources/assets/fixture/models/item/tin_ingot.json"));
        assertFalse(links.contains(kit.mainFile()));
        var unpack = ProjectAssetPreview.parseJson(kit.files().get(base + "unpack.json")).getAsJsonObject();
        assertEquals("fixture:tin_ingot", unpack.getAsJsonObject("result").get("id").getAsString());
        assertEquals(9, unpack.getAsJsonObject("result").get("count").getAsInt());
        assertTrue(kit.files().get(base + "pack.json").contains("fixture:tin_block"));
        assertTrue(kit.files().get(base + "smelt.json").contains("fixture:tin_ingot"));
    }

    @Test void customValuesAreValidatedAndUsed() {
        var recipe = ModSectionTemplates.create(ModSectionTemplates.Kind.SMELTING, "fixture:melt",
                java.util.List.of("fixture:ore", "fixture:bar"));
        String json = recipe.files().get(recipe.mainFile());
        assertTrue(json.contains("fixture:ore") && json.contains("fixture:bar"));
        assertThrows(IllegalArgumentException.class, () -> ModSectionTemplates.create(
                ModSectionTemplates.Kind.BLOCK, "fixture:stone", java.util.List.of("mod:../evil")));
        for (var kind : java.util.List.of(ModSectionTemplates.Kind.BLOCK, ModSectionTemplates.Kind.ENTITY,
                ModSectionTemplates.Kind.CONFIG, ModSectionTemplates.Kind.FOOD, ModSectionTemplates.Kind.COMMAND)) {
            var bundle = ModSectionTemplates.create(kind, "fixture:entry");
            assertTrue(bundle.files().get(bundle.mainFile()).contains("@net.neoforged.fml.common.Mod(\"fixture\")"));
        }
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

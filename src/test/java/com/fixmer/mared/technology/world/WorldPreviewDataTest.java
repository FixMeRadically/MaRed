package com.fixmer.mared.technology.world;

import com.fixmer.genesis.technology.world.WorldSurvey;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class WorldPreviewDataTest {
    @Test void parsesDefaultsAndCoordinatesWithoutChangingTheSeed() {
        var defaults = WorldPreviewLauncher.Target.parse("-9223372036854775808");
        assertEquals(Long.MIN_VALUE, defaults.seed());
        assertNull(defaults.x());
        assertEquals("minecraft:normal", defaults.preset());
        assertEquals("minecraft:overworld", defaults.dimension());
        var custom = WorldPreviewLauncher.Target.parse("42 -64 96 fixture:islands fixture:sky");
        assertEquals(-64, custom.x());
        assertEquals(96, custom.z());
        assertEquals("fixture:islands", custom.preset());
        assertEquals("fixture:sky", custom.dimension());
        assertThrows(IllegalArgumentException.class, () -> WorldPreviewLauncher.Target.parse("42 -64"));
        assertThrows(IllegalArgumentException.class, () -> WorldPreviewLauncher.Target.parse("42 30000000 0"));
        assertThrows(IllegalArgumentException.class, () -> WorldPreviewLauncher.Target.parse("42 0 0 not_an_id"));
    }

    @Test void transportsNewModResourcesWithoutResolvingThemInTheCurrentClient(@TempDir Path temp) throws Exception {
        var target = WorldPreviewLauncher.Target.parse("19 100 -205 fixture:islands fixture:sky");
        var request = new WorldPreviewData.Request("fixture", "d".repeat(64), target);
        var region = WorldSurvey.Region.centered(target.dimension(), target.x(), target.z());
        var cells = new ArrayList<WorldSurvey.Surface>(Collections.nCopies(WorldSurvey.TOTAL, null));
        cells.set(0, new WorldSurvey.Surface(region.x(0), 43, region.z(0), "fixture:brick", "fixture:sky", 0xffc99177));
        var footprint = new WorldStructureSurvey.Footprint("fixture:house", region.x(0), region.z(0),
                region.x(0) + 10, region.z(0) + 10);
        var report = new WorldPreviewData.Report(request, target.seed(), region, cells, List.of(footprint));
        var file = temp.resolve("preview.json");
        WorldPreviewData.write(file, report);
        var loaded = WorldPreviewData.read(file, 64 * 1024, WorldPreviewData.Report.class);
        var snapshot = loaded.snapshot();
        assertEquals(report.request(), loaded.request());
        assertEquals("fixture:sky", snapshot.region().dimension());
        assertEquals("fixture:brick", snapshot.at(0).block());
        assertNull(snapshot.at(1));
        assertEquals(43, snapshot.summary().minY());
        assertEquals(1, snapshot.summary().surfaces());
        assertTrue(loaded.structures().getFirst().contains(region.x(0), region.z(0)));
        assertThrows(java.io.IOException.class, () -> WorldPreviewData.read(file, 2, WorldPreviewData.Report.class));
    }
}

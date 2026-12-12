package com.fixmer.mared;

import com.fixmer.genesis.technology.world.WorldSurvey;
import com.fixmer.genesis.technology.world.WorldTerrain;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static com.fixmer.genesis.technology.world.WorldSurvey.SIDE;
import static com.fixmer.genesis.technology.world.WorldSurvey.TOTAL;
import static org.junit.jupiter.api.Assertions.*;

class WorldSurveyTest {
    @Test void boundedScanKeepsUnavailableChunksAndEmptyColumnsOutOfSurfaceStatistics() {
        var region = WorldSurvey.Region.centered("ma:test", -1, -3);
        assertEquals(-2, region.x(SIDE / 2));
        assertEquals(-4, region.z(TOTAL / 2));
        assertEquals(-34, region.x(0));
        assertEquals(-36, region.z(0));
        assertEquals(28, region.x(TOTAL - 1));
        assertEquals(26, region.z(TOTAL - 1));
        var scan = new WorldSurvey.Scan(region);
        List<String> reads = new ArrayList<>();
        WorldSurvey.Reader reader = (x, z) -> {
            reads.add(x + " " + z);
            if (z != region.startZ()) return null;
            return switch (x - region.startX()) {
                case 0 -> new WorldSurvey.Column(null);
                case 2 -> surface(x, -16, z, "ma:stone");
                case 4 -> surface(x, 32, z, "ma:water");
                case 6 -> surface(x, 47, z, "ma:stone");
                default -> null;
            };
        };
        assertNull(scan.advance(128, reader));
        assertEquals(128, reads.size());
        var snapshot = scan.advance(TOTAL, reader);
        assertNotNull(snapshot);
        assertEquals(TOTAL, scan.progress());
        assertEquals(TOTAL, reads.stream().distinct().count());
        assertSame(snapshot, scan.advance(TOTAL, (x, z) -> fail("Completed scan read a column")));
        assertNull(snapshot.at(0));
        assertNull(snapshot.at(SIDE));
        assertEquals(4, snapshot.summary().available());
        assertEquals(3, snapshot.summary().surfaces());
        assertEquals(-16, snapshot.summary().minY());
        assertEquals(47, snapshot.summary().maxY());
        assertEquals(List.of(1, 0, 0, 0, 0, 0, 1, 1), snapshot.summary().elevations());
        assertEquals(List.of("ma:stone", "ma:water"), snapshot.summary().materials().stream()
                .map(WorldSurvey.Material::id).toList());
        assertEquals("""
                dimension,x,y,z,block,biome
                ma:test,-32,-16,-36,ma:stone,ma:plains
                ma:test,-30,32,-36,ma:water,ma:plains
                ma:test,-28,47,-36,ma:stone,ma:plains
                """, snapshot.toCsv());
    }

    @Test void topViewPicksThePaintedColumnAndLeavesUnloadedColumnsEmpty() {
        var scan = new WorldSurvey.Scan(new WorldSurvey.Region("ma:test", 0, 0));
        var snapshot = scan.advance(TOTAL, (x, z) -> x == 32 && z == 32 ? surface(x, 18, z, "ma:stone") : null);
        var camera = WorldTerrain.Camera.home().topDown();
        var frame = WorldTerrain.project(snapshot, 320, 320, camera);
        assertEquals(5, frame.faces().size());
        assertEquals(SIDE / 2 * (SIDE + 1), frame.pick(164, 164));
        assertEquals(-1, frame.pick(155, 155));

        var moved = WorldTerrain.project(snapshot, 320, 320, camera.pan(.25, 0));
        assertEquals(-1, moved.pick(164, 164));
        assertEquals(SIDE / 2 * (SIDE + 1), moved.pick(244, 164));
    }

    @Test void overlappingFacesPickTheOneNearestTheCamera() {
        var nearer = rectangle(7, 42);
        var farther = rectangle(4, 20);
        assertEquals(7, new WorldTerrain.Frame(List.of(nearer, farther)).pick(5, 5));
        assertEquals(7, new WorldTerrain.Frame(List.of(farther, nearer)).pick(5, 5));
        assertEquals(-1, new WorldTerrain.Frame(List.of(nearer)).pick(11, 5));
    }

    @Test void emptyWorldHasNoHeightDataOrGeometry() {
        var scan = new WorldSurvey.Scan(new WorldSurvey.Region("ma:test", 0, 0));
        var snapshot = scan.advance(TOTAL, (x, z) -> new WorldSurvey.Column(null));
        assertEquals(TOTAL, snapshot.summary().available());
        assertEquals(0, snapshot.summary().surfaces());
        assertTrue(snapshot.summary().elevations().isEmpty());
        assertTrue(snapshot.summary().materials().isEmpty());
        assertTrue(WorldTerrain.project(snapshot, 300, 240, WorldTerrain.Camera.home()).faces().isEmpty());
    }

    private static WorldSurvey.Column surface(int x, int y, int z, String block) {
        return new WorldSurvey.Column(new WorldSurvey.Surface(x, y, z, block, "ma:plains", 0xff579650));
    }

    private static WorldTerrain.Face rectangle(int cell, float depth) {
        return new WorldTerrain.Face(cell, 1, new WorldTerrain.Point(0, 0, depth),
                new WorldTerrain.Point(10, 0, depth), new WorldTerrain.Point(10, 10, depth),
                new WorldTerrain.Point(0, 10, depth));
    }
}

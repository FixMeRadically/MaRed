package com.fixmer.mared.technology.world;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class WorldDesignStateTest {
    @Test void editsAreBoundedAndUndoable() {
        var state = new WorldDesignState();
        state.edit("temperature", "4");
        state.edit("caves", "0");
        assertEquals(1, state.temperature);
        assertEquals(.01, state.caveFrequency);
        assertTrue(state.undo());
        assertEquals(1, state.caveFrequency);
        assertTrue(state.undo());
        assertEquals(.5, state.temperature);
        assertFalse(state.undo());
    }

    @Test void storesTheDesignInputsTogether() {
        var state = new WorldDesignState();
        state.edit("structures", "mared:crossroads,mared:ruins");
        state.edit("roads", "grid=48;material=minecraft:oak_planks");
        assertTrue(state.summary().contains("features 0"));
        assertEquals("mared:crossroads,mared:ruins", state.structures);
        assertTrue(state.roads.contains("grid=48"));
    }
}

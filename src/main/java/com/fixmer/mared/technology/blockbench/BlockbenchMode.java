package com.fixmer.mared.technology.blockbench;

public enum BlockbenchMode {
    EDIT("edit"), PAINT("paint"), ANIMATE("animate");

    private final String id;

    BlockbenchMode(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public static BlockbenchMode parse(String id) {
        for (BlockbenchMode mode : values()) if (mode.id.equals(id)) return mode;
        throw new IllegalArgumentException("Invalid Blockbench mode");
    }
}

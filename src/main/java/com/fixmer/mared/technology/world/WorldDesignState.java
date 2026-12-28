package com.fixmer.mared.technology.world;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.minecraft.client.Minecraft;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Locale;

/** Local, versioned world-design document used by the World tab. It never mutates a save by itself. */
public final class WorldDesignState {
    public static final int SCHEMA = 1;
    public int schema = SCHEMA;
    public String name = "world-design";
    public long terrainSeed = 112358L;
    public long featureSeed = 0L;
    public double temperature = .5, humidity = .5, continentalness = .5, erosion = .5, weirdness = .5;
    public double terrainAmplitude = 1, caveFrequency = 1, mountainScale = 1, riverStrength = .5, lakeLevel = 63;
    public String ores = "coal,iron,copper,gold,redstone,diamond";
    public String vegetation = "oak,birch,spruce,flower,grass";
    public String structures = "mared:crossroads";
    public String roads = "grid=64;material=minecraft:stone_bricks";
    public int undergroundLayer = 0;
    public int revision = 0;
    private transient Deque<String> history = new ArrayDeque<>();
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();

    public String summary() {
        return String.format(Locale.ROOT, "rev %d · terrain %d · features %d · T %.2f · H %.2f · amp %.2f · caves %.2f · layers %d",
                revision, terrainSeed, featureSeed, temperature, humidity, terrainAmplitude, caveFrequency, undergroundLayer);
    }
    public void edit(String key, String value) {
        ensureHistory();
        history.push(JSON.toJson(this));
        switch (key) {
            case "terrainSeed" -> terrainSeed = Long.parseLong(value);
            case "featureSeed" -> featureSeed = Long.parseLong(value);
            case "temperature" -> temperature = bounded(value);
            case "humidity" -> humidity = bounded(value);
            case "amplitude" -> terrainAmplitude = positive(value);
            case "caves" -> caveFrequency = positive(value);
            case "rivers" -> riverStrength = bounded(value);
            case "lakes" -> lakeLevel = Double.parseDouble(value);
            case "ores" -> ores = value;
            case "vegetation" -> vegetation = value;
            case "structures" -> structures = value;
            case "roads" -> roads = value;
            case "layers" -> undergroundLayer = Math.max(0, Math.min(64, Integer.parseInt(value)));
            default -> { history.pop(); throw new IllegalArgumentException("Unknown world design field"); }
        }
        revision++;
    }
    public boolean undo() {
        ensureHistory();
        if (history.isEmpty()) return false;
        WorldDesignState old = JSON.fromJson(history.pop(), WorldDesignState.class);
        terrainSeed=old.terrainSeed; featureSeed=old.featureSeed; temperature=old.temperature; humidity=old.humidity;
        continentalness=old.continentalness; erosion=old.erosion; weirdness=old.weirdness; terrainAmplitude=old.terrainAmplitude;
        caveFrequency=old.caveFrequency; mountainScale=old.mountainScale; riverStrength=old.riverStrength; lakeLevel=old.lakeLevel;
        ores=old.ores; vegetation=old.vegetation; structures=old.structures; roads=old.roads; undergroundLayer=old.undergroundLayer;
        revision++;
        return true;
    }
    public void save() throws IOException {
        Path dir = Minecraft.getInstance().gameDirectory.toPath().resolve("mared/world-designs");
        Files.createDirectories(dir); Files.writeString(dir.resolve(name + ".json"), JSON.toJson(this));
    }
    public static WorldDesignState load(String name) throws IOException {
        Path file = Minecraft.getInstance().gameDirectory.toPath().resolve("mared/world-designs").resolve(name + ".json");
        if (!Files.isRegularFile(file)) return new WorldDesignState();
        WorldDesignState state = JSON.fromJson(Files.readString(file), WorldDesignState.class);
        if (state.schema != SCHEMA) throw new IOException("Unsupported world design schema");
        return state;
    }
    private static double bounded(String value) { return Math.max(0, Math.min(1, Double.parseDouble(value))); }
    private static double positive(String value) { return Math.max(.01, Math.min(8, Double.parseDouble(value))); }
    private void ensureHistory() { if (history == null) history = new ArrayDeque<>(); }
}

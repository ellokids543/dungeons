package com.dungeonplugin.instance;

import com.dungeonplugin.DungeonPlugin;
import org.bukkit.*;
import org.bukkit.generator.ChunkGenerator;

import java.io.IOException;
import java.nio.file.*;
import java.util.BitSet;
import java.util.Comparator;
import java.util.Random;
import java.util.stream.Stream;

/** Owns the shared void world in which every instance lives in its own far-apart slot. */
public final class WorldManager {
    public static final String NAME = "dungeon_instances";
    public static final int SPACING = 640, PER_ROW = 32;

    /** Generates nothing: a pure void. */
    public static final class VoidGenerator extends ChunkGenerator {
        @Override public Location getFixedSpawnLocation(World world, Random random) {
            return new Location(world, 0, DungeonInstance.FLOOR_Y + 1, 0);
        }
    }

    private final DungeonPlugin pl;
    private World world;
    private final BitSet used = new BitSet(), dirty = new BitSet();
    private boolean dirtyAll;

    public WorldManager(DungeonPlugin pl) { this.pl = pl; }

    public boolean ready() { return world != null; }
    public World world() { return world; }
    public boolean isDungeonWorld(World w) { return w != null && world != null && w.equals(world); }

    public boolean init() {
        Path dir = Bukkit.getWorldContainer().toPath().resolve(NAME);
        if (Files.exists(dir) && Bukkit.getWorld(NAME) == null) {
            try (Stream<Path> s = Files.walk(dir)) {
                s.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
            } catch (IOException e) { pl.getLogger().warning("Could not clear old dungeon world: " + e.getMessage()); }
            dirtyAll = Files.exists(dir); // if deletion failed, treat every slot as dirty and overwrite air explicitly
        }
        try {
            WorldCreator wc = new WorldCreator(NAME);
            wc.generator(new VoidGenerator());
            wc.generateStructures(false);
            wc.environment(World.Environment.NORMAL);
            world = wc.createWorld();
        } catch (Exception e) {
            pl.getLogger().severe("Failed to create the dungeon world: " + e);
            return false;
        }
        if (world == null) return false;
        world.setDifficulty(Difficulty.HARD);
        world.setSpawnFlags(false, false);
        world.setTime(18000);
        world.setStorm(false);
        world.setAutoSave(false);
        world.setSpawnLocation(0, DungeonInstance.FLOOR_Y + 1, 0);
        return true;
    }

    public int acquire(int max) {
        int slot = used.nextClearBit(0);
        if (slot >= max) return -1;
        used.set(slot);
        return slot;
    }

    public void release(int slot) { used.clear(slot); dirty.set(slot); }
    public void markDirty(int slot) { dirty.set(slot); }
    public boolean isDirty(int slot) { return dirtyAll || dirty.get(slot); }

    public int originX(int slot) { return (slot % PER_ROW) * SPACING; }
    public int originZ(int slot) { return (slot / PER_ROW) * SPACING; }
}

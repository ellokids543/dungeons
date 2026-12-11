package com.dungeonplugin.data;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.logging.Logger;

/**
 * Persists every player's saved "original location" (taken when they join a party or enter a dungeon).
 * The entry is only removed once the player has actually been sent back, so crashes and restarts can never
 * strand anyone inside a dungeon world.
 */
public final class DataStore {
    private final File file;
    private final Logger log;
    private final Map<UUID, String> origins = new LinkedHashMap<>();

    public DataStore(File dataFolder, Logger log) {
        this.file = new File(dataFolder, "data.yml");
        this.log = log;
        load();
    }

    private void load() {
        if (!file.exists()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        var sec = y.getConfigurationSection("origins");
        if (sec == null) return;
        for (String k : sec.getKeys(false)) {
            try { origins.put(UUID.fromString(k), sec.getString(k)); } catch (IllegalArgumentException ignored) { }
        }
    }

    private void save() {
        YamlConfiguration y = new YamlConfiguration();
        for (var e : origins.entrySet()) y.set("origins." + e.getKey(), e.getValue());
        try { Files.writeAtomic(file.toPath(), y.saveToString()); }
        catch (IOException ex) { log.severe("Could not save data.yml: " + ex.getMessage()); }
    }

    public synchronized boolean hasOrigin(UUID id) { return origins.containsKey(id); }

    public synchronized void setOrigin(UUID id, Location l, boolean overwrite) {
        if (!overwrite && origins.containsKey(id)) return;
        World w = l.getWorld();
        if (w == null) return;
        origins.put(id, w.getName() + ";" + l.getX() + ";" + l.getY() + ";" + l.getZ() + ";" + l.getYaw() + ";" + l.getPitch());
        save();
    }

    /** Returns and removes the saved origin; null if none or its world is gone. */
    public synchronized Location popOrigin(UUID id) {
        String s = origins.remove(id);
        if (s == null) return null;
        save();
        String[] p = s.split(";");
        World w = Bukkit.getWorld(p[0]);
        if (w == null || p.length < 6) return null;
        try {
            return new Location(w, Double.parseDouble(p[1]), Double.parseDouble(p[2]), Double.parseDouble(p[3]),
                    Float.parseFloat(p[4]), Float.parseFloat(p[5]));
        } catch (NumberFormatException e) { return null; }
    }

    public synchronized void clearOrigin(UUID id) { if (origins.remove(id) != null) save(); }
}

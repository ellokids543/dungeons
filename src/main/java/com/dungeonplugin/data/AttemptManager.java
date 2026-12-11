package com.dungeonplugin.data;

import com.dungeonplugin.config.ConfigManager;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.logging.Logger;

/** Rolling-window attempt tracker shared across all dungeons. Every consumption is flushed to disk at once. */
public final class AttemptManager {
    private final File file;
    private final Logger log;
    private final ConfigManager cfg;
    private final Map<UUID, List<Long>> used = new HashMap<>();

    public AttemptManager(File dataFolder, Logger log, ConfigManager cfg) {
        this.file = new File(dataFolder, "attempts.yml");
        this.log = log;
        this.cfg = cfg;
        load();
    }

    private void load() {
        if (!file.exists()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        var sec = y.getConfigurationSection("attempts");
        if (sec == null) return;
        for (String k : sec.getKeys(false)) {
            try {
                List<Long> l = new ArrayList<>();
                for (Object o : sec.getList(k, List.of())) if (o instanceof Number n) l.add(n.longValue());
                used.put(UUID.fromString(k), l);
            } catch (IllegalArgumentException ignored) { }
        }
    }

    private synchronized void save() {
        YamlConfiguration y = new YamlConfiguration();
        long cutoff = System.currentTimeMillis() - cfg.attemptWindowMs();
        for (var e : used.entrySet()) {
            e.getValue().removeIf(t -> t < cutoff);
            if (!e.getValue().isEmpty()) y.set("attempts." + e.getKey(), e.getValue());
        }
        try { Files.writeAtomic(file.toPath(), y.saveToString()); }
        catch (IOException ex) { log.severe("Could not save attempts.yml: " + ex.getMessage()); }
    }

    private List<Long> active(UUID id) {
        List<Long> l = used.computeIfAbsent(id, k -> new ArrayList<>());
        long cutoff = System.currentTimeMillis() - cfg.attemptWindowMs();
        l.removeIf(t -> t < cutoff);
        return l;
    }

    public synchronized int max() { return cfg.attemptsMax(); }

    public synchronized int remaining(UUID id) { return Math.max(0, cfg.attemptsMax() - active(id).size()); }

    /** Milliseconds until the oldest used attempt expires, or 0 if none are in use. */
    public synchronized long msUntilNextRefresh(UUID id) {
        List<Long> l = active(id);
        if (l.isEmpty()) return 0;
        long oldest = Collections.min(l);
        return Math.max(0, oldest + cfg.attemptWindowMs() - System.currentTimeMillis());
    }

    /** Consumes one attempt. Returns false (and changes nothing) if none remain. */
    public synchronized boolean consume(UUID id) {
        List<Long> l = active(id);
        if (l.size() >= cfg.attemptsMax()) return false;
        l.add(System.currentTimeMillis());
        save();
        return true;
    }

    /** Admin: restore n attempts by removing the oldest usages. */
    public synchronized void refund(UUID id, int n) {
        List<Long> l = active(id);
        Collections.sort(l);
        for (int i = 0; i < n && !l.isEmpty(); i++) l.remove(0);
        save();
    }

    /** Admin: use up n attempts right now. */
    public synchronized void take(UUID id, int n) {
        List<Long> l = active(id);
        for (int i = 0; i < n; i++) l.add(System.currentTimeMillis());
        save();
    }

    public synchronized void reset(UUID id) { used.remove(id); save(); }
}

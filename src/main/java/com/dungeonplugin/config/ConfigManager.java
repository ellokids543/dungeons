package com.dungeonplugin.config;

import com.dungeonplugin.DungeonPlugin;
import com.dungeonplugin.gen.Door;
import com.dungeonplugin.gen.RoomTemplate;
import com.dungeonplugin.gen.RoomType;
import com.dungeonplugin.model.*;
import com.dungeonplugin.util.Msg;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.*;

/** Loads and validates every configuration file. Bad entries are skipped with a warning, never crash the plugin. */
public final class ConfigManager {
    public static final List<String> FILES = List.of("dungeons.yml", "rooms.yml", "themes.yml", "bosses.yml", "modifiers.yml");

    private final DungeonPlugin plugin;
    public final Map<String, DungeonDef> dungeons = new LinkedHashMap<>();
    public final Map<String, RoomTemplate> rooms = new LinkedHashMap<>();
    public final Map<String, Theme> themes = new LinkedHashMap<>();
    public final Map<String, BossDef> bosses = new LinkedHashMap<>();
    public final Map<String, ModifierDef> modifiers = new LinkedHashMap<>();
    public final Map<String, RoomBlocks> captured = new HashMap<>();
    public final Map<String, YamlConfiguration> yml = new HashMap<>();

    public ConfigManager(DungeonPlugin plugin) { this.plugin = plugin; }

    private File file(String name) { return new File(plugin.getDataFolder(), name); }
    public File roomsDir() { return new File(plugin.getDataFolder(), "rooms"); }

    // ---- settings ----
    public int attemptsMax() { return plugin.getConfig().getInt("attempts.max", 3); }
    public long attemptWindowMs() { return plugin.getConfig().getLong("attempts.window-hours", 24) * 3_600_000L; }
    public int maxInstances() { return Math.max(1, Math.min(64, plugin.getConfig().getInt("instances.max", 6))); }
    public int generationRetries() { return Math.max(1, plugin.getConfig().getInt("instances.generation-retries", 4)); }
    public int generationAttempts() { return Math.max(10, plugin.getConfig().getInt("instances.generation-attempts", 300)); }
    public int extent() { return Math.max(6, Math.min(14, plugin.getConfig().getInt("instances.extent", 12))); }
    public int buildMsPerTick() { return Math.max(2, plugin.getConfig().getInt("build.ms-per-tick", 12)); }
    public int inviteTimeoutSec() { return plugin.getConfig().getInt("party.invite-timeout-seconds", 60); }
    public int completionDelaySec() { return Math.max(0, plugin.getConfig().getInt("run.completion-delay-seconds", 12)); }
    public boolean keepInventory() { return plugin.getConfig().getBoolean("run.keep-inventory", true); }
    public int maxDeaths() { return plugin.getConfig().getInt("run.max-deaths", 0); }
    public int maxMobsPerRoom() { return Math.max(4, plugin.getConfig().getInt("run.max-mobs-per-room", 24)); }
    public List<String> commandWhitelist() { return plugin.getConfig().getStringList("run.command-whitelist"); }

    /** @return warnings produced while loading */
    public List<String> reload() {
        List<String> warn = new ArrayList<>();
        plugin.reloadConfig();
        Msg.prefix = plugin.getConfig().getString("prefix", Msg.prefix);
        plugin.getDataFolder().mkdirs();
        roomsDir().mkdirs();
        for (String f : FILES) {
            if (!file(f).exists()) plugin.saveResource(f, false);
            yml.put(f, YamlConfiguration.loadConfiguration(file(f)));
        }
        themes.clear(); bosses.clear(); modifiers.clear(); rooms.clear(); dungeons.clear(); captured.clear();

        load("themes.yml", "themes", warn, (id, s) -> themes.put(id, Theme.from(id, s)));
        load("bosses.yml", "bosses", warn, (id, s) -> bosses.put(id, new BossDef(id, s)));
        load("modifiers.yml", "modifiers", warn, (id, s) -> modifiers.put(id, new ModifierDef(id, s)));
        load("rooms.yml", "rooms", warn, (id, s) -> rooms.put(id, parseRoom(id, s)));
        load("dungeons.yml", "dungeons", warn, (id, s) -> {
            DungeonDef d = new DungeonDef(id, s);
            if (!bosses.containsKey(d.bossId)) throw new IllegalArgumentException("unknown boss '" + d.bossId + "'");
            if (!themes.containsKey(d.themeId)) throw new IllegalArgumentException("unknown theme '" + d.themeId + "'");
            dungeons.put(id, d);
        });
        List<DungeonDef> sorted = new ArrayList<>(dungeons.values());
        sorted.sort(Comparator.comparingInt((DungeonDef d) -> d.rank.ordinal()).thenComparing(d -> d.name));
        dungeons.clear();
        for (DungeonDef d : sorted) dungeons.put(d.id, d);
        return warn;
    }

    private interface Loader { void accept(String id, ConfigurationSection s); }

    private void load(String fileName, String root, List<String> warn, Loader l) {
        ConfigurationSection sec = yml.get(fileName).getConfigurationSection(root);
        if (sec == null) { warn.add(fileName + ": missing '" + root + "' section"); return; }
        for (String id : sec.getKeys(false)) {
            ConfigurationSection s = sec.getConfigurationSection(id);
            if (s == null) continue;
            try { l.accept(id.toLowerCase(), s); }
            catch (Exception e) { warn.add(fileName + " -> " + id + ": " + e.getMessage()); }
        }
    }

    private RoomTemplate parseRoom(String id, ConfigurationSection s) {
        RoomType type = RoomType.parse(s.getString("type", "COMBAT"));
        List<Integer> cells = s.getIntegerList("cells");
        if (cells.size() != 2) throw new IllegalArgumentException("cells must be [x, z]");
        List<Door> doors = new ArrayList<>();
        for (String d : s.getStringList("doors")) doors.add(Door.parse(d));
        String blocks = s.getString("blocks");
        RoomTemplate t = new RoomTemplate(id, type, cells.get(0), cells.get(1), s.getInt("height", 9), s.getInt("weight", 1),
                s.getInt("chests", type == RoomType.TREASURE ? 2 : 0), doors,
                s.getStringList("themes"), s.getStringList("decor"), blocks);
        if (blocks != null) {
            File f = new File(roomsDir(), blocks);
            try {
                RoomBlocks rb = RoomBlocks.load(f.toPath());
                if (rb.w != t.cellsX * 16 || rb.d != t.cellsZ * 16 || rb.h != t.height + 1)
                    throw new IllegalArgumentException("captured room size " + rb.w + "x" + rb.h + "x" + rb.d + " does not match template");
                captured.put(id, rb);
            } catch (IOException e) {
                throw new IllegalArgumentException("cannot read block file " + blocks + ": " + e.getMessage());
            }
        }
        return t;
    }

    public Collection<RoomTemplate> templates() { return Collections.unmodifiableCollection(rooms.values()); }

    public void saveYml(String name) throws IOException {
        com.dungeonplugin.data.Files.writeAtomic(file(name).toPath(), yml.get(name).saveToString());
    }
}

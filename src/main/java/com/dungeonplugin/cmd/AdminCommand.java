package com.dungeonplugin.cmd;

import com.dungeonplugin.DungeonPlugin;
import com.dungeonplugin.config.ConfigManager;
import com.dungeonplugin.gen.*;
import com.dungeonplugin.instance.DungeonInstance;
import com.dungeonplugin.model.DungeonDef;
import com.dungeonplugin.model.RoomBlocks;
import com.dungeonplugin.util.Msg;
import com.dungeonplugin.util.Util;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.block.Block;
import org.bukkit.command.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.IOException;
import java.util.*;

/** /dungeonadmin: management, generic YAML config editing, room registration/capture and generation debugging. */
public final class AdminCommand implements CommandExecutor, TabCompleter {
    private static final Map<String, String> FILES = Map.of("dungeons", "dungeons.yml", "rooms", "rooms.yml",
            "themes", "themes.yml", "bosses", "bosses.yml", "modifiers", "modifiers.yml");
    private static final Map<String, String> ROOTS = Map.of("dungeons", "dungeons", "rooms", "rooms",
            "themes", "themes", "bosses", "bosses", "modifiers", "modifiers");

    private final DungeonPlugin pl;

    public AdminCommand(DungeonPlugin pl) { this.pl = pl; }

    @Override
    public boolean onCommand(CommandSender s, Command c, String label, String[] a) {
        if (!s.hasPermission("dungeon.admin")) { Msg.send(s, "<red>You do not have permission."); return true; }
        if (a.length == 0) { help(s); return true; }
        try {
            switch (a[0].toLowerCase()) {
                case "reload" -> reload(s);
                case "attempts" -> attempts(s, a);
                case "instances" -> instances(s);
                case "reset" -> {
                    if (a.length < 2) { Msg.send(s, "<red>Usage: /da reset <instance-id|player|all>"); break; }
                    int n = pl.instances().forceReset(a[1]);
                    Msg.send(s, "<green>Reset " + n + " instance(s)/launch(es).");
                }
                case "run" -> run(s, a);
                case "dungeon" -> dungeon(s, a);
                case "room" -> room(s, a);
                case "config" -> config(s, a);
                case "debug" -> debug(s, a);
                default -> help(s);
            }
        } catch (Exception e) {
            Msg.send(s, "<red>Error: " + Msg.esc(String.valueOf(e.getMessage())));
            pl.getLogger().warning("Admin command error: " + e);
        }
        return true;
    }

    private void help(CommandSender s) {
        for (String l : List.of(
                "/da reload", "/da attempts <player> show|reset|refund <n>|take <n>", "/da instances", "/da reset <id|player|all>",
                "/da run <dungeon> <gray>- solo test run, no attempt used",
                "/da dungeon list|create <id> <rank> <boss>|remove <id>|enable <id>|disable <id>",
                "/da room list|create <id> <type> <cx> <cz> [height]|remove <id>|door <id> add|remove <cx,cz,SIDE>|capture <id> <type> <cx> <cz> [height]",
                "/da config <file> list [path] | get <path> | set <path> <yaml value>  <gray>(file: dungeons rooms themes bosses modifiers config)",
                "/da debug generate <dungeon> [seed] | validate <dungeon> [count]"))
            Msg.raw(s, "<yellow>" + l);
    }

    private void reload(CommandSender s) {
        List<String> w = pl.config().reload();
        Msg.send(s, "<green>Reloaded: " + pl.config().dungeons.size() + " dungeons, " + pl.config().rooms.size() + " rooms, "
                + pl.config().bosses.size() + " bosses, " + pl.config().modifiers.size() + " modifiers.");
        for (String x : w) Msg.send(s, "<red>! <gray>" + Msg.esc(x));
    }

    // ------------------------------------------------------------ attempts / instances

    private void attempts(CommandSender s, String[] a) {
        if (a.length < 3) { Msg.send(s, "<red>Usage: /da attempts <player> show|reset|refund <n>|take <n>"); return; }
        OfflinePlayer t = Bukkit.getOfflinePlayer(a[1]);
        UUID id = t.getUniqueId();
        int n = a.length > 3 ? Integer.parseInt(a[3]) : 1;
        switch (a[2].toLowerCase()) {
            case "reset" -> pl.attempts().reset(id);
            case "refund" -> pl.attempts().refund(id, n);
            case "take" -> pl.attempts().take(id, n);
            case "show" -> { }
            default -> { Msg.send(s, "<red>Unknown action."); return; }
        }
        Msg.send(s, "<white>" + Msg.esc(a[1]) + "<gray> has <white>" + pl.attempts().remaining(id) + "/" + pl.attempts().max()
                + "<gray> attempts. Next refresh: " + Util.duration(pl.attempts().msUntilNextRefresh(id)));
    }

    private void instances(CommandSender s) {
        Collection<DungeonInstance> all = pl.instances().all();
        if (all.isEmpty()) { Msg.send(s, "<gray>No running instances."); return; }
        for (DungeonInstance i : all) {
            List<String> names = new ArrayList<>();
            for (UUID u : i.active) { Player p = Bukkit.getPlayer(u); names.add(p != null ? p.getName() : u.toString().substring(0, 8)); }
            Msg.raw(s, "<yellow>" + i.id.toString().substring(0, 8) + " <white>" + Msg.esc(i.def.name) + " <gray>slot " + i.slot + " " + i.state
                    + " players " + names + " rooms " + i.layout.rooms.size() + " mods " + i.modifiers.stream().map(m -> m.id).toList());
        }
    }

    private void run(CommandSender s, String[] a) {
        if (!(s instanceof Player p)) { Msg.send(s, "<red>Players only."); return; }
        if (a.length < 2) { Msg.send(p, "<red>Usage: /da run <dungeon>"); return; }
        DungeonDef d = pl.config().dungeons.get(a[1].toLowerCase());
        if (d == null) { Msg.send(p, "<red>Unknown dungeon."); return; }
        pl.instances().requestStart(p, d, true);
    }

    // ------------------------------------------------------------ dungeons

    private void dungeon(CommandSender s, String[] a) throws IOException {
        if (a.length < 2) { Msg.send(s, "<red>Usage: /da dungeon list|create|remove|enable|disable"); return; }
        YamlConfiguration y = pl.config().yml.get("dungeons.yml");
        switch (a[1].toLowerCase()) {
            case "list" -> {
                for (DungeonDef d : pl.config().dungeons.values())
                    Msg.raw(s, "<yellow>" + d.id + " <gray>" + d.rank + " boss=" + d.bossId + " rooms=" + d.minRooms + "-" + d.maxRooms + (d.enabled ? "" : " <red>(disabled)"));
            }
            case "create" -> {
                if (a.length < 5) { Msg.send(s, "<red>Usage: /da dungeon create <id> <rank D-S> <boss id>"); return; }
                String id = a[2].toLowerCase();
                if (y.contains("dungeons." + id)) { Msg.send(s, "<red>Already exists."); return; }
                com.dungeonplugin.model.Rank rank = com.dungeonplugin.model.Rank.parse(a[3]);
                String base = "dungeons." + id + ".";
                y.set(base + "name", id); y.set(base + "rank", rank.name()); y.set(base + "boss", a[4].toLowerCase());
                y.set(base + "theme", "catacombs"); y.set(base + "icon", "STONE");
                y.set(base + "description", List.of("A new dungeon."));
                y.set(base + "rooms.min", 5 + rank.ordinal() * 3); y.set(base + "rooms.max", 7 + rank.ordinal() * 4);
                y.set(base + "mobs.normal", List.of("ZOMBIE", "SKELETON"));
                y.set(base + "rewards.guaranteed", List.of(Map.of("type", "XP", "amount", 200 * (rank.ordinal() + 1))));
                saveReload(s, "dungeons.yml");
            }
            case "remove" -> { y.set("dungeons." + a[2].toLowerCase(), null); saveReload(s, "dungeons.yml"); }
            case "enable", "disable" -> { y.set("dungeons." + a[2].toLowerCase() + ".enabled", a[1].equalsIgnoreCase("enable")); saveReload(s, "dungeons.yml"); }
            default -> Msg.send(s, "<red>Unknown action.");
        }
    }

    private void saveReload(CommandSender s, String file) throws IOException {
        pl.config().saveYml(file);
        reload(s);
    }

    // ------------------------------------------------------------ rooms

    private void room(CommandSender s, String[] a) throws IOException {
        if (a.length < 2) { Msg.send(s, "<red>Usage: /da room list|create|remove|door|capture"); return; }
        YamlConfiguration y = pl.config().yml.get("rooms.yml");
        switch (a[1].toLowerCase()) {
            case "list" -> {
                for (RoomTemplate t : pl.config().templates())
                    Msg.raw(s, "<yellow>" + t.id + " <gray>" + t.type + " " + t.cellsX + "x" + t.cellsZ + " h" + t.height + " doors=" + t.doors.size()
                            + (t.blockFile != null ? " <aqua>[captured]" : ""));
            }
            case "create" -> {
                if (a.length < 6) { Msg.send(s, "<red>Usage: /da room create <id> <type> <cx> <cz> [height]"); return; }
                String b = "rooms." + a[2].toLowerCase() + ".";
                RoomType.parse(a[3]);
                y.set(b + "type", a[3].toUpperCase()); y.set(b + "cells", List.of(Integer.parseInt(a[4]), Integer.parseInt(a[5])));
                y.set(b + "height", a.length > 6 ? Integer.parseInt(a[6]) : 9); y.set(b + "weight", 3);
                y.set(b + "themes", List.of("all")); y.set(b + "decor", List.of("pillars")); y.set(b + "doors", List.of());
                saveReload(s, "rooms.yml");
                Msg.send(s, "<gray>Now add doors with <yellow>/da room door " + a[2] + " add 0,0,N");
            }
            case "remove" -> { y.set("rooms." + a[2].toLowerCase(), null); saveReload(s, "rooms.yml"); }
            case "door" -> {
                if (a.length < 5) { Msg.send(s, "<red>Usage: /da room door <id> add|remove <cx,cz,SIDE>"); return; }
                String path = "rooms." + a[2].toLowerCase() + ".doors";
                if (!y.contains(path) && !y.contains("rooms." + a[2].toLowerCase())) { Msg.send(s, "<red>Unknown room."); return; }
                List<String> doors = new ArrayList<>(y.getStringList(path));
                String d = Door.parse(a[4]).serialize();
                if (a[3].equalsIgnoreCase("add")) { if (!doors.contains(d)) doors.add(d); } else doors.remove(d);
                y.set(path, doors);
                saveReload(s, "rooms.yml");
            }
            case "capture" -> capture(s, a, y);
            default -> Msg.send(s, "<red>Unknown action.");
        }
    }

    /** Captures the region starting at the player's block (north-west bottom corner, floor level) into a room file. */
    private void capture(CommandSender s, String[] a, YamlConfiguration y) throws IOException {
        if (!(s instanceof Player p)) { Msg.send(s, "<red>Players only."); return; }
        if (a.length < 6) { Msg.send(s, "<red>Usage: /da room capture <id> <type> <cx> <cz> [height]"); return; }
        String id = a[2].toLowerCase();
        RoomType type = RoomType.parse(a[3]);
        int cx = Integer.parseInt(a[4]), cz = Integer.parseInt(a[5]), height = a.length > 6 ? Integer.parseInt(a[6]) : 9;
        if (cx < 1 || cz < 1 || cx > RoomTemplate.MAX_CELLS || cz > RoomTemplate.MAX_CELLS || height < 7 || height > 40) { Msg.send(s, "<red>Invalid size."); return; }
        Location l = p.getLocation();
        int W = cx * 16, D = cz * 16, H = height + 1;
        if ((long) W * D * H > 400_000) { Msg.send(s, "<red>Region too large."); return; }
        Map<String, Integer> pal = new LinkedHashMap<>();
        int[] data = new int[W * H * D];
        for (int yy = 0; yy < H; yy++) for (int z = 0; z < D; z++) for (int x = 0; x < W; x++) {
            Block b = l.getWorld().getBlockAt(l.getBlockX() + x, l.getBlockY() + yy, l.getBlockZ() + z);
            data[(yy * D + z) * W + x] = pal.computeIfAbsent(b.getBlockData().getAsString(), k -> pal.size());
        }
        RoomBlocks rb = new RoomBlocks(W, H, D, pal.keySet().toArray(new String[0]), data);
        rb.save(new java.io.File(pl.config().roomsDir(), id + ".dgr").toPath());
        String b = "rooms." + id + ".";
        y.set(b + "type", type.name()); y.set(b + "cells", List.of(cx, cz)); y.set(b + "height", height);
        if (!y.contains(b + "weight")) y.set(b + "weight", 3);
        y.set(b + "themes", y.getStringList(b + "themes").isEmpty() ? List.of("all") : y.getStringList(b + "themes"));
        y.set(b + "blocks", id + ".dgr");
        if (!y.contains(b + "doors")) y.set(b + "doors", List.of());
        saveReload(s, "rooms.yml");
        Msg.send(s, "<green>Captured " + W + "x" + H + "x" + D + " blocks. <gray>Add doors: /da room door " + id + " add 0,0,N");
        Msg.send(s, "<gray>Door openings are carved automatically: 4 wide x 4 tall, centred on the cell edge (blocks 6-9 of the 16-block edge), starting at floor level +1.");
    }

    // ------------------------------------------------------------ generic config editing

    private void config(CommandSender s, String[] a) throws IOException {
        if (a.length < 3) { Msg.send(s, "<red>Usage: /da config <file> list [path] | get <path> | set <path> <yaml value>"); return; }
        String key = a[1].toLowerCase();
        boolean main = key.equals("config");
        if (!main && !FILES.containsKey(key)) { Msg.send(s, "<red>File must be one of: " + FILES.keySet() + ", config"); return; }
        YamlConfiguration y = main ? (YamlConfiguration) pl.getConfig() : pl.config().yml.get(FILES.get(key));
        String root = main ? "" : ROOTS.get(key) + ".";
        switch (a[2].toLowerCase()) {
            case "list" -> {
                String path = a.length > 3 ? root + a[3] : (main ? "" : ROOTS.get(key));
                ConfigurationSection sec = path.isEmpty() ? y : y.getConfigurationSection(path);
                if (sec == null) { Msg.send(s, "<red>No such section."); return; }
                Msg.send(s, "<gray>Keys: <white>" + Msg.esc(String.join(", ", sec.getKeys(false))));
            }
            case "get" -> {
                if (a.length < 4) { Msg.send(s, "<red>Usage: get <path>"); return; }
                Object v = y.get(root + a[3]);
                Msg.send(s, "<white>" + Msg.esc(a[3]) + "<gray> = <yellow>" + Msg.esc(String.valueOf(v)));
            }
            case "set" -> {
                if (a.length < 5) { Msg.send(s, "<red>Usage: set <path> <yaml value>   e.g. set forgotten_catacombs.rooms.max 9"); return; }
                String raw = String.join(" ", Arrays.copyOfRange(a, 4, a.length));
                YamlConfiguration tmp = new YamlConfiguration();
                try { tmp.loadFromString("v: " + raw); } catch (Exception e) { Msg.send(s, "<red>Invalid YAML value: " + Msg.esc(e.getMessage())); return; }
                y.set(root + a[3], tmp.get("v"));
                if (main) { pl.saveConfig(); reload(s); }
                else saveReload(s, FILES.get(key));
            }
            default -> Msg.send(s, "<red>Unknown action.");
        }
    }

    // ------------------------------------------------------------ debug

    private void debug(CommandSender s, String[] a) {
        if (a.length < 3) { Msg.send(s, "<red>Usage: /da debug generate <dungeon> [seed] | validate <dungeon> [count]"); return; }
        DungeonDef d = pl.config().dungeons.get(a[2].toLowerCase());
        if (d == null) { Msg.send(s, "<red>Unknown dungeon."); return; }
        ConfigManager cfg = pl.config();
        GenSpec spec = new GenSpec(d.minRooms, d.maxRooms, d.elites, d.minibosses, d.maxTreasure, d.maxPuzzle, d.corridorChance, d.themeId, cfg.extent(), cfg.generationAttempts());
        List<RoomTemplate> templates = List.copyOf(cfg.templates());
        boolean validate = a[1].equalsIgnoreCase("validate");
        long seed = !validate && a.length > 3 ? Long.parseLong(a[3]) : new Random().nextLong();
        int count = validate && a.length > 3 ? Math.min(2000, Integer.parseInt(a[3])) : 100;
        Msg.send(s, "<gray>Running off the main thread...");
        Bukkit.getScheduler().runTaskAsynchronously(pl, () -> {
            List<String> lines = new ArrayList<>();
            if (!validate) {
                try {
                    long t0 = System.nanoTime();
                    Layout L = new LayoutGenerator(spec, templates).generate(seed);
                    List<String> errs = LayoutValidator.validate(L, spec);
                    lines.add("<green>Seed " + seed + ": " + L.rooms.size() + " rooms (" + L.attemptsUsed + " attempt(s), " + (System.nanoTime() - t0) / 1_000_000 + " ms), validation: " + (errs.isEmpty() ? "OK" : errs));
                    lines.add("<gray>Legend: S start, c combat, E elite, M mini-boss, B boss, T treasure, P puzzle, + corridor");
                    for (String row : L.ascii().split("\n")) lines.add("<white>" + Msg.esc(row.replace(' ', '\u00A0')));
                } catch (GenerationException e) { lines.add("<red>Generation failed: " + Msg.esc(e.getMessage())); }
            } else {
                int ok = 0, fail = 0; String firstFail = null; long t0 = System.nanoTime();
                for (int i = 0; i < count; i++) {
                    try {
                        Layout L = new LayoutGenerator(spec, templates).generate(seed + i);
                        List<String> errs = LayoutValidator.validate(L, spec);
                        if (errs.isEmpty()) ok++; else { fail++; if (firstFail == null) firstFail = errs.get(0); }
                    } catch (GenerationException e) { fail++; if (firstFail == null) firstFail = e.getMessage(); }
                }
                lines.add("<" + (fail == 0 ? "green" : "red") + ">" + d.id + ": " + ok + "/" + count + " layouts valid in " + (System.nanoTime() - t0) / 1_000_000 + " ms" + (firstFail != null ? " - first failure: " + Msg.esc(firstFail) : ""));
            }
            Bukkit.getScheduler().runTask(pl, () -> { for (String l : lines) Msg.raw(s, l); });
        });
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command c, String label, String[] a) {
        List<String> out = new ArrayList<>();
        if (!s.hasPermission("dungeon.admin")) return out;
        if (a.length == 1) out.addAll(List.of("reload", "attempts", "instances", "reset", "run", "dungeon", "room", "config", "debug"));
        else if (a.length == 2) {
            switch (a[0].toLowerCase()) {
                case "attempts" -> Bukkit.getOnlinePlayers().forEach(p -> out.add(p.getName()));
                case "run" -> out.addAll(pl.config().dungeons.keySet());
                case "dungeon" -> out.addAll(List.of("list", "create", "remove", "enable", "disable"));
                case "room" -> out.addAll(List.of("list", "create", "remove", "door", "capture"));
                case "config" -> out.addAll(List.of("dungeons", "rooms", "themes", "bosses", "modifiers", "config"));
                case "debug" -> out.addAll(List.of("generate", "validate"));
                case "reset" -> { out.add("all"); Bukkit.getOnlinePlayers().forEach(p -> out.add(p.getName())); }
                default -> { }
            }
        } else if (a.length == 3) {
            switch (a[0].toLowerCase()) {
                case "attempts" -> out.addAll(List.of("show", "reset", "refund", "take"));
                case "debug" -> out.addAll(pl.config().dungeons.keySet());
                case "config" -> out.addAll(List.of("list", "get", "set"));
                case "dungeon" -> out.addAll(pl.config().dungeons.keySet());
                case "room" -> out.addAll(pl.config().rooms.keySet());
                default -> { }
            }
        }
        String last = a[a.length - 1].toLowerCase();
        out.removeIf(x -> !x.toLowerCase().startsWith(last));
        return out;
    }
}

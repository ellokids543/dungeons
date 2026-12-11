package com.dungeonplugin.model;

import com.dungeonplugin.util.Util;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.EntityType;

import java.util.*;

public final class DungeonDef {
    public final String id, name, themeId, bossId;
    public final boolean enabled;
    public final Rank rank;
    public final Material icon;
    public final List<String> description;
    public final String recArmor, recWeapon, recPrep;
    public final int minRooms, maxRooms, elites, minibosses, minTreasure, maxTreasure, minPuzzle, maxPuzzle;
    public final double corridorChance;
    public final List<EntityType> mobsNormal = new ArrayList<>(), mobsElite = new ArrayList<>(), mobsMini = new ArrayList<>();
    public final String gearArmor, gearWeapon;
    public final double mobHealth, mobDamage;
    public final double[] scaleHealth, scaleDamage, scaleMobs, scaleBoss;
    public final int minModifiers, maxModifiers;
    public final Set<String> allowedModifiers;
    public final RewardTable rewards;
    public final List<Map<String, Object>> treasureLoot;
    public final Object treasureRolls;

    public DungeonDef(String id, ConfigurationSection s) {
        this.id = id;
        this.name = s.getString("name", id);
        this.enabled = s.getBoolean("enabled", true);
        this.rank = Rank.parse(s.getString("rank", "D"));
        this.icon = Util.mat(s.getString("icon"), Material.STONE);
        this.themeId = s.getString("theme", "catacombs");
        this.bossId = Objects.requireNonNull(s.getString("boss"), "boss is required");
        this.description = s.getStringList("description");
        this.recArmor = s.getString("recommended.armor", "Any");
        this.recWeapon = s.getString("recommended.weapon", "Any");
        this.recPrep = s.getString("recommended.preparation", "Food and potions");
        this.minRooms = Math.max(2, s.getInt("rooms.min", 6));
        this.maxRooms = Math.max(minRooms, s.getInt("rooms.max", 8));
        this.elites = Math.max(0, s.getInt("elites", 0));
        this.minibosses = Math.max(0, s.getInt("minibosses", 0));
        int[] t = Util.range(s.get("treasure"), 1, 1), p = Util.range(s.get("puzzle"), 0, 0);
        this.minTreasure = t[0]; this.maxTreasure = t[1]; this.minPuzzle = p[0]; this.maxPuzzle = p[1];
        this.corridorChance = s.getDouble("corridor-chance", 0.4);
        parseMobs(s.getStringList("mobs.normal"), mobsNormal);
        parseMobs(s.getStringList("mobs.elite"), mobsElite);
        parseMobs(s.getStringList("mobs.miniboss"), mobsMini);
        if (mobsNormal.isEmpty()) mobsNormal.add(EntityType.ZOMBIE);
        if (mobsElite.isEmpty()) mobsElite.addAll(mobsNormal);
        if (mobsMini.isEmpty()) mobsMini.addAll(mobsElite);
        this.gearArmor = s.getString("mobs.armor", "IRON").toUpperCase();
        this.gearWeapon = s.getString("mobs.weapon", "IRON_SWORD").toUpperCase();
        this.mobHealth = s.getDouble("mob-stats.health", 1.0);
        this.mobDamage = s.getDouble("mob-stats.damage", 1.0);
        this.scaleHealth = Util.doubles(s.getList("scaling.health"), new double[]{1, 1.6, 2.2, 2.8, 3.4}, 5);
        this.scaleDamage = Util.doubles(s.getList("scaling.damage"), new double[]{1, 1.1, 1.2, 1.3, 1.4}, 5);
        this.scaleMobs = Util.doubles(s.getList("scaling.mobs"), new double[]{1, 1.5, 2, 2.5, 3}, 5);
        this.scaleBoss = Util.doubles(s.getList("scaling.boss-health"), new double[]{1, 1.8, 2.6, 3.4, 4.2}, 5);
        this.minModifiers = Math.max(0, s.getInt("modifiers.min", 1));
        this.maxModifiers = Math.max(minModifiers, s.getInt("modifiers.max", 2));
        Set<String> allow = new HashSet<>();
        for (String m : s.getStringList("modifiers.allowed")) allow.add(m.toLowerCase());
        this.allowedModifiers = allow;
        this.rewards = RewardTable.from(s.getConfigurationSection("rewards"));
        this.treasureLoot = Util.mapList(s.getList("treasure-loot.items"));
        this.treasureRolls = s.get("treasure-loot.rolls", "2-4");
    }

    private static void parseMobs(List<String> names, List<EntityType> out) {
        for (String n : names) {
            try { out.add(EntityType.valueOf(n.toUpperCase())); } catch (IllegalArgumentException ignored) { }
        }
    }

    public int index(int players) { return Math.max(0, Math.min(4, players - 1)); }
}

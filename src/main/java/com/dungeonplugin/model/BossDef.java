package com.dungeonplugin.model;

import com.dungeonplugin.util.Util;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.EntityType;

import java.util.*;

public final class BossDef {
    public record Phase(double atPercent, String message, int invulnTicks, List<AbilitySpec> onEnter, List<AbilitySpec> abilities) {}

    public final String id, name, barColor, barStyle;
    public final EntityType entity;
    public final double health, damage, speed, knockbackResist, scale;
    public final int abilityGapTicks, maxMinions;
    public final Map<String, Material> equipment = new HashMap<>();
    public final List<String> intro;
    public final List<Phase> phases = new ArrayList<>();
    public final RewardTable rewards;

    public BossDef(String id, ConfigurationSection s) {
        this.id = id;
        this.name = s.getString("name", id);
        this.entity = EntityType.valueOf(s.getString("entity", "ZOMBIE").toUpperCase());
        this.health = Math.max(20, s.getDouble("health", 300));
        this.damage = Math.max(1, s.getDouble("damage", 10));
        this.speed = s.getDouble("speed", 0);
        this.knockbackResist = s.getDouble("knockback-resistance", 0.8);
        this.scale = s.getDouble("scale", 1.0);
        this.barColor = s.getString("bossbar.color", "PURPLE").toUpperCase();
        this.barStyle = s.getString("bossbar.style", "PROGRESS").toUpperCase();
        this.abilityGapTicks = Math.max(10, (int) (s.getDouble("ability-gap", 3.0) * 20));
        this.maxMinions = Math.max(1, s.getInt("max-minions", 10));
        this.intro = s.getStringList("intro");
        ConfigurationSection eq = s.getConfigurationSection("equipment");
        if (eq != null) for (String k : eq.getKeys(false)) {
            Material m = Util.mat(eq.getString(k), null);
            if (m != null) equipment.put(k.toLowerCase(), m);
        }
        this.rewards = RewardTable.from(s.getConfigurationSection("rewards"));
        for (Map<String, Object> pm : Util.mapList(s.getList("phases"))) {
            List<AbilitySpec> on = new ArrayList<>(), ab = new ArrayList<>();
            for (Map<String, Object> m : Util.mapList(pm.get("on-enter") instanceof List<?> l ? l : null)) on.add(new AbilitySpec(m));
            for (Map<String, Object> m : Util.mapList(pm.get("abilities") instanceof List<?> l ? l : null)) ab.add(new AbilitySpec(m));
            phases.add(new Phase(Util.num(pm, "at", 100), Util.str(pm, "message", ""), (int) (Util.num(pm, "invulnerable", 2) * 20), on, ab));
        }
        if (phases.isEmpty()) throw new IllegalArgumentException("boss '" + id + "' has no phases");
        phases.sort((a, b) -> Double.compare(b.atPercent(), a.atPercent()));
    }
}

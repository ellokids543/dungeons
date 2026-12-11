package com.dungeonplugin.model;

import org.bukkit.configuration.ConfigurationSection;

public final class ModifierDef {
    public final String id, name, description;
    public final int weight;
    public final Rank minRank;
    public final double enemyHealth, enemyDamage, enemySpeed, healing, rewards, bossHealth;
    public final int extraElites;
    public final String hazard; // METEORS, LIGHTNING, POISON_FOG or ""
    public final int hazardInterval; // seconds

    public ModifierDef(String id, ConfigurationSection s) {
        this.id = id;
        this.name = s.getString("name", id);
        this.description = s.getString("description", "");
        this.weight = Math.max(1, s.getInt("weight", 10));
        Rank r;
        try { r = Rank.parse(s.getString("min-rank", "D")); } catch (RuntimeException e) { r = Rank.D; }
        this.minRank = r;
        this.enemyHealth = s.getDouble("enemy-health", 1.0);
        this.enemyDamage = s.getDouble("enemy-damage", 1.0);
        this.enemySpeed = s.getDouble("enemy-speed", 1.0);
        this.healing = s.getDouble("healing", 1.0);
        this.rewards = s.getDouble("rewards", 1.0);
        this.bossHealth = s.getDouble("boss-health", 1.0);
        this.extraElites = s.getInt("extra-elites", 0);
        this.hazard = s.getString("hazard", "").toUpperCase();
        this.hazardInterval = Math.max(4, s.getInt("hazard-interval", 14));
    }
}

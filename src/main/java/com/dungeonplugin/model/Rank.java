package com.dungeonplugin.model;

public enum Rank {
    D("<green>", 3, 3.0), C("<yellow>", 4, 4.0), B("<gold>", 5, 5.0), A("<red>", 6, 7.0), S("<dark_purple>", 8, 9.0);

    public final String color;
    public final int baseMobs;
    public final double hazardDamage;

    Rank(String color, int baseMobs, double hazardDamage) {
        this.color = color; this.baseMobs = baseMobs; this.hazardDamage = hazardDamage;
    }

    public String tag() { return color + "<bold>" + name() + "</bold></color>"; }

    public static Rank parse(String s) { return valueOf(s.trim().toUpperCase()); }
}

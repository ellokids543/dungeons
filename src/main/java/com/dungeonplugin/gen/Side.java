package com.dungeonplugin.gen;

/** Cardinal side of a cell. Z grows to the south. */
public enum Side {
    N(0, -1), E(1, 0), S(0, 1), W(-1, 0);

    public final int dx, dz;

    Side(int dx, int dz) { this.dx = dx; this.dz = dz; }

    public Side opposite() { return values()[(ordinal() + 2) & 3]; }
    public Side cw() { return values()[(ordinal() + 1) & 3]; }

    public static Side parse(String s) { return valueOf(s.trim().toUpperCase()); }
}

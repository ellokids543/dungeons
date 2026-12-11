package com.dungeonplugin.gen;

/** A door on the outer edge of a room cell, in room-local cell coordinates. */
public record Door(int cx, int cz, Side side) {
    /** Rotate 90 degrees clockwise inside a footprint of w x h cells (result footprint is h x w). */
    public Door rotateCw(int w, int h) {
        return new Door(h - 1 - cz, cx, side.cw());
    }

    public String serialize() { return cx + "," + cz + "," + side.name(); }

    public static Door parse(String s) {
        String[] p = s.split(",");
        if (p.length != 3) throw new IllegalArgumentException("Door must be 'cx,cz,SIDE' but was '" + s + "'");
        return new Door(Integer.parseInt(p[0].trim()), Integer.parseInt(p[1].trim()), Side.parse(p[2]));
    }
}

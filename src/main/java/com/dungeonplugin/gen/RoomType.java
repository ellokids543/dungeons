package com.dungeonplugin.gen;

public enum RoomType {
    START, COMBAT, ELITE, TREASURE, PUZZLE, MINIBOSS, BOSS, CORRIDOR;

    public boolean isSideRoom() { return this == TREASURE || this == PUZZLE; }

    public static RoomType parse(String s) { return valueOf(s.trim().toUpperCase()); }
}

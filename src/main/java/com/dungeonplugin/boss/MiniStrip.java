package com.dungeonplugin.boss;

/** Removes MiniMessage tags from a display name for use in plain contexts. */
final class MiniStrip {
    private MiniStrip() {}
    static String strip(String s) { return s.replaceAll("<[^>]*>", ""); }
}

package com.dungeonplugin.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.command.CommandSender;

public final class Msg {
    private static final MiniMessage MM = MiniMessage.miniMessage();
    public static volatile String prefix = "<dark_gray>[<dark_purple>Dungeon<dark_gray>] <gray>";

    private Msg() {}

    public static Component c(String s) { return MM.deserialize(s); }
    public static Component noItalic(String s) { return c(s).decoration(TextDecoration.ITALIC, false); }
    public static String esc(String s) { return MM.escapeTags(s); }
    public static void send(CommandSender to, String m) { to.sendMessage(c(prefix + m)); }
    public static void raw(CommandSender to, String m) { to.sendMessage(c(m)); }
}

package com.dungeonplugin.gui;

import com.dungeonplugin.DungeonPlugin;
import com.dungeonplugin.model.BossDef;
import com.dungeonplugin.model.DungeonDef;
import com.dungeonplugin.model.ModifierDef;
import com.dungeonplugin.party.Party;
import com.dungeonplugin.util.Msg;
import com.dungeonplugin.util.Util;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.*;

public final class SelectorGui {
    public static final class Holder implements InventoryHolder {
        public final Map<Integer, String> slots = new HashMap<>();
        private Inventory inv;
        @Override public Inventory getInventory() { return inv; }
    }

    private final DungeonPlugin pl;

    public SelectorGui(DungeonPlugin pl) { this.pl = pl; }

    public void open(Player p) {
        List<DungeonDef> list = new ArrayList<>();
        for (DungeonDef d : pl.config().dungeons.values()) if (d.enabled) list.add(d);
        Holder h = new Holder();
        int rows = Math.max(3, Math.min(6, (list.size() + 8) / 9 + 1));
        Inventory inv = Bukkit.createInventory(h, rows * 9, Msg.c("<dark_purple><bold>Dungeon Selector"));
        h.inv = inv;
        int[] layout = list.size() <= 5 ? new int[]{11, 12, 13, 14, 15} : null;
        for (int i = 0; i < list.size() && i < rows * 9; i++) {
            int slot = layout != null ? layout[i] : i;
            inv.setItem(slot, icon(p, list.get(i)));
            h.slots.put(slot, list.get(i).id);
        }
        p.openInventory(inv);
    }

    private ItemStack icon(Player p, DungeonDef d) {
        ItemStack it = new ItemStack(d.icon);
        ItemMeta m = it.getItemMeta();
        m.displayName(Msg.noItalic(d.rank.tag() + " <white><bold>" + Msg.esc(d.name)));
        List<Component> l = new ArrayList<>();
        BossDef boss = pl.config().bosses.get(d.bossId);
        for (String s : d.description) l.add(Msg.noItalic("<gray>" + s));
        l.add(Msg.noItalic(" "));
        l.add(Msg.noItalic("<yellow>Recommended gear:"));
        l.add(Msg.noItalic("<gray> Armor: <white>" + Msg.esc(d.recArmor)));
        l.add(Msg.noItalic("<gray> Weapon: <white>" + Msg.esc(d.recWeapon)));
        l.add(Msg.noItalic("<gray> Preparation: <white>" + Msg.esc(d.recPrep)));
        l.add(Msg.noItalic(" "));
        int sideMax = d.maxTreasure + d.maxPuzzle;
        l.add(Msg.noItalic("<gray>Rooms: <white>" + d.minRooms + "-" + d.maxRooms + (sideMax > 0 ? " <gray>(+ up to " + sideMax + " bonus rooms)" : "")));
        l.add(Msg.noItalic("<gray>Boss: <red>" + (boss != null ? Msg.esc(strip(boss.name)) : "?")));
        List<String> mods = new ArrayList<>();
        for (ModifierDef md : pl.config().modifiers.values())
            if (md.minRank.ordinal() <= d.rank.ordinal() && (d.allowedModifiers.isEmpty() || d.allowedModifiers.contains(md.id))) mods.add(md.name);
        l.add(Msg.noItalic("<gray>Modifiers: <white>" + d.minModifiers + "-" + d.maxModifiers + " random <gray>of " + mods.size()));
        if (!mods.isEmpty()) l.add(Msg.noItalic("<dark_gray> " + Msg.esc(String.join(", ", mods.subList(0, Math.min(6, mods.size()))) + (mods.size() > 6 ? ", ..." : ""))));
        l.add(Msg.noItalic(" "));
        int rem = pl.attempts().remaining(p.getUniqueId()), max = pl.attempts().max();
        String color = rem == 0 ? "<red>" : "<green>";
        l.add(Msg.noItalic("<gray>Your attempts: " + color + rem + "<gray>/" + max + " <dark_gray>(shared by all dungeons)"));
        if (rem < max) l.add(Msg.noItalic("<gray>Next attempt back in: <white>" + Util.duration(pl.attempts().msUntilNextRefresh(p.getUniqueId()))));
        Party party = pl.parties().get(p.getUniqueId());
        if (party != null && party.members.size() > 1) l.add(Msg.noItalic("<gray>Party size: <white>" + party.members.size()));
        l.add(Msg.noItalic(" "));
        l.add(Msg.noItalic("<green>Click to start <gray>(party leader only)"));
        m.lore(l);
        it.setItemMeta(m);
        return it;
    }

    private static String strip(String s) { return s.replaceAll("<[^>]*>", ""); }
}

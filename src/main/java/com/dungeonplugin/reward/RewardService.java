package com.dungeonplugin.reward;

import com.dungeonplugin.DungeonPlugin;
import com.dungeonplugin.instance.DungeonInstance;
import com.dungeonplugin.model.RewardTable;
import com.dungeonplugin.util.ItemFactory;
import com.dungeonplugin.util.Msg;
import com.dungeonplugin.util.Util;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.*;

/**
 * Grants completion rewards. The per-instance "rewarded" set is updated BEFORE anything is handed out, so a
 * reward can never be given twice for the same run (reconnects, deaths, forfeits, restarts all go through it).
 */
public final class RewardService {
    private final DungeonPlugin pl;

    public RewardService(DungeonPlugin pl) { this.pl = pl; }

    public void grant(DungeonInstance inst, Player p) {
        if (!inst.rewarded.add(p.getUniqueId())) return;
        Random r = inst.rnd;
        double mult = inst.modReward;
        List<String> lines = new ArrayList<>();
        for (RewardTable t : List.of(inst.def.rewards, inst.bossDef.rewards)) {
            for (Map<String, Object> e : t.guaranteed) addLine(lines, give(p, e, mult, r));
            int rolls = Util.rollRange(t.rolls, r, 0);
            for (int i = 0; i < rolls; i++) {
                Map<String, Object> e = Util.pickWeighted(t.pool, RewardTable::weight, r);
                if (e != null) addLine(lines, give(p, e, mult, r));
            }
        }
        Msg.raw(p, "<gold><bold>Rewards:");
        if (lines.isEmpty()) Msg.raw(p, "<gray> (none configured)");
        for (String l : lines) Msg.raw(p, "<gray> - <white>" + l);
        if (mult != 1.0) Msg.raw(p, "<gray>Reward multiplier from modifiers: <yellow>x" + String.format("%.2f", mult));
    }

    private void addLine(List<String> lines, String s) { if (s != null) lines.add(s); }

    private String give(Player p, Map<String, Object> e, double mult, Random r) {
        String type = Util.str(e, "type", "ITEM").toUpperCase();
        switch (type) {
            case "ITEM" -> {
                ItemStack it = ItemFactory.build(e, mult, r);
                Map<Integer, ItemStack> left = p.getInventory().addItem(it);
                for (ItemStack rest : left.values()) {
                    var drop = p.getWorld().dropItem(p.getLocation(), rest);
                    drop.setOwner(p.getUniqueId());
                }
                if (!left.isEmpty()) Msg.send(p, "<yellow>Inventory full - some rewards were dropped at your feet!");
                String name = it.getItemMeta() != null && it.getItemMeta().hasDisplayName()
                        ? PlainTextComponentSerializer.plainText().serialize(it.getItemMeta().displayName())
                        : it.getType().name().toLowerCase().replace('_', ' ');
                return it.getAmount() + "x " + name;
            }
            case "COMMAND" -> {
                int amount = Math.max(1, (int) Math.round(Util.rollRange(e.get("amount"), r, 1) * mult));
                String cmd = Util.str(e, "command", "").replace("{player}", p.getName())
                        .replace("{uuid}", p.getUniqueId().toString()).replace("{amount}", String.valueOf(amount));
                if (!cmd.isBlank()) Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
                return Util.str(e, "display", "Reward").replace("{amount}", String.valueOf(amount));
            }
            case "XP" -> {
                int xp = Math.max(1, (int) Math.round(Util.rollRange(e.get("amount"), r, 100) * mult));
                p.giveExp(xp);
                return xp + " experience";
            }
            case "LEVELS" -> {
                int lv = Math.max(1, (int) Math.round(Util.rollRange(e.get("amount"), r, 1) * mult));
                p.giveExpLevels(lv);
                return lv + " levels";
            }
            case "MESSAGE" -> { Msg.raw(p, Util.str(e, "text", "")); return null; }
            default -> { pl.getLogger().warning("Unknown reward type '" + type + "'"); return null; }
        }
    }
}

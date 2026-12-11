package com.dungeonplugin.instance;

import com.dungeonplugin.model.RewardTable;
import com.dungeonplugin.util.ItemFactory;
import com.dungeonplugin.util.Util;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.Map;
import java.util.Random;

final class Loot {
    private Loot() {}

    /** Fills an inventory with weighted treasure-loot rolls from the dungeon definition. */
    static void fill(DungeonInstance inst, Inventory inv, double rollMult) {
        Random r = inst.rnd;
        if (inst.def.treasureLoot.isEmpty()) return;
        int rolls = (int) Math.max(1, Math.round(Util.rollRange(inst.def.treasureRolls, r, 3) * rollMult));
        for (int i = 0; i < rolls; i++) {
            Map<String, Object> e = Util.pickWeighted(inst.def.treasureLoot, RewardTable::weight, r);
            if (e == null) continue;
            ItemStack it = ItemFactory.build(e, inst.modReward, r);
            int slot = r.nextInt(inv.getSize());
            for (int t = 0; t < inv.getSize() && inv.getItem(slot) != null; t++) slot = (slot + 1) % inv.getSize();
            if (inv.getItem(slot) == null) inv.setItem(slot, it); else inv.addItem(it);
        }
    }
}

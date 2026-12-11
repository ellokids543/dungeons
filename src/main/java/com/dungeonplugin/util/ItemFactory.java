package com.dungeonplugin.util;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.*;

/** Builds item stacks from config maps: material, amount (5 or "3-6"), name, lore, enchants. */
public final class ItemFactory {
    private ItemFactory() {}

    public static int amount(Map<String, Object> m, Random r) {
        return Math.max(1, Util.rollRange(m.get("amount"), r, 1));
    }

    public static ItemStack build(Map<String, Object> m, double mult, Random r) {
        Material mat = Util.mat(Util.str(m, "material", "STONE"), Material.STONE);
        if (!mat.isItem() || mat.isAir()) mat = Material.STONE;
        int amt = Math.max(1, (int) Math.round(amount(m, r) * Math.max(0.1, mult)));
        amt = Math.min(amt, mat.getMaxStackSize());
        ItemStack it = new ItemStack(mat, amt);
        ItemMeta meta = it.getItemMeta();
        if (meta == null) return it;
        Object name = m.get("name");
        if (name != null) meta.displayName(Msg.noItalic(String.valueOf(name)));
        if (m.get("lore") instanceof List<?> l) {
            List<net.kyori.adventure.text.Component> lore = new ArrayList<>();
            for (Object o : l) lore.add(Msg.noItalic(String.valueOf(o)));
            meta.lore(lore);
        }
        if (m.get("enchants") instanceof Map<?, ?> em) {
            for (Map.Entry<?, ?> e : em.entrySet()) {
                Enchantment ench = Registry.ENCHANTMENT.get(NamespacedKey.minecraft(String.valueOf(e.getKey()).toLowerCase()));
                if (ench != null && e.getValue() instanceof Number lvl) meta.addEnchant(ench, lvl.intValue(), true);
            }
        }
        it.setItemMeta(meta);
        return it;
    }
}

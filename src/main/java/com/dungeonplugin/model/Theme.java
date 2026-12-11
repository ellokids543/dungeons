package com.dungeonplugin.model;

import com.dungeonplugin.util.Util;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;

public record Theme(String id, Material floor, Material floor2, Material wall, Material ceiling, Material pillar,
                    Material accent, Material light, Material frame) {
    public static Theme from(String id, ConfigurationSection s) {
        return new Theme(id,
                Util.mat(s.getString("floor"), Material.STONE_BRICKS),
                Util.mat(s.getString("floor2"), Material.CRACKED_STONE_BRICKS),
                Util.mat(s.getString("wall"), Material.STONE_BRICKS),
                Util.mat(s.getString("ceiling"), Material.STONE_BRICKS),
                Util.mat(s.getString("pillar"), Material.POLISHED_ANDESITE),
                Util.mat(s.getString("accent"), Material.CHISELED_STONE_BRICKS),
                Util.mat(s.getString("light"), Material.SEA_LANTERN),
                Util.mat(s.getString("frame"), Material.CHISELED_STONE_BRICKS));
    }
}

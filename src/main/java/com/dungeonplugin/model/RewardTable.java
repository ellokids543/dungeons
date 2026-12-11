package com.dungeonplugin.model;

import com.dungeonplugin.util.Util;
import org.bukkit.configuration.ConfigurationSection;

import java.util.*;

/** guaranteed entries are always given; "rolls" entries are drawn (with replacement) from the weighted pool. */
public final class RewardTable {
    public final List<Map<String, Object>> guaranteed;
    public final List<Map<String, Object>> pool;
    public final Object rolls;

    public RewardTable(List<Map<String, Object>> guaranteed, List<Map<String, Object>> pool, Object rolls) {
        this.guaranteed = guaranteed; this.pool = pool; this.rolls = rolls;
    }

    public static RewardTable from(ConfigurationSection s) {
        if (s == null) return new RewardTable(List.of(), List.of(), 0);
        return new RewardTable(Util.mapList(s.getList("guaranteed")), Util.mapList(s.getList("pool")),
                s.get("rolls", 0));
    }

    public static int weight(Map<String, Object> e) { return (int) Util.num(e, "weight", 1); }
}

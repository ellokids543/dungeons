package com.dungeonplugin.model;

import com.dungeonplugin.util.Util;

import java.util.List;
import java.util.Map;

public final class AbilitySpec {
    public final String type;
    public final int cooldownTicks, weight;
    public final Map<String, Object> p;

    public AbilitySpec(Map<String, Object> m) {
        this.type = Util.str(m, "type", "SLAM").toUpperCase();
        this.cooldownTicks = (int) (Util.num(m, "cooldown", 10) * 20);
        this.weight = (int) Util.num(m, "weight", 1);
        this.p = m;
    }

    public double d(String k, double def) { return Util.num(p, k, def); }
    public int i(String k, int def) { return (int) Util.num(p, k, def); }
    public String s(String k, String def) { return Util.str(p, k, def); }
    public List<?> list(String k) { return p.get(k) instanceof List<?> l ? l : List.of(); }
}

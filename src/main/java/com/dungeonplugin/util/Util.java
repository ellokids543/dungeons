package com.dungeonplugin.util;

import org.bukkit.Material;

import java.util.*;
import java.util.function.ToIntFunction;

public final class Util {
    private Util() {}

    public static Material mat(String s, Material def) {
        if (s == null) return def;
        Material m = Material.matchMaterial(s.trim());
        return m == null ? def : m;
    }

    public static <T> T pickWeighted(List<T> list, ToIntFunction<T> weight, Random r) {
        if (list.isEmpty()) return null;
        int total = 0;
        for (T t : list) total += Math.max(0, weight.applyAsInt(t));
        if (total <= 0) return list.get(r.nextInt(list.size()));
        int roll = r.nextInt(total);
        for (T t : list) {
            roll -= Math.max(0, weight.applyAsInt(t));
            if (roll < 0) return t;
        }
        return list.get(list.size() - 1);
    }

    /** Accepts 5, "3-6" or [3, 6]. */
    public static int[] range(Object o, int defMin, int defMax) {
        try {
            if (o instanceof Number n) return new int[]{n.intValue(), n.intValue()};
            if (o instanceof List<?> l && l.size() >= 2)
                return new int[]{((Number) l.get(0)).intValue(), ((Number) l.get(1)).intValue()};
            if (o instanceof String s) {
                String[] p = s.split("-");
                int a = Integer.parseInt(p[0].trim());
                int b = p.length > 1 ? Integer.parseInt(p[1].trim()) : a;
                return new int[]{Math.min(a, b), Math.max(a, b)};
            }
        } catch (RuntimeException ignored) { }
        return new int[]{defMin, defMax};
    }

    public static int rollRange(Object o, Random r, int def) {
        int[] v = range(o, def, def);
        return v[0] + (v[1] > v[0] ? r.nextInt(v[1] - v[0] + 1) : 0);
    }

    public static Map<String, Object> strMap(Map<?, ?> m) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<?, ?> e : m.entrySet()) out.put(String.valueOf(e.getKey()), e.getValue());
        return out;
    }

    public static List<Map<String, Object>> mapList(List<?> raw) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (raw == null) return out;
        for (Object o : raw) if (o instanceof Map<?, ?> m) out.add(strMap(m));
        return out;
    }

    public static double num(Map<String, Object> m, String k, double def) {
        Object o = m.get(k);
        return o instanceof Number n ? n.doubleValue() : def;
    }

    public static String str(Map<String, Object> m, String k, String def) {
        Object o = m.get(k);
        return o == null ? def : String.valueOf(o);
    }

    public static double[] doubles(List<?> l, double[] def, int n) {
        double[] out = new double[n];
        for (int i = 0; i < n; i++) {
            double v = def[Math.min(i, def.length - 1)];
            if (l != null && !l.isEmpty()) {
                Object o = l.get(Math.min(i, l.size() - 1));
                if (o instanceof Number x) v = x.doubleValue();
            }
            out[i] = v;
        }
        return out;
    }

    public static String duration(long ms) {
        long s = Math.max(0, ms / 1000);
        long h = s / 3600, m = (s % 3600) / 60;
        if (h > 0) return h + "h " + m + "m";
        if (m > 0) return m + "m " + (s % 60) + "s";
        return s + "s";
    }
}

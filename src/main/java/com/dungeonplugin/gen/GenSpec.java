package com.dungeonplugin.gen;

/**
 * Parameters for one generation. minMain/maxMain count main-path rooms including start and boss, excluding
 * corridors. Side rooms (treasure/puzzle) are extra.
 */
public record GenSpec(int minMain, int maxMain, int elites, int minibosses, int treasure, int puzzle,
                      double corridorChance, String theme, int extent, int maxAttempts) {
    public GenSpec {
        if (minMain < 2) throw new IllegalArgumentException("min rooms must be >= 2");
        if (maxMain < minMain) throw new IllegalArgumentException("max rooms < min rooms");
        if (extent < 4) throw new IllegalArgumentException("extent too small");
    }
}

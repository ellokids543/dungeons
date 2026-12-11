package com.dungeonplugin.gen;

import java.util.*;

/**
 * Immutable description of a reusable room. Rooms occupy whole 16x16 cells and all doors sit on the
 * centre of a cell edge on the outer boundary of the footprint, so any two rooms whose doors face each
 * other line up perfectly by construction.
 */
public final class RoomTemplate {
    public static final int MAX_CELLS = 4;

    public record Shape(int w, int h, List<Door> doors) {}

    public final String id;
    public final RoomType type;
    public final int cellsX, cellsZ, height, weight, chests;
    public final List<Door> doors;
    public final Set<String> themes;
    public final List<String> decor;
    public final String blockFile; // null = procedural room
    private final Shape[] shapes = new Shape[4];

    public RoomTemplate(String id, RoomType type, int cellsX, int cellsZ, int height, int weight, int chests,
                        List<Door> doors, Collection<String> themes, List<String> decor, String blockFile) {
        if (cellsX < 1 || cellsZ < 1 || cellsX > MAX_CELLS || cellsZ > MAX_CELLS)
            throw new IllegalArgumentException("cells must be between 1 and " + MAX_CELLS);
        if (height < 7 || height > 40) throw new IllegalArgumentException("height must be between 7 and 40");
        if (weight < 1) throw new IllegalArgumentException("weight must be >= 1");
        this.id = id; this.type = type; this.cellsX = cellsX; this.cellsZ = cellsZ; this.height = height;
        this.weight = weight; this.chests = Math.max(0, Math.min(4, chests));
        this.doors = List.copyOf(doors);
        Set<String> t = new HashSet<>();
        for (String s : themes) t.add(s.toLowerCase());
        this.themes = Set.copyOf(t);
        this.decor = List.copyOf(decor);
        this.blockFile = blockFile;
        Set<Door> seen = new HashSet<>();
        for (Door d : doors) {
            if (d.cx() < 0 || d.cz() < 0 || d.cx() >= cellsX || d.cz() >= cellsZ)
                throw new IllegalArgumentException("door " + d.serialize() + " outside footprint");
            boolean edge = switch (d.side()) {
                case N -> d.cz() == 0;
                case S -> d.cz() == cellsZ - 1;
                case W -> d.cx() == 0;
                case E -> d.cx() == cellsX - 1;
            };
            if (!edge) throw new IllegalArgumentException("door " + d.serialize() + " is not on the outer edge");
            if (!seen.add(d)) throw new IllegalArgumentException("duplicate door " + d.serialize());
        }
        Shape s = new Shape(cellsX, cellsZ, this.doors);
        shapes[0] = s;
        for (int q = 1; q < 4; q++) {
            List<Door> rd = new ArrayList<>();
            for (Door d : s.doors()) rd.add(d.rotateCw(s.w(), s.h()));
            s = new Shape(s.h(), s.w(), List.copyOf(rd));
            shapes[q] = s;
        }
    }

    /** Shape after q clockwise quarter turns. */
    public Shape shape(int q) { return shapes[q & 3]; }

    public boolean allowedIn(String theme) {
        return themes.isEmpty() || themes.contains("all") || themes.contains(theme.toLowerCase());
    }

    @Override public String toString() { return id + "(" + type + " " + cellsX + "x" + cellsZ + ")"; }
}

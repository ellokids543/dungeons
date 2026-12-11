package com.dungeonplugin.gen;

import java.util.*;

/** A generated dungeon layout on the cell grid. */
public final class Layout {
    public record Connection(int roomA, int doorA, int roomB, int doorB) {}

    public final long seed;
    public final List<PlacedRoom> rooms = new ArrayList<>();
    public final List<Integer> mainPath = new ArrayList<>();
    public int attemptsUsed;
    private final Map<Long, Integer> cells = new HashMap<>();

    public Layout(long seed) { this.seed = seed; }

    static long key(int x, int z) { return (((long) x) << 32) ^ (z & 0xffffffffL); }

    public int roomAt(int cx, int cz) { return cells.getOrDefault(key(cx, cz), -1); }

    boolean fits(RoomTemplate.Shape s, int ox, int oz, int extent) {
        for (int x = 0; x < s.w(); x++)
            for (int z = 0; z < s.h(); z++) {
                int cx = ox + x, cz = oz + z;
                if (Math.abs(cx) > extent || Math.abs(cz) > extent) return false;
                if (cells.containsKey(key(cx, cz))) return false;
            }
        return true;
    }

    PlacedRoom place(RoomTemplate t, int rot, int ox, int oz) {
        PlacedRoom r = new PlacedRoom(rooms.size(), t, rot, ox, oz);
        rooms.add(r);
        for (int x = 0; x < r.w(); x++) for (int z = 0; z < r.h(); z++) cells.put(key(ox + x, oz + z), r.index);
        return r;
    }

    /** Removes the most recently placed room (LIFO only) and releases its links. */
    void unplaceLast() {
        PlacedRoom r = rooms.remove(rooms.size() - 1);
        for (int d = 0; d < r.doorCount(); d++) {
            if (r.linkRoom[d] >= 0) {
                PlacedRoom o = rooms.get(r.linkRoom[d]);
                o.linkRoom[r.linkDoor[d]] = -1; o.linkDoor[r.linkDoor[d]] = -1;
            }
        }
        for (int x = 0; x < r.w(); x++) for (int z = 0; z < r.h(); z++) cells.remove(key(r.ox + x, r.oz + z));
    }

    static void link(PlacedRoom a, int da, PlacedRoom b, int db) {
        a.linkRoom[da] = b.index; a.linkDoor[da] = db;
        b.linkRoom[db] = a.index; b.linkDoor[db] = da;
    }

    public PlacedRoom first(RoomType t) {
        for (PlacedRoom r : rooms) if (r.type() == t) return r;
        return null;
    }

    public List<Connection> connections() {
        List<Connection> out = new ArrayList<>();
        for (PlacedRoom r : rooms)
            for (int d = 0; d < r.doorCount(); d++)
                if (r.linkRoom[d] > r.index) out.add(new Connection(r.index, d, r.linkRoom[d], r.linkDoor[d]));
        return out;
    }

    public int count(RoomType t) {
        int n = 0;
        for (PlacedRoom r : rooms) if (r.type() == t) n++;
        return n;
    }

    /** Rooms excluding corridors. */
    public int roomCountNoCorridors() { return rooms.size() - count(RoomType.CORRIDOR); }

    public String ascii() {
        int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (PlacedRoom r : rooms) {
            minX = Math.min(minX, r.ox); minZ = Math.min(minZ, r.oz);
            maxX = Math.max(maxX, r.ox + r.w() - 1); maxZ = Math.max(maxZ, r.oz + r.h() - 1);
        }
        int W = (maxX - minX + 1) * 2 + 1, H = (maxZ - minZ + 1) * 2 + 1;
        char[][] g = new char[H][W];
        for (char[] row : g) Arrays.fill(row, ' ');
        for (PlacedRoom r : rooms) {
            char c = switch (r.type()) {
                case START -> 'S'; case COMBAT -> 'c'; case ELITE -> 'E'; case TREASURE -> 'T';
                case PUZZLE -> 'P'; case MINIBOSS -> 'M'; case BOSS -> 'B'; case CORRIDOR -> '+';
            };
            for (int x = 0; x < r.w(); x++) for (int z = 0; z < r.h(); z++)
                g[(r.oz + z - minZ) * 2 + 1][(r.ox + x - minX) * 2 + 1] = c;
        }
        for (Connection k : connections()) {
            PlacedRoom a = rooms.get(k.roomA());
            int ax = (a.doorCellX(k.doorA()) - minX) * 2 + 1, az = (a.doorCellZ(k.doorA()) - minZ) * 2 + 1;
            Side s = a.doorSide(k.doorA());
            g[az + s.dz][ax + s.dx] = s.dx != 0 ? '-' : '|';
        }
        StringBuilder sb = new StringBuilder();
        for (char[] row : g) sb.append(new String(row).stripTrailing()).append('\n');
        return sb.toString();
    }
}

package com.dungeonplugin.gen;

import java.util.*;

/** Independent structural validation of a layout. An empty result means the layout is safe to build. */
public final class LayoutValidator {
    private LayoutValidator() {}

    public static List<String> validate(Layout L, GenSpec spec) {
        List<String> err = new ArrayList<>();
        if (L.rooms.isEmpty()) { err.add("no rooms"); return err; }
        if (L.count(RoomType.START) != 1) err.add("expected exactly 1 start room");
        if (L.count(RoomType.BOSS) != 1) err.add("expected exactly 1 boss room");
        int main = L.mainPath.size();
        long mainNoCorr = L.mainPath.stream().filter(i -> L.rooms.get(i).type() != RoomType.CORRIDOR).count();
        if (mainNoCorr < spec.minMain() || mainNoCorr > spec.maxMain())
            err.add("main room count " + mainNoCorr + " outside " + spec.minMain() + ".." + spec.maxMain());

        // overlap check from scratch
        Map<Long, Integer> seen = new HashMap<>();
        for (PlacedRoom r : L.rooms)
            for (int x = 0; x < r.w(); x++) for (int z = 0; z < r.h(); z++) {
                Integer prev = seen.put(Layout.key(r.ox + x, r.oz + z), r.index);
                if (prev != null) err.add("rooms " + prev + " and " + r.index + " overlap at " + (r.ox + x) + "," + (r.oz + z));
            }

        // link symmetry + alignment
        for (PlacedRoom a : L.rooms) {
            for (int d = 0; d < a.doorCount(); d++) {
                if (a.linkRoom[d] < 0) continue;
                if (a.linkRoom[d] >= L.rooms.size()) { err.add("dangling link in room " + a.index); continue; }
                PlacedRoom b = L.rooms.get(a.linkRoom[d]);
                int e = a.linkDoor[d];
                if (e < 0 || e >= b.doorCount()) { err.add("bad door index room " + a.index); continue; }
                if (b.linkRoom[e] != a.index || b.linkDoor[e] != d) err.add("asymmetric link " + a.index + "<->" + b.index);
                Side s = a.doorSide(d);
                if (b.doorSide(e) != s.opposite()) err.add("door sides do not face each other " + a.index + "<->" + b.index);
                if (a.doorCellX(d) + s.dx != b.doorCellX(e) || a.doorCellZ(d) + s.dz != b.doorCellZ(e))
                    err.add("door cells not adjacent " + a.index + "<->" + b.index);
            }
        }

        // connectivity: every room reachable from start, boss reachable
        PlacedRoom start = L.first(RoomType.START), boss = L.first(RoomType.BOSS);
        if (start != null) {
            boolean[] vis = new boolean[L.rooms.size()];
            ArrayDeque<Integer> q = new ArrayDeque<>();
            q.add(start.index); vis[start.index] = true;
            while (!q.isEmpty()) {
                PlacedRoom r = L.rooms.get(q.poll());
                for (int d = 0; d < r.doorCount(); d++) {
                    int n = r.linkRoom[d];
                    if (n >= 0 && !vis[n]) { vis[n] = true; q.add(n); }
                }
            }
            for (PlacedRoom r : L.rooms) if (!vis[r.index]) err.add("room " + r.index + " (" + r.template.id + ") unreachable");
            if (boss != null && !vis[boss.index]) err.add("boss unreachable");
        }

        // main path must be a contiguous linked chain from start to boss
        if (main < 2) err.add("main path too short");
        else {
            for (int i = 0; i + 1 < main; i++) {
                PlacedRoom a = L.rooms.get(L.mainPath.get(i)), b = L.rooms.get(L.mainPath.get(i + 1));
                boolean linked = false;
                for (int d = 0; d < a.doorCount(); d++) if (a.linkRoom[d] == b.index) linked = true;
                if (!linked) err.add("main path break between " + a.index + " and " + b.index);
            }
            if (start != null && L.mainPath.get(0) != start.index) err.add("main path does not begin at start");
            if (boss != null && L.mainPath.get(main - 1) != boss.index) err.add("main path does not end at boss");
        }
        if (L.count(RoomType.ELITE) < spec.elites()) err.add("missing elite rooms");
        if (L.count(RoomType.MINIBOSS) < spec.minibosses()) err.add("missing mini-boss rooms");
        if (L.count(RoomType.TREASURE) < spec.treasure()) err.add("missing treasure rooms");
        if (L.count(RoomType.PUZZLE) < spec.puzzle()) err.add("missing puzzle rooms");
        // boss room and start room must not be a pass-through for side rooms (boss is a terminal)
        if (boss != null) {
            int links = 0;
            for (int d = 0; d < boss.doorCount(); d++) if (boss.linkRoom[d] >= 0) links++;
            if (links != 1) err.add("boss room must have exactly one connection (has " + links + ")");
        }
        return err;
    }
}

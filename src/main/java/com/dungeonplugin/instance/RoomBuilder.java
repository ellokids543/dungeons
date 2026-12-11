package com.dungeonplugin.instance;

import com.dungeonplugin.gen.PlacedRoom;
import com.dungeonplugin.gen.RoomType;
import com.dungeonplugin.gen.Side;
import com.dungeonplugin.model.RoomBlocks;
import com.dungeonplugin.model.Theme;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;

import java.util.Random;

/** Turns a placed room into a block grid (procedural shell + decor, or a captured block file) and carves doors. */
final class RoomBuilder {
    static final Material[] PAD_COLORS = {Material.RED_CONCRETE, Material.BLUE_CONCRETE, Material.LIME_CONCRETE, Material.YELLOW_CONCRETE};
    static final String[] PAD_NAMES = {"<red>RED", "<blue>BLUE", "<green>GREEN", "<yellow>YELLOW"};

    private RoomBuilder() {}

    static RoomGrid build(DungeonInstance inst, PlacedRoom r, Theme th, RoomBlocks cap, Random rnd) {
        int W = r.w() * 16, D = r.h() * 16, Hh = r.template.height;
        BlockData air = Material.AIR.createBlockData();
        RoomGrid g = new RoomGrid(r, inst.minX(r), DungeonInstance.FLOOR_Y, inst.minZ(r), W, Hh + 1, D, air);
        if (cap != null) paste(g, cap, r.rotation);
        else procedural(g, r, th, rnd);

        if (r.type() == RoomType.TREASURE && cap == null) {
            int n = Math.min(4, r.template.chests);
            int[][] pos = {{3, 3}, {W - 4, 3}, {3, D - 4}, {W - 4, D - 4}};
            for (int i = 0; i < n; i++) {
                int[] p = pos[i];
                BlockData chest = Material.CHEST.createBlockData();
                if (chest instanceof Directional dir) dir.setFacing(p[0] < W / 2 ? BlockFace.EAST : BlockFace.WEST);
                g.set(p[0], 1, p[1], chest);
            }
        }
        if (r.type() == RoomType.TREASURE)
            for (int y = 0; y < g.H; y++) for (int z = 0; z < D; z++) for (int x = 0; x < W; x++)
                if (g.get(x, y, z).getMaterial() == Material.CHEST) g.chests.add(new int[]{x, y, z});
        if (r.type() == RoomType.PUZZLE) {
            int[][] pads = padCenters(W, D);
            for (int i = 0; i < 4; i++)
                for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++)
                    g.set(pads[i][0] + dx, 0, pads[i][1] + dz, PAD_COLORS[i].createBlockData());
        }
        return g;
    }

    /** Local block coordinates of the four puzzle pads. */
    static int[][] padCenters(int W, int D) {
        int cx = W / 2, cz = D / 2;
        return new int[][]{{cx - 5, cz - 5}, {cx + 5, cz - 5}, {cx - 5, cz + 5}, {cx + 5, cz + 5}};
    }

    private static void paste(RoomGrid g, RoomBlocks cap, int q) {
        for (int y = 0; y < cap.h; y++)
            for (int z0 = 0; z0 < cap.d; z0++)
                for (int x0 = 0; x0 < cap.w; x0++) {
                    int x = x0, z = z0, w = cap.w, d = cap.d;
                    for (int k = 0; k < q; k++) { int nx = d - 1 - z, nz = x; x = nx; z = nz; int t = w; w = d; d = t; }
                    g.set(x, y, z, cap.block(cap.at(x0, y, z0), q));
                }
    }

    private static void procedural(RoomGrid g, PlacedRoom r, Theme th, Random rnd) {
        int W = g.W, D = g.D, Hh = r.template.height;
        BlockData floorA = th.floor().createBlockData(), floorB = th.floor2().createBlockData(),
                wall = th.wall().createBlockData(), ceil = th.ceiling().createBlockData(),
                pillar = th.pillar().createBlockData(), light = th.light().createBlockData(),
                accent = th.accent().createBlockData();
        for (int x = 0; x < W; x++) for (int z = 0; z < D; z++) {
            g.set(x, 0, z, (((x >> 2) + (z >> 2)) & 1) == 0 ? floorA : (rnd.nextInt(5) == 0 ? floorB : floorA));
            g.set(x, Hh, z, ((x % 8 == 4) && (z % 8 == 4)) ? light : ceil);
        }
        for (int y = 1; y < Hh; y++) {
            for (int x = 0; x < W; x++) { g.set(x, y, 0, wall); g.set(x, y, D - 1, wall); }
            for (int z = 0; z < D; z++) { g.set(0, y, z, wall); g.set(W - 1, y, z, wall); }
        }
        for (int x = 0; x < W; x++) { g.set(x, 1, 0, accent); g.set(x, 1, D - 1, accent); }
        for (int z = 0; z < D; z++) { g.set(0, 1, z, accent); g.set(W - 1, 1, z, accent); }

        for (String decor : r.template.decor) {
            switch (decor.toLowerCase()) {
                case "pillars" -> {
                    for (int cx = 0; cx < r.w(); cx++) for (int cz = 0; cz < r.h(); cz++)
                        for (int[] o : new int[][]{{4, 4}, {11, 4}, {4, 11}, {11, 11}})
                            for (int y = 1; y < Hh; y++) g.set(cx * 16 + o[0], y, cz * 16 + o[1], pillar);
                }
                case "braziers" -> {
                    BlockData base = Material.NETHERRACK.createBlockData(), fire = Material.FIRE.createBlockData();
                    for (int[] c : new int[][]{{2, 2}, {W - 3, 2}, {2, D - 3}, {W - 3, D - 3}}) {
                        g.set(c[0], 1, c[1], base);
                        g.set(c[0], 2, c[1], fire);
                    }
                }
                case "cobwebs" -> {
                    BlockData web = Material.COBWEB.createBlockData();
                    for (int[] c : new int[][]{{1, 1}, {W - 2, 1}, {1, D - 2}, {W - 2, D - 2}})
                        for (int y = Hh - 2; y < Hh; y++) if (rnd.nextInt(10) < 7) g.set(c[0], y, c[1], web);
                }
                case "rubble" -> {
                    int count = (W * D) / 90;
                    for (int i = 0; i < count; i++) {
                        int x = 3 + rnd.nextInt(W - 6), z = 3 + rnd.nextInt(D - 6);
                        int lx = x % 16, lz = z % 16;
                        if ((lx >= 5 && lx <= 10) || (lz >= 5 && lz <= 10)) continue; // keep the door lanes clear
                        g.set(x, 1, z, wall);
                    }
                }
                default -> { }
            }
        }
    }

    /** Opens the doorway for door d of room r in its grid and adds a frame around it. */
    static void carve(RoomGrid g, PlacedRoom r, int d, Theme th) {
        BlockData frame = th.frame().createBlockData(), air = Material.AIR.createBlockData();
        int lcx = (r.doorCellX(d) - r.ox) * 16, lcz = (r.doorCellZ(d) - r.oz) * 16;
        Side s = r.doorSide(d);
        for (int a = 5; a <= 10; a++)
            for (int y = 1; y <= 5; y++) {
                boolean opening = a >= 6 && a <= 9 && y <= 4;
                int x, z;
                switch (s) {
                    case N -> { x = lcx + a; z = lcz; }
                    case S -> { x = lcx + a; z = lcz + 15; }
                    case W -> { x = lcx; z = lcz + a; }
                    default -> { x = lcx + 15; z = lcz + a; }
                }
                g.set(x, y, z, opening ? air : frame);
            }
    }
}

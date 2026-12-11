package com.dungeonplugin.instance;

import com.dungeonplugin.DungeonPlugin;
import com.dungeonplugin.config.ConfigManager;
import com.dungeonplugin.gen.Layout;
import com.dungeonplugin.gen.PlacedRoom;
import com.dungeonplugin.gen.Side;
import org.bukkit.Chunk;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Time-sliced construction of a whole dungeon in the instance world. Runs on the main thread, a few ms per tick. */
final class BuildJob {
    private enum Phase { GRIDS, CARVE, APPLY, POST, DONE }

    private final DungeonPlugin pl;
    private final DungeonInstance inst;
    private final ConfigManager cfg;
    private final boolean dirty;
    private final List<RoomGrid> grids = new ArrayList<>();
    private Phase phase = Phase.GRIDS;
    private int gridIdx;

    BuildJob(DungeonPlugin pl, DungeonInstance inst, boolean dirty) {
        this.pl = pl; this.inst = inst; this.cfg = pl.config(); this.dirty = dirty;
    }

    /** @return true when finished. Throws on unrecoverable problems. */
    boolean step(long deadlineNanos) {
        Layout L = inst.layout;
        while (System.nanoTime() < deadlineNanos && phase != Phase.DONE) {
            switch (phase) {
                case GRIDS -> {
                    PlacedRoom r = L.rooms.get(gridIdx);
                    Random rnd = new Random(L.seed + r.index * 7919L);
                    RoomGrid g = RoomBuilder.build(inst, r, inst.theme, cfg.captured.get(r.template.id), rnd);
                    grids.add(g);
                    claimChunks(g);
                    if (++gridIdx >= L.rooms.size()) phase = Phase.CARVE;
                }
                case CARVE -> {
                    for (Layout.Connection c : L.connections()) {
                        PlacedRoom a = L.rooms.get(c.roomA()), b = L.rooms.get(c.roomB());
                        RoomBuilder.carve(grids.get(a.index), a, c.doorA(), inst.theme);
                        RoomBuilder.carve(grids.get(b.index), b, c.doorB(), inst.theme);
                    }
                    gridIdx = 0;
                    phase = Phase.APPLY;
                }
                case APPLY -> {
                    if (gridIdx >= grids.size()) { phase = Phase.POST; break; }
                    RoomGrid g = grids.get(gridIdx);
                    int n = 0;
                    while (g.cursor < g.cells.length) {
                        int i = g.cursor++;
                        BlockData bd = g.cells[i];
                        if (!dirty && bd.getMaterial().isAir()) continue;
                        int x = i % g.W, z = (i / g.W) % g.D, y = i / (g.W * g.D);
                        inst.world.getBlockAt(g.x0 + x, g.y0 + y, g.z0 + z).setBlockData(bd, false);
                        if ((++n & 255) == 0 && System.nanoTime() >= deadlineNanos) return false;
                    }
                    gridIdx++;
                }
                case POST -> {
                    for (RoomGrid g : grids)
                        for (int[] c : g.chests) {
                            Block b = inst.world.getBlockAt(g.x0 + c[0], g.y0 + c[1], g.z0 + c[2]);
                            if (b.getState() instanceof Chest ch) Loot.fill(inst, ch.getBlockInventory(), 1.0);
                        }
                    phase = Phase.DONE;
                }
                default -> { }
            }
        }
        return phase == Phase.DONE;
    }

    private void claimChunks(RoomGrid g) {
        World w = inst.world;
        int cx0 = Math.floorDiv(g.x0, 16), cz0 = Math.floorDiv(g.z0, 16);
        for (int cx = cx0; cx < cx0 + g.W / 16; cx++)
            for (int cz = cz0; cz < cz0 + g.D / 16; cz++)
                if (inst.tickets.add(DungeonInstance.chunkKey(cx, cz))) {
                    w.addPluginChunkTicket(cx, cz, pl);
                    Chunk ch = w.getChunkAt(cx, cz);
                    for (Entity e : ch.getEntities()) if (!(e instanceof Player)) e.remove();
                }
    }

    /** Post-build walkability check of every connection. Returns a list of problems (empty = OK). */
    List<String> verify() {
        List<String> errs = new ArrayList<>();
        World w = inst.world;
        for (Layout.Connection c : inst.layout.connections()) {
            PlacedRoom a = inst.layout.rooms.get(c.roomA());
            int d = c.doorA();
            int cellX = a.doorCellX(d), cellZ = a.doorCellZ(d);
            Side s = a.doorSide(d);
            for (int row = 0; row < 2; row++)
                for (int k = 6; k <= 9; k++) {
                    int x, z;
                    switch (s) {
                        case N -> { x = inst.baseX + cellX * 16 + k; z = inst.baseZ + cellZ * 16; }
                        case S -> { x = inst.baseX + cellX * 16 + k; z = inst.baseZ + cellZ * 16 + 15; }
                        case W -> { x = inst.baseX + cellX * 16; z = inst.baseZ + cellZ * 16 + k; }
                        default -> { x = inst.baseX + cellX * 16 + 15; z = inst.baseZ + cellZ * 16 + k; }
                    }
                    x += s.dx * row; z += s.dz * row;
                    if (!w.getBlockAt(x, DungeonInstance.FLOOR_Y, z).getType().isSolid())
                        errs.add("no floor in doorway " + c + " at " + x + "," + z);
                    for (int y = 1; y <= 4; y++) {
                        Block b = w.getBlockAt(x, DungeonInstance.FLOOR_Y + y, z);
                        if (!b.isPassable() || b.isLiquid()) errs.add("blocked doorway " + c + " at " + x + "," + (DungeonInstance.FLOOR_Y + y) + "," + z);
                    }
                    if (errs.size() > 5) return errs;
                }
        }
        return errs;
    }
}

package com.dungeonplugin.instance;

import com.dungeonplugin.gen.PlacedRoom;
import org.bukkit.block.data.BlockData;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** In-memory block grid of one room; applied to the world in time-sliced batches. */
final class RoomGrid {
    final PlacedRoom room;
    final int x0, y0, z0, W, H, D;
    final BlockData[] cells;
    final List<int[]> chests = new ArrayList<>(); // local coordinates
    int cursor;

    RoomGrid(PlacedRoom room, int x0, int y0, int z0, int W, int H, int D, BlockData fill) {
        this.room = room; this.x0 = x0; this.y0 = y0; this.z0 = z0; this.W = W; this.H = H; this.D = D;
        this.cells = new BlockData[W * H * D];
        Arrays.fill(cells, fill);
    }

    void set(int x, int y, int z, BlockData b) {
        if (x < 0 || y < 0 || z < 0 || x >= W || y >= H || z >= D) return;
        cells[(y * D + z) * W + x] = b;
    }

    BlockData get(int x, int y, int z) { return cells[(y * D + z) * W + x]; }
}

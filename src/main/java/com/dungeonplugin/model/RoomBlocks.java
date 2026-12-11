package com.dungeonplugin.model;

import org.bukkit.Bukkit;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.structure.StructureRotation;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** A captured block region (room template contents) stored as a gzip file with a block-data palette. */
public final class RoomBlocks {
    private static final int MAGIC = 0xD6E0_0001;
    public final int w, h, d;
    private final String[] palette;
    private final int[] data; // index = (y*d + z)*w + x
    private final BlockData[][] cache = new BlockData[4][];

    public RoomBlocks(int w, int h, int d, String[] palette, int[] data) {
        this.w = w; this.h = h; this.d = d; this.palette = palette; this.data = data;
    }

    public int at(int x, int y, int z) { return data[(y * d + z) * w + x]; }

    /** Palette entry rotated by q clockwise quarter turns. */
    public BlockData block(int idx, int q) {
        q &= 3;
        if (cache[q] == null) {
            BlockData[] arr = new BlockData[palette.length];
            for (int i = 0; i < arr.length; i++) {
                BlockData b = Bukkit.createBlockData(palette[i]);
                for (int k = 0; k < q; k++) b = b.rotate(StructureRotation.CLOCKWISE_90);
                arr[i] = b;
            }
            cache[q] = arr;
        }
        return cache[q][idx];
    }

    public void save(Path file) throws IOException {
        Files.createDirectories(file.getParent());
        try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(Files.newOutputStream(file)))) {
            out.writeInt(MAGIC); out.writeInt(w); out.writeInt(h); out.writeInt(d);
            out.writeInt(palette.length);
            for (String s : palette) out.writeUTF(s);
            for (int v : data) out.writeInt(v);
        }
    }

    public static RoomBlocks load(Path file) throws IOException {
        try (DataInputStream in = new DataInputStream(new GZIPInputStream(Files.newInputStream(file)))) {
            if (in.readInt() != MAGIC) throw new IOException("not a room file");
            int w = in.readInt(), h = in.readInt(), d = in.readInt();
            String[] pal = new String[in.readInt()];
            for (int i = 0; i < pal.length; i++) pal[i] = in.readUTF();
            int[] data = new int[w * h * d];
            for (int i = 0; i < data.length; i++) data[i] = in.readInt();
            return new RoomBlocks(w, h, d, pal, data);
        }
    }
}

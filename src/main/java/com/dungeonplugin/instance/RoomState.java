package com.dungeonplugin.instance;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Runtime state of one placed room. */
public final class RoomState {
    public boolean triggered, cleared, lootPlaced;
    public final Set<UUID> mobs = new HashSet<>();
    // puzzle
    public int[] sequence;
    public int progress, lastPad = -1;
    public boolean solved;
    public long lastHint;
}

package com.dungeonplugin.instance;

import com.dungeonplugin.boss.BossController;
import com.dungeonplugin.gen.Layout;
import com.dungeonplugin.gen.PlacedRoom;
import com.dungeonplugin.model.*;
import org.bukkit.Location;
import org.bukkit.World;

import java.util.*;

/** One isolated, private run of a dungeon. All fields are only touched from the main thread. */
public final class DungeonInstance {
    public enum State { BUILDING, RUNNING, ENDING }

    public static final int FLOOR_Y = 64;

    public final UUID id = UUID.randomUUID();
    public final DungeonDef def;
    public final BossDef bossDef;
    public final Theme theme;
    public final Layout layout;
    public final World world;
    public final int slot, baseX, baseZ;
    public final UUID partyId, leader;
    public final Random rnd = new Random();
    public State state = State.BUILDING;
    public boolean bypassAttempts;

    public final Set<UUID> participants = new LinkedHashSet<>();
    public final Set<UUID> active = new LinkedHashSet<>();
    public final Set<UUID> forfeited = new HashSet<>();
    public final Set<UUID> rewarded = new HashSet<>();
    public final Map<UUID, Integer> deaths = new HashMap<>();
    public final Map<UUID, Location> lastSafe = new HashMap<>();
    public final Map<Integer, RoomState> rooms = new HashMap<>();
    public final Set<Long> tickets = new HashSet<>();

    public int scale = 1;
    public List<ModifierDef> modifiers = List.of();
    public double modHealth = 1, modDamage = 1, modSpeed = 1, modHealing = 1, modReward = 1, modBossHealth = 1;
    public int extraElites;
    public ModifierDef hazard;
    public long tick, nextHazard;
    public boolean completed;
    public BossController bossCtl;

    public DungeonInstance(DungeonDef def, BossDef bossDef, Theme theme, Layout layout, World world, int slot,
                           int baseX, int baseZ, UUID partyId, UUID leader) {
        this.def = def; this.bossDef = bossDef; this.theme = theme; this.layout = layout; this.world = world;
        this.slot = slot; this.baseX = baseX; this.baseZ = baseZ; this.partyId = partyId; this.leader = leader;
    }

    public void applyModifiers(List<ModifierDef> mods) {
        this.modifiers = List.copyOf(mods);
        for (ModifierDef m : mods) {
            modHealth *= m.enemyHealth; modDamage *= m.enemyDamage; modSpeed *= m.enemySpeed;
            modHealing *= m.healing; modReward *= m.rewards; modBossHealth *= m.bossHealth;
            extraElites += m.extraElites;
            if (!m.hazard.isEmpty() && hazard == null) hazard = m;
        }
    }

    public double mobHealthMult() { return def.mobHealth * def.scaleHealth[def.index(scale)] * modHealth; }
    public double mobDamageMult() { return def.mobDamage * def.scaleDamage[def.index(scale)] * modDamage; }
    public double countMult() { return def.scaleMobs[def.index(scale)]; }
    public double bossDamageMult() { return def.scaleDamage[def.index(scale)] * modDamage; }
    public double bossHealthTarget() { return bossDef.health * def.scaleBoss[def.index(scale)] * modBossHealth; }

    public RoomState state(int roomIndex) { return rooms.computeIfAbsent(roomIndex, k -> new RoomState()); }

    // ---- geometry ----
    public int minX(PlacedRoom r) { return baseX + r.ox * 16; }
    public int minZ(PlacedRoom r) { return baseZ + r.oz * 16; }
    public int sizeX(PlacedRoom r) { return r.w() * 16; }
    public int sizeZ(PlacedRoom r) { return r.h() * 16; }

    public Location center(PlacedRoom r) {
        return new Location(world, minX(r) + sizeX(r) / 2.0, FLOOR_Y + 1, minZ(r) + sizeZ(r) / 2.0);
    }

    public Location startLocation() { return center(layout.first(com.dungeonplugin.gen.RoomType.START)); }

    /** Index of the room whose cell contains the location, or -1. */
    public int roomIndexAt(Location l) {
        if (l.getWorld() != world) return -1;
        int cx = Math.floorDiv(l.getBlockX() - baseX, 16), cz = Math.floorDiv(l.getBlockZ() - baseZ, 16);
        return layout.roomAt(cx, cz);
    }

    /** True if the location is at least {@code inset} blocks inside the room footprint. */
    public boolean insideRoom(Location l, PlacedRoom r, int inset) {
        double lx = l.getX() - minX(r), lz = l.getZ() - minZ(r);
        return lx >= inset && lz >= inset && lx <= sizeX(r) - inset && lz <= sizeZ(r) - inset;
    }

    /** True if the location lies in this instance's slot region (used when sweeping players out at cleanup). */
    public boolean insideBounds(Location l) {
        return l.getWorld() == world && Math.abs(l.getX() - baseX) < 400 && Math.abs(l.getZ() - baseZ) < 400;
    }

    public static long chunkKey(int cx, int cz) { return (((long) cx) << 32) | (cz & 0xffffffffL); }
}

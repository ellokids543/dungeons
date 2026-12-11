package com.dungeonplugin.instance;

import com.dungeonplugin.DungeonPlugin;
import com.dungeonplugin.boss.BossController;
import com.dungeonplugin.config.ConfigManager;
import com.dungeonplugin.gen.*;
import com.dungeonplugin.model.*;
import com.dungeonplugin.party.Party;
import com.dungeonplugin.util.Msg;
import com.dungeonplugin.util.Util;
import net.kyori.adventure.title.Title;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.entity.*;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;

/** Orchestrates launches, running instances, encounters, hazards, completion and cleanup. Main thread only. */
public final class InstanceManager {
    private static final class Launch {
        final UUID token = UUID.randomUUID();
        final Party party; final DungeonDef def; final boolean bypass;
        int retries, slot = -1;
        DungeonInstance inst; BuildJob job; BukkitTask task;
        Launch(Party p, DungeonDef d, boolean b) { party = p; def = d; bypass = b; }
    }

    private final DungeonPlugin pl;
    private final Map<UUID, DungeonInstance> instances = new LinkedHashMap<>();
    private final Map<UUID, DungeonInstance> byPlayer = new HashMap<>();
    private final Map<UUID, Launch> launches = new HashMap<>();

    public InstanceManager(DungeonPlugin pl) { this.pl = pl; }

    // ------------------------------------------------------------------ queries

    public DungeonInstance of(UUID player) { return byPlayer.get(player); }
    public DungeonInstance byId(UUID id) { return instances.get(id); }
    public Collection<DungeonInstance> all() { return List.copyOf(instances.values()); }
    public boolean isPreparing(Party p) { return launches.containsKey(p.id); }

    // ------------------------------------------------------------------ launching

    public void requestStart(Player leader, DungeonDef def, boolean bypass) {
        if (!pl.worlds().ready()) { Msg.send(leader, "<red>The dungeon world is not ready yet. Try again in a moment."); return; }
        if (!def.enabled) { Msg.send(leader, "<red>That dungeon is disabled."); return; }
        Party party = pl.parties().ensure(leader);
        if (!party.leader().equals(leader.getUniqueId())) { Msg.send(leader, "<red>Only the party leader can start a dungeon."); return; }
        if (party.busy()) { Msg.send(leader, "<red>Your party already has a dungeon starting or running. Use /dungeon cancel to abort a launch."); return; }
        List<Player> members = party.online();
        for (Player p : members) {
            if (of(p.getUniqueId()) != null || pl.worlds().isDungeonWorld(p.getWorld())) {
                Msg.send(leader, "<red>" + Msg.esc(p.getName()) + " is already inside a dungeon."); return;
            }
        }
        if (!bypass && !checkAttempts(leader, members)) return;
        if (instances.size() + launches.size() >= pl.config().maxInstances()) {
            Msg.send(leader, "<red>All dungeon instances are busy right now. Please try again shortly."); return;
        }
        Launch l = new Launch(party, def, bypass);
        l.slot = pl.worlds().acquire(pl.config().maxInstances());
        if (l.slot < 0) { Msg.send(leader, "<red>All dungeon instances are busy right now."); return; }
        party.launchToken = l.token;
        launches.put(party.id, l);
        party.broadcast("<gray>Preparing <white>" + Msg.esc(def.name) + "<gray> (" + def.rank.tag() + "<gray>)... generating a unique layout.");
        generate(l);
    }

    private boolean checkAttempts(Player leader, List<Player> members) {
        List<String> lacking = new ArrayList<>();
        for (Player p : members) if (pl.attempts().remaining(p.getUniqueId()) < 1) lacking.add(p.getName());
        if (lacking.isEmpty()) return true;
        Msg.send(leader, "<red>The dungeon cannot start. No attempts left for: <white>" + Msg.esc(String.join(", ", lacking)));
        Msg.send(leader, "<gray>Kick them with <yellow>/dungeon party kick <name><gray> or cancel the launch.");
        return false;
    }

    private boolean valid(Launch l) { return pl.isEnabled() && launches.get(l.party.id) == l && l.token.equals(l.party.launchToken); }

    private void generate(Launch l) {
        Random r = new Random();
        DungeonDef d = l.def;
        int treasure = d.minTreasure + (d.maxTreasure > d.minTreasure ? r.nextInt(d.maxTreasure - d.minTreasure + 1) : 0);
        int puzzle = d.minPuzzle + (d.maxPuzzle > d.minPuzzle ? r.nextInt(d.maxPuzzle - d.minPuzzle + 1) : 0);
        final GenSpec spec;
        try {
            spec = new GenSpec(d.minRooms, d.maxRooms, d.elites, d.minibosses, treasure, puzzle, d.corridorChance,
                    d.themeId, pl.config().extent(), pl.config().generationAttempts());
        } catch (IllegalArgumentException e) { fail(l, e.getMessage()); return; }
        final List<RoomTemplate> templates = List.copyOf(pl.config().templates());
        final long seed = r.nextLong();
        Bukkit.getScheduler().runTaskAsynchronously(pl, () -> {
            Layout layout = null; String err = null;
            try { layout = new LayoutGenerator(spec, templates).generate(seed); }
            catch (GenerationException e) { err = e.getMessage(); }
            catch (Throwable t) { err = t.toString(); }
            final Layout fl = layout; final String fe = err;
            if (!pl.isEnabled()) return;
            Bukkit.getScheduler().runTask(pl, () -> onGenerated(l, fl, fe));
        });
    }

    private void onGenerated(Launch l, Layout layout, String err) {
        if (!valid(l)) { abort(l, null); return; }
        if (layout == null) { fail(l, err); return; }
        World w = pl.worlds().world();
        BossDef boss = pl.config().bosses.get(l.def.bossId);
        Theme theme = pl.config().themes.get(l.def.themeId);
        int bx = pl.worlds().originX(l.slot), bz = pl.worlds().originZ(l.slot);
        DungeonInstance inst = new DungeonInstance(l.def, boss, theme, layout, w, l.slot, bx, bz, l.party.id, l.party.leader());
        inst.bypassAttempts = l.bypass;
        inst.applyModifiers(pickModifiers(l.def, inst.rnd));
        l.inst = inst;
        l.job = new BuildJob(pl, inst, pl.worlds().isDirty(l.slot));
        pl.worlds().markDirty(l.slot);
        final long budget = pl.config().buildMsPerTick() * 1_000_000L;
        l.task = Bukkit.getScheduler().runTaskTimer(pl, () -> {
            if (!valid(l)) { abort(l, null); return; }
            try {
                if (l.job.step(System.nanoTime() + budget)) {
                    l.task.cancel();
                    List<String> errs = l.job.verify();
                    if (!errs.isEmpty()) retryOrFail(l, "post-build validation failed: " + errs.get(0));
                    else finalizeStart(l);
                }
            } catch (Throwable t) {
                l.task.cancel();
                pl.getLogger().warning("Dungeon build error: " + t);
                retryOrFail(l, t.toString());
            }
        }, 1L, 1L);
    }

    private List<ModifierDef> pickModifiers(DungeonDef d, Random r) {
        int n = d.minModifiers + (d.maxModifiers > d.minModifiers ? r.nextInt(d.maxModifiers - d.minModifiers + 1) : 0);
        List<ModifierDef> pool = new ArrayList<>();
        for (ModifierDef m : pl.config().modifiers.values())
            if (m.minRank.ordinal() <= d.rank.ordinal() && (d.allowedModifiers.isEmpty() || d.allowedModifiers.contains(m.id))) pool.add(m);
        List<ModifierDef> out = new ArrayList<>();
        boolean hazard = false;
        while (out.size() < n && !pool.isEmpty()) {
            ModifierDef m = Util.pickWeighted(pool, x -> x.weight, r);
            pool.remove(m);
            if (!m.hazard.isEmpty()) { if (hazard) continue; hazard = true; }
            out.add(m);
        }
        return out;
    }

    private void retryOrFail(Launch l, String why) {
        if (!valid(l)) { abort(l, null); return; }
        if (++l.retries < pl.config().generationRetries()) {
            pl.getLogger().warning("Retrying dungeon generation (" + l.retries + "): " + why);
            discard(l.inst);
            l.inst = null; l.job = null;
            generate(l);
        } else fail(l, why);
    }

    private void fail(Launch l, String why) {
        pl.getLogger().warning("Dungeon launch failed for " + l.def.id + ": " + why);
        abort(l, "<red>The dungeon could not be generated safely (" + Msg.esc(String.valueOf(why)) + "). <gray>No attempts were used.");
    }

    private void abort(Launch l, String message) {
        if (l.task != null) l.task.cancel();
        if (l.inst != null) discard(l.inst);
        if (l.slot >= 0) { pl.worlds().release(l.slot); l.slot = -1; }
        if (launches.get(l.party.id) == l) launches.remove(l.party.id);
        if (l.token.equals(l.party.launchToken)) l.party.launchToken = null;
        if (message != null) l.party.broadcast(message);
    }

    public void cancelLaunch(Party party) {
        Launch l = launches.get(party.id);
        if (l != null) abort(l, "<yellow>The dungeon launch was cancelled. No attempts were used.");
    }

    public void cancelLaunchCommand(Player leader) {
        Party party = pl.parties().get(leader.getUniqueId());
        if (party == null || !party.leader().equals(leader.getUniqueId())) { Msg.send(leader, "<red>Only the party leader can cancel a launch."); return; }
        if (!launches.containsKey(party.id)) { Msg.send(leader, "<red>No dungeon is being prepared."); return; }
        cancelLaunch(party);
    }

    private void finalizeStart(Launch l) {
        DungeonInstance inst = l.inst;
        Party party = l.party;
        Player leader = Bukkit.getPlayer(party.leader());
        if (leader == null || !leader.isOnline()) { abort(l, "<red>The leader left; the launch was cancelled. No attempts were used."); return; }
        List<Player> entrants = new ArrayList<>();
        for (Player p : party.online())
            if (of(p.getUniqueId()) == null && !pl.worlds().isDungeonWorld(p.getWorld()) && !p.isDead()) entrants.add(p);
        if (entrants.isEmpty() || !entrants.contains(leader)) { abort(l, "<red>The leader is not able to enter. No attempts were used."); return; }
        if (!l.bypass) {
            List<String> lacking = new ArrayList<>();
            for (Player p : entrants) if (pl.attempts().remaining(p.getUniqueId()) < 1) lacking.add(p.getName());
            if (!lacking.isEmpty()) {
                abort(l, "<red>The dungeon cannot start. No attempts left for: <white>" + Msg.esc(String.join(", ", lacking))
                        + "<gray>. Kick them or relaunch. No attempts were used.");
                return;
            }
            for (Player p : entrants) pl.attempts().consume(p.getUniqueId());
        }
        // ---- point of no return: attempts are consumed ----
        launches.remove(party.id);
        party.launchToken = null;
        party.instanceId = inst.id;
        inst.scale = entrants.size();
        inst.state = DungeonInstance.State.RUNNING;
        instances.put(inst.id, inst);
        inst.nextHazard = 20L * 20;
        StringBuilder mods = new StringBuilder();
        for (ModifierDef m : inst.modifiers) mods.append("<gold>").append(Msg.esc(m.name)).append("<gray> - ").append(Msg.esc(m.description)).append("\n");
        Location start = inst.startLocation();
        for (Player p : entrants) {
            UUID id = p.getUniqueId();
            pl.data().setOrigin(id, p.getLocation(), false);
            inst.participants.add(id); inst.active.add(id);
            byPlayer.put(id, inst);
            Location at = start.clone().add(inst.rnd.nextDouble() * 4 - 2, 0, inst.rnd.nextDouble() * 4 - 2);
            pl.teleport(p, at);
            inst.lastSafe.put(id, at);
            p.showTitle(Title.title(Msg.c("<gold>" + Msg.esc(inst.def.name)), Msg.c(inst.def.rank.tag() + "<gray> - " + entrants.size() + " player" + (entrants.size() == 1 ? "" : "s"))));
            Msg.raw(p, "<dark_gray><strikethrough>                                        ");
            Msg.raw(p, "<gold><bold>" + Msg.esc(inst.def.name) + " <gray>(" + inst.def.rank.tag() + "<gray>)  Boss: <red>" + Msg.esc(inst.bossDef.name));
            Msg.raw(p, "<gray>Difficulty scaled for <white>" + entrants.size() + "<gray> player(s). No timer - take your time.");
            if (mods.length() > 0) Msg.raw(p, "<yellow>Modifiers this run:\n" + mods.toString().stripTrailing());
            Msg.raw(p, "<red>Warning: <gray>disconnecting counts as forfeiting and your attempt will not be refunded.");
            Msg.raw(p, "<dark_gray><strikethrough>                                        ");
        }
        pl.getLogger().info("Dungeon " + inst.def.id + " started (" + inst.id + ") with " + entrants.size() + " players, "
                + inst.layout.rooms.size() + " rooms, modifiers " + inst.modifiers.stream().map(m -> m.id).toList());
    }

    private void discard(DungeonInstance inst) {
        if (inst == null) return;
        if (inst.bossCtl != null) inst.bossCtl.shutdown();
        for (long k : inst.tickets) {
            int cx = (int) (k >> 32), cz = (int) k;
            Chunk ch = inst.world.getChunkAt(cx, cz);
            for (Entity e : ch.getEntities()) if (!(e instanceof Player)) e.remove();
            inst.world.removePluginChunkTicket(cx, cz, pl);
        }
        inst.tickets.clear();
        pl.worlds().markDirty(inst.slot);
    }

    // ------------------------------------------------------------------ run lifecycle

    /** Removes a player from the run. offline=true keeps their saved origin for their next login. */
    public void forfeit(UUID id, boolean offline) {
        DungeonInstance inst = byPlayer.remove(id);
        if (inst == null) return;
        inst.active.remove(id);
        inst.forfeited.add(id);
        Player p = Bukkit.getPlayer(id);
        if (inst.bossCtl != null && p != null) inst.bossCtl.hide(p);
        if (!offline && p != null && p.isOnline()) pl.returnHome(p);
        String name = p != null ? p.getName() : "A player";
        if (inst.active.isEmpty()) {
            if (inst.state != DungeonInstance.State.ENDING || !inst.completed) {
                pl.getLogger().info("Dungeon " + inst.id + " abandoned (no active players).");
                cleanup(inst);
            }
            return;
        }
        for (UUID u : inst.active) { Player o = Bukkit.getPlayer(u); if (o != null) Msg.send(o, "<yellow>" + Msg.esc(name) + "<gray> left the dungeon. " + inst.active.size() + " remaining."); }
    }

    private void complete(DungeonInstance inst) {
        if (inst.completed || inst.state != DungeonInstance.State.RUNNING) return;
        inst.completed = true;
        inst.state = DungeonInstance.State.ENDING;
        List<Player> eligible = new ArrayList<>();
        for (UUID u : inst.active) { Player p = Bukkit.getPlayer(u); if (p != null && p.isOnline()) eligible.add(p); }
        for (Player p : eligible) {
            p.showTitle(Title.title(Msg.c("<gold><bold>DUNGEON CLEARED"), Msg.c("<gray>" + Msg.esc(inst.bossDef.name) + " has fallen")));
            p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
            if (inst.bossCtl != null) inst.bossCtl.hide(p);
            pl.rewards().grant(inst, p);
            Msg.send(p, "<gray>You will be returned in <white>" + pl.config().completionDelaySec() + "s<gray>. Collect anything left on the floor!");
        }
        pl.getLogger().info("Dungeon " + inst.id + " completed by " + eligible.size() + " players.");
        Bukkit.getScheduler().runTaskLater(pl, () -> finish(inst), pl.config().completionDelaySec() * 20L);
    }

    private void finish(DungeonInstance inst) {
        if (!instances.containsKey(inst.id)) return;
        for (UUID u : List.copyOf(inst.active)) {
            Player p = Bukkit.getPlayer(u);
            if (p != null && p.isOnline()) pl.returnHome(p);
        }
        cleanup(inst);
    }

    private void cleanup(DungeonInstance inst) {
        if (instances.remove(inst.id) == null) return;
        inst.state = DungeonInstance.State.ENDING;
        for (UUID u : inst.participants) if (byPlayer.get(u) == inst) byPlayer.remove(u);
        Party party = pl.parties().byId(inst.partyId);
        if (party != null && inst.id.equals(party.instanceId)) party.instanceId = null;
        for (Player p : inst.world.getPlayers()) {
            if (inst.insideBounds(p.getLocation())) pl.returnHome(p);
        }
        discard(inst);
        pl.worlds().release(inst.slot);
    }

    /** Admin: forcibly end instances. key = instance id prefix, player name, or "all". */
    public int forceReset(String key) {
        int n = 0;
        for (DungeonInstance inst : all()) {
            boolean match = key.equalsIgnoreCase("all") || inst.id.toString().startsWith(key.toLowerCase());
            if (!match) for (UUID u : inst.participants) { Player p = Bukkit.getPlayer(u); if (p != null && p.getName().equalsIgnoreCase(key)) match = true; }
            if (!match) continue;
            for (UUID u : List.copyOf(inst.active)) {
                Player p = Bukkit.getPlayer(u);
                byPlayer.remove(u);
                if (p != null) { if (inst.bossCtl != null) inst.bossCtl.hide(p); pl.returnHome(p); Msg.send(p, "<red>This dungeon was reset by an administrator."); }
            }
            inst.active.clear();
            cleanup(inst); n++;
        }
        for (Launch l : new ArrayList<>(launches.values())) {
            if (key.equalsIgnoreCase("all")) { abort(l, "<red>The launch was cancelled by an administrator."); n++; }
        }
        return n;
    }

    public void shutdown() {
        for (Launch l : new ArrayList<>(launches.values())) abort(l, null);
        for (DungeonInstance inst : all()) {
            for (UUID u : List.copyOf(inst.active)) {
                Player p = Bukkit.getPlayer(u);
                if (p != null) { if (inst.bossCtl != null) inst.bossCtl.hide(p); pl.returnHome(p); }
            }
            inst.active.clear();
            cleanup(inst);
        }
    }

    // ------------------------------------------------------------------ player events

    public void onRespawn(Player p, PlayerRespawnEvent e) {
        DungeonInstance inst = byPlayer.get(p.getUniqueId());
        if (inst == null) return;
        e.setRespawnLocation(inst.startLocation());
        int max = pl.config().maxDeaths();
        int d = inst.deaths.merge(p.getUniqueId(), 1, Integer::sum);
        if (max > 0 && d > max) {
            Bukkit.getScheduler().runTask(pl, () -> {
                Msg.send(p, "<red>You ran out of lives and were removed from the dungeon.");
                pl.parties().forfeit(p);
            });
        } else if (max > 0) Msg.send(p, "<yellow>Deaths: " + d + "/" + max);
    }

    public void onMobDeath(LivingEntity e) {
        UUID iid = Mobs.instanceOf(e);
        if (iid == null) return;
        DungeonInstance inst = instances.get(iid);
        if (inst == null) return;
        Mobs.Kind kind = Mobs.kind(e);
        if (kind == Mobs.Kind.BOSS) {
            if (inst.bossCtl != null && inst.bossCtl.isBoss(e.getUniqueId())) { inst.bossCtl.onDeath(); complete(inst); }
            return;
        }
        int ri = Mobs.room(e);
        RoomState st = inst.rooms.get(ri);
        if (st == null) return;
        st.mobs.remove(e.getUniqueId());
        PlacedRoom r = ri >= 0 && ri < inst.layout.rooms.size() ? inst.layout.rooms.get(ri) : null;
        if (r == null || !st.triggered || st.cleared || !st.mobs.isEmpty()) return;
        RoomType t = r.type();
        if (t == RoomType.COMBAT || t == RoomType.ELITE || t == RoomType.MINIBOSS) {
            st.cleared = true;
            broadcast(inst, "<green>Room cleared!");
            if (t == RoomType.MINIBOSS) { placeLootChest(inst, r, 1.0); broadcast(inst, "<gold>A reward chest appears in the room!"); }
            if (t == RoomType.ELITE) { placeLootChest(inst, r, 0.5); broadcast(inst, "<gold>A reward chest appears in the room!"); }
        }
    }

    // ------------------------------------------------------------------ ticking

    public void tick() {
        for (DungeonInstance inst : all()) {
            if (inst.state != DungeonInstance.State.RUNNING) continue;
            try { tickInstance(inst); }
            catch (Throwable t) { pl.getLogger().warning("Error ticking instance " + inst.id + ": " + t); t.printStackTrace(); }
        }
    }

    private void tickInstance(DungeonInstance inst) {
        inst.tick += 5;
        for (UUID id : List.copyOf(inst.active)) {
            Player p = Bukkit.getPlayer(id);
            if (p == null || !p.isOnline()) { forfeit(id, true); continue; }
            if (p.isDead()) continue;
            Location l = p.getLocation();
            if (l.getWorld() != inst.world) {
                Msg.send(p, "<red>You left the dungeon and were counted as forfeited.");
                forfeit(id, false);
                continue;
            }
            int ri = inst.roomIndexAt(l);
            if (ri < 0 || l.getY() < DungeonInstance.FLOOR_Y - 3 || l.getY() > DungeonInstance.FLOOR_Y + 45) {
                Location safe = inst.lastSafe.getOrDefault(id, inst.startLocation());
                pl.teleport(p, safe);
                Msg.send(p, "<yellow>You were moved back inside the dungeon.");
                continue;
            }
            PlacedRoom r = inst.layout.rooms.get(ri);
            if (p.isOnGround()) inst.lastSafe.put(id, l.clone());
            RoomType t = r.type();
            int inset = t == RoomType.BOSS ? 4 : 3;
            if (!inst.state(ri).triggered && inst.insideRoom(l, r, inset)) trigger(inst, r);
            if (t == RoomType.PUZZLE) tickPuzzle(inst, r, p);
        }
        if (inst.active.isEmpty() || inst.state != DungeonInstance.State.RUNNING) return;
        for (var entry : inst.rooms.entrySet()) {
            RoomState st = entry.getValue();
            if (st.triggered && !st.cleared && !st.mobs.isEmpty()) aggro(inst, st, entry.getKey());
        }
        if (inst.bossCtl != null) inst.bossCtl.tick(5);
        tickHazards(inst);
    }

    private void aggro(DungeonInstance inst, RoomState st, int roomIndex) {
        for (UUID mid : List.copyOf(st.mobs)) {
            Entity e = Bukkit.getEntity(mid);
            if (e == null || !e.isValid()) { st.mobs.remove(mid); continue; }
            if (!(e instanceof Mob m)) continue;
            LivingEntity cur = m.getTarget();
            if (cur != null && cur.isValid() && !cur.isDead() && cur instanceof Player) continue;
            Player best = null; double bd = 32 * 32;
            for (UUID u : inst.active) {
                Player p = Bukkit.getPlayer(u);
                if (p == null || p.isDead() || p.getWorld() != e.getWorld()) continue;
                double d = p.getLocation().distanceSquared(e.getLocation());
                if (d < bd) { bd = d; best = p; }
            }
            if (best != null) m.setTarget(best);
        }
    }

    // ------------------------------------------------------------------ encounters

    private void trigger(DungeonInstance inst, PlacedRoom r) {
        RoomState st = inst.state(r.index);
        if (st.triggered) return;
        st.triggered = true;
        Rank rank = inst.def.rank;
        double size = 1 + 0.25 * (r.w() * r.h() - 1);
        int base = Math.max(2, (int) Math.round(rank.baseMobs * inst.countMult() * size));
        switch (r.type()) {
            case COMBAT -> {
                spawnGroup(inst, r, Mobs.Kind.NORMAL, base);
                if (inst.extraElites > 0 && inst.rnd.nextBoolean()) spawnGroup(inst, r, Mobs.Kind.ELITE, inst.extraElites);
                broadcastRoom(inst, r, "<red>Enemies ambush you!");
            }
            case ELITE -> {
                int elites = (int) Math.ceil((1 + rank.ordinal() / 2 + inst.extraElites) * (1 + (inst.scale - 1) * 0.4));
                spawnGroup(inst, r, Mobs.Kind.ELITE, elites);
                spawnGroup(inst, r, Mobs.Kind.NORMAL, Math.max(1, base / 2));
                broadcastRoom(inst, r, "<gold>Elite enemies guard this room!");
            }
            case MINIBOSS -> {
                spawnGroup(inst, r, Mobs.Kind.MINI, 1);
                spawnGroup(inst, r, Mobs.Kind.NORMAL, Math.max(1, base / 2));
                broadcastRoom(inst, r, "<dark_red>A mini-boss blocks your path!");
            }
            case PUZZLE -> {
                st.sequence = shuffledSequence(inst.rnd);
                broadcastRoom(inst, r, "<aqua>A rune puzzle! Step on the coloured pads in the order shown.");
                showSequence(inst, r, st);
            }
            case TREASURE -> { st.cleared = true; broadcastRoom(inst, r, "<yellow>A treasure room!"); }
            case BOSS -> {
                st.cleared = true;
                inst.bossCtl = new BossController(pl, inst, r);
                inst.bossCtl.spawn(inst.center(r));
            }
            default -> st.cleared = true;
        }
        if (st.mobs.isEmpty() && (r.type() == RoomType.COMBAT || r.type() == RoomType.ELITE || r.type() == RoomType.MINIBOSS)) st.cleared = true;
    }

    private void spawnGroup(DungeonInstance inst, PlacedRoom r, Mobs.Kind kind, int count) {
        RoomState st = inst.state(r.index);
        List<EntityType> pool = switch (kind) { case ELITE -> inst.def.mobsElite; case MINI -> inst.def.mobsMini; default -> inst.def.mobsNormal; };
        double hp = inst.mobHealthMult(), dmg = inst.mobDamageMult();
        double speed = inst.modSpeed;
        if (kind == Mobs.Kind.ELITE) { hp *= 2.5; dmg *= 1.35; }
        if (kind == Mobs.Kind.MINI) { hp *= 6; dmg *= 1.6; }
        for (int i = 0; i < count && st.mobs.size() < pl.config().maxMobsPerRoom(); i++) {
            EntityType type = pool.get(inst.rnd.nextInt(pool.size()));
            Location loc = spawnSpot(inst, r);
            LivingEntity e = Mobs.spawn(inst, loc, type, kind, r.index, hp, dmg, speed);
            if (e == null) continue;
            String nice = nice(type.name());
            if (kind == Mobs.Kind.ELITE) Mobs.name(e, "<gold>Elite " + nice);
            if (kind == Mobs.Kind.MINI) Mobs.name(e, "<dark_red><bold>" + inst.def.rank.name() + "-Rank " + nice);
            st.mobs.add(e.getUniqueId());
        }
    }

    /** Spawns a boss-summoned minion in the given room; scaled like normal mobs. */
    public LivingEntity spawnMinion(DungeonInstance inst, PlacedRoom r, Location loc, EntityType type, double hpMult, double dmgMult) {
        LivingEntity e = Mobs.spawn(inst, loc, type, Mobs.Kind.MINION, r.index,
                inst.mobHealthMult() * hpMult, inst.mobDamageMult() * dmgMult, inst.modSpeed);
        if (e != null) inst.state(r.index).mobs.add(e.getUniqueId());
        return e;
    }

    public Location spawnSpot(DungeonInstance inst, PlacedRoom r) {
        int sx = inst.sizeX(r), sz = inst.sizeZ(r);
        for (int t = 0; t < 16; t++) {
            double x = inst.minX(r) + 4 + inst.rnd.nextInt(Math.max(1, sx - 8)) + 0.5;
            double z = inst.minZ(r) + 4 + inst.rnd.nextInt(Math.max(1, sz - 8)) + 0.5;
            Block feet = inst.world.getBlockAt((int) Math.floor(x), DungeonInstance.FLOOR_Y + 1, (int) Math.floor(z));
            if (feet.isPassable() && feet.getRelative(0, 1, 0).isPassable() && feet.getRelative(0, 2, 0).isPassable())
                return new Location(inst.world, x, DungeonInstance.FLOOR_Y + 1, z);
        }
        return inst.center(r);
    }

    private static String nice(String s) {
        StringBuilder sb = new StringBuilder();
        for (String w : s.toLowerCase().split("_")) sb.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1)).append(' ');
        return sb.toString().trim();
    }

    private void placeLootChest(DungeonInstance inst, PlacedRoom r, double mult) {
        Location c = inst.center(r);
        Block b = inst.world.getBlockAt(c.getBlockX(), DungeonInstance.FLOOR_Y + 1, c.getBlockZ());
        b.setType(Material.CHEST, false);
        if (b.getState() instanceof Chest ch) Loot.fill(inst, ch.getBlockInventory(), mult);
        inst.world.spawnParticle(Particle.END_ROD, c.clone().add(0, 1, 0), 30, 0.5, 0.5, 0.5, 0.05);
    }

    // ------------------------------------------------------------------ puzzle

    private int[] shuffledSequence(Random r) {
        List<Integer> l = new ArrayList<>(List.of(0, 1, 2, 3));
        Collections.shuffle(l, r);
        return new int[]{l.get(0), l.get(1), l.get(2), l.get(3)};
    }

    private void showSequence(DungeonInstance inst, PlacedRoom r, RoomState st) {
        StringBuilder sb = new StringBuilder("<gray>Remember: ");
        for (int i = 0; i < 4; i++) sb.append(RoomBuilder.PAD_NAMES[st.sequence[i]]).append(i < 3 ? " <gray>-> " : "");
        for (UUID u : inst.active) {
            Player p = Bukkit.getPlayer(u);
            if (p != null && inst.roomIndexAt(p.getLocation()) == r.index) {
                Msg.raw(p, sb.toString());
                p.showTitle(Title.title(Msg.c(sb.substring("<gray>Remember: ".length())), Msg.c("<gray>Step on the pads in this order"),
                        Title.Times.times(java.time.Duration.ofMillis(200), java.time.Duration.ofSeconds(6), java.time.Duration.ofMillis(500))));
            }
        }
    }

    private void tickPuzzle(DungeonInstance inst, PlacedRoom r, Player p) {
        RoomState st = inst.state(r.index);
        if (!st.triggered || st.solved || st.sequence == null) return;
        Location l = p.getLocation();
        if (l.getY() > DungeonInstance.FLOOR_Y + 1.6) return;
        int[][] pads = RoomBuilder.padCenters(inst.sizeX(r), inst.sizeZ(r));
        int hit = -1;
        for (int i = 0; i < 4; i++) {
            double px = inst.minX(r) + pads[i][0] + 0.5, pz = inst.minZ(r) + pads[i][1] + 0.5;
            if (Math.abs(l.getX() - px) <= 1.5 && Math.abs(l.getZ() - pz) <= 1.5) hit = i;
        }
        if (hit < 0) { st.lastPad = -1; return; }
        if (hit == st.lastPad) return;
        st.lastPad = hit;
        if (hit == st.sequence[st.progress]) {
            st.progress++;
            broadcastRoom(inst, r, "<green>Correct! <gray>(" + st.progress + "/4)");
            p.playSound(l, Sound.BLOCK_NOTE_BLOCK_PLING, 1f, 0.6f + st.progress * 0.2f);
            if (st.progress >= 4) {
                st.solved = true; st.cleared = true;
                placeLootChest(inst, r, 1.5);
                broadcastRoom(inst, r, "<gold>The runes align! A reward chest appears.");
            }
        } else {
            st.progress = 0;
            st.sequence = shuffledSequence(inst.rnd);
            p.playSound(l, Sound.ENTITY_VILLAGER_NO, 1f, 0.8f);
            broadcastRoom(inst, r, "<red>Wrong rune! The sequence reshuffles and guardians awaken.");
            if (st.mobs.size() < 4) spawnGroup(inst, r, Mobs.Kind.NORMAL, 2);
            Bukkit.getScheduler().runTaskLater(pl, () -> { if (inst.state == DungeonInstance.State.RUNNING) showSequence(inst, r, st); }, 40L);
        }
    }

    // ------------------------------------------------------------------ hazards

    private void tickHazards(DungeonInstance inst) {
        if (inst.hazard == null || inst.tick < inst.nextHazard) return;
        inst.nextHazard = inst.tick + inst.hazard.hazardInterval * 20L + inst.rnd.nextInt(60);
        List<Player> ps = new ArrayList<>();
        for (UUID u : inst.active) {
            Player p = Bukkit.getPlayer(u);
            if (p != null && !p.isDead()) {
                int ri = inst.roomIndexAt(p.getLocation());
                if (ri >= 0 && inst.layout.rooms.get(ri).type() != RoomType.START) ps.add(p);
            }
        }
        if (ps.isEmpty()) return;
        Player target = ps.get(inst.rnd.nextInt(ps.size()));
        double dmg = inst.def.rank.hazardDamage;
        switch (inst.hazard.hazard) {
            case "METEORS" -> {
                Location c = target.getLocation().clone();
                marker(c, 3.5, 30, Particle.FLAME);
                Bukkit.getScheduler().runTaskLater(pl, () -> {
                    if (inst.state != DungeonInstance.State.RUNNING) return;
                    c.getWorld().spawnParticle(Particle.EXPLOSION, c, 3, 1, 0.5, 1, 0);
                    c.getWorld().playSound(c, Sound.ENTITY_GENERIC_EXPLODE, 1f, 0.8f);
                    hurtNear(inst, c, 3.5, dmg);
                }, 30L);
            }
            case "LIGHTNING" -> {
                Location c = target.getLocation().clone();
                marker(c, 2.5, 25, Particle.ELECTRIC_SPARK);
                Bukkit.getScheduler().runTaskLater(pl, () -> {
                    if (inst.state != DungeonInstance.State.RUNNING) return;
                    c.getWorld().strikeLightningEffect(c);
                    hurtNear(inst, c, 2.5, dmg * 1.2);
                }, 25L);
            }
            case "POISON_FOG" -> {
                int ri = inst.roomIndexAt(target.getLocation());
                for (Player p : ps) if (inst.roomIndexAt(p.getLocation()) == ri) {
                    p.addPotionEffect(new PotionEffect(PotionEffectType.POISON, 100, 0));
                    Msg.send(p, "<dark_green>Toxic fumes fill the air!");
                }
            }
            default -> { }
        }
    }

    private void marker(Location c, double radius, int ticks, Particle particle) {
        final int[] t = {0};
        Bukkit.getScheduler().runTaskTimer(pl, task -> {
            if ((t[0] += 5) > ticks) { task.cancel(); return; }
            for (int i = 0; i < 24; i++) {
                double a = i * Math.PI / 12;
                c.getWorld().spawnParticle(particle, c.getX() + Math.cos(a) * radius, c.getY() + 0.2, c.getZ() + Math.sin(a) * radius, 1, 0, 0, 0, 0);
            }
        }, 0L, 5L);
    }

    private void hurtNear(DungeonInstance inst, Location c, double radius, double dmg) {
        for (UUID u : inst.active) {
            Player p = Bukkit.getPlayer(u);
            if (p != null && !p.isDead() && p.getWorld() == c.getWorld() && p.getLocation().distance(c) <= radius) p.damage(dmg);
        }
    }

    // ------------------------------------------------------------------ messaging

    public void broadcast(DungeonInstance inst, String msg) {
        for (UUID u : inst.active) { Player p = Bukkit.getPlayer(u); if (p != null) Msg.send(p, msg); }
    }

    private void broadcastRoom(DungeonInstance inst, PlacedRoom r, String msg) {
        for (UUID u : inst.active) {
            Player p = Bukkit.getPlayer(u);
            if (p != null && inst.roomIndexAt(p.getLocation()) == r.index) Msg.send(p, msg);
        }
    }
}

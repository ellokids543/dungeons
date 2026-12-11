package com.dungeonplugin.listener;

import com.dungeonplugin.DungeonPlugin;
import com.dungeonplugin.gui.SelectorGui;
import com.dungeonplugin.instance.DungeonInstance;
import com.dungeonplugin.instance.Mobs;
import com.dungeonplugin.model.DungeonDef;
import com.dungeonplugin.party.Party;
import com.dungeonplugin.util.Msg;
import io.papermc.paper.event.player.AsyncChatEvent;
import org.bukkit.Bukkit;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.*;

import java.util.UUID;

/** All gameplay guards: PvP off, teleport/boundary protection, no block changes, scaling, drops, join/quit handling. */
public final class GameListener implements Listener {
    private final DungeonPlugin pl;

    public GameListener(DungeonPlugin pl) { this.pl = pl; }

    private boolean inDungeonWorld(org.bukkit.World w) { return pl.worlds().isDungeonWorld(w); }
    private boolean bypass(Player p) { return p.hasPermission("dungeon.admin.bypass"); }

    // ---------------------------------------------------------------- GUI

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof SelectorGui.Holder h)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p) || e.getClickedInventory() != e.getInventory()) return;
        String id = h.slots.get(e.getSlot());
        if (id == null) return;
        DungeonDef d = pl.config().dungeons.get(id);
        if (d == null) return;
        p.closeInventory();
        pl.instances().requestStart(p, d, false);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof SelectorGui.Holder) e.setCancelled(true);
    }

    // ---------------------------------------------------------------- chat

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onChat(AsyncChatEvent e) {
        Player p = e.getPlayer();
        Party party = pl.parties().get(p.getUniqueId());
        if (party == null || party.members.size() < 2 || !pl.parties().chatEnabled(p.getUniqueId())) return;
        e.setCancelled(true);
        pl.parties().sendPartyChat(p, com.dungeonplugin.party.PartyManager.plain(e.message()));
    }

    // ---------------------------------------------------------------- join / quit

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        UUID id = p.getUniqueId();
        Bukkit.getScheduler().runTaskLater(pl, () -> {
            if (!p.isOnline() || pl.instances().of(id) != null) return;
            boolean stuck = pl.data().hasOrigin(id) || inDungeonWorld(p.getWorld());
            if (!stuck || pl.parties().get(id) != null) return;
            pl.returnHome(p);
            Msg.send(p, "<yellow>You were returned from a dungeon you left. Disconnecting counts as a forfeit; the attempt is not refunded.");
        }, 2L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        pl.parties().handleQuit(p);
        pl.instances().forfeit(p.getUniqueId(), true);
    }

    // ---------------------------------------------------------------- damage

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        Entity victim = e.getEntity();
        if (Mobs.isDungeonMob(victim) && Mobs.kind(victim) == Mobs.Kind.BOSS) {
            DungeonInstance inst = pl.instances().byId(Mobs.instanceOf(victim));
            if (inst != null && inst.bossCtl != null && inst.bossCtl.isBoss(victim.getUniqueId())) {
                if (inst.bossCtl.isInvulnerable()) { e.setCancelled(true); return; }
                e.setDamage(e.getDamage() * inst.bossCtl.damageTakenFactor());
            }
        }
        if (!(e instanceof EntityDamageByEntityEvent be)) return;
        Entity d = be.getDamager();
        if (d instanceof Projectile pr && pr.getShooter() instanceof Entity src) d = src;
        if (victim instanceof Player && inDungeonWorld(victim.getWorld()) && d instanceof Player) { e.setCancelled(true); return; }
        if (victim instanceof Player && Mobs.isDungeonMob(d)) e.setDamage(e.getDamage() * Mobs.damageMult(d));
    }

    @EventHandler(ignoreCancelled = true)
    public void onRegain(EntityRegainHealthEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        DungeonInstance inst = pl.instances().of(p.getUniqueId());
        if (inst != null && inst.modHealing != 1.0) e.setAmount(e.getAmount() * inst.modHealing);
    }

    // ---------------------------------------------------------------- death / respawn

    @EventHandler
    public void onMobDeath(EntityDeathEvent e) {
        if (e.getEntity() instanceof Player) return;
        if (!Mobs.isDungeonMob(e.getEntity())) return;
        e.getDrops().clear();
        e.setDroppedExp(0);
        pl.instances().onMobDeath(e.getEntity());
    }

    @EventHandler
    public void onPlayerDeath(PlayerDeathEvent e) {
        if (pl.instances().of(e.getEntity().getUniqueId()) == null) return;
        if (pl.config().keepInventory()) { e.setKeepInventory(true); e.getDrops().clear(); e.setKeepLevel(true); e.setDroppedExp(0); }
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent e) {
        pl.instances().onRespawn(e.getPlayer(), e);
    }

    // ---------------------------------------------------------------- spawns / teleports

    @EventHandler(ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent e) {
        if (inDungeonWorld(e.getLocation().getWorld()) && e.getSpawnReason() != CreatureSpawnEvent.SpawnReason.CUSTOM) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onMobTeleport(EntityTeleportEvent e) {
        if (!Mobs.allowMobTeleport && Mobs.isDungeonMob(e.getEntity())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) {
        Player p = e.getPlayer();
        if (pl.allowedTeleports.contains(p.getUniqueId()) || bypass(p)) return;
        boolean toDungeon = e.getTo() != null && inDungeonWorld(e.getTo().getWorld());
        DungeonInstance inst = pl.instances().of(p.getUniqueId());
        if (inst == null) {
            if (toDungeon) { e.setCancelled(true); Msg.send(p, "<red>You cannot enter a dungeon instance directly."); }
            return;
        }
        // Players inside a run may not teleport at all (ender pearls, chorus fruit, /tp, /home ...)
        e.setCancelled(true);
        if (e.getCause() != PlayerTeleportEvent.TeleportCause.ENDER_PEARL && e.getCause() != PlayerTeleportEvent.TeleportCause.CHORUS_FRUIT)
            Msg.send(p, "<red>You cannot teleport out of a dungeon. Use /dungeon party forfeit to leave.");
    }

    @EventHandler
    public void onCommand(PlayerCommandPreprocessEvent e) {
        Player p = e.getPlayer();
        if (pl.instances().of(p.getUniqueId()) == null || bypass(p)) return;
        String root = e.getMessage().substring(1).split(" ")[0].toLowerCase();
        if (root.contains(":")) root = root.substring(root.indexOf(':') + 1);
        for (String ok : pl.config().commandWhitelist()) if (ok.equalsIgnoreCase(root)) return;
        e.setCancelled(true);
        Msg.send(p, "<red>That command is disabled inside dungeons.");
    }

    // ---------------------------------------------------------------- world protection

    @EventHandler(ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) { if (inDungeonWorld(e.getBlock().getWorld()) && !bypass(e.getPlayer())) e.setCancelled(true); }

    @EventHandler(ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) { if (inDungeonWorld(e.getBlock().getWorld()) && !bypass(e.getPlayer())) e.setCancelled(true); }

    @EventHandler(ignoreCancelled = true)
    public void onBucket(PlayerBucketEmptyEvent e) { if (inDungeonWorld(e.getBlock().getWorld()) && !bypass(e.getPlayer())) e.setCancelled(true); }

    @EventHandler(ignoreCancelled = true)
    public void onBucketFill(PlayerBucketFillEvent e) { if (inDungeonWorld(e.getBlock().getWorld()) && !bypass(e.getPlayer())) e.setCancelled(true); }

    @EventHandler(ignoreCancelled = true)
    public void onIgnite(BlockIgniteEvent e) {
        if (inDungeonWorld(e.getBlock().getWorld()) && e.getCause() != BlockIgniteEvent.IgniteCause.FLINT_AND_STEEL) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent e) { if (inDungeonWorld(e.getLocation().getWorld())) e.blockList().clear(); }

    @EventHandler(ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent e) { if (inDungeonWorld(e.getBlock().getWorld())) e.blockList().clear(); }

    @EventHandler(ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getClickedBlock() == null || !inDungeonWorld(e.getClickedBlock().getWorld()) || bypass(e.getPlayer())) return;
        switch (e.getClickedBlock().getType()) {
            case RESPAWN_ANCHOR, TNT, CRAFTER -> e.setCancelled(true);
            default -> { if (e.getClickedBlock().getType().name().endsWith("_BED")) e.setCancelled(true); }
        }
    }
}

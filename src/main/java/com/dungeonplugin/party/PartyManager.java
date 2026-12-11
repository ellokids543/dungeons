package com.dungeonplugin.party;

import com.dungeonplugin.DungeonPlugin;
import com.dungeonplugin.util.Msg;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.*;

public final class PartyManager {
    private record Invite(UUID inviter, long expires) {}

    private final DungeonPlugin pl;
    private final Map<UUID, Party> byPlayer = new HashMap<>();
    private final Map<UUID, Invite> invites = new HashMap<>();
    private final Set<UUID> chatOff = new HashSet<>();

    public PartyManager(DungeonPlugin pl) { this.pl = pl; }

    public Party get(UUID id) { return byPlayer.get(id); }

    public Party byId(UUID partyId) {
        for (Party p : new HashSet<>(byPlayer.values())) if (p.id.equals(partyId)) return p;
        return null;
    }

    public Party ensure(Player p) {
        Party party = byPlayer.get(p.getUniqueId());
        if (party == null) { party = new Party(p.getUniqueId()); byPlayer.put(p.getUniqueId(), party); }
        return party;
    }

    // ---------------- commands ----------------

    public void invite(Player inviter, String targetName) {
        Player target = Bukkit.getPlayerExact(targetName);
        if (target == null) { Msg.send(inviter, "<red>Player not found or offline."); return; }
        if (target.equals(inviter)) { Msg.send(inviter, "<red>You cannot invite yourself."); return; }
        if (pl.instances().of(inviter.getUniqueId()) != null) { Msg.send(inviter, "<red>You cannot invite players while inside a dungeon."); return; }
        Party party = ensure(inviter);
        if (!party.leader().equals(inviter.getUniqueId())) { Msg.send(inviter, "<red>Only the party leader can invite."); return; }
        if (party.busy()) { Msg.send(inviter, "<red>Your party has a dungeon starting or running."); return; }
        if (party.members.size() >= Party.MAX_SIZE) { Msg.send(inviter, "<red>Your party is full (" + Party.MAX_SIZE + " players)."); return; }
        if (byPlayer.containsKey(target.getUniqueId())) { Msg.send(inviter, "<red>" + Msg.esc(target.getName()) + " is already in a party."); return; }
        if (pl.instances().of(target.getUniqueId()) != null) { Msg.send(inviter, "<red>That player is inside a dungeon."); return; }
        invites.put(target.getUniqueId(), new Invite(inviter.getUniqueId(), System.currentTimeMillis() + pl.config().inviteTimeoutSec() * 1000L));
        Msg.send(inviter, "<green>Invited <white>" + Msg.esc(target.getName()) + "<green>.");
        Msg.send(target, "<yellow>" + Msg.esc(inviter.getName()) + "<gray> invited you to a dungeon party. Type <green>/dungeon party accept<gray> within "
                + pl.config().inviteTimeoutSec() + "s.");
    }

    public void accept(Player p) {
        Invite inv = invites.remove(p.getUniqueId());
        if (inv == null || inv.expires < System.currentTimeMillis()) { Msg.send(p, "<red>You have no pending invitation."); return; }
        if (byPlayer.containsKey(p.getUniqueId())) { Msg.send(p, "<red>You are already in a party."); return; }
        if (pl.instances().of(p.getUniqueId()) != null) { Msg.send(p, "<red>You are inside a dungeon."); return; }
        Player leader = Bukkit.getPlayer(inv.inviter);
        Party party = byPlayer.get(inv.inviter);
        if (leader == null || party == null || !party.leader().equals(inv.inviter)) { Msg.send(p, "<red>That party no longer exists."); return; }
        if (party.busy()) { Msg.send(p, "<red>That party already has a dungeon starting or running."); return; }
        if (party.members.size() >= Party.MAX_SIZE) { Msg.send(p, "<red>That party is full."); return; }
        if (pl.worlds().isDungeonWorld(leader.getWorld())) { Msg.send(p, "<red>The leader cannot be teleported to right now."); return; }
        pl.data().setOrigin(p.getUniqueId(), p.getLocation(), true);
        party.members.add(p.getUniqueId());
        byPlayer.put(p.getUniqueId(), party);
        pl.teleport(p, leader.getLocation());
        party.broadcast("<green>" + Msg.esc(p.getName()) + "<gray> joined the party (" + party.members.size() + "/" + Party.MAX_SIZE + ").");
    }

    public void leave(Player p) {
        Party party = byPlayer.get(p.getUniqueId());
        if (party == null) { Msg.send(p, "<red>You are not in a party."); return; }
        boolean inRun = pl.instances().of(p.getUniqueId()) != null;
        removeMember(party, p.getUniqueId(), true, "left the party");
        Msg.send(p, inRun ? "<yellow>You left the dungeon and the party. Your attempt is not refunded." : "<yellow>You left the party.");
    }

    public void kick(Player leader, String name) {
        Party party = byPlayer.get(leader.getUniqueId());
        if (party == null || !party.leader().equals(leader.getUniqueId())) { Msg.send(leader, "<red>Only the party leader can kick."); return; }
        UUID target = null;
        for (UUID u : party.members) { Player o = Bukkit.getPlayer(u); if (o != null && o.getName().equalsIgnoreCase(name)) target = u; }
        if (target == null) { Msg.send(leader, "<red>That player is not in your party."); return; }
        if (target.equals(leader.getUniqueId())) { Msg.send(leader, "<red>You cannot kick yourself. Use /dungeon party disband."); return; }
        Player t = Bukkit.getPlayer(target);
        removeMember(party, target, true, "was kicked from the party");
        if (t != null) Msg.send(t, "<red>You were kicked from the party.");
    }

    public void disband(Player leader) {
        Party party = byPlayer.get(leader.getUniqueId());
        if (party == null || !party.leader().equals(leader.getUniqueId())) { Msg.send(leader, "<red>Only the party leader can disband."); return; }
        party.broadcast("<red>The party was disbanded.");
        pl.instances().cancelLaunch(party);
        for (UUID u : new ArrayList<>(party.members)) removeMember(party, u, true, null);
    }

    public void toggleChat(Player p) {
        if (chatOff.remove(p.getUniqueId())) Msg.send(p, "<green>Party chat enabled.<gray> Your messages go to your party.");
        else { chatOff.add(p.getUniqueId()); Msg.send(p, "<yellow>Party chat disabled.<gray> You are talking in public chat."); }
    }

    public boolean chatEnabled(UUID id) { return !chatOff.contains(id); }

    /** /dungeon party forfeit: leave the active run, get sent home, attempt stays consumed. */
    public void forfeit(Player p) {
        if (pl.instances().of(p.getUniqueId()) == null) { Msg.send(p, "<red>You are not inside a dungeon."); return; }
        Party party = byPlayer.get(p.getUniqueId());
        if (party != null) removeMember(party, p.getUniqueId(), true, "forfeited the dungeon");
        else pl.instances().forfeit(p.getUniqueId(), false);
        Msg.send(p, "<yellow>You forfeited the dungeon. Your attempt is not refunded.");
    }

    public void sendPartyChat(Player from, String text) {
        Party party = byPlayer.get(from.getUniqueId());
        if (party == null) return;
        Component msg = Msg.c("<dark_gray>[<light_purple>Party<dark_gray>] <white>" + Msg.esc(from.getName()) + "<gray>: <white>")
                .append(Component.text(text));
        for (Player p : party.online()) p.sendMessage(msg);
    }

    public static String plain(Component c) { return PlainTextComponentSerializer.plainText().serialize(c); }

    // ---------------- lifecycle hooks ----------------

    /** Player disconnected: leave the party (forfeiting any active run) but keep their saved origin for next login. */
    public void handleQuit(Player p) {
        invites.remove(p.getUniqueId());
        Party party = byPlayer.get(p.getUniqueId());
        if (party == null) return;
        removeMember(party, p.getUniqueId(), false, "disconnected");
    }

    /**
     * Single removal path. returnHome=false is used for offline players (their origin stays persisted and is
     * applied at next login).
     */
    public void removeMember(Party party, UUID id, boolean returnHome, String reason) {
        Player p = Bukkit.getPlayer(id);
        boolean wasLeader = party.leader().equals(id);
        boolean inRun = pl.instances().of(id) != null;
        if (inRun) pl.instances().forfeit(id, !returnHome);
        party.members.remove(id);
        byPlayer.remove(id);
        if (returnHome && !inRun && p != null && p.isOnline() && !pl.worlds().isDungeonWorld(p.getWorld())) pl.returnHome(p);
        if (party.members.isEmpty()) {
            pl.instances().cancelLaunch(party);
            return;
        }
        if (reason != null && p != null) party.broadcast("<yellow>" + Msg.esc(p.getName()) + "<gray> " + reason + ".");
        if (wasLeader) {
            pl.instances().cancelLaunch(party);
            Player n = Bukkit.getPlayer(party.leader());
            party.broadcast("<gold>" + (n != null ? Msg.esc(n.getName()) : "Someone") + "<gray> is now the party leader.");
        }
    }

    public Collection<Party> all() { return new HashSet<>(byPlayer.values()); }
}

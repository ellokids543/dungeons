package com.dungeonplugin.party;

import com.dungeonplugin.util.Msg;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** members is kept in join order; index 0 is always the leader, so succession is simply the next in line. */
public final class Party {
    public static final int MAX_SIZE = 5;

    public final UUID id = UUID.randomUUID();
    public final List<UUID> members = new ArrayList<>();
    /** Non-null while a dungeon is being generated/built for this party. */
    public UUID launchToken;
    /** Non-null while this party has a running dungeon instance. */
    public UUID instanceId;

    public Party(UUID leader) { members.add(leader); }

    public UUID leader() { return members.get(0); }
    public boolean has(UUID id) { return members.contains(id); }
    public boolean busy() { return launchToken != null || instanceId != null; }

    public List<Player> online() {
        List<Player> out = new ArrayList<>();
        for (UUID u : members) { Player p = Bukkit.getPlayer(u); if (p != null && p.isOnline()) out.add(p); }
        return out;
    }

    public void broadcast(String mini) {
        for (Player p : online()) Msg.send(p, mini);
    }
}

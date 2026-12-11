package com.dungeonplugin.cmd;

import com.dungeonplugin.DungeonPlugin;
import com.dungeonplugin.model.DungeonDef;
import com.dungeonplugin.party.Party;
import com.dungeonplugin.util.Msg;
import org.bukkit.Bukkit;
import org.bukkit.command.*;
import org.bukkit.entity.Player;

import java.util.*;

public final class DungeonCommand implements CommandExecutor, TabCompleter {
    private final DungeonPlugin pl;

    public DungeonCommand(DungeonPlugin pl) { this.pl = pl; }

    @Override
    public boolean onCommand(CommandSender s, Command c, String label, String[] a) {
        if (!(s instanceof Player p)) { Msg.send(s, "<red>Players only."); return true; }
        if (!p.hasPermission("dungeon.use")) { Msg.send(p, "<red>You do not have permission."); return true; }
        if (a.length == 0) {
            if (pl.instances().of(p.getUniqueId()) != null) { Msg.send(p, "<red>You are already inside a dungeon."); return true; }
            pl.gui().open(p);
            return true;
        }
        switch (a[0].toLowerCase()) {
            case "party" -> party(p, a);
            case "start" -> {
                if (a.length < 2) { Msg.send(p, "<red>Usage: /dungeon start <id>"); return true; }
                DungeonDef d = pl.config().dungeons.get(a[1].toLowerCase());
                if (d == null) { Msg.send(p, "<red>Unknown dungeon."); return true; }
                pl.instances().requestStart(p, d, false);
            }
            case "cancel" -> pl.instances().cancelLaunchCommand(p);
            case "forfeit" -> pl.parties().forfeit(p);
            case "attempts" -> Msg.send(p, "<gray>Attempts: <white>" + pl.attempts().remaining(p.getUniqueId()) + "/" + pl.attempts().max());
            default -> help(p);
        }
        return true;
    }

    private void party(Player p, String[] a) {
        if (a.length < 2) { help(p); return; }
        switch (a[1].toLowerCase()) {
            case "invite" -> { if (a.length < 3) Msg.send(p, "<red>Usage: /dungeon party invite <player>"); else pl.parties().invite(p, a[2]); }
            case "accept" -> pl.parties().accept(p);
            case "leave" -> pl.parties().leave(p);
            case "kick" -> { if (a.length < 3) Msg.send(p, "<red>Usage: /dungeon party kick <player>"); else pl.parties().kick(p, a[2]); }
            case "disband" -> pl.parties().disband(p);
            case "chat" -> pl.parties().toggleChat(p);
            case "forfeit" -> pl.parties().forfeit(p);
            case "list", "info" -> {
                Party party = pl.parties().get(p.getUniqueId());
                if (party == null) { Msg.send(p, "<gray>You are not in a party."); return; }
                StringBuilder sb = new StringBuilder();
                for (UUID u : party.members) {
                    Player m = Bukkit.getPlayer(u);
                    sb.append(u.equals(party.leader()) ? "<gold>* " : "<white>").append(m != null ? Msg.esc(m.getName()) : "?").append("<gray>, ");
                }
                Msg.send(p, "<gray>Party (" + party.members.size() + "/" + Party.MAX_SIZE + "): " + sb);
            }
            default -> help(p);
        }
    }

    private void help(Player p) {
        Msg.raw(p, "<gold><bold>Dungeon commands");
        for (String l : List.of("/dungeon <gray>- open the selector", "/dungeon start <id> <gray>- start (leader)", "/dungeon cancel <gray>- cancel a launch",
                "/dungeon party invite <player>", "/dungeon party accept", "/dungeon party leave", "/dungeon party kick <player>",
                "/dungeon party disband", "/dungeon party chat <gray>- toggle party chat", "/dungeon party forfeit <gray>- leave the active run",
                "/dungeon party list"))
            Msg.raw(p, "<yellow>" + l);
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command c, String label, String[] a) {
        List<String> out = new ArrayList<>();
        if (a.length == 1) out.addAll(List.of("party", "start", "cancel", "forfeit", "attempts"));
        else if (a.length == 2 && a[0].equalsIgnoreCase("party")) out.addAll(List.of("invite", "accept", "leave", "kick", "disband", "chat", "forfeit", "list"));
        else if (a.length == 2 && a[0].equalsIgnoreCase("start")) out.addAll(pl.config().dungeons.keySet());
        else if (a.length == 3 && a[0].equalsIgnoreCase("party") && (a[1].equalsIgnoreCase("invite") || a[1].equalsIgnoreCase("kick")))
            for (Player p : Bukkit.getOnlinePlayers()) out.add(p.getName());
        String last = a[a.length - 1].toLowerCase();
        out.removeIf(x -> !x.toLowerCase().startsWith(last));
        return out;
    }
}

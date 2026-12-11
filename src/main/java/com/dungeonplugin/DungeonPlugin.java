package com.dungeonplugin;

import com.dungeonplugin.cmd.AdminCommand;
import com.dungeonplugin.cmd.DungeonCommand;
import com.dungeonplugin.config.ConfigManager;
import com.dungeonplugin.data.AttemptManager;
import com.dungeonplugin.data.DataStore;
import com.dungeonplugin.gui.SelectorGui;
import com.dungeonplugin.instance.InstanceManager;
import com.dungeonplugin.instance.Mobs;
import com.dungeonplugin.instance.WorldManager;
import com.dungeonplugin.listener.GameListener;
import com.dungeonplugin.party.PartyManager;
import com.dungeonplugin.reward.RewardService;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class DungeonPlugin extends JavaPlugin {
    private ConfigManager config;
    private DataStore data;
    private AttemptManager attempts;
    private PartyManager parties;
    private InstanceManager instances;
    private WorldManager worlds;
    private RewardService rewards;
    private SelectorGui gui;
    private boolean ok;

    /** Players currently being teleported by the plugin itself (so the teleport guard lets it through). */
    public final Set<UUID> allowedTeleports = ConcurrentHashMap.newKeySet();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        Mobs.init(this);
        config = new ConfigManager(this);
        for (String w : config.reload()) getLogger().warning("Config: " + w);
        data = new DataStore(getDataFolder(), getLogger());
        attempts = new AttemptManager(getDataFolder(), getLogger(), config);
        worlds = new WorldManager(this);
        parties = new PartyManager(this);
        instances = new InstanceManager(this);
        rewards = new RewardService(this);
        gui = new SelectorGui(this);

        Bukkit.getPluginManager().registerEvents(new GameListener(this), this);
        DungeonCommand dc = new DungeonCommand(this);
        getCommand("dungeon").setExecutor(dc);
        getCommand("dungeon").setTabCompleter(dc);
        AdminCommand ac = new AdminCommand(this);
        getCommand("dungeonadmin").setExecutor(ac);
        getCommand("dungeonadmin").setTabCompleter(ac);

        // World creation is done one tick after startup so all worlds are loaded.
        Bukkit.getScheduler().runTask(this, () -> {
            ok = worlds.init();
            if (!ok) getLogger().severe("Dungeon world could not be created - dungeons are disabled.");
            else getLogger().info("Dungeon world ready. " + config.dungeons.size() + " dungeons, " + config.rooms.size() + " room templates loaded.");
        });
        Bukkit.getScheduler().runTaskTimer(this, () -> { if (ok) instances.tick(); }, 20L, 5L);
    }

    @Override
    public void onDisable() {
        if (instances != null) {
            try { instances.shutdown(); } catch (Throwable t) { getLogger().severe("Error during shutdown: " + t); }
        }
    }

    public ConfigManager config() { return config; }
    public DataStore data() { return data; }
    public AttemptManager attempts() { return attempts; }
    public PartyManager parties() { return parties; }
    public InstanceManager instances() { return instances; }
    public WorldManager worlds() { return worlds; }
    public RewardService rewards() { return rewards; }
    public SelectorGui gui() { return gui; }

    /** Teleport that the TeleportGuard allows. */
    public boolean teleport(Player p, Location to) {
        allowedTeleports.add(p.getUniqueId());
        try { return p.teleport(to); }
        finally { allowedTeleports.remove(p.getUniqueId()); }
    }

    /** Sends the player to the location saved when they joined a party / entered a dungeon, and forgets it. */
    public void returnHome(Player p) {
        Location o = data.popOrigin(p.getUniqueId());
        if (o == null && worlds.isDungeonWorld(p.getWorld())) o = Bukkit.getWorlds().get(0).getSpawnLocation();
        if (o != null) teleport(p, o);
    }
}

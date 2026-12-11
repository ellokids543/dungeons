package com.dungeonplugin.instance;

import com.dungeonplugin.DungeonPlugin;
import com.dungeonplugin.util.Msg;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.*;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.UUID;

/** Creation and scaling of dungeon mobs. Every dungeon mob carries PDC tags used by the listeners. */
public final class Mobs {
    public enum Kind { NORMAL, ELITE, MINI, MINION, BOSS }

    public static NamespacedKey K_INST, K_DMG, K_ROOM, K_KIND;
    /** Set while the plugin itself teleports a dungeon mob, so the teleport listener lets it through. */
    public static boolean allowMobTeleport;

    private Mobs() {}

    public static void init(DungeonPlugin pl) {
        K_INST = new NamespacedKey(pl, "inst"); K_DMG = new NamespacedKey(pl, "dmg");
        K_ROOM = new NamespacedKey(pl, "room"); K_KIND = new NamespacedKey(pl, "kind");
    }

    public static UUID instanceOf(Entity e) {
        String s = e.getPersistentDataContainer().get(K_INST, PersistentDataType.STRING);
        if (s == null) return null;
        try { return UUID.fromString(s); } catch (IllegalArgumentException ex) { return null; }
    }

    public static boolean isDungeonMob(Entity e) {
        return e.getPersistentDataContainer().has(K_INST, PersistentDataType.STRING);
    }

    public static double damageMult(Entity e) {
        Double d = e.getPersistentDataContainer().get(K_DMG, PersistentDataType.DOUBLE);
        return d == null ? 1.0 : d;
    }

    public static int room(Entity e) {
        Integer i = e.getPersistentDataContainer().get(K_ROOM, PersistentDataType.INTEGER);
        return i == null ? -1 : i;
    }

    public static Kind kind(Entity e) {
        String s = e.getPersistentDataContainer().get(K_KIND, PersistentDataType.STRING);
        try { return s == null ? Kind.NORMAL : Kind.valueOf(s); } catch (IllegalArgumentException ex) { return Kind.NORMAL; }
    }

    /** Spawns and tags a mob; stats are scaled by the multipliers. Returns null if the type is not alive. */
    public static LivingEntity spawn(DungeonInstance inst, Location loc, EntityType type, Kind kind, int roomIndex,
                                     double hpMult, double dmgMult, double speedMult) {
        Entity e = loc.getWorld().spawnEntity(loc, type, CreatureSpawnEvent.SpawnReason.CUSTOM);
        if (!(e instanceof LivingEntity le)) { e.remove(); return null; }
        tag(le, inst, kind, roomIndex, dmgMult);
        if (le instanceof Mob m) { m.setRemoveWhenFarAway(false); m.setCanPickupItems(false); }
        if (le instanceof Zombie z) z.setBaby(false);
        scaleAttr(le, Attribute.MAX_HEALTH, hpMult, 1000);
        le.setHealth(Math.min(le.getAttribute(Attribute.MAX_HEALTH) != null
                ? le.getAttribute(Attribute.MAX_HEALTH).getValue() : le.getHealth(), 1000));
        if (speedMult != 1.0) scaleAttr(le, Attribute.MOVEMENT_SPEED, speedMult, 2.0);
        if (kind == Kind.ELITE || kind == Kind.MINI) {
            double s = kind == Kind.MINI ? 1.35 : 1.15;
            scaleAttr(le, Attribute.SCALE, s, 6);
            le.setGlowing(true);
            le.setCustomNameVisible(true);
        }
        gear(le, inst);
        return le;
    }

    public static void tag(LivingEntity le, DungeonInstance inst, Kind kind, int roomIndex, double dmgMult) {
        PersistentDataContainer pdc = le.getPersistentDataContainer();
        pdc.set(K_INST, PersistentDataType.STRING, inst.id.toString());
        pdc.set(K_DMG, PersistentDataType.DOUBLE, dmgMult);
        pdc.set(K_ROOM, PersistentDataType.INTEGER, roomIndex);
        pdc.set(K_KIND, PersistentDataType.STRING, kind.name());
    }

    public static void scaleAttr(LivingEntity le, Attribute a, double mult, double cap) {
        AttributeInstance ai = le.getAttribute(a);
        if (ai == null) return;
        ai.setBaseValue(Math.min(cap, ai.getBaseValue() * mult));
    }

    public static void setAttr(LivingEntity le, Attribute a, double value) {
        AttributeInstance ai = le.getAttribute(a);
        if (ai != null) ai.setBaseValue(value);
    }

    public static void name(LivingEntity le, String mini) {
        le.customName(Msg.c(mini));
    }

    private static void gear(LivingEntity le, DungeonInstance inst) {
        if (!(le instanceof Zombie || le instanceof AbstractSkeleton || le instanceof PiglinAbstract)) return;
        EntityEquipment eq = le.getEquipment();
        if (eq == null) return;
        String prefix = inst.def.gearArmor;
        if (!prefix.equals("NONE")) {
            eq.setHelmet(item(prefix + "_HELMET"));
            eq.setChestplate(item(prefix + "_CHESTPLATE"));
            eq.setLeggings(item(prefix + "_LEGGINGS"));
            eq.setBoots(item(prefix + "_BOOTS"));
        }
        if (le instanceof AbstractSkeleton sk && !(le instanceof WitherSkeleton)) eq.setItemInMainHand(new ItemStack(Material.BOW));
        else eq.setItemInMainHand(item(inst.def.gearWeapon));
        eq.setHelmetDropChance(0f); eq.setChestplateDropChance(0f); eq.setLeggingsDropChance(0f);
        eq.setBootsDropChance(0f); eq.setItemInMainHandDropChance(0f); eq.setItemInOffHandDropChance(0f);
    }

    private static ItemStack item(String mat) {
        Material m = Material.matchMaterial(mat);
        return m == null ? null : new ItemStack(m);
    }
}

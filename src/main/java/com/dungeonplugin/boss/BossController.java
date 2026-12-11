package com.dungeonplugin.boss;

import com.dungeonplugin.DungeonPlugin;
import com.dungeonplugin.instance.DungeonInstance;
import com.dungeonplugin.instance.Mobs;
import com.dungeonplugin.gen.PlacedRoom;
import com.dungeonplugin.model.AbilitySpec;
import com.dungeonplugin.model.BossDef;
import com.dungeonplugin.util.Msg;
import com.dungeonplugin.util.Util;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.title.Title;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.*;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.util.*;

/**
 * Config-driven boss: a phase machine (by health %) whose abilities are picked from the current phase's list.
 * Every ability telegraphs before it hits. All timing is in ticks, advanced by tick(dt) from the manager.
 */
public final class BossController {
    private final DungeonPlugin pl;
    private final DungeonInstance inst;
    private final BossDef def;
    private final PlacedRoom room;
    private LivingEntity boss;
    private BossBar bar;
    private int phase = -1, gap = 60, invulnTicks, shieldTicks;
    private boolean dead, shielded;
    private double healthFactor = 1.0, dmgMult;
    private final Map<AbilitySpec, Integer> cd = new IdentityHashMap<>();
    private final Set<UUID> minions = new HashSet<>();
    private final Random rnd = new Random();

    public BossController(DungeonPlugin pl, DungeonInstance inst, PlacedRoom room) {
        this.pl = pl; this.inst = inst; this.def = inst.bossDef; this.room = room;
        this.dmgMult = inst.bossDamageMult();
    }

    public boolean isBoss(UUID id) { return boss != null && boss.getUniqueId().equals(id); }
    public boolean isInvulnerable() { return invulnTicks > 0 || shielded; }
    public double damageTakenFactor() { return healthFactor; }

    // ------------------------------------------------------------ spawning

    public void spawn(Location loc) {
        Entity e = loc.getWorld().spawnEntity(loc, def.entity, org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason.CUSTOM);
        if (!(e instanceof LivingEntity le)) { e.remove(); throw new IllegalStateException("boss entity type is not a living entity"); }
        boss = le;
        Mobs.tag(le, inst, Mobs.Kind.BOSS, room.index, dmgMult);
        if (le instanceof Mob m) { m.setRemoveWhenFarAway(false); m.setCanPickupItems(false); }
        double target = inst.bossHealthTarget();
        double attr = Math.min(1000, target);
        healthFactor = attr / target;
        Mobs.setAttr(le, Attribute.MAX_HEALTH, attr);
        le.setHealth(attr);
        Mobs.setAttr(le, Attribute.ATTACK_DAMAGE, def.damage);
        Mobs.setAttr(le, Attribute.KNOCKBACK_RESISTANCE, def.knockbackResist);
        if (def.speed > 0) Mobs.setAttr(le, Attribute.MOVEMENT_SPEED, def.speed);
        if (def.scale != 1.0) Mobs.setAttr(le, Attribute.SCALE, def.scale);
        if (le instanceof Zombie z) z.setBaby(false);
        EntityEquipment eq = le.getEquipment();
        if (eq != null) {
            equip(def.equipment.get("helmet"), m -> eq.setHelmet(m));
            equip(def.equipment.get("chestplate"), m -> eq.setChestplate(m));
            equip(def.equipment.get("leggings"), m -> eq.setLeggings(m));
            equip(def.equipment.get("boots"), m -> eq.setBoots(m));
            equip(def.equipment.get("mainhand"), m -> eq.setItemInMainHand(m));
            equip(def.equipment.get("offhand"), m -> eq.setItemInOffHand(m));
            eq.setHelmetDropChance(0f); eq.setChestplateDropChance(0f); eq.setLeggingsDropChance(0f);
            eq.setBootsDropChance(0f); eq.setItemInMainHandDropChance(0f); eq.setItemInOffHandDropChance(0f);
        }
        le.customName(Msg.c(def.name));
        le.setCustomNameVisible(true);
        BossBar.Color color; BossBar.Overlay style;
        try { color = BossBar.Color.valueOf(def.barColor); } catch (IllegalArgumentException x) { color = BossBar.Color.PURPLE; }
        try { style = BossBar.Overlay.valueOf(def.barStyle); } catch (IllegalArgumentException x) { style = BossBar.Overlay.PROGRESS; }
        bar = BossBar.bossBar(Msg.c(def.name), 1f, color, style);
        for (UUID u : inst.active) { Player p = Bukkit.getPlayer(u); if (p != null) { p.showBossBar(bar); intro(p); } }
        loc.getWorld().playSound(loc, Sound.ENTITY_WITHER_SPAWN, 1.2f, 0.7f);
        invulnTicks = 40;
        enterPhase(0);
    }

    private static void equip(Material m, java.util.function.Consumer<ItemStack> c) { if (m != null) c.accept(new ItemStack(m)); }

    private void intro(Player p) {
        p.showTitle(Title.title(Msg.c(def.name), Msg.c("<gray>The guardian of " + Msg.esc(inst.def.name))));
        for (String s : def.intro) Msg.raw(p, s);
    }

    public void hide(Player p) { if (bar != null) p.hideBossBar(bar); }

    public void shutdown() {
        dead = true;
        if (bar != null) for (Player p : Bukkit.getOnlinePlayers()) p.hideBossBar(bar);
        removeMinions();
        if (boss != null && boss.isValid()) boss.remove();
    }

    public void onDeath() {
        if (dead) return;
        dead = true;
        if (bar != null) for (Player p : Bukkit.getOnlinePlayers()) p.hideBossBar(bar);
        removeMinions();
    }

    private void removeMinions() {
        for (UUID u : minions) { Entity e = Bukkit.getEntity(u); if (e != null) e.remove(); }
        minions.clear();
    }

    // ------------------------------------------------------------ main loop

    public void tick(int dt) {
        if (boss == null || dead) return;
        if (!boss.isValid() || boss.isDead()) return;
        Location bl = boss.getLocation();
        // leash: never let the boss leave its arena (e.g. teleporting endermen)
        if (inst.roomIndexAt(bl) != room.index || bl.getY() < DungeonInstance.FLOOR_Y - 1) {
            Mobs.allowMobTeleport = true;
            try { boss.teleport(inst.center(room)); } finally { Mobs.allowMobTeleport = false; }
        }
        double max = boss.getAttribute(Attribute.MAX_HEALTH).getValue();
        double frac = Math.max(0, Math.min(1, boss.getHealth() / max));
        bar.progress((float) frac);
        int np = 0;
        for (int i = 0; i < def.phases.size(); i++) if (frac * 100.0 <= def.phases.get(i).atPercent()) np = i;
        if (np > phase) enterPhase(np);

        if (invulnTicks > 0) invulnTicks -= dt;
        minions.removeIf(u -> { Entity e = Bukkit.getEntity(u); return e == null || !e.isValid() || e.isDead(); });
        if (shielded) {
            shieldTicks -= dt;
            if (minions.isEmpty() || shieldTicks <= 0) endShield();
        }
        for (var en : cd.entrySet()) en.setValue(en.getValue() - dt);
        gap -= dt;

        List<Player> ps = players();
        if (ps.isEmpty()) return;
        if (boss instanceof Mob m) {
            LivingEntity t = m.getTarget();
            if (t == null || !t.isValid() || t.isDead()) m.setTarget(nearest(ps, bl));
        }
        if (gap > 0 || shielded) return;
        List<AbilitySpec> ready = new ArrayList<>();
        for (AbilitySpec a : def.phases.get(phase).abilities()) if (cd.getOrDefault(a, 0) <= 0) ready.add(a);
        AbilitySpec pick = Util.pickWeighted(ready, a -> a.weight, rnd);
        if (pick == null) return;
        cd.put(pick, pick.cooldownTicks);
        gap = def.abilityGapTicks;
        try { execute(pick, ps); }
        catch (RuntimeException ex) { pl.getLogger().warning("Boss ability " + pick.type + " failed: " + ex); }
    }

    private void enterPhase(int idx) {
        phase = idx;
        BossDef.Phase ph = def.phases.get(idx);
        cd.clear();
        for (AbilitySpec a : ph.abilities()) cd.put(a, a.cooldownTicks / 2);
        gap = 40;
        if (idx > 0) {
            invulnTicks = Math.max(invulnTicks, ph.invulnTicks());
            boss.getWorld().playSound(boss.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 1.2f, 0.8f);
            boss.getWorld().spawnParticle(Particle.EXPLOSION, boss.getLocation().add(0, 1, 0), 3, 1, 1, 1, 0);
        }
        if (!ph.message().isEmpty()) for (Player p : players()) Msg.raw(p, ph.message());
        List<Player> ps = players();
        if (!ps.isEmpty() && idx > 0) for (AbilitySpec a : ph.onEnter()) execute(a, ps);
    }

    // ------------------------------------------------------------ helpers

    private List<Player> players() {
        List<Player> out = new ArrayList<>();
        for (UUID u : inst.active) {
            Player p = Bukkit.getPlayer(u);
            if (p != null && !p.isDead() && p.getWorld() == inst.world && inst.roomIndexAt(p.getLocation()) == room.index) out.add(p);
        }
        return out;
    }

    private Player nearest(List<Player> ps, Location l) {
        Player best = null; double bd = Double.MAX_VALUE;
        for (Player p : ps) { double d = p.getLocation().distanceSquared(l); if (d < bd) { bd = d; best = p; } }
        return best;
    }

    private Player random(List<Player> ps) { return ps.get(rnd.nextInt(ps.size())); }
    private double dmg(AbilitySpec s, String k, double def) { return s.d(k, def) * dmgMult; }

    private boolean alive() { return !dead && boss != null && boss.isValid() && inst.state == DungeonInstance.State.RUNNING; }

    private void later(int ticks, Runnable r) {
        Bukkit.getScheduler().runTaskLater(pl, () -> { if (alive()) r.run(); }, Math.max(1, ticks));
    }

    private void repeat(int period, int total, java.util.function.IntConsumer step, Runnable end) {
        final int[] t = {0};
        Bukkit.getScheduler().runTaskTimer(pl, task -> {
            if (!alive()) { task.cancel(); return; }
            try { step.accept(t[0]); } catch (CancelRepeat c) { task.cancel(); return; }
            t[0] += period;
            if (t[0] >= total) { task.cancel(); if (end != null) end.run(); }
        }, 0L, period);
    }

    private void hurt(Player p, double amount) { if (!p.isDead() && amount > 0) p.damage(amount); }

    private void knock(Player p, Location from, double power, double up) {
        Vector v = p.getLocation().toVector().subtract(from.toVector()).setY(0);
        if (v.lengthSquared() < 0.01) v = new Vector(rnd.nextDouble() - 0.5, 0, rnd.nextDouble() - 0.5);
        p.setVelocity(v.normalize().multiply(power).setY(up));
    }

    private static double flat(Location a, Location b) { return Math.hypot(a.getX() - b.getX(), a.getZ() - b.getZ()); }

    private Particle particle(AbilitySpec s, Particle def) {
        try { return Particle.valueOf(s.s("particle", def.name()).toUpperCase()); } catch (IllegalArgumentException e) { return def; }
    }

    private void ring(Location c, double r, Particle p, int pts) {
        for (int i = 0; i < pts; i++) {
            double a = i * 2 * Math.PI / pts;
            c.getWorld().spawnParticle(p, c.getX() + Math.cos(a) * r, c.getY() + 0.15, c.getZ() + Math.sin(a) * r, 1, 0, 0, 0, 0);
        }
    }

    private void telegraph(Location c, double r, int ticks, Particle p) {
        repeat(4, Math.max(4, ticks), t -> ring(c, r, p, Math.max(16, (int) (r * 6))), null);
    }

    private void announce(AbilitySpec s) {
        String m = s.s("message", "");
        if (!m.isEmpty()) for (Player p : players()) p.sendActionBar(Msg.c(m));
    }

    private PotionEffectType effect(String name) {
        return Registry.POTION_EFFECT_TYPE.get(NamespacedKey.minecraft(name.toLowerCase()));
    }

    // ------------------------------------------------------------ abilities

    private void execute(AbilitySpec s, List<Player> ps) {
        announce(s);
        switch (s.type) {
            case "SLAM" -> slam(boss.getLocation().clone(), s.d("radius", 5), s.i("telegraph", 20), dmg(s, "damage", 10), s.d("knockback", 1.1), particle(s, Particle.CRIT));
            case "LEAP" -> leap(s, random(ps));
            case "SUMMON" -> summon(s);
            case "PROJECTILE" -> projectiles(s, ps);
            case "SHOCKWAVE" -> shockwave(s);
            case "POISON_POOLS" -> pools(s, ps);
            case "FROST_NOVA" -> nova(s);
            case "LIGHTNING" -> lightning(s, ps);
            case "VOID_PULL" -> voidPull(s);
            case "TELEPORT_STRIKE" -> teleportStrike(s, random(ps));
            case "CHARGE" -> charge(s, random(ps));
            case "SHIELD_ADDS" -> shield(s);
            case "ENRAGE" -> enrage(s);
            case "EFFECT_PULSE" -> pulse(s, ps);
            default -> pl.getLogger().warning("Unknown boss ability type '" + s.type + "' in boss " + def.id);
        }
    }

    private void slam(Location c, double radius, int tele, double damage, double kb, Particle tp) {
        telegraph(c, radius, tele, tp);
        later(tele, () -> {
            c.getWorld().spawnParticle(Particle.EXPLOSION, c, 2, radius / 4, 0.3, radius / 4, 0);
            c.getWorld().playSound(c, Sound.ENTITY_GENERIC_EXPLODE, 1f, 0.7f);
            for (Player p : players()) if (flat(p.getLocation(), c) <= radius && Math.abs(p.getLocation().getY() - c.getY()) < 3) {
                hurt(p, damage); knock(p, c, kb, 0.5);
            }
        });
    }

    private void leap(AbilitySpec s, Player t) {
        Location from = boss.getLocation();
        Vector dir = t.getLocation().toVector().subtract(from.toVector()).setY(0);
        double dist = dir.length();
        if (dist < 0.1) return;
        boss.setVelocity(dir.normalize().multiply(Math.min(1.7, dist / 12.0 + 0.5)).setY(0.95));
        boss.getWorld().playSound(from, Sound.ENTITY_RAVAGER_ROAR, 1f, 1f);
        later(24, () -> slam(boss.getLocation().clone(), s.d("radius", 5), 1, dmg(s, "damage", 12), s.d("knockback", 1.2), Particle.CRIT));
    }

    private void summon(AbilitySpec s) {
        List<EntityType> types = new ArrayList<>();
        for (Object o : s.list("entities")) try { types.add(EntityType.valueOf(String.valueOf(o).toUpperCase())); } catch (IllegalArgumentException ignored) { }
        if (types.isEmpty()) try { types.add(EntityType.valueOf(s.s("entity", "ZOMBIE").toUpperCase())); } catch (IllegalArgumentException e) { types.add(EntityType.ZOMBIE); }
        int count = s.i("count", 3) + (int) Math.round(s.d("per-player", 0.5) * (inst.scale - 1));
        for (int i = 0; i < count && minions.size() < def.maxMinions; i++) {
            double a = rnd.nextDouble() * Math.PI * 2, r = 3 + rnd.nextDouble() * 4;
            Location l = boss.getLocation().clone().add(Math.cos(a) * r, 0, Math.sin(a) * r);
            if (inst.roomIndexAt(l) != room.index || !l.getBlock().isPassable()) l = pl.instances().spawnSpot(inst, room);
            LivingEntity e = pl.instances().spawnMinion(inst, room, l, types.get(rnd.nextInt(types.size())),
                    s.d("health-mult", 1.0), s.d("damage-mult", 1.0));
            if (e != null) { minions.add(e.getUniqueId()); l.getWorld().spawnParticle(Particle.SMOKE, l, 15, 0.3, 0.5, 0.3, 0.02); }
        }
        boss.getWorld().playSound(boss.getLocation(), Sound.ENTITY_EVOKER_PREPARE_SUMMON, 1f, 0.8f);
    }

    private void projectiles(AbilitySpec s, List<Player> ps) {
        int count = s.i("count", 3);
        double spread = Math.toRadians(s.d("spread", 12)), speed = s.d("speed", 0.8);
        double damage = dmg(s, "damage", 6);
        Particle part = particle(s, Particle.FLAME);
        int slowTicks = s.i("slow", 0);
        for (int i = 0; i < count; i++) {
            final int idx = i;
            later(i * s.i("interval", 6), () -> {
                List<Player> cur = players();
                if (cur.isEmpty()) return;
                Player t = cur.get(idx % cur.size());
                Location o = boss.getEyeLocation();
                Vector d = t.getEyeLocation().toVector().subtract(o.toVector()).normalize();
                double a = (rnd.nextDouble() - 0.5) * 2 * spread;
                d = new Vector(d.getX() * Math.cos(a) - d.getZ() * Math.sin(a), d.getY(), d.getX() * Math.sin(a) + d.getZ() * Math.cos(a)).normalize();
                bolt(o.clone(), d.multiply(speed), damage, part, slowTicks);
            });
        }
    }

    private void bolt(Location pos, Vector vel, double damage, Particle part, int slow) {
        repeat(1, 70, t -> {
            pos.add(vel);
            pos.getWorld().spawnParticle(part, pos, 3, 0.05, 0.05, 0.05, 0);
            if (pos.getBlock().getType().isSolid()) { pos.getWorld().spawnParticle(Particle.SMOKE, pos, 8, 0.2, 0.2, 0.2, 0.02); throw new CancelRepeat(); }
            for (Player p : players()) if (p.getBoundingBox().expand(0.5).contains(pos.toVector())) {
                hurt(p, damage);
                if (slow > 0) p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, slow, 1));
                pos.getWorld().spawnParticle(Particle.EXPLOSION, pos, 1);
                throw new CancelRepeat();
            }
        }, null);
    }

    /** Thrown inside repeat() steps to stop a bolt; caught by the scheduler wrapper below. */
    private static final class CancelRepeat extends RuntimeException {
        CancelRepeat() { super(null, null, false, false); }
    }

    private void shockwave(AbilitySpec s) {
        int rings = s.i("rings", 2);
        double maxR = s.d("max-radius", 14), damage = dmg(s, "damage", 9);
        for (int k = 0; k < rings; k++) {
            later(14 + k * 22, () -> {
                Location c = boss.getLocation().clone();
                Set<UUID> hit = new HashSet<>();
                boss.getWorld().playSound(c, Sound.ENTITY_WARDEN_SONIC_BOOM, 1f, 0.9f);
                final double[] r = {1.5};
                repeat(2, 200, t -> {
                    r[0] += 1.4;
                    if (r[0] > maxR) throw new CancelRepeat();
                    ring(c, r[0], Particle.CLOUD, (int) (r[0] * 7));
                    for (Player p : players())
                        if (!hit.contains(p.getUniqueId()) && Math.abs(flat(p.getLocation(), c) - r[0]) <= 1.5 && p.getLocation().getY() <= c.getY() + 0.7) {
                            hit.add(p.getUniqueId()); hurt(p, damage); knock(p, c, 0.8, 0.45);
                        }
                }, null);
            });
        }
        telegraph(boss.getLocation(), 3, 14, Particle.CLOUD);
    }

    private void pools(AbilitySpec s, List<Player> ps) {
        int count = s.i("count", 3) + (inst.scale - 1) / 2;
        double radius = s.d("radius", 3.5), dps = dmg(s, "damage", 3);
        int dur = (int) (s.d("duration", 8) * 20);
        Particle part = particle(s, Particle.WITCH);
        for (int i = 0; i < count; i++) {
            Location c = random(ps).getLocation().clone().add(rnd.nextDouble() * 4 - 2, 0, rnd.nextDouble() * 4 - 2);
            c.setY(DungeonInstance.FLOOR_Y + 1);
            if (inst.roomIndexAt(c) != room.index) continue;
            repeat(10, dur + 20, t -> {
                ring(c, radius, part, 24);
                c.getWorld().spawnParticle(part, c, 12, radius / 2, 0.2, radius / 2, 0);
                if (t < 20) return; // 1 second telegraph
                for (Player p : players()) if (flat(p.getLocation(), c) <= radius) {
                    hurt(p, dps);
                    p.addPotionEffect(new PotionEffect(PotionEffectType.POISON, 40, 0));
                }
            }, null);
        }
    }

    private void nova(AbilitySpec s) {
        Location c = boss.getLocation().clone();
        double radius = s.d("radius", 8), damage = dmg(s, "damage", 8);
        int tele = s.i("telegraph", 24);
        telegraph(c, radius, tele, Particle.SNOWFLAKE);
        later(tele, () -> {
            c.getWorld().spawnParticle(Particle.SNOWFLAKE, c.clone().add(0, 1, 0), 120, radius / 2, 1, radius / 2, 0.05);
            c.getWorld().playSound(c, Sound.BLOCK_GLASS_BREAK, 1.5f, 0.6f);
            for (Player p : players()) if (flat(p.getLocation(), c) <= radius) {
                hurt(p, damage);
                p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, s.i("slow", 80), 1));
                p.setFreezeTicks(Math.max(p.getFreezeTicks(), 140));
            }
        });
    }

    private void lightning(AbilitySpec s, List<Player> ps) {
        int count = s.i("count", ps.size());
        int delay = s.i("delay", 30);
        double damage = dmg(s, "damage", 10);
        List<Player> targets = new ArrayList<>(ps);
        Collections.shuffle(targets, rnd);
        for (int i = 0; i < Math.min(count, Math.max(count, 1)); i++) {
            Location c = targets.get(i % targets.size()).getLocation().clone();
            c.setY(DungeonInstance.FLOOR_Y + 1);
            telegraph(c, 2.5, delay, Particle.ELECTRIC_SPARK);
            later(delay, () -> {
                c.getWorld().strikeLightningEffect(c);
                for (Player p : players()) if (flat(p.getLocation(), c) <= 2.7) hurt(p, damage);
            });
        }
    }

    private void voidPull(AbilitySpec s) {
        double radius = s.d("radius", 14), strength = s.d("strength", 0.22);
        int dur = (int) (s.d("duration", 3) * 20);
        double blast = dmg(s, "damage", 12);
        boss.getWorld().playSound(boss.getLocation(), Sound.BLOCK_PORTAL_TRIGGER, 1f, 0.5f);
        repeat(2, dur, t -> {
            Location c = boss.getLocation();
            ring(c.clone(), radius * (1 - (double) t / dur), Particle.PORTAL, 30);
            for (Player p : players()) if (p.getLocation().distance(c) <= radius) {
                Vector v = c.toVector().subtract(p.getLocation().toVector()).setY(0.05);
                if (v.lengthSquared() > 1) p.setVelocity(p.getVelocity().add(v.normalize().multiply(strength)));
            }
        }, () -> {
            Location c = boss.getLocation().clone();
            c.getWorld().spawnParticle(Particle.EXPLOSION, c, 3, 1.5, 0.5, 1.5, 0);
            c.getWorld().playSound(c, Sound.ENTITY_GENERIC_EXPLODE, 1f, 0.6f);
            for (Player p : players()) if (flat(p.getLocation(), c) <= 4.5) { hurt(p, blast); knock(p, c, 1.2, 0.5); }
        });
    }

    private void teleportStrike(AbilitySpec s, Player t) {
        Location tl = t.getLocation();
        Vector back = tl.getDirection().setY(0).normalize().multiply(-2.2);
        Location dest = tl.clone().add(back);
        dest.setY(DungeonInstance.FLOOR_Y + 1);
        if (inst.roomIndexAt(dest) != room.index || !dest.getBlock().isPassable()) dest = tl.clone();
        boss.getWorld().spawnParticle(Particle.PORTAL, boss.getLocation().add(0, 1, 0), 40, 0.5, 1, 0.5, 0.5);
        Mobs.allowMobTeleport = true;
        try { boss.teleport(dest); } finally { Mobs.allowMobTeleport = false; }
        boss.getWorld().spawnParticle(Particle.PORTAL, dest.clone().add(0, 1, 0), 40, 0.5, 1, 0.5, 0.5);
        boss.getWorld().playSound(dest, Sound.ENTITY_ENDERMAN_TELEPORT, 1.2f, 0.6f);
        slam(dest.clone(), s.d("radius", 3.8), s.i("telegraph", 12), dmg(s, "damage", 11), 1.0, Particle.CRIT);
    }

    private void charge(AbilitySpec s, Player t) {
        Location o = boss.getLocation().clone();
        Vector dir = t.getLocation().toVector().subtract(o.toVector()).setY(0);
        if (dir.lengthSquared() < 0.01) return;
        dir.normalize();
        int tele = s.i("telegraph", 16);
        double dmg = dmg(s, "damage", 10), speed = s.d("speed", 1.5);
        repeat(2, tele, k -> { for (int i = 1; i <= 14; i++) o.getWorld().spawnParticle(Particle.CRIT, o.clone().add(dir.clone().multiply(i)).add(0, 0.2, 0), 1, 0, 0, 0, 0); }, null);
        later(tele, () -> {
            Set<UUID> hit = new HashSet<>();
            repeat(1, 14, k -> {
                boss.setVelocity(dir.clone().multiply(speed).setY(0.0));
                for (Player p : players()) if (!hit.contains(p.getUniqueId()) && p.getLocation().distance(boss.getLocation()) < 2.4) {
                    hit.add(p.getUniqueId()); hurt(p, dmg); knock(p, boss.getLocation(), 1.3, 0.5);
                }
            }, () -> boss.setVelocity(new Vector(0, 0, 0)));
        });
    }

    private void shield(AbilitySpec s) {
        int before = minions.size();
        summon(s);
        if (minions.size() == before) return;
        shielded = true;
        shieldTicks = (int) (s.d("duration", 25) * 20);
        boss.setGlowing(true);
        bar.name(Msg.c("<white>" + def.name + " <gray>(shielded)"));
        bar.color(BossBar.Color.WHITE);
        for (Player p : players()) Msg.send(p, "<yellow>" + Msg.esc(MiniStrip.strip(def.name)) + " is shielded! Destroy the summoned minions!");
        boss.getWorld().playSound(boss.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 1.2f, 0.7f);
    }

    private void endShield() {
        shielded = false;
        boss.setGlowing(false);
        bar.name(Msg.c(def.name));
        try { bar.color(BossBar.Color.valueOf(def.barColor)); } catch (IllegalArgumentException e) { bar.color(BossBar.Color.PURPLE); }
        boss.getWorld().playSound(boss.getLocation(), Sound.BLOCK_BEACON_DEACTIVATE, 1.2f, 0.7f);
    }

    private void enrage(AbilitySpec s) {
        int dur = (int) (s.d("duration", 15) * 20);
        boss.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, dur, s.i("strength", 1)));
        boss.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, dur, s.i("speed", 1)));
        boss.getWorld().playSound(boss.getLocation(), Sound.ENTITY_RAVAGER_ROAR, 1.3f, 0.6f);
        boss.getWorld().spawnParticle(Particle.CRIT, boss.getLocation().add(0, 1.5, 0), 40, 0.6, 1, 0.6, 0.2);
    }

    private void pulse(AbilitySpec s, List<Player> ps) {
        double damage = dmg(s, "damage", 0);
        for (Player p : ps) {
            for (Object o : s.list("effects")) {
                if (!(o instanceof Map<?, ?> m)) continue;
                Map<String, Object> e = Util.strMap(m);
                PotionEffectType t = effect(Util.str(e, "type", "DARKNESS"));
                if (t != null) p.addPotionEffect(new PotionEffect(t, (int) Util.num(e, "duration", 100), (int) Util.num(e, "amplifier", 0)));
            }
            if (damage > 0) hurt(p, damage);
        }
        boss.getWorld().playSound(boss.getLocation(), Sound.ENTITY_WARDEN_SONIC_CHARGE, 1.2f, 0.8f);
    }
}

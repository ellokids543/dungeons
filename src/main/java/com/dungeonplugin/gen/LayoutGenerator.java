package com.dungeonplugin.gen;

import java.util.*;

/**
 * Pure (Bukkit-free) procedural layout generator. A main chain start -> ... -> boss is found with a bounded
 * backtracking search; side rooms are then attached to free doors. Every candidate layout is validated and
 * thrown away on any error, so callers only ever see layouts that passed {@link LayoutValidator}.
 */
public final class LayoutGenerator {
    private final GenSpec spec;
    private final Map<RoomType, List<RoomTemplate>> pool = new EnumMap<>(RoomType.class);
    private Random rnd;
    private Layout L;
    private List<RoomType> plan;
    private int budget;
    private long curSeed;

    public LayoutGenerator(GenSpec spec, Collection<RoomTemplate> templates) {
        this.spec = spec;
        for (RoomTemplate t : templates) {
            if (!t.allowedIn(spec.theme()) || t.doors.isEmpty()) continue;
            pool.computeIfAbsent(t.type, k -> new ArrayList<>()).add(t);
        }
    }

    private List<RoomTemplate> of(RoomType t) { return pool.getOrDefault(t, List.of()); }

    public Layout generate(long seed) throws GenerationException {
        List<String> missing = new ArrayList<>();
        for (RoomType t : new RoomType[]{RoomType.START, RoomType.COMBAT, RoomType.BOSS})
            if (of(t).isEmpty()) missing.add(t.name());
        if (spec.elites() > 0 && of(RoomType.ELITE).isEmpty()) missing.add("ELITE");
        if (spec.minibosses() > 0 && of(RoomType.MINIBOSS).isEmpty()) missing.add("MINIBOSS");
        if (spec.treasure() > 0 && of(RoomType.TREASURE).isEmpty()) missing.add("TREASURE");
        if (spec.puzzle() > 0 && of(RoomType.PUZZLE).isEmpty()) missing.add("PUZZLE");
        if (spec.corridorChance() > 0 && of(RoomType.CORRIDOR).isEmpty()) missing.add("CORRIDOR");
        if (!missing.isEmpty())
            throw new GenerationException("No room templates of type " + missing + " for theme '" + spec.theme() + "'");

        String lastError = "unknown";
        for (int attempt = 1; attempt <= spec.maxAttempts(); attempt++) {
            curSeed = seed; rnd = new Random(seed * 31 + attempt);
            Layout res = tryBuild();
            if (res == null) { lastError = "search exhausted"; continue; }
            List<String> errs = LayoutValidator.validate(res, spec);
            if (errs.isEmpty()) { res.attemptsUsed = attempt; return res; }
            lastError = errs.get(0);
        }
        throw new GenerationException("Could not generate a valid layout after " + spec.maxAttempts() + " attempts (" + lastError + ")");
    }

    private Layout tryBuild() {
        L = new Layout(curSeed);
        plan = makePlan();
        budget = 6000;
        List<RoomTemplate> starts = ordered(of(RoomType.START));
        RoomTemplate st = starts.get(0);
        PlacedRoom s = L.place(st, rnd.nextInt(4), 0, 0);
        s.mainPath = true;
        L.mainPath.add(s.index);
        if (!extend(0)) return null;
        List<RoomType> sides = new ArrayList<>();
        for (int i = 0; i < spec.treasure(); i++) sides.add(RoomType.TREASURE);
        for (int i = 0; i < spec.puzzle(); i++) sides.add(RoomType.PUZZLE);
        Collections.shuffle(sides, rnd);
        for (RoomType t : sides) if (!attachSide(t)) return null;
        Layout out = L; L = null;
        return out;
    }

    private List<RoomType> makePlan() {
        int M = spec.minMain() + rnd.nextInt(spec.maxMain() - spec.minMain() + 1);
        int slots = Math.max(0, M - 2);
        RoomType[] mid = new RoomType[slots];
        List<Integer> free = new ArrayList<>();
        for (int i = 0; i < slots; i++) free.add(i);
        int mb = Math.min(spec.minibosses(), slots);
        for (int k = 0; k < mb; k++) {
            List<Integer> back = new ArrayList<>();
            for (int i : free) if (i >= slots / 2) back.add(i);
            if (back.isEmpty()) back.addAll(free);
            int pick = back.get(rnd.nextInt(back.size()));
            mid[pick] = RoomType.MINIBOSS; free.remove((Integer) pick);
        }
        int el = Math.min(spec.elites(), free.size());
        for (int k = 0; k < el; k++) {
            int pick = free.remove(rnd.nextInt(free.size()));
            mid[pick] = RoomType.ELITE;
        }
        List<RoomType> p = new ArrayList<>();
        for (int i = 0; i < slots; i++) {
            maybeCorridor(p);
            p.add(mid[i] == null ? RoomType.COMBAT : mid[i]);
        }
        maybeCorridor(p);
        p.add(RoomType.BOSS);
        return p;
    }

    private void maybeCorridor(List<RoomType> p) {
        if (spec.corridorChance() <= 0) return;
        if (rnd.nextDouble() < spec.corridorChance()) {
            p.add(RoomType.CORRIDOR);
            if (rnd.nextDouble() < spec.corridorChance() * 0.25) p.add(RoomType.CORRIDOR);
        }
    }

    private boolean extend(int i) {
        if (i == plan.size()) return true;
        if (budget-- < 0) return false;
        PlacedRoom tail = L.rooms.get(L.mainPath.get(L.mainPath.size() - 1));
        List<RoomTemplate> cands = ordered(of(plan.get(i)));
        for (int d : shuffledFreeDoors(tail)) {
            for (RoomTemplate t : cands) {
                for (int rot : shuffledRotations()) {
                    RoomTemplate.Shape sh = t.shape(rot);
                    for (int nd = 0; nd < sh.doors().size(); nd++) {
                        PlacedRoom n = tryPlace(tail, d, t, rot, nd);
                        if (n == null) continue;
                        n.mainPath = true;
                        L.mainPath.add(n.index);
                        if (extend(i + 1)) return true;
                        L.mainPath.remove(L.mainPath.size() - 1);
                        L.unplaceLast();
                        if (budget < 0) return false;
                    }
                }
            }
        }
        return false;
    }

    private boolean attachSide(RoomType type) {
        List<PlacedRoom> parents = new ArrayList<>(L.rooms);
        Collections.shuffle(parents, rnd);
        List<RoomTemplate> cands = ordered(of(type));
        for (PlacedRoom p : parents) {
            if (p.type() == RoomType.BOSS) continue;
            for (int d : shuffledFreeDoors(p))
                for (RoomTemplate t : cands)
                    for (int rot : shuffledRotations())
                        for (int nd = 0; nd < t.shape(rot).doors().size(); nd++)
                            if (tryPlace(p, d, t, rot, nd) != null) return true;
        }
        return false;
    }

    /** Places template t (rotated) so that its door nd mates with parent door d. Returns null if impossible. */
    private PlacedRoom tryPlace(PlacedRoom parent, int d, RoomTemplate t, int rot, int nd) {
        RoomTemplate.Shape sh = t.shape(rot);
        Door nDoor = sh.doors().get(nd);
        Side ps = parent.doorSide(d);
        if (nDoor.side() != ps.opposite()) return null;
        int cellX = parent.doorCellX(d) + ps.dx, cellZ = parent.doorCellZ(d) + ps.dz;
        int ox = cellX - nDoor.cx(), oz = cellZ - nDoor.cz();
        if (!L.fits(sh, ox, oz, spec.extent())) return null;
        PlacedRoom n = L.place(t, rot, ox, oz);
        Layout.link(parent, d, n, nd);
        return n;
    }

    private List<Integer> shuffledFreeDoors(PlacedRoom r) {
        List<Integer> l = new ArrayList<>();
        for (int d = 0; d < r.doorCount(); d++) if (r.doorFree(d)) l.add(d);
        Collections.shuffle(l, rnd);
        return l;
    }

    private List<Integer> shuffledRotations() {
        List<Integer> l = new ArrayList<>(List.of(0, 1, 2, 3));
        Collections.shuffle(l, rnd);
        return l;
    }

    /** Weighted random ordering (Efraimidis-Spirakis). */
    private List<RoomTemplate> ordered(List<RoomTemplate> in) {
        List<RoomTemplate> out = new ArrayList<>(in);
        Map<RoomTemplate, Double> key = new IdentityHashMap<>();
        for (RoomTemplate t : out) key.put(t, Math.pow(rnd.nextDouble(), 1.0 / t.weight));
        out.sort((a, b) -> Double.compare(key.get(b), key.get(a)));
        return out;
    }
}

package com.dungeonplugin.gen;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Mirrors the shipped rooms.yml / dungeon profiles: every generated layout must validate. */
class LayoutGeneratorTest {
    // min, max, elites, minibosses, treasure, puzzle (worst-case side rooms of D, C, B, A, S)
    private static final int[][] PROFILES = {{6, 8, 0, 0, 1, 0}, {8, 11, 1, 0, 2, 1}, {10, 14, 2, 1, 2, 1}, {13, 17, 3, 1, 2, 2}, {16, 22, 4, 2, 3, 2}};

    @Test
    void everyLayoutIsValidAndTraversable() throws Exception {
        List<RoomTemplate> templates = TestRooms.all();
        for (int[] g : PROFILES) {
            GenSpec spec = new GenSpec(g[0], g[1], g[2], g[3], g[4], g[5], 0.4, "catacombs", 12, 300);
            for (long seed = 0; seed < 400; seed++) {
                Layout L = new LayoutGenerator(spec, templates).generate(seed);
                assertEquals(List.of(), LayoutValidator.validate(L, spec), "seed " + seed);
                assertNotNull(L.first(RoomType.START));
                assertNotNull(L.first(RoomType.BOSS));
            }
        }
    }

    @Test
    void generationIsDeterministicPerSeed() throws Exception {
        GenSpec spec = new GenSpec(8, 11, 1, 0, 1, 1, 0.4, "catacombs", 12, 300);
        String a = new LayoutGenerator(spec, TestRooms.all()).generate(42).ascii();
        String b = new LayoutGenerator(spec, TestRooms.all()).generate(42).ascii();
        assertEquals(a, b);
    }

    @Test
    void differentSeedsGiveDifferentLayouts() throws Exception {
        GenSpec spec = new GenSpec(10, 14, 2, 1, 2, 1, 0.4, "catacombs", 12, 300);
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (long s = 0; s < 30; s++) seen.add(new LayoutGenerator(spec, TestRooms.all()).generate(s).ascii());
        assertTrue(seen.size() > 25, "layouts should vary, got " + seen.size());
    }

    @Test
    void rotationKeepsDoorsOnTheBoundary() {
        for (RoomTemplate t : TestRooms.all())
            for (int q = 0; q < 4; q++) {
                RoomTemplate.Shape s = t.shape(q);
                for (Door d : s.doors()) {
                    boolean edge = switch (d.side()) {
                        case N -> d.cz() == 0; case S -> d.cz() == s.h() - 1;
                        case W -> d.cx() == 0; case E -> d.cx() == s.w() - 1;
                    };
                    assertTrue(edge, t.id + " rotation " + q);
                }
            }
    }

    @Test
    void failsCleanlyWhenTemplatesAreMissing() {
        GenSpec spec = new GenSpec(6, 8, 0, 0, 0, 0, 0.0, "catacombs", 12, 20);
        assertThrows(GenerationException.class, () -> new LayoutGenerator(spec, List.of()).generate(1));
    }
}

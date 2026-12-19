package dev.apoc.raid;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.apoc.raid.arcade.PachinkoSim;
import dev.apoc.raid.arcade.PocketMcGame;
import org.junit.jupiter.api.Test;

/** Unit tests for the pure-Java mini-game engines inside "The World" PSP and the Neon Pachinko Parlor. */
class ArcadeUnitTests {
    @Test
    void pocketMcBreaksPlacesAndSerializesCleanly() {
        PocketMcGame game = new PocketMcGame();
        // Default island has grass on y=2 across x=1..10, z=1..10.
        assertEquals(PocketMcGame.GRASS, game.get(5, 2, 5));
        assertEquals(PocketMcGame.COBBLE, game.get(5, 1, 5));

        // Aim downward at a grass block in front and break it, then place cobblestone back.
        game.px = 5.5;
        game.py = 3.05;
        game.pz = 6.5;
        game.yaw = Math.PI; // looking toward -Z
        game.pitch = -0.65;
        PocketMcGame.Hit hit = game.raycast(5.5);
        assertNotNull(hit, "expected raycast to hit default island");
        assertTrue(game.breakTarget(), "breaking targeted block should succeed");
        assertEquals(PocketMcGame.AIR, game.get(hit.bx(), hit.by(), hit.bz()));

        game.selected = PocketMcGame.COBBLE;
        PocketMcGame.Hit afterBreak = game.raycast(5.5);
        assertNotNull(afterBreak);
        assertTrue(game.placeTarget(), "placing cobblestone should succeed");
        assertEquals(PocketMcGame.COBBLE, game.get(afterBreak.nx(), afterBreak.ny(), afterBreak.nz()));

        // Pack into 288 bytes and unpack into a fresh game instance.
        byte[] packed = game.pack();
        assertEquals(PocketMcGame.PACKED_BYTES, packed.length);
        PocketMcGame restored = new PocketMcGame(packed);
        assertArrayEquals(packed, restored.pack());
        assertEquals(PocketMcGame.COBBLE, restored.get(afterBreak.nx(), afterBreak.ny(), afterBreak.nz()));

        // Software DDA framebuffer renders cleanly without throwing.
        int[] fb = new int[80 * 45];
        restored.renderAbgr(fb, 80, 45);
        assertTrue(fb[0] != 0 && fb[fb.length / 2] != 0);
    }

    @Test
    void pachinkoSimLaunchesBouncesAndScores() {
        PachinkoSim sim = new PachinkoSim(12345L);
        sim.trayBalls = 100;
        assertTrue(sim.launch(0.75f), "launch should consume one ball");
        assertEquals(99, sim.trayBalls);
        assertEquals(1, sim.balls.size());

        boolean hitPin = false;
        for (int i = 0; i < 600; i++) {
            if (i % 7 == 0 && sim.trayBalls > 0) {
                sim.launch(0.45f + (i % 5) * 0.12f);
            }
            PachinkoSim.Event ev = sim.tick();
            if (ev == PachinkoSim.Event.PIN_HIT) hitPin = true;
        }
        assertTrue(hitPin, "launched steel balls should collide with brass pins");
    }
}

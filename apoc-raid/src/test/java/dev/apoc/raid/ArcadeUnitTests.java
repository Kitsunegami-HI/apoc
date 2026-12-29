package dev.apoc.raid;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.apoc.raid.arcade.PachinkoRound;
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
    void serverReplaysOnlyIssuedBallsAndNeverRepeatsAWin() {
        int wins = 0;
        for (long seed = 1; seed <= 12; seed++) {
            PachinkoSim screen = new PachinkoSim(seed);
            screen.trayBalls = 50;
            PachinkoRound server = new PachinkoRound(seed, 50, 0);
            PachinkoRound unpaid = new PachinkoRound(seed, 0, 0);
            for (int i = 0; i < 1600; i++) {
                float power = 0.35f + (i % 7) * 0.1f;
                if (screen.launch(power)) {
                    assertFalse(server.advance(i, power, i * 25L));
                    unpaid.advance(i, power, i * 25L);
                }
                boolean won = screen.tick() == PachinkoSim.Event.JACKPOT;
                int frame = i + 1;
                if (won || frame % PachinkoRound.SYNC_FRAMES == 0) {
                    long now = frame * 25L;
                    assertEquals(won, server.advance(frame, 0, now));
                    assertEquals(screen.bestScore, server.score());
                    assertFalse(server.advance(frame, 0, now));
                    assertFalse(server.advance(frame - 1, power, now));
                    assertFalse(unpaid.advance(frame, 0, now));
                    assertEquals(0, unpaid.score());
                    if (won) wins++;
                }
            }
        }
        assertTrue(wins > 0, "exercise a real win");
    }

    @Test
    void whatASlowConnectionHeldBackStillCounts() {
        PachinkoSim screen = new PachinkoSim(7L);
        screen.trayBalls = 50;
        PachinkoRound server = new PachinkoRound(7L, 50, 0);
        for (int i = 0; i < 1000; i++) {
            // The first ten seconds come all at once.
            long now = Math.max(10_000, i * 25L);
            if (screen.launch(0.65f)) server.advance(i, 0.65f, now);
            screen.tick();
            if ((i + 1) % PachinkoRound.SYNC_FRAMES == 0) {
                server.advance(i + 1, 0, now);
                assertEquals(screen.bestScore, server.score());
            }
        }
        assertTrue(server.score() > 0);
    }

    @Test
    void aBallInTheGateDoesNotHideAJackpot() {
        PachinkoSim sim = new PachinkoSim(100L);
        sim.trayBalls = 50;
        int fevers = 0, jackpots = 0;
        for (int i = 0; i < 650; i++) {
            sim.launch(0.65f);
            int before = sim.feverTicks;
            if (sim.tick() == PachinkoSim.Event.JACKPOT) jackpots++;
            if (sim.feverTicks > before) fevers++;
        }
        assertTrue(fevers > 0);
        assertEquals(fevers, jackpots);
    }

    @Test
    void invalidLaunchesAndAcceleratedTimeCannotScore() {
        PachinkoRound server = new PachinkoRound(42L, 50, 0);
        for (int i = 0; i < 1000; i++) {
            server.advance(i, Float.NaN, 0);
            server.advance(i, 1.1f, 0);
            server.advance(i, 0.7f, 0);
        }
        assertFalse(server.advance(Integer.MAX_VALUE, 1, 10_000));
        assertEquals(0, server.score());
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

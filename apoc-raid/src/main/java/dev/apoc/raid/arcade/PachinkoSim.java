package dev.apoc.raid.arcade;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/**
 * Pure-Java 2D physics and 3-reel Japanese Pachinko parlor simulation (client-driven UI, unit-testable in JUnit).
 * Features launch-knob tension, brass pin deflection, central Start Tulip pocket triggering a 3-reel digital slot
 * with "REACH!" suspense, and 7-7-7 FEVER mode with an open Attacker gate for rapid ball cascades.
 */
public final class PachinkoSim {
    public static final float BOARD_W = 180f;
    public static final float BOARD_H = 220f;
    public static final float BALL_R = 3.0f;
    public static final float PIN_R = 2.0f;

    public record Pin(float x, float y) {}

    public static final class Ball {
        public float x, y, vx, vy;
        public boolean onRail;

        Ball(float x, float y, float vx, float vy, boolean onRail) {
            this.x = x;
            this.y = y;
            this.vx = vx;
            this.vy = vy;
            this.onRail = onRail;
        }
    }

    public enum Event {
        NONE, PIN_HIT, START_POCKET, SIDE_POCKET, REACH, JACKPOT, FEVER_CATCH
    }

    private final Random random;
    public final List<Pin> pins = new ArrayList<>();
    public final List<Ball> balls = new ArrayList<>();

    public int trayBalls;
    public int score;
    public int bestScore;
    public int feverTicks;
    public int pendingSpins;

    // 3-reel LCD state
    public final int[] reels = {7, 7, 7};
    public int spinTicks;
    public boolean reachActive;
    private final int[] targetReels = {7, 7, 7};

    private int fireCooldown;

    public PachinkoSim(long seed) {
        this.random = new Random(seed);
        buildPins();
    }

    private void buildPins() {
        // Classic staggered brass pin array framing the central LCD and tulip pocket.
        float[][] rows = {
                {48, 36, 5},
                {38, 52, 6},
                {46, 68, 5},
                {34, 126, 6},
                {42, 142, 5},
                {34, 162, 6},
                {46, 178, 5},
        };
        for (float[] row : rows) {
            float startX = row[0];
            float y = row[1];
            int count = (int) row[2];
            float span = (BOARD_W - 2 * startX) / Math.max(1, count - 1);
            for (int i = 0; i < count; i++) {
                float px = startX + i * span;
                // Keep central LCD area clear (x in 62..118, y in 74..120)
                if (px > 58 && px < 122 && y > 72 && y < 122) continue;
                pins.add(new Pin(px, y));
            }
        }
        // Two guard pins above the central Start Tulip pocket
        pins.add(new Pin(79, 145));
        pins.add(new Pin(101, 145));
    }

    /** Fires one steel ball if tray has balls and launch cooldown is ready. */
    public boolean launch(float power) {
        if (trayBalls <= 0 || fireCooldown > 0 || balls.size() >= 48) return false;
        trayBalls--;
        fireCooldown = 6;
        float clamped = Math.max(0.25f, Math.min(1.0f, power));
        float vx = 2.6f + clamped * 4.4f + (random.nextFloat() - 0.5f) * 0.45f;
        float vy = -(1.4f + clamped * 1.4f);
        balls.add(new Ball(18f, 34f, vx, vy, false));
        return true;
    }

    /** Advances simulation one frame (~30-60Hz) and returns the highest-priority event triggered this tick. */
    public Event tick() {
        if (fireCooldown > 0) fireCooldown--;
        if (feverTicks > 0) feverTicks--;

        Event highest = Event.NONE;
        boolean jackpot = false;

        // Advance 3-reel slot machine
        if (spinTicks > 0) {
            spinTicks--;
            int elapsed = (reachActive ? 110 : 65) - spinTicks;
            if (elapsed < 22) reels[0] = 1 + random.nextInt(7);
            else reels[0] = targetReels[0];

            if (elapsed < 42) reels[1] = 1 + random.nextInt(7);
            else reels[1] = targetReels[1];

            if (elapsed == 42 && targetReels[0] == targetReels[1]) {
                highest = Event.REACH;
            }

            if (spinTicks > 0) {
                if (!reachActive || spinTicks % 3 == 0) reels[2] = 1 + random.nextInt(7);
            } else {
                reels[2] = targetReels[2];
                boolean win = targetReels[0] == targetReels[1] && targetReels[1] == targetReels[2];
                reachActive = false;
                if (win) {
                    feverTicks = 360;
                    trayBalls += 35;
                    score += (targetReels[0] == 7 ? 777 : 300);
                    bestScore = Math.max(bestScore, score);
                    jackpot = true;
                }
            }
        } else if (pendingSpins > 0) {
            pendingSpins--;
            startSpin();
        }

        // Advance ball physics
        Iterator<Ball> it = balls.iterator();
        while (it.hasNext()) {
            Ball b = it.next();
            b.vy += 0.16f;
            b.x += b.vx;
            b.y += b.vy;

            // Side walls & top arch bounds
            if (b.x < 14f) {
                b.x = 14f;
                b.vx = Math.abs(b.vx) * 0.65f;
            } else if (b.x > BOARD_W - 14f) {
                b.x = BOARD_W - 14f;
                b.vx = -Math.abs(b.vx) * 0.65f;
            }
            if (b.y < 14f) {
                b.y = 14f;
                b.vy = Math.abs(b.vy) * 0.55f;
            }

            // Central LCD box bumper (62..118, 76..118)
            if (b.x > 60f && b.x < 120f && b.y > 74f && b.y < 120f) {
                if (b.y < 84f) {
                    b.y = 74f;
                    b.vy = -Math.abs(b.vy) * 0.5f;
                    b.vx += (b.x < 90f ? -0.9f : 0.9f);
                } else if (b.x < 90f) {
                    b.x = 60f;
                    b.vx = -Math.abs(b.vx) * 0.6f - 0.3f;
                } else {
                    b.x = 120f;
                    b.vx = Math.abs(b.vx) * 0.6f + 0.3f;
                }
            }

            // Brass pin circle collisions
            float minDist = BALL_R + PIN_R;
            float minDistSq = minDist * minDist;
            for (Pin pin : pins) {
                float dx = b.x - pin.x;
                float dy = b.y - pin.y;
                float dSq = dx * dx + dy * dy;
                if (dSq < minDistSq && dSq > 0.0001f) {
                    float d = (float) Math.sqrt(dSq);
                    float nx = dx / d;
                    float ny = dy / d;
                    b.x = pin.x + nx * minDist;
                    b.y = pin.y + ny * minDist;
                    float dot = b.vx * nx + b.vy * ny;
                    if (dot < 0) {
                        b.vx = (b.vx - 1.62f * dot * nx) + (random.nextFloat() - 0.5f) * 0.35f;
                        b.vy = (b.vy - 1.62f * dot * ny);
                        if (highest == Event.NONE) highest = Event.PIN_HIT;
                    }
                }
            }

            // Central Start Tulip Pocket (x in 79..101, y in 151..161)
            if (b.x >= 79f && b.x <= 101f && b.y >= 151f && b.y <= 161f && b.vy > 0) {
                it.remove();
                trayBalls += 5;
                score += 25;
                bestScore = Math.max(bestScore, score);
                pendingSpins = Math.min(4, pendingSpins + 1);
                if (highest.ordinal() < Event.START_POCKET.ordinal()) highest = Event.START_POCKET;
                continue;
            }

            // Left & right side bonus pockets
            if (((b.x >= 26f && b.x <= 42f) || (b.x >= 138f && b.x <= 154f)) && b.y >= 146f && b.y <= 156f && b.vy > 0) {
                it.remove();
                trayBalls += 3;
                score += 10;
                bestScore = Math.max(bestScore, score);
                if (highest.ordinal() < Event.SIDE_POCKET.ordinal()) highest = Event.SIDE_POCKET;
                continue;
            }

            // Wide bottom Attacker Gate during FEVER mode (x in 62..118, y in 190..202)
            if (feverTicks > 0 && b.x >= 62f && b.x <= 118f && b.y >= 190f && b.y <= 202f && b.vy > 0) {
                it.remove();
                trayBalls += 15;
                score += 50;
                bestScore = Math.max(bestScore, score);
                if (highest.ordinal() < Event.FEVER_CATCH.ordinal()) highest = Event.FEVER_CATCH;
                continue;
            }

            // Out hole at bottom
            if (b.y > BOARD_H - 6f) {
                it.remove();
            }
        }
        // A ball may fall into the gate in the same frame the gate opens.
        return jackpot ? Event.JACKPOT : highest;
    }

    private void startSpin() {
        // Fun parlor odds: ~18% direct jackpot (7-7-7 or triple), ~32% dramatic REACH near-miss!
        int roll = random.nextInt(100);
        if (roll < 18) {
            int digit = roll < 8 ? 7 : (1 + random.nextInt(6));
            targetReels[0] = digit;
            targetReels[1] = digit;
            targetReels[2] = digit;
            reachActive = true;
            spinTicks = 110;
        } else if (roll < 50) {
            int digit = 1 + random.nextInt(7);
            targetReels[0] = digit;
            targetReels[1] = digit;
            targetReels[2] = (digit % 7) + 1;
            reachActive = true;
            spinTicks = 110;
        } else {
            targetReels[0] = 1 + random.nextInt(7);
            targetReels[1] = ((targetReels[0] + random.nextInt(6)) % 7) + 1;
            targetReels[2] = 1 + random.nextInt(7);
            reachActive = false;
            spinTicks = 65;
        }
    }
}

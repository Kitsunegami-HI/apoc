package dev.apoc.ark.boat;

import dev.apoc.ark.boat.BoatShape.Fixture;
import net.minecraft.util.Mth;

/** What moves on a boat as it is drawn: how far each has come, tick by tick. All of it follows from what a client knows of her anyway. */
public final class BoatRig {
    public enum Part {
        /** From 0, shut, to 1. */
        DOOR_AFT, DOOR_FORE,
        /** In degrees. */
        WHEEL, RADAR, SCREW
    }

    /** What a door moves in a tick; the radar's turn in one; the screw's for each block she goes; the wheel's for each degree she turns in a tick. */
    private static final float DOOR = 1 / 7f, RADAR = 7, SCREW = 150, WHEEL = 240;

    private final float[] was = new float[Part.values().length], is = new float[Part.values().length];
    private boolean drawn;

    void tick(CabinBoat boat) {
        System.arraycopy(is, 0, was, 0, is.length);
        for (Part door : new Part[] {Part.DOOR_AFT, Part.DOOR_FORE}) {
            float to = boat.on(door == Part.DOOR_AFT ? Fixture.DOOR_AFT : Fixture.DOOR_FORE) ? 1 : 0;
            is[door.ordinal()] = drawn ? Mth.approach(is[door.ordinal()], to, DOOR) : to;
        }
        BoatPose from = boat.prev, to = boat.now;
        double ahead = from.turnIn(to.minus(from)).z;
        is[Part.WHEEL.ordinal()] = Mth.lerp(0.3f, is[Part.WHEEL.ordinal()], (float) (to.yaw() - from.yaw()) * WHEEL);
        if (boat.on(Fixture.ENGINE)) {
            turn(Part.RADAR, RADAR);
            turn(Part.SCREW, (float) ahead * SCREW);
        }
        if (!drawn) System.arraycopy(is, 0, was, 0, is.length);
        drawn = true;
    }

    private void turn(Part part, float by) {
        int i = part.ordinal();
        is[i] += by;
        if (Math.abs(is[i]) < 360) return;
        float round = Math.signum(is[i]) * 360;
        is[i] -= round;
        was[i] -= round;
    }

    public float at(Part part, float partialTick) {
        return Mth.lerp(partialTick, was[part.ordinal()], is[part.ordinal()]);
    }
}

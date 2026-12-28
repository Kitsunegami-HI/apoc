package dev.apoc.mobs.ai.water;

import dev.apoc.mobs.ai.boat.Decks;
import dev.apoc.mobs.entity.WaterInfected;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.phys.Vec3;

/** In the water it goes straight for where it is to go, up and down as well as along; on foot as any other does. */
public class WaterMoveControl extends MoveControl {
    /** How fast it gets along under water, in blocks a tick. */
    public static final double PACE = 0.2;

    /** How fast it gets up onto what it wades against, in blocks a tick. */
    private static final double STEP_OUT = 0.25;

    private final WaterInfected mob;

    public WaterMoveControl(WaterInfected mob) {
        super(mob);
        this.mob = mob;
    }

    @Override
    public void tick() {
        if (!mob.afloat()) {
            boolean goes = operation != Operation.WAIT;
            super.tick();
            // Out of water it wades in: the game has a mob float up a bank, and this one does not float. Up a boat's side it climbs, or not at all.
            if (goes && mob.isInWater() && mob.horizontalCollision && !Decks.beside(mob)) mob.setDeltaMovement(mob.getDeltaMovement().with(Direction.Axis.Y, STEP_OUT));
            return;
        }
        if (operation != Operation.MOVE_TO) return;
        operation = Operation.WAIT;
        Vec3 way = new Vec3(wantedX, wantedY, wantedZ).subtract(mob.position());
        double pace = PACE * mob.pace() * speedModifier;
        go(mob, way.lengthSqr() <= pace * pace ? way : way.normalize().scale(pace));
    }

    /** Has {@code mob} go {@code by} this tick, facing that way, unless a blow has just thrown it back. */
    static void go(WaterInfected mob, Vec3 by) {
        if (mob.hurtTime > 5) return;
        mob.swim(by);
        if (by.horizontalDistanceSqr() < 0.0025) return;
        float yaw = (float) (Mth.atan2(by.z, by.x) * Mth.RAD_TO_DEG) - 90;
        mob.setYRot(Mth.approachDegrees(mob.getYRot(), yaw, 20));
        mob.setYBodyRot(mob.getYRot());
    }
}

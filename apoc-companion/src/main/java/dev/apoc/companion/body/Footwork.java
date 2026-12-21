package dev.apoc.companion.body;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.control.MoveControl;

/**
 * How a companion walks: as any mob does, turning to where she goes, but in a tick she is told to keep her body turned one
 * way ({@link #hold}: at what she fires at) she goes the same way at the same speed, backwards or sideways as it comes. Her
 * clips follow from that ({@code client.anim.Moves}: walk_back, strafe_left, strafe_right).
 */
public final class Footwork extends MoveControl {
    private boolean held;
    /** Which way she goes (yaw), kept through a jump, when vanilla only pushes her on. */
    private float way;

    public Footwork(Mob mob) {
        super(mob);
    }

    /** This tick her body stays turned as it is now, whichever way she goes. */
    public void hold() {
        held = true;
    }

    @Override
    public void tick() {
        boolean keep = held && !mob.isInWater() && !mob.onClimbable();
        held = false;
        Operation doing = operation;
        if (doing == Operation.STRAFE) {
            super.tick();
            return;
        }
        // Vanilla never clears a push sideways of an earlier tick.
        mob.setXxa(0);
        if (doing == Operation.MOVE_TO) {
            double dx = wantedX - mob.getX(), dz = wantedZ - mob.getZ();
            if (dx * dx + dz * dz > 1e-6) way = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90;
        }
        float body = mob.getYRot();
        // In a jump vanilla pushes her on as she is turned: turned to look at something meanwhile, she would miss the ledge.
        if (doing == Operation.JUMPING) mob.setYRot(way);
        super.tick();
        if (!keep || doing == Operation.WAIT) return;
        // Her speed is set, forward: the same push, along her way, from a body turned elsewhere.
        mob.setYRot(body);
        float push = mob.zza, off = Mth.wrapDegrees(way - body) * Mth.DEG_TO_RAD;
        mob.setZza(push * Mth.cos(off));
        mob.setXxa(-push * Mth.sin(off));
    }
}

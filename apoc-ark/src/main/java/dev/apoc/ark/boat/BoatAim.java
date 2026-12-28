package dev.apoc.ark.boat;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * What the crosshair is on aboard a boat, on the client. What one uses there ({@link BoatShape.Fixture}) lies askew in the
 * world and sails off meanwhile, so it is looked for in the boat's space, and the boat is then hit there: the place told, seen
 * from the boat's own, is one in its space. From there all goes as with any entity one uses ({@link CabinBoat#interactAt}).
 */
public final class BoatAim {
    /** The boats have moved in this tick, and those aboard are yet to: the crosshair is where both were. */
    private static boolean ahead;

    private BoatAim() {}

    /** The boats have gone on, or everybody has. */
    public static void ahead(boolean ahead) {
        BoatAim.ahead = ahead;
    }

    /** {@code hit}, or what is before that on a boat, no further than {@code range} from the eyes of {@code by}. */
    public static HitResult pick(HitResult hit, Entity by, double range, float partialTick) {
        Vec3 eye = by.getEyePosition(partialTick), way = by.getViewVector(partialTick).scale(range);
        for (CabinBoat boat : CabinBoat.in(by.level())) {
            BoatPose pose = boat.drawn(ahead ? 0 : partialTick);
            Vec3 from = pose.in(eye), to = from.add(pose.turnIn(way));
            if (BoatShape.far(from, range)) continue;
            // One does not sit down through a wall.
            if (hit instanceof EntityHitResult on && on.getEntity() instanceof BoatSeat seat && seat.boat() == boat && BoatShape.nearest(boat.solid(), from, to) < on.getLocation().distanceTo(eye) - 0.05) {
                hit = BlockHitResult.miss(eye.add(way), Direction.getNearest(way.x, way.y, way.z), BlockPos.containing(eye.add(way)));
            }
            BoatShape.Aim aim = BoatShape.aim(from, to, boat::on);
            if (aim != null && (hit.getType() == HitResult.Type.MISS || aim.at().distanceTo(from) < hit.getLocation().distanceTo(eye))) hit = new EntityHitResult(boat, boat.position().add(aim.at()));
        }
        return hit;
    }

    /** What of {@code hit}'s boat that is; null if it is none. */
    public static BoatShape.Aim of(EntityHitResult hit) {
        return hit.getEntity() instanceof CabinBoat boat ? BoatShape.at(hit.getLocation().subtract(boat.position()), boat::on) : null;
    }
}

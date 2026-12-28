package dev.apoc.ark.boat;

import dev.apoc.ark.ApocArk;
import java.util.stream.Stream;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

/**
 * Shots from a deck. The server has the shooter on its own boat, blocks ahead of where they saw themselves as they aimed and
 * turned further; whatever they shoot or throw, TaCZ's bullets among it, starts from where they saw themselves instead. Unless
 * somebody on the same boat is in its way: those the server has where the shooter does, on the boat, and it stays there.
 */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class BoatShots {
    /** How far ahead somebody aboard is looked for, in blocks, and how near the shot has to pass them. */
    private static final double ABOARD = 16, NEAR = 0.4;
    /** A shot starts no further from its shooter than this. */
    private static final double HAND = 4;

    private BoatShots() {}

    /** After those who make it faster or throw it off its aim. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void shot(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || event.loadedFromDisk() || !(event.getEntity() instanceof Projectile shot) || !(shot.getOwner() instanceof ServerPlayer shooter)) return;
        CabinBoat boat = Aboard.boat(shooter);
        if (boat == null || shot.distanceToSqr(shooter.getEyePosition()) > HAND * HAND) return;
        BoatPose now = boat.now, seen = boat.at(boat.clock - Aboard.make(shooter).lag);
        // One who sits says which way they look in the world, as they saw it; one who stands says it on the boat.
        BoatPose aimed = shooter.isPassenger() ? seen : now;
        Vec3 from = now.in(shot.position()), way = aimed.turnIn(shot.getDeltaMovement());
        BoatPose starts = amongThemselves(shooter, boat, now.out(from), now.turnOut(way)) ? now : seen;
        if (starts.equals(aimed) && starts == now) return;
        Vec3 at = starts.out(from), v = starts.turnOut(way);
        shot.setPos(at.x, at.y, at.z);
        shot.setDeltaMovement(v);
        if (v.lengthSqr() > 0) shot.setYRot((float) (Mth.atan2(v.x, v.z) * Mth.RAD_TO_DEG));
        shot.setOldPosAndRot();
    }

    private static boolean amongThemselves(ServerPlayer shooter, CabinBoat boat, Vec3 from, Vec3 way) {
        Vec3 to = from.add(way.normalize().scale(ABOARD));
        return Stream.concat(boat.aboard.stream(), BoatSeat.sitting(boat).stream())
                .anyMatch(e -> e != shooter && e.isPickable() && (e.getBoundingBox().inflate(NEAR).contains(from) || e.getBoundingBox().inflate(NEAR).clip(from, to).isPresent()));
    }

    /** What a client says of its view as it uses something, in the world, as the server has it: that is turned further. */
    public static float view(Entity player, float yaw) {
        Aboard b = Aboard.of(player);
        if (b == null || b.boat == null || player.isPassenger()) return yaw;
        return Mth.wrapDegrees((float) (yaw - b.boat.at(b.boat.clock - b.lag).yaw() + b.boat.now.yaw()));
    }
}

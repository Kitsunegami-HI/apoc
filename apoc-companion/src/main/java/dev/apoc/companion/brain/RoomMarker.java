package dev.apoc.companion.brain;

import dev.apoc.companion.Carried;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Doing;
import dev.apoc.companion.body.Signals;
import dev.apoc.companion.hub.Duty;
import dev.apoc.companion.room.Room;
import dev.apoc.gear.ordnance.Ordnance;
import dev.apoc.gear.ordnance.ThrownGlowStickEntity;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** One real green chemlight on the transition to room clear, including the quiet-room fallback. */
final class RoomMarker {
    private RoomMarker() {}

    /** @param caller who has just called the room clear, with a signal if they hold fire */
    static void toss(Breach breach, List<CompanionEntity> group, @Nullable CompanionEntity caller) {
        Room room = breach.room;
        if (room == null) return;
        List<CompanionEntity> entrants = new ArrayList<>();
        for (var id : breach.in) {
            CompanionEntity her = Breaches.member(group, id);
            if (her != null && Duty.free(her) && room.contains(her.blockPosition())) entrants.add(her);
        }
        // Rather one whose hands are free; else in the order they went in.
        entrants.sort(Comparator.comparing(her -> busy(her, caller)));
        for (CompanionEntity her : entrants) {
            var carried = Carried.of(her);
            for (int slot = 0; slot < carried.getSlots(); slot++) {
                var one = carried.extractItem(slot, 1, true);
                if (!one.is(Ordnance.CHEMLIGHT_GREEN.get())) continue;
                Vec3 eye = her.getEyePosition();
                Vec3 at = floor(her, room, eye);
                if (at == null) break;
                var stick = new ThrownGlowStickEntity(her.level(), her, one);
                stick.setPos(eye);
                // A five-tick underhand toss. Compensate for drag and the fall before the last tick.
                stick.setDeltaMovement(at.subtract(eye).add(0, stick.getGravity() * 9, 0).scale(1 / 4.90));
                if (!her.level().addFreshEntity(stick)) {
                    stick.discard();
                    return;
                }
                carried.extractItem(slot, 1, false);
                Carried.flush(her);
                her.swing(InteractionHand.OFF_HAND);
                if (!busy(her, caller)) her.act(her.stance() == Doing.Stance.CROUCH ? "act_throw_crouch" : "act_throw", 16);
                return;
            }
        }
    }

    /** Whether a throwing motion would cut one of hers short: at some other work (bandaging, say), or signalling that it is clear. */
    private static boolean busy(CompanionEntity her, @Nullable CompanionEntity caller) {
        return SquadBrains.job(her).kind() != Job.Kind.ENTER || her == caller && Signals.signalling(her);
    }

    /** Prefer a short clear toss towards the inside. Stay off thresholds and away from other entrants. */
    private static @Nullable Vec3 floor(CompanionEntity her, Room room, Vec3 eye) {
        Vec3 best = null;
        double score = Double.MAX_VALUE;
        var level = her.level();
        Vec3 toward = room.box() == null ? Vec3.atCenterOf(room.seed()) : room.box().getCenter();
        for (BlockPos pos : BlockPos.betweenClosed(her.blockPosition().offset(-3, -1, -3), her.blockPosition().offset(3, 1, 3))) {
            if (!room.contains(pos.getX(), pos.getY(), pos.getZ()) || pos.equals(room.seed()) || pos.equals(room.door())
                    || !level.isLoaded(pos) || !level.getBlockState(pos).isAir()) continue;
            Vec3 end = Vec3.atBottomCenterOf(pos);
            double d = end.subtract(eye).horizontalDistance();
            double rank = Math.abs(d - 2) + .3 * end.distanceTo(toward);
            if (rank >= score || d > 3 || !Ordnance.CHEMLIGHT_GREEN_BLOCK.get().defaultBlockState().canSurvive(level, pos)) continue;
            var hit = level.clip(new ClipContext(eye, end.add(0, -.05, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, her));
            if (hit.getType() != HitResult.Type.BLOCK || hit.getDirection() != net.minecraft.core.Direction.UP
                    || !hit.getBlockPos().above().equals(pos)) continue;
            if (!level.getEntities(her, new AABB(eye, end).inflate(.35), e -> e instanceof LivingEntity && e.isAlive()
                    && e.getBoundingBox().inflate(.35).clip(eye, end).isPresent()).isEmpty()) continue;
            best = end;
            score = rank;
        }
        return best;
    }
}

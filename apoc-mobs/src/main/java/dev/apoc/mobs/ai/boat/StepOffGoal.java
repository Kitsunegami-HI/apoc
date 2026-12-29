package dev.apoc.mobs.ai.boat;

import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.WaterInfected;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Off the boat again, once whom or what it is after is off her: to where her deck is nearest to them, and over the side, onto what
 * there is to stand on or into the water. Before a shut door on the way it does not wait: it goes over the side from the deck it is on.
 * One of the water goes when it has heard nothing for a while, too.
 */
public class StepOffGoal extends OverSideGoal {
    /** How long it takes it over the side, how often it looks where that is to be, and how long it tries at most to get there. In ticks. */
    private static final int TICKS = 10, LOOKS = 10, LONGEST = 400;
    /** So near the place on deck it goes over from there; how far past her side there may be something to stand on; and how far down the water. In blocks. */
    private static final double AT = 0.4, FURTHEST = 1.6;
    /** From where it stands how far to one side it looks for hers, and how far within that it goes over. In blocks. */
    private static final double TOWARDS = 3, WITHIN = 0.9;
    private static final int DOWN = 3;

    private @Nullable Place place;
    /** Where it comes down, on something; null for the water at her side. */
    private @Nullable Vec3 ground;
    private double deck;
    /** Whether a shut door is between it and where she is nearest to them. */
    private boolean barred;
    private int ticks;

    public StepOffGoal(Infected mob) {
        super(mob);
    }

    /** Whether it has nothing more to look for on {@code on}. */
    private boolean leaves(Entity on) {
        LivingEntity target = mob.getTarget();
        if (target != null) return Decks.after(mob) != on && !mob.canStrike(target);
        if (mob.lead() != null) return mob.leadOn() != on;
        return mob instanceof WaterInfected of && of.quiet();
    }

    @Override
    public boolean canUse() {
        Entity on = mob.aboard();
        if (on == null || !mob.onGround() || mob.fuseBurns() || mob.repelledFrom() != null || mob.level().getGameTime() < next || !leaves(on)) return false;
        boat = on;
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        return super.canContinueToUse() && (goingOver() || mob.aboard() == boat && leaves(boat) && ticks < LONGEST);
    }

    @Override
    public void start() {
        super.start();
        ticks = 0;
        place = null;
        barred = false;
    }

    @Override
    public void stop() {
        super.stop();
        next = mob.level().getGameTime() + RESTS / 3;
        mob.getNavigation().stop();
    }

    @Override
    public void tick() {
        if (boat == null || done) return;
        if (goingOver()) {
            leavesOver();
            return;
        }
        if (ticks++ % LOOKS == 0) {
            Vec3 to = edge();
            place = to == null ? null : Place.on(boat, to);
            if (to != null) mob.getNavigation().moveTo(to.x, to.y, to.z, 1);
        }
        if (place == null || place.now().subtract(mob.position()).horizontalDistance() > AT || !lands()) return;
        deck = mob.getY() - boat.getY();
        leavesOver();
    }

    /** Where on deck it is to go over from; null if there is no deck for it. */
    private @Nullable Vec3 edge() {
        LivingEntity target = mob.getTarget();
        Vec3 here = Decks.boats().deck(boat, mob).orElse(null);
        if (here == null || target == null) return here;
        barred |= mob.getNavigation() instanceof DeckNavigation deck && deck.shutOut() && here.closerThan(mob.position(), AT);
        if (!barred) return Decks.boats().deck(boat, target).orElse(here);
        // To port or to starboard, whichever they are on.
        Vec3 out = Vec3.directionFromRotation(0, boat.getYRot() - 90);
        if (target.position().subtract(here).dot(out) < 0) out = out.scale(-1);
        Vec3 side = Decks.boats().side(boat, here.add(out.scale(TOWARDS))).subtract(out.scale(WITHIN));
        return new Vec3(side.x, here.y, side.z);
    }

    private void leavesOver() {
        Vec3 to = ground != null ? ground : Decks.boats().side(boat, mob.position());
        holds(1);
        faces(to);
        goesOver(to, boat.getY() + deck, TICKS);
        done = isAcross();
    }

    /** Looks past her side for something to stand on, or water; one of the water that has heard nothing more looks for that first. Whether there is any. */
    private boolean lands() {
        ground = null;
        Vec3 side = Decks.boats().side(boat, mob.position()), out = side.subtract(mob.position()).multiply(1, 0, 1).normalize();
        boolean water = false;
        for (int down = 0; down <= DOWN; down++) water |= mob.level().getFluidState(BlockPos.containing(side).below(down)).is(FluidTags.WATER);
        if (water && mob instanceof WaterInfected && mob.getTarget() == null && mob.level().noBlockCollision(mob, mob.getDimensions(mob.getPose()).makeBoundingBox(side))) return true;
        ground = landing(mob, side, out, FURTHEST, box -> true);
        return ground != null || water;
    }

    /** The first block top past the rail with headroom and room among whoever is there. */
    public static @Nullable Vec3 landing(Entity mob, Vec3 side, Vec3 out, double reach, Predicate<AABB> free) {
        for (double off = 0; off <= reach; off += 0.4) {
            Vec3 at = side.add(out.scale(off));
            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
            for (int y = BlockPos.containing(mob.position()).getY() + 1; y >= Math.floor(side.y); y--) {
                pos.set(at.x, y, at.z);
                VoxelShape shape = mob.level().getBlockState(pos).getCollisionShape(mob.level(), pos);
                if (shape.isEmpty()) continue;
                Vec3 top = new Vec3(at.x, y + shape.max(Direction.Axis.Y) + 0.01, at.z);
                AABB there = mob.getDimensions(mob.getPose()).makeBoundingBox(top);
                if (!mob.level().noBlockCollision(mob, there) || !free.test(there)) break;
                return top;
            }
        }
        return null;
    }
}

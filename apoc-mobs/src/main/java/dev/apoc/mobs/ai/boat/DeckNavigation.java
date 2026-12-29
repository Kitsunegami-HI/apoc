package dev.apoc.mobs.ai.boat;

import dev.apoc.lib.service.WalkableBoats;
import dev.apoc.mobs.MobsConfig;
import dev.apoc.mobs.entity.Infected;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

/**
 * How any infected gets about on a boat, for as long as it is aboard one ({@link Infected#aboard}): where the game's path
 * finding sees water, she says where to go next. All that sends it anywhere sends it by this, so what a kind does it does there
 * as on land. Whatever it is after off the boat, it goes as near to that as her deck does.
 *
 * <p>The infected pound at a shut door until it gives. A companion simply opens it.
 */
public class DeckNavigation extends GroundPathNavigation {
    /** So near where it was to go it is there; and from her middle, how far out it looks for the deck's edge. In blocks. */
    private static final double THERE = 0.2;
    private static final double[] EDGES = {6, 4, 2, 0};
    /** Ticks between two blows at a door; and how long it stays near where it goes next before it is there, for a corner it comes round before that. */
    private static final int BLOWS = 20, STAYS = 10;

    private int blows, near;
    private boolean shutOut;

    public DeckNavigation(Mob mob, Level level) {
        super(mob, level);
    }

    private @Nullable Entity aboard() {
        return mob instanceof Infected one ? one.aboard() : Decks.under(mob);
    }

    /** To somebody, or to a place on the boat. It is one step long, for the game's sake: what lies between is asked in each tick. */
    private static final class Leg extends Path {
        final Supplier<Vec3> to;
        /** Whether it stays by them once it is there. */
        final boolean stays;

        Leg(Supplier<Vec3> to, boolean stays) {
            this(to, stays, BlockPos.containing(to.get()));
        }

        private Leg(Supplier<Vec3> to, boolean stays, BlockPos at) {
            super(List.of(new Node(at.getX(), at.getY(), at.getZ())), at, true);
            this.to = to;
            this.stays = stays;
        }

        @Override
        public boolean sameAs(@Nullable Path other) {
            return other == this;
        }
    }

    /** Whether it stands before a door that is shut. */
    public boolean shutOut() {
        return shutOut && !isDone();
    }

    private @Nullable Path leg(Supplier<Vec3> to, boolean stays) {
        return next(to.get()) == null ? null : new Leg(to, stays);
    }

    private @Nullable Path to(Vec3 at) {
        Entity boat = aboard();
        return boat == null ? null : leg(Place.on(boat, at)::now, false);
    }

    /** The next of the way to {@code to}, however high over the deck that is, or to where she is nearest to it; null if there is none. */
    private @Nullable WalkableBoats.Way next(Vec3 to) {
        Entity boat = aboard();
        if (boat == null) return null;
        WalkableBoats.Way way = way(to);
        if (way != null || !(mob instanceof Infected)) return way;
        Vec3 middle = boat.position(), out = to.subtract(middle).multiply(1, 0, 1).normalize();
        for (double edge : EDGES) {
            way = way(middle.add(out.scale(edge)));
            if (way != null) return way;
        }
        return null;
    }

    private @Nullable WalkableBoats.Way way(Vec3 to) {
        return Decks.boats().way(mob, new Vec3(to.x, mob.getY(), to.z)).orElse(null);
    }

    @Override
    public @Nullable Path createPath(Entity to, int near) {
        return leg(to::position, true);
    }

    @Override
    public @Nullable Path createPath(BlockPos to, int near) {
        return to(to.getBottomCenter());
    }

    @Override
    protected @Nullable Path createPath(Set<BlockPos> to, int range, boolean above, int near, float follows) {
        return to.isEmpty() ? null : to(to.iterator().next().getBottomCenter());
    }

    @Override
    public boolean moveTo(double x, double y, double z, double speed) {
        return moveTo(to(new Vec3(x, y, z)), speed);
    }

    /** One that was found on land leads nowhere here. */
    @Override
    public boolean moveTo(@Nullable Path to, double speed) {
        path = to instanceof Leg ? to : null;
        speedModifier = speed;
        return !isDone();
    }

    @Override
    public void recomputePath() {}

    @Override
    public boolean isStableDestination(BlockPos at) {
        return true;
    }

    @Override
    public void tick() {
        tick++;
        shutOut = false;
        if (isDone() || !(path instanceof Leg leg)) return;
        WalkableBoats.Way way = next(leg.to.get());
        if (way == null) {
            stop();
        } else if (way.shut()) {
            shutOut = true;
            if (mob instanceof Infected one) pound(one, way.next());
            else {
                Entity boat = aboard();
                if (boat != null) Decks.boats().force(boat, mob);
            }
        } else {
            near = way.next().subtract(mob.position()).horizontalDistance() > THERE ? 0 : near + 1;
            if (near < STAYS) mob.getMoveControl().setWantedPosition(way.next().x, way.next().y, way.next().z, speedModifier);
            else if (!leg.stays) leg.advance();
        }
    }

    /** At the shut door before it, behind which is {@code next}. */
    private void pound(Infected mob, Vec3 next) {
        Entity boat = mob.aboard();
        mob.getLookControl().setLookAt(next.x, next.y + 1.5, next.z);
        if (mob.goesOffOnTouch()) {
            // It does not work at a door, here or on land: it goes off against it.
            mob.light();
            return;
        }
        if (boat == null || mob.isArmless()) return;
        if (blows++ % BLOWS == 0) {
            mob.swing(InteractionHand.MAIN_HAND);
            mob.level().broadcastEntityEvent(mob, Infected.EVENT_ATTACK);
            mob.playSound(SoundEvents.ZOMBIE_ATTACK_IRON_DOOR, 1.5F, 0.7F + mob.getRandom().nextFloat() * 0.2F);
        }
        if (Decks.pounded(boat, next) >= MobsConfig.boatDoorTicks() && Decks.boats().force(boat, mob)) Decks.gave(boat, next);
    }
}

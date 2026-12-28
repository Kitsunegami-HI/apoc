package dev.apoc.mobs.entity;

import dev.apoc.mobs.ai.Targets;
import java.util.Comparator;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** What the special ones of the water share: each is by itself, listens closely to what is near, and some hang at the top. */
public abstract class WaterLurker extends WaterInfected {
    /** How fast one at the top goes up or down to where it hangs, in blocks a tick. */
    private static final double SETTLES = 0.1;

    /** When it last heard or felt anything. Not saved. */
    private long stirred;

    WaterLurker(EntityType<? extends Infected> type, Level level) {
        super(type, level);
        stirred = level.getGameTime();
    }

    @Override
    public void stir() {
        super.stir();
        stirred = level().getGameTime();
    }

    /** For how many ticks it has heard and felt nothing. */
    protected long silence() {
        return level().getGameTime() - stirred;
    }

    /**
     * Whether it hears {@code e} go about, no further off than {@code within}: whoever walks or swims there, slow as they may, or
     * is in a boat that is under way. Who lies still, or creeps, it does not.
     */
    public boolean hearsAbout(LivingEntity e, double within) {
        if (e.distanceToSqr(this) > within * within || !Targets.fair(this, e)) return false;
        Entity boat = Boats.under(e);
        return boat != null && Boats.moves(boat) || !e.isPassenger() && !e.isShiftKeyDown() && Boats.goes(e);
    }

    /** Who goes about nearest to it, no further off than {@code within}; null if it hears nobody. */
    protected @Nullable LivingEntity nearest(double within) {
        return level().getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(within), e -> e != this && hearsAbout(e, within))
                .stream().min(Comparator.comparingDouble(this::distanceToSqr)).orElse(null);
    }

    /** It is found by itself. */
    @Override
    public void joinOthers(ServerLevel level) {}

    // --- at the top

    /** The top of the water at {@code from}; null where there is none. */
    private static @Nullable Double top(BlockGetter blocks, BlockPos from) {
        BlockPos.MutableBlockPos at = from.mutable();
        if (!blocks.getFluidState(at).is(FluidTags.WATER)) return null;
        while (blocks.getFluidState(at.move(Direction.UP)).is(FluidTags.WATER)) {}
        at.move(Direction.DOWN);
        return (double) at.getY() + blocks.getFluidState(at).getHeight(blocks, at);
    }

    /** The top of the water it is in; its feet where it is in none. */
    protected double surface() {
        Double top = top(level(), blockPosition());
        return top == null ? getY() : top;
    }

    /** How far up it goes this tick to have its feet {@code under} the top. */
    protected double upTo(double under) {
        return Math.clamp(surface() - under - getY(), -SETTLES, SETTLES);
    }

    /** Puts it at the top at once, its feet {@code under} it. */
    protected void surface(BlockGetter blocks, double under) {
        Double top = top(blocks, blockPosition());
        if (top != null) setPos(getX(), top - under, getZ());
    }

    /**
     * The way of one that hangs at the top with nowhere to go, {@code speed} blocks a tick: round about, in minutes, and no two the
     * same. None where there is no water {@code deep} blocks down ahead.
     */
    protected Vec3 adrift(double speed, int deep) {
        double way = getId() * 2.4 + level().getGameTime() / 900.0;
        Vec3 by = new Vec3(Math.cos(way), 0, Math.sin(way));
        BlockPos ahead = BlockPos.containing(getX() + by.x * 1.5, surface() - 0.2, getZ() + by.z * 1.5);
        for (int down = 0; down <= deep; down++) if (!level().getFluidState(ahead.below(down)).is(FluidTags.WATER)) return Vec3.ZERO;
        return by.scale(speed);
    }
}

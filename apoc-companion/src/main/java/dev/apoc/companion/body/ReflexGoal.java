package dev.apoc.companion.body;

import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Doing;
import dev.apoc.companion.GunKinds;
import dev.apoc.companion.brain.SquadBrains;
import dev.apoc.companion.hub.Duty;
import dev.apoc.gear.ordnance.HazardZoneEntity;
import dev.apoc.gear.ordnance.OrdnanceSpec;
import dev.apoc.gear.ordnance.ThrowableOrdnanceItem;
import dev.apoc.gear.ordnance.ThrownOrdnanceEntity;
import java.util.EnumSet;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * A companion's reflexes, before everything and not waiting for the squad's brain (the squad AI plan, 一: 保命反射):
 * <ul>
 *   <li>a grenade, a lit charge, fire or gas about her feet, or flames on her: she runs clear;</li>
 *   <li>an enemy at arm's length: she shoves it off (her shots at it are her shooting's, which fires point blank whatever
 *   the rule);</li>
 *   <li>hit from afar where she stands in the open: she gets behind something, out of its sight, for a while (shorter the
 *   braver she is); not while she has a treatment under way, which a hit does not break off (the lead, 2026-12-19).</li>
 * </ul>
 * Then back to her job, which the brain sees to afresh. A hired companion's, on duty or not.
 */
public final class ReflexGoal extends Goal {
    /** How far clear of a blast she runs (blocks past its radius); how far she looks for one. */
    static final double CLEAR = 2, LOOK = 10;
    /** At arm's length (blocks); ticks between shoves. */
    static final double ARM = 1.8;
    static final int SHOVE_EVERY = 16;
    /** Hit from this far off or more she takes cover (blocks); how long a hit counts (ticks); between takings of cover. */
    static final double AFAR = 6;
    static final int HIT_FRESH = 10, COVER_AGAIN = 100;

    enum Kind { FLEE, SHOVE, COVER, STRIKE }
    private final CloseDefense defense;

    private final CompanionEntity her;
    private @Nullable Kind kind;
    private @Nullable Vec3 from, to;
    private @Nullable LivingEntity shoved;
    /** Whether the danger she runs from is a flashbang's glare (to get out of the sight of, not merely away from). */
    private boolean glare;
    private long lastShove = Long.MIN_VALUE / 2, coverUntil, lastCover = Long.MIN_VALUE / 2;

    public ReflexGoal(CompanionEntity her) {
        this.her = her;
        defense = new CloseDefense(her);
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (her.getOwnerUUID() == null || her.keepsShop() || !Duty.free(her) || her.level().isClientSide()) return false;
        long now = her.level().getGameTime();
        Vec3 danger = danger();
        if (danger != null && (her.aboard() == null || BoatGoal.follows(her))) {
            kind = Kind.FLEE;
            from = danger;
            return true;
        }
        if (dev.apoc.companion.brain.WorkCover.protectedWork(her)) return false;
        if (now - lastShove >= SHOVE_EVERY && !defense.cooling(now)) {
            shoved = atArmsLength(now);
            if (shoved != null) {
                if (CloseDefense.dangerous(shoved)) {
                    if (her.aboard() != null && !BoatGoal.follows(her)) return false;
                    kind = Kind.FLEE;
                    from = shoved.position();
                    return true;
                }
                kind = defense.available() ? Kind.STRIKE : Kind.SHOVE;
                return true;
            }
        }
        // At a fighting job her fighting body sees to cover itself; at a treatment under way she keeps at it.
        if (her.aboard() == null && now - lastCover >= COVER_AGAIN && !her.body().job().kind().fighting() && !her.body().tending() && hitInTheOpen(now)) {
            Vec3 cover = cover(her.hitBy());
            if (cover != null) {
                kind = Kind.COVER;
                to = cover;
                lastCover = now;
                coverUntil = now + 40 + (long) (60 * (1 - her.persona().bravery()));
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean canContinueToUse() {
        if (kind == null || !Duty.free(her)) return false;
        return switch (kind) {
            case FLEE -> {
                Vec3 still = danger();
                if (still != null) from = still;
                yield still != null && (her.aboard() == null || BoatGoal.follows(her));
            }
            case STRIKE -> danger() == null && defense.active(shoved);
            case SHOVE -> false;
            case COVER -> her.aboard() == null && her.level().getGameTime() < coverUntil && her.hitBy() != null && her.hitBy().isAlive();
        };
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        her.setStance(Doing.Stance.STAND);
        switch (kind) {
            case FLEE -> run();
            case STRIKE -> defense.start(shoved, her.level().getGameTime());
            case SHOVE -> shove();
            case COVER -> her.getNavigation().moveTo(to.x, to.y, to.z, Fight.RUN);
        }
    }

    @Override
    public void tick() {
        if (kind == Kind.STRIKE) defense.tick(shoved, her.level().getGameTime());
        if (kind == Kind.FLEE && (her.getNavigation().isDone() || her.tickCount % 10 == 0)) run();
        if (kind == Kind.COVER && her.hitBy() != null) her.getLookControl().setLookAt(her.hitBy(), 30, 30);
    }

    @Override
    public void stop() {
        if (kind == Kind.STRIKE) defense.stop();
        if (kind != Kind.COVER) her.getNavigation().stop();
        kind = null;
        shoved = null;
    }

    // --- danger at her feet

    /** Where the nearest danger about her feet is: a grenade or charge about to go off, fire or gas, flames on her; null for none. */
    private @Nullable Vec3 danger() {
        glare = false;
        Vec3 at = her.position();
        for (ThrownOrdnanceEntity t : her.level().getEntitiesOfClass(ThrownOrdnanceEntity.class, her.getBoundingBox().inflate(LOOK))) {
            double radius = blast(t);
            // A flashbang's glare does not go through walls (apoc-gear's): one she is out of the sight of is no danger to
            // her, and running from it could take her into its sight (as from one thrown into a room she is stacked on).
            // A flashbang once it has come down: on its way it is no telling where its glare will be.
            if (flashbang(t) && !t.onGround() && t.getDeltaMovement().lengthSqr() > 0.01) continue;
            if (radius > 0 && t.position().distanceTo(at) < radius + CLEAR && (!flashbang(t) || sees(t, her))) {
                glare = flashbang(t);
                return t.position();
            }
        }
        for (PrimedTnt tnt : her.level().getEntitiesOfClass(PrimedTnt.class, her.getBoundingBox().inflate(LOOK))) {
            if (tnt.position().distanceTo(at) < 4 + CLEAR) return tnt.position();
        }
        for (HazardZoneEntity zone : her.level().getEntitiesOfClass(HazardZoneEntity.class, her.getBoundingBox().inflate(LOOK))) {
            boolean harms = zone.kind() == HazardZoneEntity.Kind.FIRE || zone.kind() == HazardZoneEntity.Kind.CS_GAS || zone.kind() == HazardZoneEntity.Kind.WHITE_PHOSPHORUS;
            if (harms && zone.position().distanceTo(at) < zone.radius() + 1) {
                return zone.position();
            }
        }
        // An explosive infected is not a melee target. Keep moving until out of reach.
        for (LivingEntity e : her.level().getEntitiesOfClass(LivingEntity.class, her.getBoundingBox().inflate(4), CloseDefense::dangerous)) {
            if (e.isAlive() && her.distanceToSqr(e) < 16 && her.hasLineOfSight(e)
                    && her.enemy(e, SquadBrains.of(her), her.level().getGameTime())) return e.position();
        }
        BlockPos feet = her.blockPosition();
        for (BlockPos p : BlockPos.betweenClosed(feet.offset(-1, -1, -1), feet.offset(1, 0, 1))) {
            if (burns(her.level().getBlockState(p)) && p.closerToCenterThan(at, 1.6)) return Vec3.atCenterOf(p);
        }
        if (her.isOnFire() && !her.fireImmune()) return at.add(her.getLookAngle().scale(-1));
        return null;
    }

    /** How far a thrown thing's harm reaches (blocks): a grenade's blast, a flashbang's glare, gas; 0 for smoke and decoys. */
    static double blast(ThrownOrdnanceEntity t) {
        OrdnanceSpec spec = t.getItem().getItem() instanceof ThrowableOrdnanceItem item ? item.spec() : OrdnanceSpec.M67;
        if (spec == OrdnanceSpec.DECOY || spec.isSmokeOrGas() && spec != OrdnanceSpec.CS_GAS) return 0;
        return Math.max(3, Math.min(spec.radius, 8));
    }

    /** The nearest spot within a few blocks of her where {@code flash} would not see her eyes; null for none. */
    private @Nullable Vec3 outOfSight(Vec3 flash) {
        BlockPos feet = her.blockPosition();
        Vec3 best = null;
        double nearest = Double.MAX_VALUE;
        Vec3 glow = flash.add(0, 0.2, 0);
        for (BlockPos p : BlockPos.betweenClosed(feet.offset(-4, -1, -4), feet.offset(4, 1, 4))) {
            if (!dev.apoc.companion.brain.Terrain.standable(her, p)) continue;
            Vec3 at = Vec3.atBottomCenterOf(p);
            double d = at.distanceToSqr(her.position());
            if (d >= nearest) continue;
            Vec3 eye = at.add(0, her.getEyeHeight(), 0);
            boolean hidden = her.level().clip(new net.minecraft.world.level.ClipContext(glow, eye, net.minecraft.world.level.ClipContext.Block.COLLIDER,
                    net.minecraft.world.level.ClipContext.Fluid.NONE, net.minecraft.world.phys.shapes.CollisionContext.empty())).getType()
                    != net.minecraft.world.phys.HitResult.Type.MISS;
            if (hidden) {
                nearest = d;
                best = at;
            }
        }
        return best;
    }

    private static boolean flashbang(ThrownOrdnanceEntity t) {
        return t.getItem().getItem() instanceof ThrowableOrdnanceItem item && item.spec().isFlashbang();
    }

    /** Whether a line from {@code t} to {@code her} eyes is clear of blocks. */
    private static boolean sees(ThrownOrdnanceEntity t, CompanionEntity her) {
        Vec3 from = t.position().add(0, 0.2, 0);
        return her.level().clip(new net.minecraft.world.level.ClipContext(from, her.getEyePosition(), net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE, net.minecraft.world.phys.shapes.CollisionContext.empty())).getType()
                == net.minecraft.world.phys.HitResult.Type.MISS;
    }

    private static boolean burns(BlockState state) {
        return state.is(BlockTags.FIRE) || state.is(Blocks.LAVA) || state.is(Blocks.MAGMA_BLOCK) || state.is(BlockTags.CAMPFIRES) && state.getValue(net.minecraft.world.level.block.CampfireBlock.LIT);
    }

    /** Off at a run, away from the danger. */
    private void run() {
        if (from == null) return;
        // From a flashbang's glare: out of its sight, the nearest way (straight away from it she may stay in it).
        Vec3 hide = glare ? outOfSight(from) : null;
        if (hide != null) {
            her.getNavigation().moveTo(her.getNavigation().createPath(hide.x, hide.y, hide.z, 0), Fight.RUN);
            return;
        }
        Vec3 away = DefaultRandomPos.getPosAway(her, 10, 4, from);
        if (away == null) away = her.position().add(her.position().subtract(from).normalize().scale(6));
        her.getNavigation().moveTo(away.x, away.y, away.z, Fight.RUN);
    }

    // --- at arm's length

    /** The enemy nearest her within arm's length; null for none. */
    private @Nullable LivingEntity atArmsLength(long now) {
        LivingEntity near = null;
        double best = ARM * ARM;
        var brain = SquadBrains.of(her);
        for (LivingEntity e : her.level().getEntitiesOfClass(LivingEntity.class, her.getBoundingBox().inflate(ARM))) {
            if (e == her || !her.enemy(e, brain, now)) continue;
            double d = her.distanceToSqr(e);
            if (d < best && her.hasLineOfSight(e)) {
                best = d;
                near = e;
            }
        }
        return near;
    }

    /** Shoves it off: a push with her gun (or her hands), and a knock back. */
    private void shove() {
        if (shoved == null) return;
        lastShove = her.level().getGameTime();
        her.getLookControl().setLookAt(shoved, 60, 60);
        her.swing(InteractionHand.MAIN_HAND);
        String kind = GunKinds.of(her.getMainHandItem());
        her.act("apoc:melee:" + (kind == null ? "unarmed" : kind), 12);
        shoved.hurt(her.damageSources().mobAttack(her), 1.0F);
        shoved.knockback(1.0, her.getX() - shoved.getX(), her.getZ() - shoved.getZ());
    }

    // --- hit in the open

    /** Whether she was just hit from afar by one that sees her where she stands. */
    private boolean hitInTheOpen(long now) {
        LivingEntity by = her.hitBy();
        return by != null && by.isAlive() && now - her.hitAt() <= HIT_FRESH && by.distanceTo(her) >= AFAR && by.hasLineOfSight(her);
    }

    /** The nearest spot about her out of {@code from}'s sight; null for none. */
    private @Nullable Vec3 cover(LivingEntity from) {
        Vec3 best = null;
        double nearest = Double.MAX_VALUE;
        for (int i = 0; i < 20; i++) {
            Vec3 at = DefaultRandomPos.getPos(her, 8, 3);
            if (at == null || !hidden(at, from)) continue;
            double d = at.distanceToSqr(her.position());
            if (d < nearest) {
                nearest = d;
                best = at;
            }
        }
        return best;
    }

    private static boolean hidden(Vec3 feet, Entity from) {
        return from.level().clip(new ClipContext(from.getEyePosition(), feet.add(0, 1.2, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, from))
                .getType() != HitResult.Type.MISS;
    }
}

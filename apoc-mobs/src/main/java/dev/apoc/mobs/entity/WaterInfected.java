package dev.apoc.mobs.entity;

import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.MobsConfig;
import dev.apoc.mobs.MobsSounds;
import dev.apoc.mobs.ai.HuntGoal;
import dev.apoc.mobs.ai.ScaleGoal;
import dev.apoc.mobs.ai.Targets;
import dev.apoc.mobs.ai.boat.BoardGoal;
import dev.apoc.mobs.ai.boat.Decks;
import dev.apoc.mobs.ai.water.BackToWaterGoal;
import dev.apoc.mobs.ai.water.GripGoal;
import dev.apoc.mobs.ai.water.RiseGoal;
import dev.apoc.mobs.ai.water.SettleGoal;
import dev.apoc.mobs.ai.water.TouchGoal;
import dev.apoc.mobs.ai.water.UnderIceGoal;
import dev.apoc.mobs.ai.water.WaterMoveControl;
import dev.apoc.mobs.kind.Strain;
import java.util.Comparator;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LeapAtTargetGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.navigation.AmphibiousPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * An infected of the water (design doc, mobs: the sunken): what all of its kinds share. Its eyes are gone. It goes by what
 * it hears, and by touch, on land as in the water; whoever stands still or creeps it walks past. Its lungs are full: it
 * sinks, and stands on the bed asleep until something is loud enough. Then it comes up from below, and goes back when it has
 * heard nothing for a while. What a kind does when it has got to somebody is its own.
 */
public class WaterInfected extends Infected {
    /** What those of the water take for a boat: they hold on to it, and claw whoever sits in it. */
    public static final TagKey<EntityType<?>> BOATS = TagKey.create(Registries.ENTITY_TYPE, ApocMobs.id("boats"));
    /** How much of it is out of the water when it is up, in blocks from its feet to the water's top. */
    public static final double UP_TO = 1.3;
    /** In water deeper than this over its feet it does not walk any more. */
    private static final double DEEP = 1.2;
    /** How fast it sinks when it does nothing else, in blocks a tick. */
    private static final double SINKS = 0.15;
    /** Asleep, it does no more than this often what it would every tick. */
    private static final int ASLEEP = 10;
    /** How far those join others on the bed that come on their own, how near they stand, and how many stand together. */
    private static final double JOINS = 24, BESIDE = 6;
    private static final int TOGETHER = 5;

    /** The id of whom or what it holds on to, and one more; 0 for nobody. */
    private static final EntityDataAccessor<Integer> DATA_HOLDS = SynchedEntityData.defineId(WaterInfected.class, EntityDataSerializers.INT);
    /** At which side of them it is. */
    private static final EntityDataAccessor<Byte> DATA_SIDE = SynchedEntityData.defineId(WaterInfected.class, EntityDataSerializers.BYTE);
    /** Whether it is on its way up: clients draw its arms raised and the bubbles before it. */
    private static final EntityDataAccessor<Boolean> DATA_RISING = SynchedEntityData.defineId(WaterInfected.class, EntityDataSerializers.BOOLEAN);

    /** The game's own way of what lives in water, for when the straight way is barred. */
    private final PathNavigation inWater;
    /** When it last heard or felt anything. Not saved. */
    private long heard;
    /** Where it last was in water deep enough to sink in. */
    private @Nullable BlockPos shore;
    /** Whether it hangs at the side of a boat one walks about on: clients draw it so, the boat has it go along. */
    private static final EntityDataAccessor<Boolean> DATA_CLINGS = SynchedEntityData.defineId(WaterInfected.class, EntityDataSerializers.BOOLEAN);

    /** Clients: how far its hair has come down, out of the water, 0–1; and in the last tick. */
    private float hangs = 1, hung = 1;
    /** Whether something moves it through the water this tick; else it sinks. */
    private boolean swims;

    public WaterInfected(EntityType<? extends Infected> type, Level level) {
        super(type, level);
        moveControl = new WaterMoveControl(this);
        inWater = waysInWater(level);
        setPathfindingMalus(PathType.WATER, 0);
        heard = level.getGameTime();
    }

    /** How the game finds it ways through the water. */
    protected PathNavigation waysInWater(Level level) {
        return new AmphibiousPathNavigation(this, level);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_HOLDS, 0);
        builder.define(DATA_SIDE, (byte) 0);
        builder.define(DATA_RISING, false);
        builder.define(DATA_CLINGS, false);
    }

    @Override
    protected void registerGoals() {
        super.registerGoals();
        // It neither floats nor strolls, looks at nobody, sees neither whom it hunts nor who struck it, and does not leap or climb on others.
        goalSelector.removeAllGoals(g -> g instanceof FloatGoal || g instanceof WaterAvoidingRandomStrollGoal || g instanceof LookAtPlayerGoal
                || g instanceof LeapAtTargetGoal || g instanceof ScaleGoal);
        targetSelector.removeAllGoals(g -> g instanceof HurtByTargetGoal || g instanceof HuntGoal);
        // In the water one of these has it, before all that walks; out of it none but the way back.
        goalSelector.addGoal(0, new GripGoal(this));
        goalSelector.addGoal(0, new BoardGoal(this));
        goalSelector.addGoal(1, new UnderIceGoal(this));
        goalSelector.addGoal(2, new RiseGoal(this));
        goalSelector.addGoal(5, new BackToWaterGoal(this, 1.0));
        goalSelector.addGoal(5, new SettleGoal(this));
        targetSelector.addGoal(1, new TouchGoal(this));
    }

    // --- hearing and touch

    @Override
    public void heard(Vec3 where) {
        stir();
        super.heard(where);
    }

    /** Whether it has heard and felt nothing for so long that it gives up listening. */
    public boolean quiet() {
        return level().getGameTime() - heard >= MobsConfig.quietTicks();
    }

    /** It has felt something: it goes on listening. */
    public void stir() {
        heard = level().getGameTime();
    }

    /**
     * Whether it knows of {@code e} by touch. In the water, or in a boat on it, whoever is near enough stirs it. On land one
     * has to walk as near as that; who stands still or creeps it knows of only if it bumps into them.
     */
    public boolean feels(LivingEntity e) {
        double near = MobsConfig.touch();
        if (!getBoundingBox().inflate(near).intersects(e.getBoundingBox())) return false;
        if (e.isInWater() || Craft.under(e) != null || getBoundingBox().inflate(0.1).intersects(e.getBoundingBox())) return true;
        return treads(e);
    }

    /** Whether {@code e} walks or runs: who stands still or creeps is not to be heard. */
    public static boolean treads(LivingEntity e) {
        if (e.isCrouching() || e.isShiftKeyDown()) return false;
        Entity boat = Decks.under(e);
        return boat != null ? Decks.treads(e, boat) : goes(e).horizontalDistanceSqr() > 1e-4;
    }

    /** How far {@code e} got in the last tick. Of a player the server knows what his client last told it. */
    public static Vec3 goes(LivingEntity e) {
        return e instanceof ServerPlayer p ? p.getKnownMovement() : new Vec3(e.getX() - e.xo, 0, e.getZ() - e.zo);
    }

    /** Whom it feels, the best of them to go for. */
    @Override
    public @Nullable LivingEntity prey() {
        return Targets.touched(this, MobsConfig.touch(), e -> Targets.fair(this, e) && feels(e));
    }

    @Override
    protected boolean wakerNear() {
        return prey() != null;
    }

    /** Whether it hears steps on the ice over it ({@link Strain#underIce}). */
    public boolean underIce() {
        Strain strain = strain();
        return strain != null && strain.underIce();
    }

    /** Whether nothing keeps it out of the water any more: nothing to go and see, and all quiet. */
    public boolean doneAshore() {
        return lead() == null && quiet();
    }

    @Override
    protected boolean goesWith(Infected other) {
        // What the others see is nothing to it.
        return other instanceof WaterInfected;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        boolean hurt = super.hurt(source, amount);
        // Where it was struck from it knows, not who it was.
        if (hurt && !level().isClientSide() && isAlive() && source.getEntity() instanceof LivingEntity by && by != this && !isAlliedTo(by)) heard(by.position());
        return hurt;
    }

    // --- in the water

    /** Whether it is in water over its waist. In less it is on foot, though it may just be hopping up a bank. */
    public boolean afloat() {
        return getFluidHeight(FluidTags.WATER) > DEEP;
    }

    /** Where it last was in water deep enough to sink in, if it ever was. */
    public @Nullable BlockPos shore() {
        return shore;
    }

    /** Times what is the pace of its kind in the water: a strain that is slower on land is so there too. */
    public double pace() {
        Strain strain = strain();
        return strain == null ? 1 : strain.speed();
    }

    /** Goes {@code by} through the water this tick. */
    public void swim(Vec3 by) {
        setDeltaMovement(by);
        swims = true;
    }

    @Override
    public void travel(Vec3 input) {
        if (!isEffectiveAi() || !afloat() && !swims) {
            super.travel(input);
            return;
        }
        // The game's water would hold it up and slow it down: it is as heavy as lead, or as quick as it is said to be.
        Vec3 by = getDeltaMovement();
        if (!swims && !isClimbing()) by = new Vec3(by.x * 0.8, sinks(by.y), by.z * 0.8);
        swims = false;
        setDeltaMovement(by);
        move(MoverType.SELF, by);
        calculateEntityAnimation(false);
    }

    /** How far it goes down by itself this tick, that went {@code before} in the last. */
    protected double sinks(double before) {
        return Math.max(Math.min(before, 0) - 0.03, -SINKS);
    }

    /** Whether it is as far down as it goes. */
    public boolean atRest() {
        return onGround();
    }

    @Override
    public void updateSwimming() {
        findWay();
    }

    @Override
    protected PathNavigation wayAbout() {
        return afloat() ? inWater : super.wayAbout();
    }

    @Override
    public boolean isPushedByFluid() {
        return false;
    }

    @Override
    public boolean isLying() {
        // With a leg gone it crawls on land; in the water it does without.
        return dormancy() == LYING || isCrawling() && !isInWater();
    }

    @Override
    public boolean checkSpawnObstruction(LevelReader level) {
        return level.isUnobstructed(this);
    }

    /** In water, in the dark. */
    static boolean mayComeAt(EntityType<? extends Monster> type, ServerLevelAccessor level, MobSpawnType how, BlockPos at, RandomSource random) {
        return level.getDifficulty() != Difficulty.PEACEFUL && level.getFluidState(at).is(FluidTags.WATER)
                && (MobSpawnType.ignoresLightRequirements(how) || Monster.isDarkEnoughToSpawn(level, at, random));
    }

    // --- asleep

    /** On the bed under it, on its feet, its face to what light there is. On land it does not sleep: it goes back first. */
    @Override
    public void fallDormant(BlockGetter blocks) {
        BlockPos.MutableBlockPos at = blockPosition().mutable();
        if (isElite() || !blocks.getFluidState(at).is(FluidTags.WATER)) return;
        while (at.getY() > blocks.getMinBuildHeight() && blocks.getFluidState(at.move(Direction.DOWN)).is(FluidTags.WATER)
                && blocks.getBlockState(at).getCollisionShape(blocks, at).isEmpty()) {}
        double bed = at.getY() + Math.max(0, blocks.getBlockState(at).getCollisionShape(blocks, at).max(Direction.Axis.Y));
        double rests = bed + (blocks.getFluidState(BlockPos.containing(getX(), bed + 1, getZ())).is(FluidTags.WATER) ? overBed() : 0);
        // As it sank it is there already; one that has only just come is put there.
        if (getY() - rests > 0.01) setPos(getX(), rests, getZ());
        if (blocks == level()) faceLight();
        setDormancy(STANDING);
    }

    /** How far over the bed it sleeps, in blocks. */
    protected double overBed() {
        return 0;
    }

    /** Turns to where it is lightest round about and over it; where it is as dark all round it stays as it is. */
    private void faceLight() {
        BlockPos eyes = BlockPos.containing(getEyePosition());
        Vec3 to = Vec3.ZERO;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            int light = 0;
            for (int up = 0; up <= 12; up += 4) for (int far = 2; far <= 5; far += 3) light += level().getBrightness(LightLayer.BLOCK, eyes.relative(d, far).above(up));
            to = to.add(Vec3.atLowerCornerOf(d.getNormal()).scale(light));
        }
        if (to.lengthSqr() < 1e-6) return;
        float yaw = (float) (Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90;
        setYRot(yaw);
        setYBodyRot(yaw);
        setYHeadRot(yaw);
    }

    /**
     * Goes and stands with others asleep on the bed near by, if fewer than {@link #TOGETHER} do there: the game puts its own
     * down one by one, and these are to be found in threes to fives. As many come as would have.
     */
    public void joinOthers(ServerLevel level) {
        List<WaterInfected> near = level.getEntitiesOfClass(WaterInfected.class, getBoundingBox().inflate(JOINS), o -> o != this && o.dormancy() == STANDING && o.isAlive());
        near.sort(Comparator.comparingDouble(this::distanceToSqr));
        for (WaterInfected one : near) {
            if (near.stream().filter(o -> o.distanceToSqr(one) < BESIDE * BESIDE).count() >= TOGETHER) continue;
            for (int i = 0; i < 8; i++) {
                double way = random.nextDouble() * Mth.TWO_PI, off = 1.6 + random.nextDouble() * 1.6;
                Vec3 at = one.position().add(Math.cos(way) * off, 2, Math.sin(way) * off);
                AABB there = getDimensions(Pose.STANDING).makeBoundingBox(at);
                if (!level.getFluidState(BlockPos.containing(at)).is(FluidTags.WATER) || !level.noCollision(this, there)
                        || near.stream().anyMatch(o -> o.getBoundingBox().inflate(0.4, 2, 0.4).intersects(there))) continue;
                moveTo(at.x, at.y, at.z, random.nextFloat() * 360, 0);
                return;
            }
        }
    }

    /** Many may stand on the bed of a sea: one that sleeps there undisturbed does what it does ten times less often. */
    private boolean undisturbed() {
        return dormancy() == STANDING && atRest() && isAlive() && hurtTime == 0 && !isPassenger() && !isVehicle() && getActiveEffectsMap().isEmpty()
                && getRemainingFireTicks() <= 0;
    }

    @Override
    public void tick() {
        if (!level().isClientSide() && undisturbed() && (tickCount + getId()) % ASLEEP != 0) {
            // The game takes those away that nobody has been near for long, by this.
            noActionTime++;
            return;
        }
        super.tick();
        Entity held = holds();
        if (held != null) {
            grip(held);
            if (level().isClientSide()) clingTo(held);
        }
        if (level().isClientSide()) {
            hung = hangs;
            hangs = tickCount < 3 ? headUnder() ? 0 : 1 : Mth.clamp(hangs + (headUnder() ? -0.1F : 0.2F), 0, 1);
            if (rising()) showRise();
            else if (!isInWater() && isAlive() && random.nextInt(4) == 0) level().addParticle(ParticleTypes.FALLING_WATER, getRandomX(0.6), getY(0.2 + random.nextDouble() * 0.7), getRandomZ(0.6), 0, 0, 0);
        } else if (tickCount % 10 == 0 && afloat()) {
            shore = blockPosition();
        }
    }

    /** Whether its head is under water. */
    public boolean headUnder() {
        return isEyeInFluid(FluidTags.WATER);
    }

    /** Clients: how far its hair has come down, 0 (it stands up, under water) to 1. */
    public float hairDown(float partialTick) {
        return Mth.lerp(partialTick, hung, hangs);
    }

    // --- on its way up

    /** Whether it is on its way up from the bed. */
    public boolean rising() {
        return entityData.get(DATA_RISING);
    }

    public void setRising(boolean rising) {
        entityData.set(DATA_RISING, rising);
    }

    /** Clients: a column of bubbles goes before it, a second's way long; where that comes out of the water it boils. */
    private void showRise() {
        double ahead = MobsConfig.riseSpeed(), y = getY() + 1.5;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (double up = 0; up <= ahead; up++) {
            at.set(getX(), y + up, getZ());
            if (level().getFluidState(at).is(FluidTags.WATER)) {
                level().addParticle(ParticleTypes.BUBBLE_COLUMN_UP, getRandomX(0.7), y + up + random.nextDouble(), getRandomZ(0.7), 0, 0.1, 0);
                continue;
            }
            at.move(Direction.DOWN);
            if (!level().getFluidState(at).is(FluidTags.WATER)) return;
            double top = at.getY() + level().getFluidState(at).getHeight(level(), at) + 0.05;
            for (int i = 0; i < 6; i++) level().addParticle(i % 2 == 0 ? ParticleTypes.BUBBLE_POP : ParticleTypes.SPLASH, getRandomX(1.2), top, getRandomZ(1.2), 0, 0.05, 0);
            return;
        }
    }

    // --- holding on

    /** Whether it hangs at the side of a boat one walks about on ({@link BoardGoal}). Either side knows. */
    public boolean clings() {
        return entityData.get(DATA_CLINGS);
    }

    public void setClings(boolean clings) {
        entityData.set(DATA_CLINGS, clings);
    }

    /** Whom, or what boat, it holds on to; null for nobody. Either side knows. */
    public @Nullable Entity holds() {
        int id = entityData.get(DATA_HOLDS);
        return id == 0 ? null : level().getEntity(id - 1);
    }

    /** Takes hold of {@code e}, or lets go with null. */
    public void hold(@Nullable Entity e) {
        entityData.set(DATA_HOLDS, e == null ? 0 : e.getId() + 1);
        if (e == null) return;
        // The side that is nearest and that nobody has.
        List<WaterInfected> others = level().getEntitiesOfClass(WaterInfected.class, e.getBoundingBox().inflate(3), o -> o != this && o.holds() == e);
        byte best = 0;
        double nearest = Double.MAX_VALUE;
        for (byte side = 0; side < Craft.SIDES; side++) {
            byte s = side;
            if (others.stream().anyMatch(o -> o.side() == s)) continue;
            double d = placeAt(e, side).distanceToSqr(position());
            if (d < nearest) {
                nearest = d;
                best = side;
            }
        }
        entityData.set(DATA_SIDE, best);
        grip(e);
    }

    private static void grip(Entity e) {
        Craft boat = Craft.of(e);
        if (boat != null) boat.hold();
        else Held.grip(e);
    }

    /** How many hold on to {@code e}, somebody or a boat. */
    public static int holders(Entity e) {
        Craft boat = Craft.of(e);
        return boat != null ? boat.holders() : Held.holders(e);
    }

    private byte side() {
        return entityData.get(DATA_SIDE);
    }

    /** Where it hangs on to {@code e}: under somebody, its arms round them; or at a boat's side. */
    public Vec3 placeAt(Entity e) {
        return placeAt(e, side());
    }

    private static Vec3 placeAt(Entity e, byte side) {
        Craft boat = Craft.of(e);
        if (boat != null) return boat.side(side);
        // Not by which way they look: they are to be able to look at it.
        double way = side * Mth.TWO_PI / Craft.SIDES;
        return e.position().add(Math.sin(way) * 0.5, -0.8, Math.cos(way) * 0.5);
    }

    /** Clients: it is where whoever it holds is, not where the server said it was a moment ago. */
    private void clingTo(Entity held) {
        lerpSteps = 0;
        move(MoverType.SELF, placeAt(held).subtract(position()));
        setDeltaMovement(Vec3.ZERO);
        face(held);
    }

    /** Turns to {@code e}. */
    public void face(Entity e) {
        float yaw = (float) (Mth.atan2(e.getZ() - getZ(), e.getX() - getX()) * Mth.RAD_TO_DEG) - 90;
        setYRot(yaw);
        setYBodyRot(yaw);
        setYHeadRot(yaw);
    }

    @Override
    protected boolean canRide(Entity vehicle) {
        // A boat would pick it up as it does any mob.
        return Craft.of(vehicle) == null && super.canRide(vehicle);
    }

    /** It comes up under a boat and beside it: it does not run into one, nor one into it. */
    @Override
    public boolean canCollideWith(Entity other) {
        return Craft.of(other) == null && super.canCollideWith(other);
    }

    /** Dead, its hands open. */
    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (dead && !level().isClientSide()) hold(null);
    }

    @Override
    public boolean isPushable() {
        return !isDormant() && !rising() && entityData.get(DATA_HOLDS) == 0 && super.isPushable();
    }

    @Override
    protected void doPush(Entity other) {
        if (entityData.get(DATA_HOLDS) == 0) super.doPush(other);
    }

    // --- saving, sounds

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (shore != null) tag.put("Shore", NbtUtils.writeBlockPos(shore));
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        shore = NbtUtils.readBlockPos(tag, "Shore").orElse(null);
    }

    @Override
    protected @Nullable SoundEvent getAmbientSound() {
        if (isDormant()) return null;
        return isInWater() ? MobsSounds.WATER_AMBIENT.get() : super.getAmbientSound();
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return isInWater() ? MobsSounds.WATER_HURT.get() : super.getHurtSound(source);
    }

    @Override
    protected SoundEvent getDeathSound() {
        return isInWater() ? MobsSounds.WATER_DEATH.get() : super.getDeathSound();
    }
}

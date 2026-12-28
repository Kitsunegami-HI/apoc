package dev.apoc.mobs.anatomy;

import dev.apoc.fx.Dissolving;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.InfectedTypes;
import dev.apoc.mobs.entity.Risen;
import java.util.Optional;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * A head, an arm or a leg that came off an infected: it tumbles, lies for a moment and turns to ash as the body does
 * ({@link Ash}). Only a sight: nothing can strike it, pick it up or trip over it, and it is not saved.
 */
public class FallenPart extends Entity {
    /** How long it lies before it turns to ash, how long that takes, and when it does even if it never came to rest. */
    public static final int LIE_TICKS = 24, ASH_TICKS = 16, LONGEST = 100;
    private static final double GRAVITY = 0.045;

    private static final EntityDataAccessor<Integer> OF = SynchedEntityData.defineId(FallenPart.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Byte> LIMB = SynchedEntityData.defineId(FallenPart.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<String> STRAIN = SynchedEntityData.defineId(FallenPart.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Optional<UUID>> OWNER = SynchedEntityData.defineId(FallenPart.class, EntityDataSerializers.OPTIONAL_UUID);

    private int lain;
    /** Client side: how far it has tumbled, in degrees, this tick and the last. */
    private float tumble, tumbleO;

    public FallenPart(EntityType<? extends FallenPart> type, Level level) {
        super(type, level);
    }

    /** {@code limb} comes off {@code from} at {@code at}: it drops beside it, or is flung off a body that burst. */
    static void drop(ServerLevel level, LivingEntity from, Limb limb, Vec3 at, boolean flung) {
        FallenPart part = new FallenPart(InfectedTypes.FALLEN_PART.get(), level);
        part.entityData.set(OF, BuiltInRegistries.ENTITY_TYPE.getId(from.getType()));
        part.entityData.set(LIMB, (byte) limb.ordinal());
        if (from instanceof Infected infected && infected.strainId() != null) part.entityData.set(STRAIN, infected.strainId().toString());
        if (from instanceof Risen risen) part.entityData.set(OWNER, risen.owner());
        part.refreshDimensions();
        part.moveTo(at.x, at.y - part.getBbHeight() / 2, at.z, from.yBodyRot, 0);
        RandomSource random = level.getRandom();
        Vec3 out = at.subtract(from.position()).multiply(1, 0, 1);
        out = out.lengthSqr() > 1e-4 ? out.normalize() : Vec3.directionFromRotation(0, from.yBodyRot);
        double speed = flung ? 0.16 + random.nextDouble() * 0.12 : 0.05 + random.nextDouble() * 0.04;
        out = out.yRot((random.nextFloat() - 0.5F) * (flung ? 1.6F : 0.6F));
        double up = (flung ? 0.24 : limb == Limb.HEAD ? 0.2 : 0.08) + random.nextDouble() * 0.06;
        part.setDeltaMovement(out.x * speed, up, out.z * speed);
        level.addFreshEntity(part);
    }

    /** What it came off. */
    public EntityType<?> of() {
        return BuiltInRegistries.ENTITY_TYPE.byId(entityData.get(OF));
    }

    public Limb limb() {
        return Limb.ALL[Mth.clamp(entityData.get(LIMB), 0, Limb.ALL.length - 1)];
    }

    /** The strain of what it came off ({@link Infected#strainId()}). */
    public @Nullable ResourceLocation strainId() {
        String id = entityData.get(STRAIN);
        return id.isEmpty() ? null : ResourceLocation.tryParse(id);
    }

    /** Whose body it was, if one who has risen: it is drawn in their skin. */
    public Optional<UUID> owner() {
        return entityData.get(OWNER);
    }

    /** How far it has tumbled forward, in degrees; a limb at rest lies flat. */
    public float tumble(float partialTick) {
        return Mth.lerp(partialTick, tumbleO, tumble);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(OF, 0);
        builder.define(LIMB, (byte) 0);
        builder.define(STRAIN, "");
        builder.define(OWNER, Optional.empty());
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (LIMB.equals(key)) refreshDimensions();
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        return limb() == Limb.HEAD ? EntityDimensions.scalable(0.5F, 0.5F) : super.getDimensions(pose);
    }

    @Override
    protected double getDefaultGravity() {
        return GRAVITY;
    }

    @Override
    public void tick() {
        super.tick();
        applyGravity();
        move(MoverType.SELF, getDeltaMovement());
        double drag = onGround() ? 0.55 : 0.98;
        setDeltaMovement(getDeltaMovement().multiply(drag, 0.98, drag));
        if (level() instanceof ServerLevel) {
            if (onGround()) lain++;
            if (lain >= LIE_TICKS || tickCount >= LONGEST) Dissolving.entity(this, Ash.DOWNWARD, ASH_TICKS, Ash.ASH_COLOUR);
            return;
        }
        tumbleO = tumble;
        // Over and over in the air; on the ground it goes on to the next side it can lie on: a head has four, a limb two.
        float side = limb() == Limb.HEAD ? 90 : 180, first = limb() == Limb.HEAD ? 0 : 90;
        tumble = onGround() ? Mth.approach(tumble, first + side * Mth.ceil((tumble - first - 0.01F) / side), 22) : tumble + 17;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}
}

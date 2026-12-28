package dev.apoc.mobs.kind;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.MobsConfig;
import dev.apoc.mobs.entity.InfectedTypes;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.Mth;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import org.joml.Vector3f;

/**
 * Acid or fire left on the ground, one thing for both: whoever stands in it is hurt twice a second, whichever side they are
 * on, until it is gone. Only so many lie in one dimension at a time ({@link MobsConfig#puddles()}): one too many takes the
 * oldest away. Never saved.
 */
@EventBusSubscriber(modid = ApocMobs.MODID)
public class Puddle extends Entity {
    /** What it is of. */
    public enum Of implements StringRepresentable {
        /** Bites at the feet and slows. */
        ACID("acid"),
        /** Sets on fire; water and rain put it out. */
        FIRE("fire");

        public static final Codec<Of> CODEC = StringRepresentable.fromEnum(Of::values);
        private final String name;

        Of(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    /**
     * A puddle as data.
     *
     * @param of        what of
     * @param radius    how far from its middle it reaches, in blocks
     * @param ticks     how long it lies
     * @param perSecond the damage it does in a second
     */
    public record Spec(Of of, float radius, int ticks, float perSecond) {
        public static final Codec<Spec> CODEC = RecordCodecBuilder.create(i -> i.group(
                Of.CODEC.fieldOf("of").forGetter(Spec::of),
                Codec.floatRange(0.25F, 4).fieldOf("radius").forGetter(Spec::radius),
                ExtraCodecs.POSITIVE_INT.fieldOf("ticks").forGetter(Spec::ticks),
                Codec.floatRange(0, 100).fieldOf("damage_per_second").forGetter(Spec::perSecond)
        ).apply(i, Spec::new));
    }

    /** Acid underfoot: in {@code #apoc_medical:hits_legs}. */
    public static final ResourceKey<DamageType> ACID_DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE, ApocMobs.id("acid_puddle"));
    /** Fire, underfoot or breathed: in {@code #minecraft:is_fire}. */
    public static final ResourceKey<DamageType> FIRE_DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE, ApocMobs.id("flame"));
    /** Those whose own it is: acid does nothing to them. (Fire spares whoever is fire-proof.) */
    public static final TagKey<EntityType<?>> ACID_PROOF = TagKey.create(Registries.ENTITY_TYPE, ApocMobs.id("acid_proof"));
    /** How often it bites, in ticks. */
    private static final int EVERY = 10;
    /** It comes and goes over this long, in ticks. */
    public static final int FADE = 12;
    /** How far below where it was spilt it looks for the ground. */
    private static final double DROP = 4;
    private static final DustParticleOptions FUME = new DustParticleOptions(new Vector3f(0.55F, 0.85F, 0.25F), 0.9F);

    private static final EntityDataAccessor<Byte> OF = SynchedEntityData.defineId(Puddle.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Float> RADIUS = SynchedEntityData.defineId(Puddle.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> TICKS = SynchedEntityData.defineId(Puddle.class, EntityDataSerializers.INT);

    /** Those that lie, by dimension, the oldest first. */
    private static final Map<ResourceKey<Level>, ArrayDeque<Puddle>> LYING = new HashMap<>();

    private float perSecond;
    private @Nullable LivingEntity from;

    public Puddle(EntityType<? extends Puddle> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    /** Spills {@code spec} at {@code at}, or on the ground a little below it. Null if there is none, or for fire if it is wet. */
    public static @Nullable Puddle spill(ServerLevel level, Spec spec, Vec3 at, @Nullable LivingEntity from) {
        Vec3 above = at.add(0, 0.3, 0);
        BlockHitResult ground = level.clip(new ClipContext(above, at.add(0, -DROP, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, net.minecraft.world.phys.shapes.CollisionContext.empty()));
        if (ground.getType() == HitResult.Type.MISS) return null;
        Puddle puddle = new Puddle(InfectedTypes.PUDDLE.get(), level);
        puddle.entityData.set(OF, (byte) spec.of().ordinal());
        puddle.entityData.set(RADIUS, spec.radius());
        puddle.entityData.set(TICKS, spec.ticks());
        puddle.perSecond = spec.perSecond();
        puddle.from = from;
        puddle.setPos(ground.getLocation());
        if (puddle.quenched()) return null;
        ArrayDeque<Puddle> lying = LYING.computeIfAbsent(level.dimension(), d -> new ArrayDeque<>());
        lying.removeIf(Entity::isRemoved);
        while (lying.size() >= MobsConfig.puddles()) {
            Puddle oldest = lying.pollFirst();
            if (oldest == null) return null; // the config allows none
            oldest.discard();
        }
        lying.addLast(puddle);
        level.addFreshEntity(puddle);
        return puddle;
    }

    public Of of() {
        return Of.values()[Mth.clamp(entityData.get(OF), 0, Of.values().length - 1)];
    }

    public float radius() {
        return entityData.get(RADIUS);
    }

    /** How much of it there is to be seen, 0–1: it spreads as it is spilt and shrinks as it goes. */
    public float there(float partialTick) {
        float age = tickCount + partialTick;
        return Mth.clamp(Math.min(age / FADE, (entityData.get(TICKS) - age) / FADE), 0, 1);
    }

    private boolean quenched() {
        return of() == Of.FIRE && (isInWaterOrRain() || !level().getFluidState(blockPosition()).isEmpty());
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel server)) {
            fume();
            return;
        }
        if (tickCount >= entityData.get(TICKS) || quenched()) {
            discard();
            return;
        }
        if (tickCount % EVERY != 0) return;
        double r = radius();
        DamageSource source = new DamageSource(server.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(of() == Of.ACID ? ACID_DAMAGE : FIRE_DAMAGE), this, from);
        for (LivingEntity e : server.getEntitiesOfClass(LivingEntity.class, getBoundingBox(), this::touches)) {
            if (e.position().subtract(position()).horizontalDistanceSqr() > r * r) continue;
            if (of() == Of.FIRE) e.igniteForSeconds(3);
            else e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, EVERY * 2, 1), from);
            e.hurt(source, perSecond * EVERY / 20);
        }
    }

    private boolean touches(LivingEntity e) {
        return e.isAlive() && !e.isSpectator() && (of() == Of.FIRE ? !e.fireImmune() : !e.getType().is(ACID_PROOF));
    }

    /** What rises off it, on clients. */
    private void fume() {
        float r = radius();
        for (int i = 0; i < (of() == Of.FIRE ? 3 : 1); i++) {
            double a = random.nextDouble() * Math.PI * 2, d = Math.sqrt(random.nextDouble()) * r * 0.9;
            double x = getX() + Math.cos(a) * d, z = getZ() + Math.sin(a) * d;
            if (of() == Of.ACID) level().addParticle(FUME, x, getY() + 0.1, z, 0, 0.04, 0);
            else level().addParticle(random.nextInt(4) == 0 ? ParticleTypes.SMOKE : ParticleTypes.FLAME, x, getY() + 0.1, z, 0, 0.02 + random.nextDouble() * 0.03, 0);
        }
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(OF, (byte) 0);
        builder.define(RADIUS, 1F);
        builder.define(TICKS, 100);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (RADIUS.equals(key)) refreshDimensions();
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        return EntityDimensions.scalable(radius() * 2, 0.5F);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}

    @SubscribeEvent
    static void stopped(ServerStoppedEvent event) {
        LYING.clear();
    }
}

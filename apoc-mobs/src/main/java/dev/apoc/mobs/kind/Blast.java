package dev.apoc.mobs.kind;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.ByEntity;
import dev.apoc.mobs.MobsSounds;
import dev.apoc.mobs.ai.Breaking;
import dev.apoc.mobs.entity.Infected;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.Mth;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * What goes off, when, and how hard: {@code data/<namespace>/apoc_mobs/blast/<name>.json} (design doc, mobs: those that go
 * off). Each says when its fuse is lit; from then on it goes off, dead or alive, unless its core is broken or the whole of
 * it burst first ({@link Infected}). It hurts everything about, its own side too, and of blocks breaks only what the
 * infected may, out of their budget ({@link Breaking}).
 *
 * @param entities the entity types it is for
 * @param trigger  what lights the fuse
 * @param fuse     how long it burns, in ticks
 * @param radius   reach of the shove, particles and block breaking, in blocks
 * @param damage   linear damage, full within one block and zero at {@code radius}
 * @param creeperPower instead of linear damage, use vanilla explosion damage out to twice this power
 * @param noise    how far it is heard by those who hear ({@link NoiseEvent}), in blocks; 0 for not at all
 */
public record Blast(List<ResourceLocation> entities, Trigger trigger, int fuse, float radius, Optional<Float> damage,
                    Optional<Float> creeperPower, float noise) {
    private static final ExplosionDamageCalculator VANILLA = new ExplosionDamageCalculator();
    /** In {@code #minecraft:is_explosion}: it strikes no part of the infected, and all of a player. */
    public static final ResourceKey<DamageType> DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE, ApocMobs.id("blast"));
    /** Its noise, for data and logs. */
    public static final ResourceLocation NOISE = ApocMobs.id("blast");
    /** Within this it does its worst. */
    private static final double CLOSE = 1;
    /** How far from it blocks break, of its reach. */
    private static final double BREAKS = 0.8;
    /** The light in those that go off, and out of them. */
    public static final DustParticleOptions GLOW = new DustParticleOptions(new Vector3f(1, 0.72F, 0.2F), 2);

    /** What lights the fuse. */
    public enum Trigger implements StringRepresentable {
        /** Coming up against whom it is after, or a door in between: it never claws. */
        TOUCH("touch"),
        /** Losing half its health, and living. */
        HALF_HEALTH("half_health"),
        /** Dying. */
        DEATH("death"),
        /** Anybody or any boat coming up against it, and any blow but one to its core, whether it lives or not. */
        DISTURBED("disturbed");

        public static final Codec<Trigger> CODEC = StringRepresentable.fromEnum(Trigger::values);
        private final String name;

        Trigger(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    public static final Codec<Blast> CODEC = RecordCodecBuilder.<Blast>create(i -> i.group(
            ResourceLocation.CODEC.listOf().fieldOf("entities").forGetter(Blast::entities),
            Trigger.CODEC.fieldOf("trigger").forGetter(Blast::trigger),
            ExtraCodecs.POSITIVE_INT.fieldOf("fuse").forGetter(Blast::fuse),
            Codec.floatRange(1, 16).fieldOf("radius").forGetter(Blast::radius),
            Codec.floatRange(0, 1000).optionalFieldOf("damage").forGetter(Blast::damage),
            Codec.floatRange(1, 16).optionalFieldOf("creeper_power").forGetter(Blast::creeperPower),
            Codec.floatRange(0, 128).optionalFieldOf("noise", 0F).forGetter(Blast::noise)
    ).apply(i, Blast::new)).validate(b -> b.damage.isPresent() == b.creeperPower.isPresent()
            ? DataResult.error(() -> "Specify exactly one of damage and creeper_power") : DataResult.success(b));

    public static final ByEntity<Blast> ALL = new ByEntity<>("apoc_mobs/blast", CODEC, Blast::entities);

    /** {@code from} goes off at {@code at}. A {@link Infected#harmless harmless} one all the same, to see and hear and be shoved by, but it takes nobody's health. */
    public void goOff(ServerLevel level, Infected from, Vec3 at) {
        level.playSound(null, at.x, at.y, at.z, MobsSounds.BLAST.get(), SoundSource.HOSTILE, 3, 0.9F + level.getRandom().nextFloat() * 0.2F);
        level.sendParticles(ParticleTypes.EXPLOSION, at.x, at.y, at.z, Math.round(radius * 2), radius * 0.3, radius * 0.25, radius * 0.3, 0);
        level.sendParticles(GLOW, at.x, at.y, at.z, Math.round(radius * 14), radius * 0.35, radius * 0.3, radius * 0.35, 0.1);
        // Not by the hand of the one it came from: it is no blow of theirs, but it comes from where they stood.
        DamageSource source = new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(DAMAGE), null, from, at);
        // A creeper explodes at its feet. Only ask vanilla for damage: actually detonating it would also tear down walls.
        Vec3 origin = from.position();
        Explosion explosion = creeperPower.map(power -> new Explosion(level, from, origin.x, origin.y, origin.z, power,
                false, Explosion.BlockInteraction.KEEP)).orElse(null);
        double reach = explosion == null ? radius : explosion.radius() * 2;
        Vec3 center = explosion == null ? at : origin;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, AABB.ofSize(center, reach * 2, reach * 2, reach * 2),
                e -> e != from && e.isAlive() && !e.isSpectator())) {
            if (explosion != null && (e.distanceToSqr(origin) > reach * reach || e.ignoreExplosion(explosion))) continue;
            float share = share(e.getBoundingBox().distanceToSqr(at));
            if (share > 0) share *= Explosion.getSeenPercent(at, e);
            float amount = explosion == null ? damage.orElseThrow() * share : VANILLA.getEntityDamageAmount(explosion, e);
            if (!(amount > 0) || !from.harmless() && !e.hurt(source, amount) || share <= 0) continue;
            Vec3 away = e.position().subtract(at).multiply(1, 0, 1).normalize();
            double push = 0.9 * share * (1 - e.getAttributeValue(Attributes.EXPLOSION_KNOCKBACK_RESISTANCE));
            e.push(away.x * push, 0.3 * push, away.z * push);
            e.hurtMarked = true;
        }
        breakBlocks(from, at);
        if (noise > 0) NoiseEvent.post(level, at, noise, NOISE, null);
    }

    /** What reaches those {@code distanceSqr} off (squared), of the worst. */
    float share(double distanceSqr) {
        return (float) Mth.clamp((radius - Math.sqrt(distanceSqr)) / Math.max(radius - CLOSE, 1e-3), 0, 1);
    }

    /** Breaks what the infected may break within its reach, the nearest first, as long as their budget has room. */
    private void breakBlocks(Infected from, Vec3 at) {
        double reach = radius * BREAKS;
        List<BlockPos> near = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(at.subtract(reach, reach, reach)), BlockPos.containing(at.add(reach, reach, reach)))) {
            if (Vec3.atCenterOf(pos).distanceToSqr(at) <= reach * reach && Breaking.allowed(from, pos, from.level().getBlockState(pos))) near.add(pos.immutable());
        }
        near.sort(Comparator.comparingDouble(pos -> Vec3.atCenterOf(pos).distanceToSqr(at)));
        for (BlockPos pos : near) Breaking.tryBreak(from, pos);
    }
}

package dev.apoc.mobs.kind;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.fx.ScreenFx;
import dev.apoc.fx.ScreenStun;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.ByEntity;
import dev.apoc.mobs.MobsSounds;
import dev.apoc.mobs.entity.Infected;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Who screams, and what comes of it: {@code data/<namespace>/apoc_mobs/scream/<name>.json}. It stops, throws its head back
 * and draws breath for {@code windUp}; a hit on its head or its core in that time stops it. Then every infected within
 * {@code radius} wakes and comes for whoever it is after, and the director is asked for more. With a {@code strike} the
 * scream is also a blow at whoever stands neither too near nor too far.
 *
 * @param entities       the entity types it is for
 * @param range          from how near its target it screams, in blocks
 * @param keepAway       how near it lets anyone come before it backs off, in blocks
 * @param windUp         how long it draws breath, in ticks
 * @param cooldown       how long from one scream to the next, in ticks
 * @param radius         how far it carries to its own kind, in blocks
 * @param reinforcements how many it asks the director for, at most
 * @param strike         the blow in it, if there is one
 */
public record Scream(List<ResourceLocation> entities, float range, float keepAway, int windUp, int cooldown, float radius, int reinforcements, Optional<Strike> strike) {
    /**
     * A scream that strikes whoever is before it, in a line one can see. Halfway through drawing breath the line is set: who
     * is out of it by then, or behind a wall, is not struck.
     *
     * @param min    from no nearer than this, in blocks
     * @param max    from no further than this
     * @param windUp how long it draws breath for one, in ticks
     * @param damage what it does; neither a shield nor armour takes anything off it
     * @param width  how far to either side of the line it strikes, in blocks
     * @param stun   how hard it stuns a player, 0–1
     * @param hold   how long that lasts at its worst, in ticks
     * @param fade   how long it takes to pass off
     * @param daze   how long whoever it strikes is slow and weak, in ticks
     */
    public record Strike(float min, float max, int windUp, float damage, float width, float stun, int hold, int fade, int daze) {
        static final Codec<Strike> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.floatRange(0, 64).fieldOf("min").forGetter(Strike::min),
                Codec.floatRange(1, 64).fieldOf("max").forGetter(Strike::max),
                ExtraCodecs.POSITIVE_INT.fieldOf("wind_up").forGetter(Strike::windUp),
                Codec.floatRange(0, 1000).fieldOf("damage").forGetter(Strike::damage),
                Codec.floatRange(0, 8).fieldOf("width").forGetter(Strike::width),
                Codec.floatRange(0, 1).fieldOf("stun").forGetter(Strike::stun),
                ExtraCodecs.NON_NEGATIVE_INT.fieldOf("hold").forGetter(Strike::hold),
                ExtraCodecs.NON_NEGATIVE_INT.fieldOf("fade").forGetter(Strike::fade),
                ExtraCodecs.NON_NEGATIVE_INT.fieldOf("daze").forGetter(Strike::daze)
        ).apply(i, Strike::new));

        /** Goes off from {@code from}'s mouth along {@code way} (a unit vector), as far as the first wall. */
        public void strike(ServerLevel level, Infected from, Vec3 mouth, Vec3 way) {
            Vec3 end = level.clip(new ClipContext(mouth, mouth.add(way.scale(max + 1)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, from)).getLocation();
            double length = end.distanceTo(mouth);
            for (int i = 1; i <= length; i++) {
                Vec3 at = mouth.add(way.scale(i));
                level.sendParticles(ParticleTypes.SONIC_BOOM, at.x, at.y, at.z, 1, 0, 0, 0, 0);
            }
            DamageSource source = new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(DAMAGE), null, from, mouth);
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(mouth, end).inflate(width + 1),
                    e -> e != from && e.isAlive() && !e.isSpectator() && !from.isAlliedTo(e))) {
                Vec3 middle = e.getBoundingBox().getCenter();
                double along = middle.subtract(mouth).dot(way);
                if (along < 0 || along > length + e.getBbWidth() || e.getBoundingBox().inflate(width).clip(mouth, end.add(way)).isEmpty() && !e.getBoundingBox().inflate(width).contains(mouth)) continue;
                if (!open(level, from, mouth, middle) && !open(level, from, mouth, e.getEyePosition()) || !e.hurt(source, damage)) continue;
                double push = 1.2 * (1 - e.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE));
                e.push(way.x * push, 0.25 * push, way.z * push);
                e.hurtMarked = true;
                e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, daze, 1), from);
                e.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, daze, 0), from);
                if (e instanceof ServerPlayer player) {
                    ScreenFx.stun(player, ScreenStun.of(stun, hold, fade));
                    player.playNotifySound(SoundEvents.BELL_RESONATE, SoundSource.PLAYERS, 0.5F, 1.7F);
                }
            }
            level.playSound(null, from.getX(), from.getEyeY(), from.getZ(), MobsSounds.STRIKE.get(), SoundSource.HOSTILE, 3, 1);
        }

        private static boolean open(ServerLevel level, Infected from, Vec3 mouth, Vec3 to) {
            return level.clip(new ClipContext(mouth, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, from)).getType() == HitResult.Type.MISS;
        }
    }

    /** The strike's: past shields and armour, and it takes no limb off. */
    public static final ResourceKey<DamageType> DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE, ApocMobs.id("voice"));
    /** Why it asks for more, for the director's data and logs. */
    public static final ResourceLocation CALL = ApocMobs.id("scream");

    public static final Codec<Scream> CODEC = RecordCodecBuilder.create(i -> i.group(
            ResourceLocation.CODEC.listOf().fieldOf("entities").forGetter(Scream::entities),
            Codec.floatRange(1, 128).fieldOf("range").forGetter(Scream::range),
            Codec.floatRange(0, 32).fieldOf("keep_away").forGetter(Scream::keepAway),
            ExtraCodecs.POSITIVE_INT.fieldOf("wind_up").forGetter(Scream::windUp),
            ExtraCodecs.POSITIVE_INT.fieldOf("cooldown").forGetter(Scream::cooldown),
            Codec.floatRange(0, 128).fieldOf("radius").forGetter(Scream::radius),
            ExtraCodecs.NON_NEGATIVE_INT.fieldOf("reinforcements").forGetter(Scream::reinforcements),
            Strike.CODEC.optionalFieldOf("strike").forGetter(Scream::strike)
    ).apply(i, Scream::new));

    public static final ByEntity<Scream> ALL = new ByEntity<>("apoc_mobs/scream", CODEC, Scream::entities);
}

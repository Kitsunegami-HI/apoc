package dev.apoc.anomaly.relic;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.anomaly.ApocAnomaly;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;

/** What the thunder core (雷核) does: it strikes whoever strikes its holder, and its holder when they are wet. */
@EventBusSubscriber(modid = ApocAnomaly.MODID)
public final class Thunder {
    public static final ResourceKey<DamageType> STRUCK = ResourceKey.create(Registries.DAMAGE_TYPE, ApocAnomaly.id("thunder_core"));
    /** Further off than this a blow was not by hand, whatever it says, in blocks. */
    private static final double REACH = 6;

    private Thunder() {}

    /** Each blow by hand to whom it works on is answered with so much damage, past any armour. */
    public record Discharge(float damage, Optional<Holder<SoundEvent>> sound) implements RelicEffect {
        public static final MapCodec<Discharge> TYPE = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.floatRange(0, 1000).fieldOf("damage").forGetter(Discharge::damage),
                SoundEvent.CODEC.optionalFieldOf("sound").forGetter(Discharge::sound)
        ).apply(i, Discharge::new));

        @Override
        public MapCodec<Discharge> codec() {
            return TYPE;
        }
    }

    /** Whom it works on takes so much damage every {@code every} seconds that they are in the rain or in water. */
    public record Shock(float damage, int every, Optional<Holder<SoundEvent>> sound) implements RelicEffect {
        public static final MapCodec<Shock> TYPE = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.floatRange(0, 1000).fieldOf("damage").forGetter(Shock::damage),
                ExtraCodecs.POSITIVE_INT.optionalFieldOf("every", 2).forGetter(Shock::every),
                SoundEvent.CODEC.optionalFieldOf("sound").forGetter(Shock::sound)
        ).apply(i, Shock::new));

        @Override
        public MapCodec<Shock> codec() {
            return TYPE;
        }

        @Override
        public void second(LivingEntity who, Relics.Source source) {
            if (!(who.level() instanceof ServerLevel level) || !who.isInWaterRainOrBubble() || level.getServer().getTickCount() / 20 % every != 0) return;
            if (!who.hurt(struck(level, null), damage)) return;
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, who.getX(), who.getY(0.6), who.getZ(), 14, 0.3, 0.5, 0.3, 0.4);
            play(level, who.position(), sound);
        }
    }

    @SubscribeEvent
    static void hit(LivingDamageEvent.Post event) {
        LivingEntity who = event.getEntity();
        DamageSource by = event.getSource();
        // By hand: whoever is behind it did it themselves. A blast is its creeper's own as well; and what the core itself did is not answered, or two of them would never be done.
        if (!(who.level() instanceof ServerLevel level) || !(by.getDirectEntity() instanceof LivingEntity from) || from == who || by.getEntity() != from
                || by.is(DamageTypeTags.IS_EXPLOSION) || by.is(STRUCK) || from.distanceToSqr(who) > REACH * REACH) return;
        for (Discharge d : Relics.on(who, Discharge.class)) {
            from.hurt(struck(level, who), d.damage());
            arc(level, who.getBoundingBox().getCenter(), from.getBoundingBox().getCenter());
            play(level, from.position(), d.sound());
        }
    }

    private static DamageSource struck(ServerLevel level, @Nullable LivingEntity holder) {
        return new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(STRUCK), holder);
    }

    private static void play(ServerLevel level, Vec3 at, Optional<Holder<SoundEvent>> sound) {
        sound.ifPresent(s -> level.playSound(null, at.x, at.y + 1, at.z, s, SoundSource.PLAYERS, 1, 0.92f + level.random.nextFloat() * 0.16f));
    }

    /** Sparks along a jagged line from one to the other, and where it strikes. */
    private static void arc(ServerLevel level, Vec3 from, Vec3 to) {
        RandomSource random = level.random;
        Vec3 last = from;
        int pieces = Math.max(3, (int) (from.distanceTo(to) * 2.5));
        for (int i = 1; i <= pieces; i++) {
            Vec3 next = from.lerp(to, i / (double) pieces);
            if (i < pieces) next = next.offsetRandom(random, 0.5f);
            for (int s = 0; s < 4; s++) {
                Vec3 at = last.lerp(next, s / 4.0);
                level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z, 1, 0, 0, 0, 0);
            }
            last = next;
        }
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, to.x, to.y, to.z, 16, 0.2, 0.4, 0.2, 0.6);
    }
}

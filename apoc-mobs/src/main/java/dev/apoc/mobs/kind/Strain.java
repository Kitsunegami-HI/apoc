package dev.apoc.mobs.kind;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.data.CodecJsonLoader;
import dev.apoc.mobs.entity.InfectedDamage;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.biome.Biome;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

/**
 * What a land has made of the common infected in it: {@code data/<namespace>/apoc_mobs/strain/<name>.json}. Drawn once, by
 * the biome it spawns in; it is the same kind still, with other skin, clothes and claws. A new one takes this file, the
 * textures {@code <entity>_<name>.png} (and {@code _glow}, {@code _glow_flash}), and nothing in code.
 *
 * @param entities  the entity types it comes of
 * @param biomes    where
 * @param chance    how many of those there are of it, 0–1
 * @param health    times the usual health
 * @param speed     times the usual speed
 * @param sever     times the usual weight of a blow that takes a part off ({@link dev.apoc.mobs.anatomy.Anatomy.Part})
 * @param burst     the same of one that bursts a part, or all of it
 * @param fireProof whether fire does nothing to it
 * @param underIce  whether one of the water hears steps on the ice over it, and comes up through it where it is thin ({@link dev.apoc.mobs.ai.water.UnderIceGoal})
 * @param claw      what its claws do besides
 */
public record Strain(List<ResourceLocation> entities, TagKey<Biome> biomes, float chance, float health, float speed, float sever, float burst, boolean fireProof, boolean underIce, Claw claw) {
    /**
     * @param damage  the damage type of its claws: in whose tags it is says what else it does (cold, burns; apoc-medical's)
     * @param effects what whoever it claws comes down with
     * @param ignite  how likely it sets them on fire
     * @param burns   for how long, in seconds
     */
    public record Claw(ResourceKey<DamageType> damage, List<Effect> effects, float ignite, int burns) {
        static final Claw USUAL = new Claw(InfectedDamage.CLAW, List.of(), 0, 0);
        static final Codec<Claw> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceKey.codec(Registries.DAMAGE_TYPE).optionalFieldOf("damage", InfectedDamage.CLAW).forGetter(Claw::damage),
                Effect.CODEC.listOf().optionalFieldOf("effects", List.of()).forGetter(Claw::effects),
                Codec.floatRange(0, 1).optionalFieldOf("ignite", 0F).forGetter(Claw::ignite),
                ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("burns", 0).forGetter(Claw::burns)
        ).apply(i, Claw::new));

        /** What its claws do to {@code e} once they have hurt them. */
        public void after(LivingEntity e, LivingEntity from) {
            for (Effect effect : effects) e.addEffect(new MobEffectInstance(effect.effect(), effect.ticks(), effect.amplifier()), from);
            if (ignite > 0 && from.getRandom().nextFloat() < ignite) e.igniteForSeconds(burns);
        }
    }

    public record Effect(Holder<MobEffect> effect, int ticks, int amplifier) {
        static final Codec<Effect> CODEC = RecordCodecBuilder.create(i -> i.group(
                BuiltInRegistries.MOB_EFFECT.holderByNameCodec().fieldOf("effect").forGetter(Effect::effect),
                ExtraCodecs.POSITIVE_INT.fieldOf("ticks").forGetter(Effect::ticks),
                ExtraCodecs.intRange(0, 255).optionalFieldOf("amplifier", 0).forGetter(Effect::amplifier)
        ).apply(i, Effect::new));
    }

    private static final Codec<Float> TIMES = Codec.floatRange(0.01F, 100);

    public static final Codec<Strain> CODEC = RecordCodecBuilder.create(i -> i.group(
            ResourceLocation.CODEC.listOf().fieldOf("entities").forGetter(Strain::entities),
            TagKey.hashedCodec(Registries.BIOME).fieldOf("biomes").forGetter(Strain::biomes),
            Codec.floatRange(0, 1).optionalFieldOf("chance", 1F).forGetter(Strain::chance),
            TIMES.optionalFieldOf("health", 1F).forGetter(Strain::health),
            TIMES.optionalFieldOf("speed", 1F).forGetter(Strain::speed),
            TIMES.optionalFieldOf("sever", 1F).forGetter(Strain::sever),
            TIMES.optionalFieldOf("burst", 1F).forGetter(Strain::burst),
            Codec.BOOL.optionalFieldOf("fire_proof", false).forGetter(Strain::fireProof),
            Codec.BOOL.optionalFieldOf("under_ice", false).forGetter(Strain::underIce),
            Claw.CODEC.optionalFieldOf("claw", Claw.USUAL).forGetter(Strain::claw)
    ).apply(i, Strain::new));

    public static final CodecJsonLoader<Strain> ALL = new CodecJsonLoader<>("apoc_mobs/strain", CODEC) {};

    public static void register() {
        NeoForge.EVENT_BUS.addListener((AddReloadListenerEvent event) -> event.addListener(ALL));
    }

    /** What one of {@code type} is that spawns in {@code biome}: the id of a strain, or null for the common one. */
    public static @Nullable ResourceLocation draw(EntityType<?> type, Holder<Biome> biome, RandomSource random) {
        ResourceLocation id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
        List<ResourceLocation> here = new ArrayList<>();
        for (Map.Entry<ResourceLocation, Strain> e : ALL.entries().entrySet()) {
            Strain strain = e.getValue();
            if (strain.entities().contains(id) && biome.is(strain.biomes()) && random.nextFloat() < strain.chance()) here.add(e.getKey());
        }
        return here.isEmpty() ? null : here.get(random.nextInt(here.size()));
    }
}

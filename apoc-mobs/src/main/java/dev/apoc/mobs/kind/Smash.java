package dev.apoc.mobs.kind;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.ByEntity;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.damagesource.DamageType;

/**
 * Who has a right arm to smash with: {@code data/<namespace>/apoc_mobs/smash/<name>.json}. It raises it for {@code windUp}
 * and brings it down on whoever is still before it. With the same arm it takes down walls
 * ({@link dev.apoc.mobs.ai.Breaking}); without the arm it does neither.
 *
 * @param entities the entity types it is for
 * @param reach    how far off it strikes, in blocks
 * @param angle    how far to either side, in degrees
 * @param windUp   how long the arm goes up, in ticks
 * @param cooldown how long from one blow to the next, in ticks
 * @param damage   what it does
 */
public record Smash(List<ResourceLocation> entities, float reach, float angle, int windUp, int cooldown, float damage) {
    /** Blunt ({@code #apoc:blunt}): it breaks bones. */
    public static final ResourceKey<DamageType> DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE, ApocMobs.id("smash"));

    public static final Codec<Smash> CODEC = RecordCodecBuilder.create(i -> i.group(
            ResourceLocation.CODEC.listOf().fieldOf("entities").forGetter(Smash::entities),
            Codec.floatRange(0.5F, 16).fieldOf("reach").forGetter(Smash::reach),
            Codec.floatRange(1, 180).fieldOf("angle").forGetter(Smash::angle),
            ExtraCodecs.POSITIVE_INT.fieldOf("wind_up").forGetter(Smash::windUp),
            ExtraCodecs.POSITIVE_INT.fieldOf("cooldown").forGetter(Smash::cooldown),
            Codec.floatRange(0, 1000).fieldOf("damage").forGetter(Smash::damage)
    ).apply(i, Smash::new));

    public static final ByEntity<Smash> ALL = new ByEntity<>("apoc_mobs/smash", CODEC, Smash::entities);
}

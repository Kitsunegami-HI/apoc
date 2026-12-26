package dev.apoc.mobs.kind;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.mobs.ByEntity;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ExtraCodecs;

/**
 * Who breathes fire, and how: {@code data/<namespace>/apoc_mobs/breath/<name>.json}. It stops, its chest brightens for
 * {@code windUp}, then it breathes for {@code ticks}, turning after its target no faster than {@code turn}.
 *
 * @param entities  the entity types it is for
 * @param range     how far it reaches, and from how near it begins, in blocks
 * @param angle     how far to either side it reaches, in degrees
 * @param windUp    how long its chest brightens, in ticks
 * @param ticks     how long it breathes
 * @param cooldown  how long from the end of one to the next, in ticks
 * @param turn      how fast it turns meanwhile, in degrees a tick
 * @param perSecond the damage it does in a second
 * @param puddle    what it leaves on the ground, halfway and at the end of its reach
 */
public record Breath(List<ResourceLocation> entities, float range, float angle, int windUp, int ticks, int cooldown, float turn, float perSecond, Puddle.Spec puddle) {
    public static final Codec<Breath> CODEC = RecordCodecBuilder.create(i -> i.group(
            ResourceLocation.CODEC.listOf().fieldOf("entities").forGetter(Breath::entities),
            Codec.floatRange(1, 16).fieldOf("range").forGetter(Breath::range),
            Codec.floatRange(1, 90).fieldOf("angle").forGetter(Breath::angle),
            ExtraCodecs.POSITIVE_INT.fieldOf("wind_up").forGetter(Breath::windUp),
            ExtraCodecs.POSITIVE_INT.fieldOf("ticks").forGetter(Breath::ticks),
            ExtraCodecs.POSITIVE_INT.fieldOf("cooldown").forGetter(Breath::cooldown),
            Codec.floatRange(0, 180).fieldOf("turn").forGetter(Breath::turn),
            Codec.floatRange(0, 1000).fieldOf("damage_per_second").forGetter(Breath::perSecond),
            Puddle.Spec.CODEC.fieldOf("puddle").forGetter(Breath::puddle)
    ).apply(i, Breath::new));

    public static final ByEntity<Breath> ALL = new ByEntity<>("apoc_mobs/breath", CODEC, Breath::entities);
}

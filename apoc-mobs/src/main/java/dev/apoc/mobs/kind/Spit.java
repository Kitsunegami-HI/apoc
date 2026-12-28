package dev.apoc.mobs.kind;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.mobs.ByEntity;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ExtraCodecs;

/**
 * Who spits, from how far, and what it leaves: {@code data/<namespace>/apoc_mobs/spit/<name>.json}. It stops, its throat
 * swells for {@code windUp}, and a {@link Gob} goes over in an arc to where its target stood then.
 *
 * @param entities the entity types it is for
 * @param min      from no nearer than this, in blocks: there it bites
 * @param max      from no further than this
 * @param windUp   how long its throat swells, in ticks
 * @param cooldown how long from one to the next, in ticks
 * @param damage   what the gob does to whom it hits
 * @param puddle   what it leaves where it lands
 */
public record Spit(List<ResourceLocation> entities, float min, float max, int windUp, int cooldown, float damage, Puddle.Spec puddle) {
    public static final Codec<Spit> CODEC = RecordCodecBuilder.create(i -> i.group(
            ResourceLocation.CODEC.listOf().fieldOf("entities").forGetter(Spit::entities),
            Codec.floatRange(0, 64).fieldOf("min").forGetter(Spit::min),
            Codec.floatRange(1, 64).fieldOf("max").forGetter(Spit::max),
            ExtraCodecs.POSITIVE_INT.fieldOf("wind_up").forGetter(Spit::windUp),
            ExtraCodecs.POSITIVE_INT.fieldOf("cooldown").forGetter(Spit::cooldown),
            Codec.floatRange(0, 1000).fieldOf("damage").forGetter(Spit::damage),
            Puddle.Spec.CODEC.fieldOf("puddle").forGetter(Spit::puddle)
    ).apply(i, Spit::new));

    public static final ByEntity<Spit> ALL = new ByEntity<>("apoc_mobs/spit", CODEC, Spit::entities);
}

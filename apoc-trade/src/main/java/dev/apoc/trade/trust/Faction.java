package dev.apoc.trade.trust;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.data.CodecJsonLoader;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;

/**
 * A faction whose merchants come to trust the players who trade with them:
 * {@code data/<namespace>/apoc_trade/faction/<path>.json}.
 *
 * <pre>{@code
 * {"name": "Supply Farm", "trust": [500, 2000, 6000]}
 * }</pre>
 *
 * {@code trust} is how much money a player must have traded with it, in all, for level 2, level 3 and so on; everyone
 * starts at level 1.
 */
public record Faction(Component name, List<Long> trust) {
    public static final Codec<Faction> CODEC = RecordCodecBuilder.create(i -> i.group(
            ComponentSerialization.CODEC.fieldOf("name").forGetter(Faction::name),
            Codec.LONG.listOf().fieldOf("trust").forGetter(Faction::trust)
    ).apply(i, Faction::new));

    public static final CodecJsonLoader<Faction> LOADER = new CodecJsonLoader<>("apoc_trade/faction", CODEC) {};

    /** The trust level of a player who traded {@code traded} with it. */
    public int level(long traded) {
        int level = 1;
        for (long needed : trust) if (traded >= needed) level++;
        return level;
    }
}

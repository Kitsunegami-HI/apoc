package dev.apoc.trade.trust;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.data.CodecJsonLoader;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.ResourceLocation;

/**
 * A faction whose merchants come to trust the players who trade with them:
 * {@code data/<namespace>/apoc_trade/faction/<path>.json}.
 *
 * <pre>{@code
 * {"name": "Supply Farm", "trust": [250, 1000, 3000]}
 * }</pre>
 *
 * {@code trust} is how much money a player must have traded with it, in all, for level 2, level 3 and so on; everyone
 * starts at level 1. A level some {@link dev.apoc.trade.commission.Commission} promotes to takes doing that as well.
 * With {@code "spending_only": true}, only the money players pay its merchants counts, not what they are paid for what
 * they sell there (千两's, whose four tiers stand for her favour until there is an affection system).
 */
public record Faction(Component name, List<Long> trust, boolean spendingOnly) {
    public static final Codec<Faction> CODEC = RecordCodecBuilder.create(i -> i.group(
            ComponentSerialization.CODEC.fieldOf("name").forGetter(Faction::name),
            Codec.LONG.listOf().fieldOf("trust").forGetter(Faction::trust),
            Codec.BOOL.optionalFieldOf("spending_only", false).forGetter(Faction::spendingOnly)
    ).apply(i, Faction::new));

    public static final CodecJsonLoader<Faction> LOADER = new CodecJsonLoader<>("apoc_trade/faction", CODEC) {};

    public Faction(Component name, List<Long> trust) {
        this(name, trust, false);
    }

    /**
     * How much trust {@code faction} gives for a trade that moved {@code balanceChange} of the player's money (less than 0:
     * the player paid): all of it either way, or for a faction that trusts what is spent alone, only what was paid.
     */
    public static long earnedBy(ResourceLocation faction, long balanceChange) {
        boolean spendingOnly = LOADER.get(faction).map(Faction::spendingOnly).orElse(false);
        if (spendingOnly) return Math.max(0, -balanceChange);
        return Math.abs(balanceChange);
    }
}

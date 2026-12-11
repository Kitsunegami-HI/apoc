package dev.apoc.guns.round;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Map;
import net.minecraft.Util;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.ResourceLocation;

/**
 * A special round: what a kind of ammunition does that the ordinary round of its calibre does not. In
 * {@code data/<namespace>/apoc_guns/round/<name>.json}.
 *
 * @param color       of its name
 * @param ammo        the ammunition it is made in; empty for any
 * @param changes     to the gun's values, by TaCZ's names for them ({@code damage}, {@code armor_ignore}…)
 * @param perAmmo     the same, for one ammunition, over {@code changes}
 * @param strikesCore whether it strikes the infected's core wherever it hits them
 */
public record RoundType(TextColor color, List<ResourceLocation> ammo, Map<String, Change> changes,
                        Map<ResourceLocation, Map<String, Change>> perAmmo, boolean strikesCore) {
    private static final Codec<Map<String, Change>> CHANGES = Codec.unboundedMap(Codec.STRING, Change.CODEC);
    public static final Codec<RoundType> CODEC = RecordCodecBuilder.create(i -> i.group(
            TextColor.CODEC.optionalFieldOf("color", TextColor.fromRgb(0xFFFFFF)).forGetter(RoundType::color),
            ResourceLocation.CODEC.listOf().optionalFieldOf("ammo", List.of()).forGetter(RoundType::ammo),
            CHANGES.optionalFieldOf("changes", Map.of()).forGetter(RoundType::changes),
            Codec.unboundedMap(ResourceLocation.CODEC, CHANGES).optionalFieldOf("changes_for", Map.of()).forGetter(RoundType::perAmmo),
            Codec.BOOL.optionalFieldOf("strikes_core", false).forGetter(RoundType::strikesCore)
    ).apply(i, RoundType::new));

    public boolean madeIn(ResourceLocation ammunition) {
        return ammo.isEmpty() || ammo.contains(ammunition);
    }

    /** What it makes of {@code value}, the gun's {@code what}, when it is of {@code ammunition}. */
    public <T> T change(String what, ResourceLocation ammunition, T value) {
        Change change = perAmmo.getOrDefault(ammunition, Map.of()).getOrDefault(what, changes.get(what));
        return change == null ? value : change.of(value);
    }

    /** A round's name, uncoloured: one that is no longer in the data has one still. */
    public static MutableComponent name(ResourceLocation round) {
        return Component.translatable(Util.makeDescriptionId("round", round));
    }
}

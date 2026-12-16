package dev.apoc.guns.calibre;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;

/**
 * One calibre: the ammunition its guns take, whichever gun pack they are of, and the other ammunition that is the same
 * thing under another pack's name, which becomes it. In {@code data/<namespace>/apoc_guns/calibre/<name>.json}:
 * {@code {"ammo": "tacz:556x45", "same": ["eft:556x45_warmage", "eft:556x45_m995"], "rounds": {"eft:556x45_m995":
 * "apoc_guns:armor_piercing"}}}.
 *
 * @param ammo   the calibre's ammunition, by TaCZ's id: every gun of the calibre takes it
 * @param same   other ammunition of the calibre: no gun takes it, TaCZ does not list it, and what there is of it becomes {@code ammo}
 * @param rounds of {@code same}, what becomes a special round of {@code ammo}, not an ordinary one: a pack's armour-piercing load, say
 */
public record Calibre(ResourceLocation ammo, List<ResourceLocation> same, Map<ResourceLocation, ResourceLocation> rounds) {
    public static final Codec<Calibre> CODEC = RecordCodecBuilder.<Calibre>create(i -> i.group(
            ResourceLocation.CODEC.fieldOf("ammo").forGetter(Calibre::ammo),
            ResourceLocation.CODEC.listOf().fieldOf("same").forGetter(Calibre::same),
            Codec.unboundedMap(ResourceLocation.CODEC, ResourceLocation.CODEC).optionalFieldOf("rounds", Map.of()).forGetter(Calibre::rounds)
    ).apply(i, Calibre::new)).validate(calibre -> calibre.same.containsAll(calibre.rounds.keySet()) ? DataResult.success(calibre)
            : DataResult.error(() -> "rounds says what becomes of ammunition that is not in same: " + calibre.rounds.keySet().stream().filter(ammo -> !calibre.same.contains(ammo)).toList()));
}

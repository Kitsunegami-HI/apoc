package dev.apoc.mobs.horde;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.data.CodecJsonLoader;
import dev.apoc.mobs.ApocMobs;
import java.util.List;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.RandomSource;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

/**
 * What a horde is made of: {@code data/<namespace>/apoc_mobs/horde/<name>.json}, named by the request's {@code profile};
 * {@link #USUAL} without one.
 *
 * @param entries what comes
 * @param elites  what an elite of it is
 * @param others  how much of a horde may be other mods' or vanilla's, 0–1 (design doc: at most 0.15)
 */
public record HordeMix(List<Entry> entries, List<Entry> elites, float others) {
    public static final ResourceLocation USUAL = ApocMobs.id("usual");

    /**
     * @param entity the entity type; one that is not installed is left out
     * @param weight how often, against the others
     * @param from   the least threat level it comes at
     * @param most   at most this many in one horde; 0 for any number
     */
    public record Entry(ResourceLocation entity, int weight, float from, int most) {
        static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("entity").forGetter(Entry::entity),
                ExtraCodecs.POSITIVE_INT.fieldOf("weight").forGetter(Entry::weight),
                Codec.floatRange(0, 100).optionalFieldOf("from", 0F).forGetter(Entry::from),
                ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("most", 0).forGetter(Entry::most)
        ).apply(i, Entry::new));

        boolean ours() {
            return entity.getNamespace().equals(ApocMobs.MODID);
        }
    }

    public static final Codec<HordeMix> CODEC = RecordCodecBuilder.create(i -> i.group(
            Entry.CODEC.listOf().fieldOf("entries").forGetter(HordeMix::entries),
            Entry.CODEC.listOf().optionalFieldOf("elites", List.of()).forGetter(HordeMix::elites),
            Codec.floatRange(0, 1).optionalFieldOf("others", 0.15F).forGetter(HordeMix::others)
    ).apply(i, HordeMix::new));

    public static final CodecJsonLoader<HordeMix> ALL = new CodecJsonLoader<>("apoc_mobs/horde", CODEC) {};

    public static void register() {
        NeoForge.EVENT_BUS.addListener((AddReloadListenerEvent event) -> event.addListener(ALL));
    }

    /**
     * The next to come, or null if nothing of this may.
     *
     * @param elite     whether it is to be an elite
     * @param threat    the threat level there
     * @param size      how many the whole horde is
     * @param came      how many of a type have come already
     * @param installed which types there are
     */
    @Nullable ResourceLocation draw(boolean elite, float threat, int size, ToIntFunction<ResourceLocation> came, Predicate<ResourceLocation> installed, RandomSource random) {
        List<Entry> all = elite ? elites : entries;
        int strangers = all.stream().filter(e -> !e.ours()).mapToInt(e -> came.applyAsInt(e.entity())).sum();
        List<Entry> may = all.stream().filter(e -> threat >= e.from() && (e.most() == 0 || came.applyAsInt(e.entity()) < e.most())
                && (e.ours() || strangers < (int) (size * others)) && installed.test(e.entity())).toList();
        int total = may.stream().mapToInt(Entry::weight).sum();
        if (total == 0) return null;
        int roll = random.nextInt(total);
        for (Entry e : may) if ((roll -= e.weight()) < 0) return e.entity();
        throw new IllegalStateException();
    }

    /** How many elites a horde of {@code size} brings: one in twenty, two at most, each by the group's difficulty (0–100; all from 40). */
    static int elites(int size, double difficulty, RandomSource random) {
        int n = 0;
        for (int i = 0; i < Math.min(2, size / 20); i++) if (random.nextDouble() < Math.min(1, difficulty / 40)) n++;
        return n;
    }
}

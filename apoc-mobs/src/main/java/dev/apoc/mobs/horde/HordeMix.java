package dev.apoc.mobs.horde;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.data.CodecJsonLoader;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.kind.Waters;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;
import java.util.stream.Stream;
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
 * @param entries what comes over land
 * @param water   what comes out of the water, for whoever is on it or beside it; without any, all come over land
 * @param elites  what an elite of it is; of those out of the water none is
 * @param air     what flies beside it, outside the count on the ground
 * @param others  how much of a horde may be other mods' or vanilla's, 0–1 (design doc: at most 0.15)
 * @param leader  one extra mob walking ahead of the horde
 * @param grows   whether more come the further out it is ({@link dev.apoc.mobs.MobsConfig#hordeSize}); if not, as many as were asked for
 */
public record HordeMix(List<Entry> entries, List<Entry> water, List<Entry> elites, List<Entry> air, float others,
        Optional<ResourceLocation> leader, boolean grows) {
    public static final ResourceLocation USUAL = ApocMobs.id("usual");
    private static final int LOT = 40;

    public HordeMix(List<Entry> entries, List<Entry> water, List<Entry> elites, float others) {
        this(entries, water, elites, List.of(), others, Optional.empty(), true);
    }

    /** One that comes over land alone. */
    public HordeMix(List<Entry> entries, List<Entry> elites, float others) {
        this(entries, List.of(), elites, others);
    }

    /**
     * @param entity the entity type; one that is not installed is left out
     * @param weight how often, against the others
     * @param from   the least threat level it comes at
     * @param most   at most this many in one horde, and as many again for each {@link #LOT} of it beyond the first; 0 for any number
     * @param waters in what water it comes, if it comes out of that
     */
    public record Entry(ResourceLocation entity, int weight, float from, int most, Waters waters) {
        static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("entity").forGetter(Entry::entity),
                ExtraCodecs.POSITIVE_INT.fieldOf("weight").forGetter(Entry::weight),
                Codec.floatRange(0, 100).optionalFieldOf("from", 0F).forGetter(Entry::from),
                ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("most", 0).forGetter(Entry::most),
                Waters.CODEC.optionalFieldOf("waters", Waters.ANY).forGetter(Entry::waters)
        ).apply(i, Entry::new));

        public Entry(ResourceLocation entity, int weight, float from, int most) {
            this(entity, weight, from, most, Waters.ANY);
        }

        boolean ours() {
            return entity.getNamespace().equals(ApocMobs.MODID);
        }
    }

    public static final Codec<HordeMix> CODEC = RecordCodecBuilder.create(i -> i.group(
            Entry.CODEC.listOf().fieldOf("entries").forGetter(HordeMix::entries),
            Entry.CODEC.listOf().optionalFieldOf("water", List.of()).forGetter(HordeMix::water),
            Entry.CODEC.listOf().optionalFieldOf("elites", List.of()).forGetter(HordeMix::elites),
            Entry.CODEC.listOf().optionalFieldOf("air", List.of()).forGetter(HordeMix::air),
            Codec.floatRange(0, 1).optionalFieldOf("others", 0.15F).forGetter(HordeMix::others),
            ResourceLocation.CODEC.optionalFieldOf("leader").forGetter(HordeMix::leader),
            Codec.BOOL.optionalFieldOf("grows", true).forGetter(HordeMix::grows)
    ).apply(i, HordeMix::new));

    public static final CodecJsonLoader<HordeMix> ALL = new CodecJsonLoader<>("apoc_mobs/horde", CODEC) {};

    public static void register() {
        NeoForge.EVENT_BUS.addListener((AddReloadListenerEvent event) -> event.addListener(ALL));
    }

    /**
     * The next to come over land, or null if nothing of this may.
     *
     * @param elite     whether it is to be an elite
     * @param threat    the threat level there
     * @param size      how many the whole horde is
     * @param came      how many of a type have come already
     * @param installed which types there are
     */
    public @Nullable ResourceLocation draw(boolean elite, float threat, int size, ToIntFunction<ResourceLocation> came, Predicate<ResourceLocation> installed, RandomSource random) {
        return draw(may(elite ? elites : entries, threat, size, came, installed), random);
    }

    @Nullable ResourceLocation drawAir(float threat, int size, ToIntFunction<ResourceLocation> came, Predicate<ResourceLocation> installed, RandomSource random) {
        int lots = Math.max(1, size / LOT);
        return draw(air.stream().filter(e -> threat >= e.from() && (e.most() == 0 || came.applyAsInt(e.entity()) < e.most() * lots)
                && installed.test(e.entity())).toList(), random);
    }

    /** The next to come out of the water, of those that {@code fits} where it would; null if none may. */
    @Nullable ResourceLocation drawFromWater(float threat, int size, ToIntFunction<ResourceLocation> came, Predicate<ResourceLocation> installed, Predicate<Entry> fits, RandomSource random) {
        return draw(may(water, threat, size, came, installed).stream().filter(fits).toList(), random);
    }

    /** Whether any may come out of the water, wherever that is. */
    boolean hasForWater(float threat, int size, ToIntFunction<ResourceLocation> came, Predicate<ResourceLocation> installed) {
        return !may(water, threat, size, came, installed).isEmpty();
    }

    private List<Entry> may(List<Entry> all, float threat, int size, ToIntFunction<ResourceLocation> came, Predicate<ResourceLocation> installed) {
        // Of the whole horde, whichever way they came.
        int strangers = Stream.of(entries, water, elites).flatMap(List::stream).filter(e -> !e.ours()).map(Entry::entity).distinct().mapToInt(came).sum();
        int lots = Math.max(1, size / LOT);
        return all.stream().filter(e -> threat >= e.from() && (e.most() == 0 || came.applyAsInt(e.entity()) < e.most() * lots)
                && (e.ours() || strangers < (int) (size * others)) && installed.test(e.entity())).toList();
    }

    private static @Nullable ResourceLocation draw(List<Entry> may, RandomSource random) {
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

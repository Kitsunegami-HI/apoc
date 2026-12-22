package dev.apoc.raid.nest;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.data.CodecJsonLoader;
import dev.apoc.raid.ApocRaid;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

/**
 * A kind of nest, from {@code data/<namespace>/apoc_raid/nest/<path>.json}; everything in it may be left out.
 *
 * @param health  how much its core takes
 * @param size    how wide its core is, in blocks
 * @param reach   how far its veins grow from the core, in blocks, each way; half as far up and down
 * @param veins   how many blocks of them at most
 * @param thick   how far from the core they lie thick
 * @param strands how many run out beyond that of themselves, besides those to doors
 * @param doors   how many of the doors in its reach it jams, 0–1, the nearer the likelier
 * @param loot    what the biological samples its core leaves are worth together
 * @param wave    how many monsters one of its waves is, at least and at most
 * @param miasma  what its end does to its region's miasma
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public record NestKind(double health, float size, int reach, int veins, float thick, int strands, double doors, double loot, Wave wave, float miasma) {
    /** From so many to so many. */
    public record Wave(int least, int most) {
        static final Codec<Wave> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.intRange(0, 32).fieldOf("least").forGetter(Wave::least),
                Codec.intRange(0, 32).fieldOf("most").forGetter(Wave::most)
        ).apply(i, Wave::new));

        int draw(RandomSource random) {
            return Mth.randomBetweenInclusive(random, Math.min(least, most), Math.max(least, most));
        }
    }

    public static final NestKind DEFAULT = new NestKind(150, 2, 32, 1300, 10, 20, 0.6, 300, new Wave(4, 6), -15);

    public static final Codec<NestKind> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.doubleRange(1, 1024).optionalFieldOf("health", DEFAULT.health).forGetter(NestKind::health),
            Codec.floatRange(0.5f, 4).optionalFieldOf("size", DEFAULT.size).forGetter(NestKind::size),
            Codec.intRange(4, 48).optionalFieldOf("reach", DEFAULT.reach).forGetter(NestKind::reach),
            Codec.intRange(0, 4000).optionalFieldOf("veins", DEFAULT.veins).forGetter(NestKind::veins),
            Codec.floatRange(0, 32).optionalFieldOf("thick", DEFAULT.thick).forGetter(NestKind::thick),
            Codec.intRange(0, 64).optionalFieldOf("strands", DEFAULT.strands).forGetter(NestKind::strands),
            Codec.doubleRange(0, 1).optionalFieldOf("doors", DEFAULT.doors).forGetter(NestKind::doors),
            Codec.doubleRange(0, 1_000_000).optionalFieldOf("loot", DEFAULT.loot).forGetter(NestKind::loot),
            Wave.CODEC.optionalFieldOf("wave", DEFAULT.wave).forGetter(NestKind::wave),
            Codec.floatRange(-100, 100).optionalFieldOf("miasma", DEFAULT.miasma).forGetter(NestKind::miasma)
    ).apply(i, NestKind::new));

    public static final CodecJsonLoader<NestKind> LOADER = new CodecJsonLoader<>("apoc_raid/nest", CODEC) {};

    @SubscribeEvent
    static void addLoader(AddReloadListenerEvent event) {
        event.addListener(LOADER);
    }

    Growth.Shape shape() {
        return new Growth.Shape(veins, thick, strands, doors);
    }
}

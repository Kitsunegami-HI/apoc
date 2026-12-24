package dev.apoc.facility.broadcast;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.facility.ApocFacility;
import dev.apoc.lib.data.CodecJsonLoader;
import java.util.List;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ExtraCodecs;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

/**
 * One sort of thing that comes out of a town's loudspeakers. The files of {@code data/<namespace>/apoc_facility/broadcast/};
 * /reload reads them again. Their takes are written by {@code tools/audio}, which knows how long each is; the rest by hand.
 *
 * @param daily  the time of day at which every town has it, each day; absent: at no time of its own
 * @param weight how often it is this one of those that come unasked; 0: never
 * @param takes  one of these each time, any as likely
 */
@EventBusSubscriber(modid = ApocFacility.MODID)
public record Broadcast(Optional<Integer> daily, int weight, List<Take> takes) {
    /**
     * @param sound the sound event as it is under a pole; the same with {@code _far} behind it is what is heard some streets off
     * @param ticks how long it runs
     */
    public record Take(ResourceLocation sound, int ticks) {
        static final Codec<Take> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("sound").forGetter(Take::sound),
                ExtraCodecs.POSITIVE_INT.fieldOf("ticks").forGetter(Take::ticks)
        ).apply(i, Take::new));
    }

    public static final Codec<Broadcast> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.intRange(0, Airtimes.DAY - 1).optionalFieldOf("daily").forGetter(Broadcast::daily),
            ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("weight", 0).forGetter(Broadcast::weight),
            ExtraCodecs.nonEmptyList(Take.CODEC.listOf()).fieldOf("takes").forGetter(Broadcast::takes)
    ).apply(i, Broadcast::new));
    public static final CodecJsonLoader<Broadcast> LOADER = new CodecJsonLoader<>("apoc_facility/broadcast", CODEC) {};

    @SubscribeEvent
    static void addLoader(AddReloadListenerEvent event) {
        event.addListener(LOADER);
    }
}

package dev.apoc.instance.line;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.instance.ApocInstance;
import dev.apoc.instance.Instance;
import dev.apoc.lib.data.CodecJsonLoader;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

/**
 * A station of the dream the last tram goes to: {@code data/<namespace>/apoc_instance/station/<name>.json}.
 *
 * @param instance the instance it is: its building, where it stands
 * @param weight   how often it is drawn beside others
 * @param from     the first stage it may be
 * @param to       the last
 * @param on       the track that leads on, whose tram comes in with them
 * @param back     the one that leads home
 * @param seconds  how long they have to hold out there at the first stage
 * @param hour     what o'clock it always is there, in the day's ticks: the sky, and what light it gives
 * @param air      its air: an atmosphere of apoc-fx
 */
public record Station(ResourceLocation instance, int weight, int from, int to, Rails on, Rails back, int seconds, int hour, Optional<ResourceLocation> air) {
    /**
     * @param at     the marker in the air over the rails, where the middle of the tram comes to stand; it faces the way that goes
     * @param left   whether the platform is to the left of that
     * @param before how many blocks of track lie before it, and {@code after} after
     */
    public record Rails(String at, boolean left, int before, int after) {
        static final Codec<Rails> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("at").forGetter(Rails::at),
                Codec.STRING.xmap("left"::equals, left -> left ? "left" : "right").fieldOf("platform").forGetter(Rails::left),
                Codec.intRange(16, 256).fieldOf("before").forGetter(Rails::before),
                Codec.intRange(16, 256).fieldOf("after").forGetter(Rails::after)).apply(i, Rails::new));
    }

    static final Codec<Station> CODEC = RecordCodecBuilder.create(i -> i.group(
            ResourceLocation.CODEC.fieldOf("instance").forGetter(Station::instance),
            Codec.intRange(1, 1000).optionalFieldOf("weight", 10).forGetter(Station::weight),
            Codec.intRange(1, 1000).optionalFieldOf("from_stage", 1).forGetter(Station::from),
            Codec.intRange(1, 1000).optionalFieldOf("to_stage", 1000).forGetter(Station::to),
            Rails.CODEC.fieldOf("on").forGetter(Station::on),
            Rails.CODEC.fieldOf("back").forGetter(Station::back),
            Codec.intRange(5, 1200).optionalFieldOf("seconds", 60).forGetter(Station::seconds),
            Codec.intRange(0, 23999).optionalFieldOf("hour", 18000).forGetter(Station::hour),
            ResourceLocation.CODEC.optionalFieldOf("air").forGetter(Station::air)).apply(i, Station::new));

    /** Those there are, read again with {@code /reload}. */
    @EventBusSubscriber(modid = ApocInstance.MODID)
    public static final class All extends CodecJsonLoader<Station> {
        private static volatile Map<ResourceLocation, Station> stations = Map.of();

        private All() {
            super("apoc_instance/station", CODEC);
        }

        @SubscribeEvent
        static void onReload(AddReloadListenerEvent event) {
            event.addListener(new All());
        }

        @Override
        protected void onLoaded(Map<ResourceLocation, Station> entries) {
            stations = new TreeMap<>(entries);
        }

        public static Optional<Station> of(ResourceLocation id) {
            return Optional.ofNullable(stations.get(id));
        }

        /** That of an instance, be it on somebody's way or put up by command. */
        public static Optional<Station> at(Instance instance) {
            return instance.stage() != null ? instance.stage().station() : stations.values().stream().filter(station -> station.instance().equals(instance.kindId())).findFirst();
        }

        /** One for {@code stage}, none of {@code seen} if there is another. */
        static Optional<ResourceLocation> draw(int stage, List<ResourceLocation> seen, RandomSource random) {
            List<ResourceLocation> fit = stations.entrySet().stream().filter(e -> stage >= e.getValue().from() && stage <= e.getValue().to()).map(Map.Entry::getKey).toList();
            List<ResourceLocation> fresh = fit.stream().filter(id -> !seen.contains(id)).toList();
            if (!fresh.isEmpty()) fit = fresh;
            int all = fit.stream().mapToInt(id -> stations.get(id).weight()).sum();
            if (all == 0) return Optional.empty();
            int at = random.nextInt(all);
            for (ResourceLocation id : fit) if ((at -= stations.get(id).weight()) < 0) return Optional.of(id);
            return Optional.empty();
        }
    }
}

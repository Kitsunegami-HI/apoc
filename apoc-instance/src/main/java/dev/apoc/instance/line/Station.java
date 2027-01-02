package dev.apoc.instance.line;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.instance.ApocInstance;
import dev.apoc.instance.Instance;
import dev.apoc.lib.data.CodecJsonLoader;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

/**
 * A station of the dream the last tram goes to: {@code data/<namespace>/apoc_instance/station/<name>.json}.
 *
 * @param instance the instance it is: its building, where it stands
 * @param weight   how often it is drawn beside others; 0 for one that is only if there is no other
 * @param from     the first stage it may be
 * @param to       the last
 * @param on       the track that leads on, whose tram comes in with them
 * @param back     the one that leads home
 * @param fight    what has to be done there before the trams come
 * @param seconds  how long they have to hold out at the first stage, where it is that
 * @param boxes    where its power is put on again, where it is that: markers, each at or beside a block of {@link Lights#BOXES}
 * @param lost     what stands on the platform once that is done, which was not there before
 * @param hour     what o'clock it always is there, in the day's ticks: the sky, and what light it gives
 * @param air      its air: an atmosphere of apoc-fx
 */
public record Station(ResourceLocation instance, int weight, int from, int to, Rails on, Rails back, Fight.Kind fight, int seconds, List<String> boxes,
                      Optional<Lost> lost, int hour, Optional<ResourceLocation> air) {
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

    /**
     * Something to search that somebody has left behind.
     *
     * @param at    the marker where it stands, and the way it faces
     * @param block what it is, one that faces and that apoc-raid has searched; where there is no such block nothing is left
     * @param nbt   what its block entity says besides what it is worth
     * @param base  what its contents are worth at the first stage, as {@code apoc_raid:loot} has it
     * @param more  and by how much more at each after it
     */
    public record Lost(String at, BlockState block, CompoundTag nbt, int base, int more) {
        /** The most apoc-raid takes. */
        private static final int MOST = 50;
        static final Codec<Lost> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("at").forGetter(Lost::at),
                BlockState.CODEC.fieldOf("block").forGetter(Lost::block),
                CompoundTag.CODEC.optionalFieldOf("nbt", new CompoundTag()).forGetter(Lost::nbt),
                Codec.intRange(10, MOST).fieldOf("base").forGetter(Lost::base),
                Codec.intRange(0, MOST).optionalFieldOf("more", 0).forGetter(Lost::more)).apply(i, Lost::new));

        int worth(int stage) {
            return Math.min(MOST, base + more * (stage - 1));
        }
    }

    static final Codec<Station> CODEC = RecordCodecBuilder.create(i -> i.group(
            ResourceLocation.CODEC.fieldOf("instance").forGetter(Station::instance),
            Codec.intRange(0, 1000).optionalFieldOf("weight", 10).forGetter(Station::weight),
            Codec.intRange(1, 1000).optionalFieldOf("from_stage", 1).forGetter(Station::from),
            Codec.intRange(1, 1000).optionalFieldOf("to_stage", 1000).forGetter(Station::to),
            Rails.CODEC.fieldOf("on").forGetter(Station::on),
            Rails.CODEC.fieldOf("back").forGetter(Station::back),
            Fight.Kind.CODEC.optionalFieldOf("fight", Fight.Kind.HOLD).forGetter(Station::fight),
            Codec.intRange(5, 1200).optionalFieldOf("seconds", 60).forGetter(Station::seconds),
            Codec.STRING.listOf().optionalFieldOf("boxes", List.of()).forGetter(Station::boxes),
            Lost.CODEC.lenientOptionalFieldOf("lost").forGetter(Station::lost),
            Codec.intRange(0, 23999).optionalFieldOf("hour", 18000).forGetter(Station::hour),
            ResourceLocation.CODEC.optionalFieldOf("air").forGetter(Station::air)).apply(i, Station::new));

    /** Those there are, read again with {@code /reload}. */
    @EventBusSubscriber(modid = ApocInstance.MODID)
    public static final class All extends CodecJsonLoader<Station> {
        private static volatile Map<ResourceLocation, Station> stations = Map.of();
        private static volatile @Nullable ResourceLocation next;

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

        public static Set<ResourceLocation> ids() {
            return stations.keySet();
        }

        /** The next tram to go on goes to this one, whatever would be drawn: for whoever wants to see it. */
        public static void next(@Nullable ResourceLocation id) {
            next = id;
        }

        /** One for {@code stage}, none of {@code seen} if there is another. */
        static Optional<ResourceLocation> draw(int stage, List<ResourceLocation> seen, RandomSource random) {
            ResourceLocation wanted = next;
            next = null;
            if (wanted != null && stations.containsKey(wanted)) return Optional.of(wanted);
            List<ResourceLocation> there = stations.entrySet().stream().filter(e -> stage >= e.getValue().from() && stage <= e.getValue().to()).map(Map.Entry::getKey).toList();
            List<ResourceLocation> fit = there.stream().filter(id -> stations.get(id).weight() > 0).toList();
            if (fit.isEmpty()) return there.stream().findFirst();
            List<ResourceLocation> fresh = fit.stream().filter(id -> !seen.contains(id)).toList();
            if (!fresh.isEmpty()) fit = fresh;
            int at = random.nextInt(fit.stream().mapToInt(id -> stations.get(id).weight()).sum());
            for (ResourceLocation id : fit) if ((at -= stations.get(id).weight()) < 0) return Optional.of(id);
            return Optional.empty();
        }
    }
}

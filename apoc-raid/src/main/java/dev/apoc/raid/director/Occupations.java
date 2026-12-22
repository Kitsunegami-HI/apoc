package dev.apoc.raid.director;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.data.CodecJsonLoader;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.lib.service.MovingStructures;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.raid.ApocRaid;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

/**
 * Who holds a building this time: {@code data/<namespace>/apoc_raid/occupation/<path>.json} names the sides that may, each
 * with a weight ({@code {"sides": {"infected": 1, "bandits": 1}}}). One of them holds it for each epoch of its region (a
 * surge ends, or the region lies empty a while: as the map is made new), drawn by weight from the building and the epoch
 * alone, so every spawn marker of the building ({@link SpawnMarkerBlockEntity#occupation}) draws the same, nothing is kept,
 * and the next epoch may be another's. A marker brings its monsters only while its side holds the building.
 *
 * <p>The building is the structure the marker is a piece of, by where that started; a marker in none (put by hand) goes by
 * its region, as do all the others there of the same occupation.
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public final class Occupations {
    /** The sides that may hold a building, by name, and how likely each is to: weight out of all of theirs. */
    public record Occupation(Map<String, Integer> sides) {
        static final Codec<Occupation> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.unboundedMap(Codec.STRING, ExtraCodecs.NON_NEGATIVE_INT).fieldOf("sides").forGetter(Occupation::sides)
        ).apply(i, Occupation::new));
    }

    public static final CodecJsonLoader<Occupation> LOADER = new CodecJsonLoader<>("apoc_raid/occupation", Occupation.CODEC) {};

    private Occupations() {}

    @SubscribeEvent
    static void addLoader(AddReloadListenerEvent event) {
        event.addListener(LOADER);
    }

    /** The side that holds the building {@code at} is in under {@code occupation}, this epoch; empty if there is no such occupation, or no side may. */
    public static Optional<String> holder(ServerLevel level, ResourceLocation occupation, BlockPos at) {
        Optional<Occupation> data = LOADER.get(occupation);
        if (data.isEmpty()) return Optional.empty();
        Optional<MovingStructures.Standing> moving = MovingStructures.get().at(level, at);
        if (moving.isPresent()) { // each time it stands is a time of its own
            BoundingBox box = moving.get().box();
            return draw(data.get(), level.getSeed(), BlockPos.asLong(box.minX(), box.minY(), box.minZ()), moving.get().cycle().hashCode(), occupation);
        }
        Optional<BlockPos> building = building(level, at);
        RegionPos region = RegionPos.of(building.orElse(at));
        long key = building.isPresent() ? building.get().asLong() : (long) region.x() << 32 ^ region.z() & 0xFFFFFFFFL;
        return draw(data.get(), level.getSeed(), key, RegionQuery.get().at(level, home(level, at)).epoch(), occupation);
    }

    /**
     * Where the time of the building {@code at} is in is told: in the region it started in, even where it reaches into the
     * next, whose epochs are not its. {@code at} itself in no building.
     */
    public static BlockPos home(ServerLevel level, BlockPos at) {
        return building(level, at).orElse(at);
    }

    /** Where the building {@code at} is in started: the same for all of it, whatever floor is asked of. */
    private static Optional<BlockPos> building(ServerLevel level, BlockPos at) {
        StructureStart start = level.structureManager().getStructureWithPieceAt(at, structure -> true);
        return start.isValid() ? Optional.of(start.getChunkPos().getMiddleBlockPosition(0)) : Optional.empty();
    }

    /** The side that holds a building whose key is {@code key}, in {@code epoch}, by weight; the same each time for the same. */
    public static Optional<String> draw(Occupation occupation, long seed, long key, long epoch, ResourceLocation id) {
        List<String> sides = occupation.sides().keySet().stream().sorted().toList(); // as read, the map's order is any
        int total = sides.stream().mapToInt(s -> occupation.sides().get(s)).sum();
        if (total <= 0) return Optional.empty();
        long mixed = mix(mix(mix(seed ^ key) ^ epoch) ^ id.hashCode());
        int roll = RandomSource.create(mixed).nextInt(total);
        for (String side : sides) {
            roll -= occupation.sides().get(side);
            if (roll < 0) return Optional.of(side);
        }
        return Optional.of(sides.getLast());
    }

    /** Stirs {@code z} well (SplitMix64's finish), so that keys and epochs side by side draw far apart. */
    private static long mix(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }
}

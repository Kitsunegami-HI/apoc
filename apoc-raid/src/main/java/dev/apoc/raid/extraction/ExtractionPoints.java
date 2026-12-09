package dev.apoc.raid.extraction;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.region.RegionPos;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import org.slf4j.Logger;

/**
 * The marker blocks the server has seen, kept with the world and indexed by region: each adds itself as it is placed,
 * as its chunk loads or its data changes, and goes when broken, so nothing scans for them.
 */
public final class ExtractionPoints extends SavedData {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String ID = "apoc_raid_extraction_points";
    /** The widest a marker's circle may be. */
    public static final int MAX_RADIUS = 32;

    private record Marker(GlobalPos pos, int radius, Requirement requires) {
        static final Codec<Marker> CODEC = RecordCodecBuilder.create(i -> i.group(
                GlobalPos.CODEC.fieldOf("pos").forGetter(Marker::pos),
                Codec.INT.fieldOf("radius").forGetter(Marker::radius),
                Requirement.CODEC.optionalFieldOf("requires", Requirement.NONE).forGetter(Marker::requires)
        ).apply(i, Marker::new));

        ExtractionPoint point() {
            return new ExtractionPoint(pos, ExtractionPoint.Kind.MARKER, Math.min(radius, MAX_RADIUS), requires);
        }
    }

    private record RegionKey(ResourceKey<Level> dimension, long region) {}

    private final Map<GlobalPos, Marker> markers = new LinkedHashMap<>();
    private final Map<RegionKey, List<GlobalPos>> byRegion = new HashMap<>();

    private ExtractionPoints() {}

    public static ExtractionPoints of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(ExtractionPoints::new, ExtractionPoints::load, null), ID);
    }

    private static ExtractionPoints load(CompoundTag tag, HolderLookup.Provider registries) {
        ExtractionPoints data = new ExtractionPoints();
        Marker.CODEC.listOf().parse(NbtOps.INSTANCE, tag.get("markers"))
                .resultOrPartial(e -> LOG.error("Some extraction markers could not be read: {}", e))
                .ifPresent(list -> list.forEach(data::index));
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        Marker.CODEC.listOf().encodeStart(NbtOps.INSTANCE, List.copyOf(markers.values())).ifSuccess(t -> tag.put("markers", t));
        return tag;
    }

    private static RegionKey keyOf(GlobalPos pos) {
        return new RegionKey(pos.dimension(), RegionPos.of(pos.pos()).asLong());
    }

    private void index(Marker m) {
        if (markers.put(m.pos(), m) == null) byRegion.computeIfAbsent(keyOf(m.pos()), k -> new ArrayList<>()).add(m.pos());
    }

    /** Adds or updates a marker. */
    public void putMarker(GlobalPos pos, int radius, Requirement requires) {
        Marker old = markers.get(pos);
        if (old != null && old.radius() == radius && old.requires() == requires) return;
        index(new Marker(pos, radius, requires));
        setDirty();
    }

    public void removeMarker(GlobalPos pos) {
        if (markers.remove(pos) == null) return;
        List<GlobalPos> inRegion = byRegion.get(keyOf(pos));
        if (inRegion != null) inRegion.remove(pos);
        setDirty();
    }

    public Optional<ExtractionPoint> marker(GlobalPos pos) {
        return Optional.ofNullable(markers.get(pos)).map(Marker::point);
    }

    /** The markers in {@code region} of {@code dimension}. */
    public List<ExtractionPoint> markersIn(ResourceKey<Level> dimension, RegionPos region) {
        List<GlobalPos> inRegion = byRegion.get(new RegionKey(dimension, region.asLong()));
        if (inRegion == null || inRegion.isEmpty()) return List.of();
        List<ExtractionPoint> out = new ArrayList<>(inRegion.size());
        for (GlobalPos pos : inRegion) out.add(markers.get(pos).point());
        return out;
    }
}

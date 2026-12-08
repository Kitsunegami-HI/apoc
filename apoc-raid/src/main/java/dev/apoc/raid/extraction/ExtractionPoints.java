package dev.apoc.raid.extraction;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.region.RegionPos;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import org.slf4j.Logger;

/**
 * What extraction keeps with the world: the marker blocks the server has seen (each adds itself as it is placed or its
 * chunk loads and goes when broken, so nothing scans for them), and which points, of any kind, are spent: used for an
 * extraction, until their region's epoch changes.
 */
public final class ExtractionPoints extends SavedData {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String ID = "apoc_raid_extraction_points";

    private record Marker(GlobalPos pos, int radius, Requirement requires) {
        static final Codec<Marker> CODEC = RecordCodecBuilder.create(i -> i.group(
                GlobalPos.CODEC.fieldOf("pos").forGetter(Marker::pos),
                Codec.INT.fieldOf("radius").forGetter(Marker::radius),
                Requirement.CODEC.optionalFieldOf("requires", Requirement.NONE).forGetter(Marker::requires)
        ).apply(i, Marker::new));
    }

    private record Spent(GlobalPos id, long epoch) {
        static final Codec<Spent> CODEC = RecordCodecBuilder.create(i -> i.group(
                GlobalPos.CODEC.fieldOf("id").forGetter(Spent::id),
                Codec.LONG.fieldOf("epoch").forGetter(Spent::epoch)
        ).apply(i, Spent::new));
    }

    private final Map<GlobalPos, Marker> markers = new LinkedHashMap<>();
    private final Map<GlobalPos, Long> spent = new LinkedHashMap<>();

    private ExtractionPoints() {}

    public static ExtractionPoints of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(ExtractionPoints::new, ExtractionPoints::load, null), ID);
    }

    private static ExtractionPoints load(CompoundTag tag, HolderLookup.Provider registries) {
        ExtractionPoints data = new ExtractionPoints();
        Marker.CODEC.listOf().parse(NbtOps.INSTANCE, tag.get("markers"))
                .resultOrPartial(e -> LOG.error("Some extraction markers could not be read: {}", e))
                .ifPresent(list -> list.forEach(m -> data.markers.put(m.pos(), m)));
        Spent.CODEC.listOf().parse(NbtOps.INSTANCE, tag.get("spent"))
                .resultOrPartial(e -> LOG.error("Some spent extraction points could not be read: {}", e))
                .ifPresent(list -> list.forEach(s -> data.spent.put(s.id(), s.epoch())));
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        Marker.CODEC.listOf().encodeStart(NbtOps.INSTANCE, List.copyOf(markers.values())).ifSuccess(t -> tag.put("markers", t));
        List<Spent> list = new ArrayList<>();
        spent.forEach((id, epoch) -> list.add(new Spent(id, epoch)));
        Spent.CODEC.listOf().encodeStart(NbtOps.INSTANCE, list).ifSuccess(t -> tag.put("spent", t));
        return tag;
    }

    /** Adds or updates a marker. */
    public void putMarker(GlobalPos pos, int radius, Requirement requires) {
        Marker old = markers.get(pos);
        if (old != null && old.radius() == radius && old.requires() == requires) return;
        markers.put(pos, new Marker(pos, radius, requires));
        setDirty();
    }

    public void removeMarker(GlobalPos pos) {
        if (markers.remove(pos) != null) setDirty();
        if (spent.remove(pos) != null) setDirty();
    }

    public Optional<ExtractionPoint> marker(GlobalPos pos) {
        Marker m = markers.get(pos);
        return m == null ? Optional.empty() : Optional.of(new ExtractionPoint(m.pos(), ExtractionPoint.Kind.MARKER, m.radius(), m.requires()));
    }

    /** The markers in {@code region} of {@code dimension}'s level. */
    public List<ExtractionPoint> markersIn(net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dimension, RegionPos region) {
        List<ExtractionPoint> out = new ArrayList<>();
        for (Marker m : markers.values()) {
            if (m.pos().dimension().equals(dimension) && RegionPos.of(m.pos().pos()).equals(region)) {
                out.add(new ExtractionPoint(m.pos(), ExtractionPoint.Kind.MARKER, m.radius(), m.requires()));
            }
        }
        return out;
    }

    /** Spends a point in its region's epoch {@code epoch}. */
    public void spend(GlobalPos id, long epoch) {
        spent.put(id, epoch);
        setDirty();
    }

    /** Whether the point was spent in epoch {@code epoch}. */
    public boolean spentIn(GlobalPos id, long epoch) {
        Long e = spent.get(id);
        return e != null && e == epoch;
    }
}

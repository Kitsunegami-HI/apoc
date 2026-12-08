package dev.apoc.raid.extraction;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.region.RegionPos;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

/**
 * Every fixed extraction point the server has seen, kept with the world. A marker block adds itself when it is placed or
 * its chunk loads, and takes itself out when it is broken, so points stay known while their chunks are unloaded and
 * nothing scans for them. A point used for an extraction is spent until its region's epoch changes.
 */
public final class ExtractionPoints extends SavedData {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String ID = "apoc_raid_extraction_points";

    /** One point: its marker, how far around it the circle reaches, and the region epoch it was last used in (or none). */
    public record Point(GlobalPos pos, int radius, Optional<Long> spentEpoch) {
        static final Codec<Point> CODEC = RecordCodecBuilder.create(i -> i.group(
                GlobalPos.CODEC.fieldOf("pos").forGetter(Point::pos),
                Codec.INT.fieldOf("radius").forGetter(Point::radius),
                Codec.LONG.optionalFieldOf("spent_epoch").forGetter(Point::spentEpoch)
        ).apply(i, Point::new));

        public boolean spentIn(long epoch) {
            return spentEpoch.isPresent() && spentEpoch.get() == epoch;
        }

        /** Whether {@code at} stands in the circle: within the radius across, and three blocks up or down. */
        public boolean holds(Vec3 at) {
            BlockPos p = pos.pos();
            double dx = at.x - (p.getX() + 0.5);
            double dz = at.z - (p.getZ() + 0.5);
            return dx * dx + dz * dz <= (radius + 0.5) * (radius + 0.5) && Math.abs(at.y - p.getY()) <= 3;
        }

        public RegionPos region() {
            return RegionPos.of(pos.pos());
        }
    }

    private final Map<GlobalPos, Point> points = new LinkedHashMap<>();

    private ExtractionPoints() {}

    public static ExtractionPoints of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(ExtractionPoints::new, ExtractionPoints::load, null), ID);
    }

    private static ExtractionPoints load(CompoundTag tag, HolderLookup.Provider registries) {
        ExtractionPoints data = new ExtractionPoints();
        Point.CODEC.listOf().parse(NbtOps.INSTANCE, tag.get("points"))
                .resultOrPartial(e -> LOG.error("Some extraction points could not be read: {}", e))
                .ifPresent(list -> list.forEach(p -> data.points.put(p.pos(), p)));
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        Point.CODEC.listOf().encodeStart(NbtOps.INSTANCE, List.copyOf(points.values())).ifSuccess(t -> tag.put("points", t));
        return tag;
    }

    /** Adds or updates a marker's point, keeping whether it was spent. */
    public void put(GlobalPos pos, int radius) {
        Point old = points.get(pos);
        if (old != null && old.radius() == radius) return;
        points.put(pos, new Point(pos, radius, old == null ? Optional.empty() : old.spentEpoch()));
        setDirty();
    }

    public void remove(GlobalPos pos) {
        if (points.remove(pos) != null) setDirty();
    }

    public void spend(GlobalPos pos, long epoch) {
        Point p = points.get(pos);
        if (p == null) return;
        points.put(pos, new Point(pos, p.radius(), Optional.of(epoch)));
        setDirty();
    }

    public Optional<Point> get(GlobalPos pos) {
        return Optional.ofNullable(points.get(pos));
    }

    /** The point whose circle {@code at} stands in, in that dimension; the nearest if circles overlap. */
    public @Nullable Point at(GlobalPos where, Vec3 at) {
        Point best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Point p : points.values()) {
            if (!p.pos().dimension().equals(where.dimension()) || !p.holds(at)) continue;
            double d = p.pos().pos().getCenter().distanceToSqr(at);
            if (d < bestDistance) {
                best = p;
                bestDistance = d;
            }
        }
        return best;
    }

    /** The points in the region a sortie landed in. */
    public List<Point> inRegionOf(GlobalPos landing) {
        RegionPos region = RegionPos.of(landing.pos());
        List<Point> out = new ArrayList<>();
        for (Point p : points.values()) {
            if (p.pos().dimension().equals(landing.dimension()) && p.region().equals(region)) out.add(p);
        }
        return out;
    }

    /**
     * Which points a landing opens: the {@code count} farthest from it (the far side of the region), so a squad crosses
     * the region to get out.
     */
    public static List<BlockPos> open(List<BlockPos> inRegion, BlockPos landing, int count) {
        return inRegion.stream()
                .sorted(Comparator.comparingDouble((BlockPos p) -> -p.distSqr(landing)).thenComparing(BlockPos::asLong))
                .limit(count)
                .toList();
    }
}

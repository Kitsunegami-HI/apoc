package dev.apoc.ark.ship;

import dev.apoc.lib.region.RegionPos;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * The ark as placed: which hull template, in which dimension, and where its points and infirmary are. Kept with the
 * world ({@code data/apoc_ark_ship.dat} beside the overworld) and written only by apoc-ark, when it places the hull.
 */
public final class ArkState extends SavedData {
    private static final String NAME = "apoc_ark_ship";
    private static final Factory<ArkState> FACTORY = new Factory<>(ArkState::new, ArkState::load, null);

    /** A place to stand aboard, facing {@code yaw}. */
    public record Spot(BlockPos pos, float yaw) {}

    private @Nullable ResourceLocation hull;
    private @Nullable ResourceKey<Level> dimension;
    private final Map<ArkPoint, Spot> points = new EnumMap<>(ArkPoint.class);
    private @Nullable BoundingBox infirmary;
    /** Surface regions the ark's map has been surveyed for, as {@code <dimension> <x> <z>}. */
    private final Set<String> surveyedRegions = new HashSet<>();

    public static ArkState get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    /** Whether a hull has been placed in {@code where}. */
    public boolean placedIn(ResourceKey<Level> where) {
        return hull != null && where.equals(dimension);
    }

    /** The template the hull was placed from. */
    public Optional<ResourceLocation> hull() {
        return Optional.ofNullable(hull);
    }

    /** The dimension the hull was placed in. */
    public Optional<ResourceKey<Level>> dimension() {
        return Optional.ofNullable(dimension);
    }

    public Optional<Spot> spot(ArkPoint point) {
        return Optional.ofNullable(points.get(point));
    }

    public Map<ArkPoint, Spot> points() {
        return Collections.unmodifiableMap(points);
    }

    /** The infirmary's inside, where beds set a respawn point. */
    public Optional<BoundingBox> infirmary() {
        return Optional.ofNullable(infirmary);
    }

    public boolean inInfirmary(ResourceKey<Level> where, BlockPos pos) {
        return infirmary != null && where.equals(dimension) && infirmary.isInside(pos);
    }

    /** Whether the ark's map has been surveyed for {@code region} of {@code surface} in this world. */
    public boolean regionSurveyed(ResourceKey<Level> surface, RegionPos region) {
        return surveyedRegions.contains(regionKey(surface, region));
    }

    public void markRegionSurveyed(ResourceKey<Level> surface, RegionPos region) {
        if (surveyedRegions.add(regionKey(surface, region))) setDirty();
    }

    private static String regionKey(ResourceKey<Level> surface, RegionPos region) {
        return surface.location() + " " + region.x() + " " + region.z();
    }

    /** Records a freshly placed hull, forgetting the last one's points. */
    void placed(ResourceLocation template, ResourceKey<Level> where, Map<ArkPoint, Spot> spots, @Nullable BoundingBox infirmaryBox) {
        hull = template;
        dimension = where;
        points.clear();
        points.putAll(spots);
        infirmary = infirmaryBox;
        setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        if (hull != null) tag.putString("hull", hull.toString());
        if (dimension != null) tag.putString("dimension", dimension.location().toString());
        CompoundTag list = new CompoundTag();
        points.forEach((point, spot) -> {
            CompoundTag s = new CompoundTag();
            s.putLong("pos", spot.pos().asLong());
            s.putFloat("yaw", spot.yaw());
            list.put(point.serializedName(), s);
        });
        tag.put("points", list);
        ListTag surveyed = new ListTag();
        surveyedRegions.forEach(r -> surveyed.add(StringTag.valueOf(r)));
        tag.put("surveyed_regions", surveyed);
        if (infirmary != null) {
            tag.putIntArray("infirmary", new int[] {infirmary.minX(), infirmary.minY(), infirmary.minZ(),
                    infirmary.maxX(), infirmary.maxY(), infirmary.maxZ()});
        }
        return tag;
    }

    public static ArkState load(CompoundTag tag, HolderLookup.Provider registries) {
        ArkState state = new ArkState();
        ResourceLocation hull = ResourceLocation.tryParse(tag.getString("hull"));
        ResourceLocation dimension = ResourceLocation.tryParse(tag.getString("dimension"));
        if (hull != null && dimension != null && !tag.getString("hull").isEmpty() && !tag.getString("dimension").isEmpty()) {
            state.hull = hull;
            state.dimension = ResourceKey.create(Registries.DIMENSION, dimension);
        }
        CompoundTag list = tag.getCompound("points");
        for (String key : list.getAllKeys()) {
            CompoundTag s = list.getCompound(key);
            ArkPoint.byName(key).ifPresent(p -> state.points.put(p, new Spot(BlockPos.of(s.getLong("pos")), s.getFloat("yaw"))));
        }
        ListTag surveyed = tag.getList("surveyed_regions", Tag.TAG_STRING);
        for (int i = 0; i < surveyed.size(); i++) state.surveyedRegions.add(surveyed.getString(i));
        int[] box = tag.getIntArray("infirmary");
        if (box.length == 6) state.infirmary = new BoundingBox(box[0], box[1], box[2], box[3], box[4], box[5]);
        return state;
    }
}

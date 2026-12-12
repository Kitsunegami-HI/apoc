package dev.apoc.ark.ship;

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
 * The ark as placed: which hull template, in which dimension and where, and where its points and infirmary are.
 * Kept with the world ({@code data/apoc_ark_ship.dat} beside the overworld) and written only by apoc-ark, when it places the hull.
 */
public final class ArkState extends SavedData {
    private static final String NAME = "apoc_ark_ship";
    private static final Factory<ArkState> FACTORY = new Factory<>(ArkState::new, ArkState::load, null);

    /** A place to stand aboard, facing {@code yaw}. */
    public record Spot(BlockPos pos, float yaw) {}

    private @Nullable ResourceLocation hull;
    private @Nullable ResourceKey<Level> dimension;
    private @Nullable BoundingBox box;
    private final Map<ArkPoint, Spot> points = new EnumMap<>(ArkPoint.class);
    private @Nullable BoundingBox infirmary;
    /**
     * Landing areas made ready (generated and surveyed, {@code LandingPregen}), as {@code <surface> <x> <z> <radius>}:
     * each is done once per world.
     */
    private final Set<String> readyLandingAreas = new HashSet<>();
    /** The anchors a camp has been put at, as {@code <surface> <x> <z>}: each gets one once. */
    private final Set<String> camps = new HashSet<>();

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

    /** The box the hull filled when it was placed; empty in a world from before it was noted, until {@link #noteBox}. */
    public Optional<BoundingBox> box() {
        return Optional.ofNullable(box);
    }

    /** Notes the box of a hull placed before boxes were. */
    void noteBox(BoundingBox hullBox) {
        box = hullBox;
        setDirty();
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

    /** Whether the landing area noted as {@code key} has been made ready in this world. */
    public boolean landingAreaReady(String key) {
        return readyLandingAreas.contains(key);
    }

    /** Notes the landing area {@code key} as ready ({@code ready}), or forgets it, to have it done again. */
    public void markLandingAreaReady(String key, boolean ready) {
        if (ready ? readyLandingAreas.add(key) : readyLandingAreas.remove(key)) setDirty();
    }

    /** Whether a camp has been put at the anchor noted as {@code key}. */
    public boolean hasCamp(String key) {
        return camps.contains(key);
    }

    /** Notes that a camp has been put at the anchor {@code key}. */
    public void noteCamp(String key) {
        if (camps.add(key)) setDirty();
    }

    /** Forgets that a camp has been put at the anchor {@code key}: one comes there again. */
    public void forgetCamp(String key) {
        if (camps.remove(key)) setDirty();
    }

    /** Records a freshly placed hull, forgetting the last one's points. */
    void placed(ResourceLocation template, ResourceKey<Level> where, BoundingBox hullBox, Map<ArkPoint, Spot> spots, @Nullable BoundingBox infirmaryBox) {
        hull = template;
        dimension = where;
        box = hullBox;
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
        ListTag ready = new ListTag();
        readyLandingAreas.forEach(a -> ready.add(StringTag.valueOf(a)));
        tag.put("ready_landing_areas", ready);
        ListTag camped = new ListTag();
        camps.forEach(c -> camped.add(StringTag.valueOf(c)));
        tag.put("camps", camped);
        if (box != null) tag.putIntArray("box", ints(box));
        if (infirmary != null) tag.putIntArray("infirmary", ints(infirmary));
        return tag;
    }

    private static int[] ints(BoundingBox b) {
        return new int[] {b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ()};
    }

    private static @Nullable BoundingBox box(int[] ints) {
        return ints.length == 6 ? new BoundingBox(ints[0], ints[1], ints[2], ints[3], ints[4], ints[5]) : null;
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
        // Worlds from before #130 noted surveyed regions ("surveyed_regions"); the landing area replaced them, so they are dropped.
        ListTag ready = tag.getList("ready_landing_areas", Tag.TAG_STRING);
        for (int i = 0; i < ready.size(); i++) state.readyLandingAreas.add(ready.getString(i));
        ListTag camped = tag.getList("camps", Tag.TAG_STRING);
        for (int i = 0; i < camped.size(); i++) state.camps.add(camped.getString(i));
        state.box = box(tag.getIntArray("box"));
        state.infirmary = box(tag.getIntArray("infirmary"));
        return state;
    }
}

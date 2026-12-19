package dev.apoc.ark.ship;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * The ark as placed: which hull template, in which dimension and where, and where its points, ferry berths and infirmary are.
 * Kept with the world ({@code data/apoc_ark_ship.dat} beside the overworld) and written only by apoc-ark, when it places the hull.
 */
public final class ArkState extends SavedData {
    private static final String NAME = "apoc_ark_ship";
    private static final Factory<ArkState> FACTORY = new Factory<>(ArkState::new, ArkState::load, null);

    /** A place to stand aboard, facing {@code yaw}. */
    public record Spot(BlockPos pos, float yaw) {}

    /**
     * The stall in the landing area ({@code Stalls}).
     *
     * @param area      the landing area it belongs to ({@code LandingArea.key})
     * @param dimension where it stands
     * @param origin    where its template was placed from, turned {@code rotation}
     * @param box       the blocks its template filled: what goes when it does
     * @param keepers   who its markers put in: its shopkeeper
     */
    public record Stall(String area, ResourceKey<Level> dimension, BlockPos origin, Rotation rotation, BoundingBox box, List<UUID> keepers) {
        public Stall {
            origin = origin.immutable();
            keepers = List.copyOf(keepers);
        }
    }

    /**
     * The moving sniper nest in the landing area ({@code SniperNests}).
     *
     * @param cycle     the placement cycle ({@code <areaKey>} or {@code <areaKey> @<epoch>}) it belongs to
     * @param dimension where it stands
     * @param origin    where its template was placed from, turned {@code rotation}
     * @param box       the blocks its template filled: what goes when it does
     * @param occupants who its markers put in (Alpha Wolf)
     */
    public record SniperNest(String cycle, ResourceKey<Level> dimension, BlockPos origin, Rotation rotation, BoundingBox box, List<UUID> occupants) {
        public SniperNest {
            origin = origin.immutable();
            occupants = List.copyOf(occupants);
        }
    }

    /**
     * The order the berths are numbered in, from 1: north to south; those as far north, west to east; then bottom to
     * top.
     */
    public static final Comparator<Spot> BERTH_ORDER = Comparator.comparingInt((Spot s) -> s.pos().getZ())
            .thenComparingInt(s -> s.pos().getX()).thenComparingInt(s -> s.pos().getY());

    private @Nullable ResourceLocation hull;
    private @Nullable ResourceKey<Level> dimension;
    private @Nullable BoundingBox box;
    /** The points there is one of: all but {@link ArkPoint#BERTH}. */
    private final Map<ArkPoint, Spot> points = new EnumMap<>(ArkPoint.class);
    /** The ferry berths' middles, in {@link #BERTH_ORDER}. */
    private final List<Spot> berths = new ArrayList<>();
    private @Nullable BoundingBox infirmary;
    /**
     * Landing areas made ready (generated and surveyed, {@code LandingPregen}), as {@code <surface> <x> <z> <radius>}:
     * each is done once per world.
     */
    private final Set<String> readyLandingAreas = new HashSet<>();
    /** The anchors a camp has been put at, as {@code <surface> <x> <z>}: each gets one once. */
    private final Set<String> camps = new HashSet<>();
    /** The landing area the stall was last put in (or looked for and not found a place in); null before the first. */
    private @Nullable String stallArea;
    /** The stall standing, if one does. */
    private @Nullable Stall stall;
    /** The cycle (landing area + optional region epoch) the sniper nest was last placed or attempted for. */
    private @Nullable String sniperNestCycle;
    /** The sniper nest standing, if one does. */
    private @Nullable SniperNest sniperNest;
    /**
     * Who the markers of the sniper nests taken away put in, the last {@value #SNIPER_NEST_GONE}: one not loaded as its nest
     * went (Alpha Wolf keeps far wider than the chunks loaded round it then), and what it summoned, goes as it comes back.
     */
    private final LinkedHashSet<UUID> sniperNestGone = new LinkedHashSet<>();
    /** How many of those are kept: one a move. */
    public static final int SNIPER_NEST_GONE = 1024;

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

    /** Where {@code point} is; for {@link ArkPoint#BERTH}, of which there may be several ({@link #berths}), the first. */
    public Optional<Spot> spot(ArkPoint point) {
        return point == ArkPoint.BERTH ? berths.stream().findFirst() : Optional.ofNullable(points.get(point));
    }

    /** The points there is one of: {@link ArkPoint#BERTH} is not among them ({@link #berths}). */
    public Map<ArkPoint, Spot> points() {
        return Collections.unmodifiableMap(points);
    }

    /** The ferry berths' middles, berth 1 first ({@link #BERTH_ORDER}). */
    public List<Spot> berths() {
        return Collections.unmodifiableList(berths);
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

    /** The landing area the stall was last put in, or looked for in: one comes in each once. */
    public Optional<String> stallArea() {
        return Optional.ofNullable(stallArea);
    }

    /** The stall that stands, if one does. */
    public Optional<Stall> stall() {
        return Optional.ofNullable(stall);
    }

    /** Notes the landing area {@code area} as done: {@code placed} stands there, or none could. */
    public void noteStall(String area, @Nullable Stall placed) {
        stallArea = area;
        stall = placed;
        setDirty();
    }

    /** Forgets the stall, which is gone; its area stays done. */
    public void forgetStall() {
        if (stall == null) return;
        stall = null;
        setDirty();
    }

    /** The cycle the sniper nest was last placed or attempted for. */
    public Optional<String> sniperNestCycle() {
        return Optional.ofNullable(sniperNestCycle);
    }

    /** The sniper nest that stands, if one does. */
    public Optional<SniperNest> sniperNest() {
        return Optional.ofNullable(sniperNest);
    }

    /** Notes the cycle {@code cycle} as done: {@code placed} stands there, or none could. */
    public void noteSniperNest(String cycle, @Nullable SniperNest placed) {
        sniperNestCycle = cycle;
        sniperNest = placed;
        setDirty();
    }

    /** Forgets the sniper nest, which is gone; its cycle stays done. */
    public void forgetSniperNest() {
        if (sniperNest == null) return;
        sniperNest = null;
        setDirty();
    }

    /** Whether {@code id} was put in by a sniper nest since taken away. */
    public boolean sniperNestGone(UUID id) {
        return sniperNestGone.contains(id);
    }

    /** Whether any sniper nest has been taken away with someone its markers put in. */
    public boolean anySniperNestGone() {
        return !sniperNestGone.isEmpty();
    }

    /** Notes who a sniper nest taken away had put in; the oldest go past {@value #SNIPER_NEST_GONE}. */
    public void noteSniperNestGone(Collection<UUID> ids) {
        if (ids.isEmpty()) return;
        for (UUID id : ids) {
            sniperNestGone.remove(id);
            sniperNestGone.add(id);
        }
        while (sniperNestGone.size() > SNIPER_NEST_GONE) sniperNestGone.removeFirst();
        setDirty();
    }

    /** Records a freshly placed hull, forgetting the last one's points and berths. */
    void placed(ResourceLocation template, ResourceKey<Level> where, BoundingBox hullBox, Map<ArkPoint, Spot> spots, List<Spot> berthSpots,
                @Nullable BoundingBox infirmaryBox) {
        hull = template;
        dimension = where;
        box = hullBox;
        points.clear();
        spots.forEach((point, spot) -> {
            if (point != ArkPoint.BERTH) points.put(point, spot);
        });
        berths.clear();
        berths.addAll(berthSpots);
        berths.sort(BERTH_ORDER);
        infirmary = infirmaryBox;
        setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        if (hull != null) tag.putString("hull", hull.toString());
        if (dimension != null) tag.putString("dimension", dimension.location().toString());
        CompoundTag list = new CompoundTag();
        points.forEach((point, spot) -> list.put(point.serializedName(), save(spot)));
        tag.put("points", list);
        ListTag berthList = new ListTag();
        berths.forEach(b -> berthList.add(save(b)));
        tag.put("berths", berthList);
        ListTag ready = new ListTag();
        readyLandingAreas.forEach(a -> ready.add(StringTag.valueOf(a)));
        tag.put("ready_landing_areas", ready);
        ListTag camped = new ListTag();
        camps.forEach(c -> camped.add(StringTag.valueOf(c)));
        tag.put("camps", camped);
        if (box != null) tag.putIntArray("box", ints(box));
        if (infirmary != null) tag.putIntArray("infirmary", ints(infirmary));
        if (stallArea != null) tag.putString("stall_area", stallArea);
        if (stall != null) tag.put("stall", save(stall));
        if (sniperNestCycle != null) tag.putString("sniper_nest_cycle", sniperNestCycle);
        if (sniperNest != null) tag.put("sniper_nest", save(sniperNest));
        if (!sniperNestGone.isEmpty()) {
            ListTag gone = new ListTag();
            sniperNestGone.forEach(id -> gone.add(NbtUtils.createUUID(id)));
            tag.put("sniper_nest_gone", gone);
        }
        return tag;
    }

    private static CompoundTag save(SniperNest n) {
        CompoundTag t = new CompoundTag();
        t.putString("cycle", n.cycle());
        t.putString("dimension", n.dimension().location().toString());
        t.putLong("origin", n.origin().asLong());
        t.putString("rotation", n.rotation().getSerializedName());
        t.putIntArray("box", ints(n.box()));
        ListTag occupants = new ListTag();
        n.occupants().forEach(id -> occupants.add(NbtUtils.createUUID(id)));
        t.put("occupants", occupants);
        return t;
    }

    private static @Nullable SniperNest sniperNest(CompoundTag t) {
        ResourceLocation dimension = ResourceLocation.tryParse(t.getString("dimension"));
        BoundingBox box = box(t.getIntArray("box"));
        if (dimension == null || box == null || t.getString("cycle").isEmpty()) return null;
        Rotation rotation = Rotation.NONE;
        for (Rotation r : Rotation.values()) if (r.getSerializedName().equals(t.getString("rotation"))) rotation = r;
        List<UUID> occupants = new ArrayList<>();
        for (Tag id : t.getList("occupants", Tag.TAG_INT_ARRAY)) occupants.add(NbtUtils.loadUUID(id));
        return new SniperNest(t.getString("cycle"), ResourceKey.create(Registries.DIMENSION, dimension), BlockPos.of(t.getLong("origin")), rotation, box,
                occupants);
    }

    private static CompoundTag save(Stall s) {
        CompoundTag t = new CompoundTag();
        t.putString("area", s.area());
        t.putString("dimension", s.dimension().location().toString());
        t.putLong("origin", s.origin().asLong());
        t.putString("rotation", s.rotation().getSerializedName());
        t.putIntArray("box", ints(s.box()));
        ListTag keepers = new ListTag();
        s.keepers().forEach(k -> keepers.add(NbtUtils.createUUID(k)));
        t.put("keepers", keepers);
        return t;
    }

    private static @Nullable Stall stall(CompoundTag t) {
        ResourceLocation dimension = ResourceLocation.tryParse(t.getString("dimension"));
        BoundingBox box = box(t.getIntArray("box"));
        if (dimension == null || box == null || t.getString("area").isEmpty()) return null;
        Rotation rotation = Rotation.NONE;
        for (Rotation r : Rotation.values()) if (r.getSerializedName().equals(t.getString("rotation"))) rotation = r;
        List<UUID> keepers = new ArrayList<>();
        for (Tag k : t.getList("keepers", Tag.TAG_INT_ARRAY)) keepers.add(NbtUtils.loadUUID(k));
        return new Stall(t.getString("area"), ResourceKey.create(Registries.DIMENSION, dimension), BlockPos.of(t.getLong("origin")), rotation, box, keepers);
    }

    private static CompoundTag save(Spot spot) {
        CompoundTag s = new CompoundTag();
        s.putLong("pos", spot.pos().asLong());
        s.putFloat("yaw", spot.yaw());
        return s;
    }

    private static Spot spot(CompoundTag s) {
        return new Spot(BlockPos.of(s.getLong("pos")), s.getFloat("yaw"));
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
            Spot spot = spot(list.getCompound(key));
            // Worlds from before there could be several berths kept their one among the points.
            ArkPoint.byName(key).ifPresent(p -> {
                if (p == ArkPoint.BERTH) state.berths.add(spot);
                else state.points.put(p, spot);
            });
        }
        ListTag berthList = tag.getList("berths", Tag.TAG_COMPOUND);
        for (int i = 0; i < berthList.size(); i++) state.berths.add(spot(berthList.getCompound(i)));
        state.berths.sort(BERTH_ORDER);
        // Worlds from before #130 noted surveyed regions ("surveyed_regions"); the landing area replaced them, so they are dropped.
        ListTag ready = tag.getList("ready_landing_areas", Tag.TAG_STRING);
        for (int i = 0; i < ready.size(); i++) state.readyLandingAreas.add(ready.getString(i));
        ListTag camped = tag.getList("camps", Tag.TAG_STRING);
        for (int i = 0; i < camped.size(); i++) state.camps.add(camped.getString(i));
        state.box = box(tag.getIntArray("box"));
        state.infirmary = box(tag.getIntArray("infirmary"));
        if (!tag.getString("stall_area").isEmpty()) state.stallArea = tag.getString("stall_area");
        if (tag.contains("stall", Tag.TAG_COMPOUND)) state.stall = stall(tag.getCompound("stall"));
        if (!tag.getString("sniper_nest_cycle").isEmpty()) state.sniperNestCycle = tag.getString("sniper_nest_cycle");
        if (tag.contains("sniper_nest", Tag.TAG_COMPOUND)) state.sniperNest = sniperNest(tag.getCompound("sniper_nest"));
        for (Tag id : tag.getList("sniper_nest_gone", Tag.TAG_INT_ARRAY)) state.sniperNestGone.add(NbtUtils.loadUUID(id));
        return state;
    }
}

package dev.apoc.city.lost;

import dev.apoc.city.ApocCity;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import mcjty.lostcities.api.LostChunkCharacteristics;
import mcjty.lostcities.setup.CustomRegistries;
import mcjty.lostcities.varia.ChunkCoord;
import mcjty.lostcities.worldgen.IDimensionInfo;
import mcjty.lostcities.worldgen.lost.BuildingInfo;
import mcjty.lostcities.worldgen.lost.City;
import mcjty.lostcities.worldgen.lost.cityassets.AssetRegistries;
import mcjty.lostcities.worldgen.lost.cityassets.CityStyle;
import mcjty.lostcities.worldgen.lost.cityassets.EffectiveCitySettings;
import mcjty.lostcities.worldgen.lost.cityassets.MultiBuilding;
import mcjty.lostcities.worldgen.lost.regassets.BuildingRE;
import mcjty.lostcities.worldgen.lost.regassets.MultiBuildingRE;
import mcjty.lostcities.worldgen.street.PlannedRoadType;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.ChunkPos;

/**
 * Which building of a town's style stands on a lot. The Lost Cities draws one, whatever is round the lot; here it draws
 * again until one suits: a house with a second front round the corner only where two streets meet, a tall one only on the
 * widest roads, none like another two lots off. A lot no street touches is an open one, and no open lot lies beside another. The buildings of several lots
 * stand by a road too, and where there is one there is no other like it near, but for those that come in rows. What a
 * building asks for its data says, by tags.
 */
public final class Lots {
    /** Has a second front: on the left, or the right, of one who looks at the first. */
    public static final TagKey<BuildingRE> CORNER_LEFT = tag(CustomRegistries.BUILDING_REGISTRY_KEY, "corner_left"), CORNER_RIGHT = tag(CustomRegistries.BUILDING_REGISTRY_KEY, "corner_right");
    /** Stands on the widest roads only. */
    public static final TagKey<BuildingRE> WIDE_ROAD = tag(CustomRegistries.BUILDING_REGISTRY_KEY, "wide_road");
    public static final TagKey<MultiBuildingRE> WIDE_ROAD_SEVERAL = tag(CustomRegistries.MULTIBUILDINGS_REGISTRY_KEY, "wide_road");
    /** Several like it may stand together: blocks of flats. */
    public static final TagKey<MultiBuildingRE> IN_ROWS = tag(CustomRegistries.MULTIBUILDINGS_REGISTRY_KEY, "in_rows");

    /** How often one is drawn at most, how often a lot at a corner gets a house for one if its town has any, and how far off none is alike, in chunks. */
    private static final int DRAWS = 24, NEAR = 2;
    private static final float AT_CORNERS = 0.5f;
    private static final int PRIMARY = PlannedRoadType.PRIMARY.ordinal();

    private Lots() {}

    private static <T> TagKey<T> tag(ResourceKey<Registry<T>> of, String name) {
        return TagKey.create(of, ApocCity.id(name));
    }

    public static <T> boolean is(IDimensionInfo of, ResourceKey<Registry<T>> registry, ResourceLocation id, TagKey<T> tag) {
        return of.getWorld().registryAccess().registryOrThrow(registry).getHolder(id).map(h -> h.is(tag)).orElse(false);
    }

    /** As The Lost Cities has made up its mind on a chunk, before the building is turned to the street. In towns of ours only. */
    public static void choose(LostChunkCharacteristics c, ChunkCoord chunk, IDimensionInfo of) {
        if (!c.isCity || c.multiPos != null && c.multiPos.isMulti() || !ours(of) || !(c.cityStyle instanceof CityStyle)
                || City.getPredefinedBuildingAtTopLeft(of.getWorld(), chunk) != null) return;
        if (!c.couldHaveBuilding && (c.plannedRoadType != PlannedRoadType.NONE || crossed(of, chunk) || !gap(of, chunk))) return;
        String picked = picked(of, chunk.chunkX(), chunk.chunkZ());
        c.couldHaveBuilding = true;
        if (picked.isEmpty()) c.couldHaveBuilding = false;
        else c.buildingType = AssetRegistries.BUILDINGS.getOrThrow(of.getWorld(), picked);
    }

    /**
     * Whether a lot that is to stay open would lie beside another: then it is built on, or the street would have a hole of
     * two houses in it. What a highway runs over has no house either.
     */
    private static boolean gap(IDimensionInfo of, ChunkCoord chunk) {
        for (Direction side : Fronts.SIDES) {
            ChunkCoord next = chunk.offset(side.getStepX(), side.getStepZ());
            if (Fronts.planned(of, next.chunkX(), next.chunkZ()) || !Towns.land(of, next.chunkX(), next.chunkZ())) continue;
            // Of two that are both to be open the one in the north or the west stays so.
            if (crossed(of, next) || (side == Direction.NORTH || side == Direction.WEST) && open(of, next)) return true;
        }
        return false;
    }

    private static boolean crossed(IDimensionInfo of, ChunkCoord chunk) {
        return BuildingInfo.hasHighway(chunk, of, of.getProfile());
    }

    /** Whether The Lost Cities leaves a lot open: its own dice. */
    private static boolean open(IDimensionInfo of, ChunkCoord chunk) {
        CityStyle style = City.getCityStyle(chunk, of, of.getProfile());
        return BuildingInfo.getBuildingRandom(chunk.chunkX(), chunk.chunkZ(), of.getSeed()).nextFloat() >= EffectiveCitySettings.resolve(of.getProfile(), style).buildingChance();
    }

    private static boolean ours(IDimensionInfo of) {
        return of.getProfile().getName().equals(TownProfile.NAME) && of instanceof Land.Keeper;
    }

    /** The building for a lot, "" for none; whether one of several lots or nothing at all comes there instead is not known here. */
    private static String picked(IDimensionInfo of, int x, int z) {
        Land land = ((Land.Keeper) of).apoc_city$land();
        long key = ChunkPos.asLong(x, z);
        String known = land.lots.get(key);
        if (known != null) return known;
        known = pick(of, x, z);
        if (land.lots.size() >= Land.KEPT >> 3) land.lots.clear();
        land.lots.put(key, known);
        return known;
    }

    private static String pick(IDimensionInfo of, int x, int z) {
        int widest = 0;
        Function<Direction, Integer> roads = Fronts.level(of, x, z, 1, 1);
        for (Direction side : Fronts.SIDES) widest = Math.max(widest, roads.apply(side));
        if (widest == 0) return "";
        // Each lot minds those of its neighbours whose turn is before its own: every ninth lot minds none, so this ends.
        Set<String> near = new HashSet<>();
        int turn = turn(x, z);
        for (int dx = -NEAR; dx <= NEAR; dx++) for (int dz = -NEAR; dz <= NEAR; dz++) {
            if (turn(x + dx, z + dz) < turn && !Fronts.planned(of, x + dx, z + dz) && Towns.land(of, x + dx, z + dz)) near.add(name(picked(of, x + dx, z + dz)));
        }
        ChunkCoord at = new ChunkCoord(of.getType(), x, z);
        CityStyle style = City.getCityStyle(at, of, of.getProfile());
        Random dice = Seeds.lot(of.getSeed(), x, z);
        boolean atCorner = dice.nextFloat() < AT_CORNERS;
        String any = null, other = null;
        for (int i = 0; i < DRAWS; i++) {
            String drawn = style.getRandomBuilding(dice, at);
            if (drawn == null) continue;
            ResourceLocation id = ResourceLocation.parse(drawn);
            Direction second = second(of, id, Direction.SOUTH);
            if (widest < PRIMARY && is(of, CustomRegistries.BUILDING_REGISTRY_KEY, id, WIDE_ROAD)
                    || second != null && Fronts.SIDES.stream().noneMatch(side -> roads.apply(side) > 0 && roads.apply(second(of, id, side)) > 0)) continue;
            if (any == null) any = drawn;
            if (near.contains(name(drawn))) continue;
            if (!atCorner || second != null) return drawn;
            if (other == null) other = drawn;
        }
        return other != null ? other : any != null ? any : "";
    }

    private static int turn(int x, int z) {
        return Math.floorMod(x, NEAR + 1) * (NEAR + 1) + Math.floorMod(z, NEAR + 1);
    }

    /** What a building is called without the side it looks to. */
    private static String name(String id) {
        ResourceLocation at = ResourceLocation.tryParse(id);
        Direction front = at == null ? null : Fronts.front(at);
        return front == null ? id : id.substring(0, id.length() - front.getName().length());
    }

    /** Where the second front of a building is when its first is on that side; null if it has none. */
    @Nullable
    public static Direction second(IDimensionInfo of, ResourceLocation building, Direction front) {
        // Looking at a front in the south one looks north: the west is on the left.
        return is(of, CustomRegistries.BUILDING_REGISTRY_KEY, building, CORNER_LEFT) ? front.getClockWise()
                : is(of, CustomRegistries.BUILDING_REGISTRY_KEY, building, CORNER_RIGHT) ? front.getCounterClockWise() : null;
    }

    /** Whether a building of several lots suits the place where The Lost Cities would have it: (x, z) is its north-western chunk. */
    public static boolean suits(IDimensionInfo of, MultiBuilding several, int x, int z, List<String> laid) {
        if (!ours(of)) return true;
        ResourceLocation id = several.getId();
        if (!is(of, CustomRegistries.MULTIBUILDINGS_REGISTRY_KEY, id, IN_ROWS) && laid.stream().map(Lots::name).anyMatch(name(id.toString())::equals)) return false;
        int least = is(of, CustomRegistries.MULTIBUILDINGS_REGISTRY_KEY, id, WIDE_ROAD_SEVERAL) ? PRIMARY : 1;
        Direction front = Fronts.front(id);
        Predicate<Direction> can = side -> front == null || several.getDimX() == several.getDimZ() || side.getAxis() == front.getAxis();
        Function<Direction, Integer> roads = Fronts.level(of, x, z, several.getDimX(), several.getDimZ());
        return Fronts.SIDES.stream().filter(can).anyMatch(side -> roads.apply(side) >= least);
    }
}

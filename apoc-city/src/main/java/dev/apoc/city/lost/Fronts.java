package dev.apoc.city.lost;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import mcjty.lostcities.api.ILostCityMultiBuilding;
import mcjty.lostcities.api.LostChunkCharacteristics;
import mcjty.lostcities.api.MultiPos;
import mcjty.lostcities.setup.CustomRegistries;
import mcjty.lostcities.varia.ChunkCoord;
import mcjty.lostcities.worldgen.IDimensionInfo;
import mcjty.lostcities.worldgen.lost.cityassets.AssetRegistries;
import mcjty.lostcities.worldgen.street.PlannedRoadType;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.WorldGenLevel;

/**
 * Buildings face the street. The Lost Cities picks a building by chance and never turns it. Where one was picked whose id
 * says which side its front is on ({@code corner_shop_south}), and there are others of its name with other sides, the one
 * that faces a road takes its place: the widest road next to it, and of several as wide the one its own place chooses. A
 * building without such brothers is as it was picked. One of several chunks is turned the same way, among those that
 * take as many chunks each way. One with a second front round the corner ({@link Lots}) has a street there as well.
 */
public final class Fronts {
    public static final List<Direction> SIDES = List.of(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST);

    private Fronts() {}

    /**
     * As The Lost Cities has made up its mind on a chunk. It does in the midst of building one, when its feature must not be
     * asked for anything: it could have to wait for this very chunk to be done ({@code LostCityFeature.getDimensionInfo}).
     */
    public static void turn(LostChunkCharacteristics c, ChunkCoord chunk, IDimensionInfo of) {
        if (!c.isCity || !c.couldHaveBuilding || c.buildingType == null) return;
        WorldGenLevel level = of.getWorld();
        if (c.multiPos == null || c.multiPos.isSingle() || c.multiBuilding == null) {
            ResourceLocation turned = facing(of, c.buildingType.getId(), chunk.chunkX(), chunk.chunkZ(), 1, 1, id -> known(level, CustomRegistries.BUILDING_REGISTRY_KEY, id));
            if (turned != null) c.buildingType = AssetRegistries.BUILDINGS.getOrThrow(level, turned.toString());
        } else {
            MultiPos part = c.multiPos;
            ResourceLocation turned = facing(of, c.multiBuilding.getId(), chunk.chunkX() - part.x(), chunk.chunkZ() - part.z(), part.w(), part.h(), id -> {
                if (!known(level, CustomRegistries.MULTIBUILDINGS_REGISTRY_KEY, id)) return false;
                ILostCityMultiBuilding other = AssetRegistries.MULTI_BUILDINGS.getOrThrow(level, id.toString());
                return other.getDimX() == part.w() && other.getDimZ() == part.h();
            });
            if (turned != null) {
                ILostCityMultiBuilding other = AssetRegistries.MULTI_BUILDINGS.getOrThrow(level, turned.toString());
                c.multiBuilding = other;
                c.buildingType = AssetRegistries.BUILDINGS.getOrThrow(level, other.getBuilding(part.x(), part.z()));
            }
        }
    }

    private static <T> boolean known(WorldGenLevel level, ResourceKey<Registry<T>> of, ResourceLocation id) {
        return level.registryAccess().registryOrThrow(of).containsKey(id);
    }

    @Nullable
    private static ResourceLocation facing(IDimensionInfo of, ResourceLocation id, int x, int z, int width, int depth, Predicate<ResourceLocation> there) {
        boolean corner = width == 1 && depth == 1 && Lots.second(of, id, Direction.SOUTH) != null;
        return facing(id, there, side -> corner && road(of, Lots.second(of, id, side), x, z, 1, 1) == 0 ? 0 : road(of, side, x, z, width, depth), Seeds.buildings(of.getSeed(), x, z).nextInt(SIDES.size()));
    }

    /**
     * How wide a road runs along that side of the lot: 0 for none. By the plan of the streets, of which The Lost Cities
     * builds what is in town and leads on in town: what it makes of the next chunk cannot be asked while it is at this one.
     */
    public static int road(IDimensionInfo of, Direction side, int x, int z, int across, int down) {
        int widest = 0;
        boolean northOrSouth = side.getAxis() == Direction.Axis.Z;
        for (int i = 0; i < (northOrSouth ? across : down); i++) {
            int rx = northOrSouth ? x + i : side == Direction.WEST ? x - 1 : x + across, rz = northOrSouth ? side == Direction.NORTH ? z - 1 : z + down : z + i;
            // Tertiary, secondary, primary: 1, 2, 3.
            int width = of.getStreetPlanner().getRoadType(rx, rz).ordinal();
            if (width > widest && Towns.land(of, rx, rz) && leadsOn(of, rx, rz)) widest = width;
        }
        return widest;
    }

    private static boolean leadsOn(IDimensionInfo of, int x, int z) {
        for (Direction side : SIDES) {
            int nx = x + side.getStepX(), nz = z + side.getStepZ();
            if (of.getStreetPlanner().getRoadType(nx, nz) != PlannedRoadType.NONE && Towns.land(of, nx, nz)) return true;
        }
        return false;
    }

    /**
     * The brother of {@code id} to put in its place: null for none, or if it faces such a road already.
     *
     * @param there whether there is a building of an id, fit for the lot
     * @param road  how wide the road on a side is, 0 for none
     * @param first which side to begin with among those as good
     */
    @Nullable
    static ResourceLocation facing(ResourceLocation id, Predicate<ResourceLocation> there, Function<Direction, Integer> road, int first) {
        Direction front = front(id);
        if (front == null) return null;
        String name = id.getPath().substring(0, id.getPath().length() - front.getName().length());
        List<Direction> best = new ArrayList<>();
        int widest = 1;
        for (int i = 0; i < SIDES.size(); i++) {
            Direction side = SIDES.get((first + i) % SIDES.size());
            int width = road.apply(side);
            if (width < widest || side != front && !there.test(id.withPath(name + side.getName()))) continue;
            if (width > widest) best.clear();
            widest = width;
            best.add(side);
        }
        return best.isEmpty() || best.contains(front) ? null : id.withPath(name + best.getFirst().getName());
    }

    /** The side a building's id says its front is on; null if it says none. */
    @Nullable
    static Direction front(ResourceLocation id) {
        for (Direction side : SIDES) if (id.getPath().endsWith("_" + side.getName())) return side;
        return null;
    }
}

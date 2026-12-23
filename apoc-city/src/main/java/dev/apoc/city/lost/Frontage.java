package dev.apoc.city.lost;

import dev.apoc.city.ApocCity;
import java.util.List;
import javax.annotation.Nullable;
import mcjty.lostcities.setup.CustomRegistries;
import mcjty.lostcities.worldgen.lost.BuildingInfo;
import mcjty.lostcities.worldgen.lost.Direction;
import mcjty.lostcities.worldgen.lost.cityassets.AssetRegistries;
import mcjty.lostcities.worldgen.lost.cityassets.BuildingPart;
import net.minecraft.resources.ResourceLocation;

/**
 * What stands between a street and what is beside it, on the outer blocks of the street's lot: a garden wall with its gate
 * where the door of that house is, a stall, a drink machine, a hedge before an empty lot, what grows at the foot of a wall
 * to the next level. The Lost Cities hangs one thing out before any house on any side, and leaves a street sixteen wide.
 * <p>A house says it itself, by the part of its ground floor: {@code lane_e} and {@code main_e} name the parts for its
 * eastern side, on a narrow street and on a wide one, and {@code wall_e} what hangs on its wall there. For the rest there are those called {@code front/<what>_<lane|main>_…}.
 */
public final class Frontage {
    /** Under a highway this many levels up there is room for them. */
    private static final int CLEAR = 2;

    private Frontage() {}

    /** The part to lay along the side of {@code street} on which {@code beside} is, drawn with its wall in the west; null for none. */
    @Nullable
    public static BuildingPart of(BuildingInfo street, BuildingInfo beside) {
        int over = street.getMaxHighwayLevel();
        if (over >= 0 && over - street.cityLevel < CLEAR) return null;
        Direction side = side(street, beside);
        if (side == null) return null;
        String width = street.isPrimaryRoad() ? "main" : "lane";
        List<String> parts;
        if (beside.isCity && beside.cityLevel == street.cityLevel) {
            if (beside.doesRoadExtendTo()) return null;
            String named = beside.hasBuilding ? beside.isValidFloor(0) ? beside.getFloor(0).getMetaString(width + "_" + letter(side.getOpposite())) : null
                    : beside.parkType == null ? null : beside.parkType.getMetaString(width);
            parts = named == null ? List.of() : List.of(named.split(","));
            if (parts.isEmpty()) parts = kind(street, beside.hasBuilding ? "side" : "lot", width);
        } else {
            if (Climbs.leads(street, side)) return null;
            parts = kind(street, beside.isCity && beside.cityLevel > street.cityLevel ? "bank" : "ledge", width);
        }
        if (parts.isEmpty()) return null;
        int pick = Seeds.frontage(street.provider.getSeed(), street.coord.chunkX(), street.coord.chunkZ(), side.ordinal()).nextInt(parts.size());
        return AssetRegistries.PARTS.getOrThrow(street.provider.getWorld(), parts.get(pick));
    }

    /** What hangs on the wall of the house beside a street or an open lot, up to its roof: pipes, machines, an advert; null for nothing. */
    @Nullable
    public static BuildingPart wall(BuildingInfo street, BuildingInfo beside) {
        Direction side = side(street, beside);
        if (side == null || !beside.isCity || !beside.hasBuilding || beside.cityLevel != street.cityLevel || !beside.isValidFloor(0) || street.getMaxHighwayLevel() >= 0) return null;
        String named = beside.getFloor(0).getMetaString("wall_" + letter(side.getOpposite()));
        return named == null ? null : AssetRegistries.PARTS.getOrThrow(street.provider.getWorld(), named);
    }

    /**
     * What goes over the square in which two frontages meet, at a bend or the end of a narrow street, drawn for the north-western
     * one: the things of both would stand in each other, and before a door that is in the last blocks of a house.
     */
    @Nullable
    public static BuildingPart corner(BuildingInfo street, Direction first, Direction second) {
        if (street.isPrimaryRoad() || of(street, first.get(street)) == null || of(street, second.get(street)) == null) return null;
        List<String> parts = kind(street, "corner", "lane");
        if (parts.isEmpty()) return null;
        int pick = Seeds.frontage(street.provider.getSeed(), street.coord.chunkX(), street.coord.chunkZ(), 4 + first.ordinal()).nextInt(parts.size());
        return AssetRegistries.PARTS.getOrThrow(street.provider.getWorld(), parts.get(pick));
    }

    @Nullable
    private static Direction side(BuildingInfo street, BuildingInfo beside) {
        for (Direction side : Direction.VALUES) if (side.get(street).coord.equals(beside.coord)) return side;
        return null;
    }

    static char letter(Direction side) {
        return switch (side) {
            case XMIN -> 'w';
            case XMAX -> 'e';
            case ZMIN -> 'n';
            case ZMAX -> 's';
        };
    }

    /** The parts there are of a kind, which the data packs of a world say. */
    private static List<String> kind(BuildingInfo street, String what, String width) {
        String start = "front/" + what + "_" + width + "_";
        List<String> known = street.provider instanceof Land.Keeper keeper ? keeper.apoc_city$land().fronts.get(start) : null;
        if (known != null) return known;
        List<String> parts = street.provider.getWorld().registryAccess().registryOrThrow(CustomRegistries.PART_REGISTRY_KEY).keySet().stream()
                .filter(id -> id.getNamespace().equals(ApocCity.MODID) && id.getPath().startsWith(start)).map(ResourceLocation::toString).sorted().toList();
        if (street.provider instanceof Land.Keeper keeper) keeper.apoc_city$land().fronts.put(start, parts);
        return parts;
    }
}

package dev.apoc.city.lost;

import javax.annotation.Nullable;
import mcjty.lostcities.worldgen.lost.BuildingInfo;
import mcjty.lostcities.worldgen.lost.Direction;

/** How streets get from one level of a town to the next. */
public final class Climbs {
    private Climbs() {}

    /** The way a street climbs all along its lot: to the one road beside it that is a level higher, from the road opposite. */
    @Nullable
    public static Direction slope(BuildingInfo here) {
        if (!here.doesRoadExtendTo()) return null;
        Direction up = null;
        for (Direction side : Direction.VALUES) {
            BuildingInfo next = side.get(here);
            if (!next.doesRoadExtendTo() || next.cityLevel != here.cityLevel + 1) continue;
            if (up != null) return null;
            up = side;
        }
        if (up == null) return null;
        BuildingInfo from = up.getOpposite().get(here);
        if (!from.doesRoadExtendTo() || from.cityLevel > here.cityLevel) return null;
        for (Direction side : Direction.VALUES) if (side.getOrientation() != up.getOrientation() && side.get(here).doesRoadExtendTo()) return null;
        return up;
    }

    /** The side on which steps lead up a wall from a street: to another street, or else to an open lot. */
    @Nullable
    public static Direction steps(BuildingInfo here) {
        if (!here.doesRoadExtendTo() || slope(here) != null) return null;
        Direction yard = null;
        for (Direction side : Direction.VALUES) {
            BuildingInfo next = side.get(here);
            if (!next.isCity || next.hasBuilding || next.cityLevel != here.cityLevel + 1) continue;
            if (next.doesRoadExtendTo()) return side;
            yard = side;
        }
        return yard;
    }

    /** Whether one gets from a street up to what lies on that side of it, or down from there: nothing else is to stand in the way. */
    static boolean leads(BuildingInfo here, Direction side) {
        BuildingInfo next = side.get(here);
        if (slope(here) == side || steps(here) == side) return true;
        return next.isCity && !next.hasBuilding && (slope(next) == side.getOpposite() || steps(next) == side.getOpposite());
    }
}

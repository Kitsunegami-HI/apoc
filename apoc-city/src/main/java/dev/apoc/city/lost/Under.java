package dev.apoc.city.lost;

import mcjty.lostcities.worldgen.LostCityTerrainFeature;
import mcjty.lostcities.worldgen.lost.BuildingInfo;
import mcjty.lostcities.worldgen.lost.Transform;
import mcjty.lostcities.worldgen.lost.cityassets.AssetRegistries;
import mcjty.lostcities.worldgen.lost.cityassets.BuildingPart;

/**
 * What lies on the ground under a highway. The Lost Cities knows only columns there, the same all the way down. A part of a
 * deck may name another part, {@code under}: it comes on the street below, from its surface up to the deck, turned as the
 * deck is, and carries that by itself. Only where the deck is as high over a street of the town as both were drawn for.
 */
public final class Under {
    /** The storeys from the street to the deck. */
    private static final int STOREYS = 2;
    /** A character of the palette that is air: columns of it are none. */
    public static final Character NO_COLUMNS = ' ';

    private Under() {}

    public static boolean lay(LostCityTerrainFeature feature, BuildingInfo info, int level, Transform turn, BuildingPart deck) {
        String under = deck.getMetaString("under");
        int ground = info.getCityGroundLevel();
        if (under == null || !info.isCity || info.hasBuilding || info.groundLevel + level * 6 != ground + STOREYS * 6) return false;
        feature.generatePart(info, AssetRegistries.PARTS.getOrThrow(info.provider.getWorld(), under), turn, 0, ground + 1, 0, LostCityTerrainFeature.HardAirSetting.AIR);
        return true;
    }
}

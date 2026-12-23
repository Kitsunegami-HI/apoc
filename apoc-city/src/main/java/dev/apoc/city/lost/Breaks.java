package dev.apoc.city.lost;

import java.util.List;
import mcjty.lostcities.worldgen.lost.BuildingInfo;
import mcjty.lostcities.worldgen.lost.Transform;
import mcjty.lostcities.worldgen.lost.cityassets.AssetRegistries;

/**
 * Where a highway has come down. Drawn for each chunk by itself, the broken decks stood next to each other in one place and
 * nowhere in the next: here a road along one axis breaks once in every {@link #EVERY} chunks, never in two places seen at once,
 * and is whole between. A deck that is broken says so ({@code broken}).
 */
public final class Breaks {
    /** Chunks along a highway with one break in them. */
    public static final int EVERY = 10;
    /** A break lies within this many chunks in the middle of its stretch, so two are at least EVERY - ROOM + 1 apart. */
    private static final int ROOM = 3;

    private Breaks() {}

    public static boolean at(long seed, int chunkX, int chunkZ, boolean alongX) {
        int along = alongX ? chunkX : chunkZ;
        int stretch = Math.floorDiv(along, EVERY);
        return Math.floorMod(along, EVERY) == (EVERY - ROOM) / 2 + Seeds.highway(seed, stretch, alongX).nextInt(ROOM);
    }

    /** Of the decks a style has for a place, those that are broken or those that are whole; all of them if that leaves none. */
    public static List<String> decks(BuildingInfo info, Transform turn, List<String> all) {
        boolean broken = at(info.provider.getSeed(), info.coord.chunkX(), info.coord.chunkZ(), turn == Transform.ROTATE_NONE || turn == Transform.ROTATE_180);
        List<String> fit = all.stream().filter(name -> AssetRegistries.PARTS.getOrThrow(info.provider.getWorld(), name).getMetaBoolean("broken") == broken).toList();
        return fit.isEmpty() ? all : fit;
    }
}

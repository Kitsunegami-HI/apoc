package dev.apoc.land.place;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.IntBinaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;

/** Places made up for a test, a word at a time. */
final class Made {
    static final int SEA = 62;
    private final List<Place.Part> parts = new ArrayList<>();
    private Place.Size size = Place.Size.SMALL;
    private Place.Kind kind = Place.Kind.LEVEL;
    private int slope = 6, spread = 24, rise, most, side = 5, dig = 4;
    private boolean high;
    private Optional<Place.Water> water = Optional.empty();
    private Optional<Place.Open> open = Optional.empty();

    /** Level ground, uneven by {@code slope} at most. */
    static Made level(int slope) {
        Made m = new Made();
        m.slope = slope;
        return m;
    }

    static Made slope(int least, int most, int side, int dig) {
        Made m = new Made();
        m.kind = Place.Kind.SLOPE;
        m.slope = 0;
        m.rise = least;
        m.most = most;
        m.side = side;
        m.dig = dig;
        return m;
    }

    Made part(int x, int z, int wide, int deep, Place.Seat seat, Direction... walls) {
        return part(x, z, Place.Rim.level(wide, deep), seat, false, walls);
    }

    Made part(int x, int z, Place.Rim rim, Place.Seat seat, boolean optional, Direction... walls) {
        parts.add(new Place.Part(List.of(new Place.Template(ResourceLocation.parse("test:part"), 1, Optional.empty(), rim)), new BlockPos(x, 0, z), seat, 1, List.of(walls), List.of(0, 0), Optional.empty(), optional));
        return this;
    }

    Made size(Place.Size size) {
        this.size = size;
        return this;
    }

    Made spread(int spread) {
        this.spread = spread;
        return this;
    }

    Made high() {
        high = true;
        return this;
    }

    Made water(float least, float most, int deep) {
        water = Optional.of(new Place.Water(least, most, deep));
        return this;
    }

    Made open(Direction side, int from, int to, int below) {
        open = Optional.of(new Place.Open(Optional.ofNullable(side), from, to, below, false));
        return this;
    }

    Made sea(Direction side, int from, int to) {
        open = Optional.of(new Place.Open(Optional.ofNullable(side), from, to, 0, true));
        return this;
    }

    Place place() {
        return new Place(size, Map.of(), new Place.Site(kind, slope, spread, List.of(rise, most), side, dig, water, high, open, Optional.empty()), List.copyOf(parts), Place.Trees.OFF, List.of(), List.of(), List.of(), List.of(), false, Optional.empty(), List.of(), Optional.empty(), List.of(), List.of());
    }

    static Ground ground(IntBinaryOperator height) {
        return Ground.made(height, SEA);
    }

    /** The rim of a template 28 by 48 that climbs 9: level for 16 at its foot and on top, one in two or so between. */
    static Place.Rim climbing() {
        int[] north = new int[28], south = new int[28], side = new int[48];
        java.util.Arrays.fill(north, 9);
        for (int z = 0; z < 48; z++) side[z] = z < 16 ? 9 : z >= 34 ? 0 : (34 - z) / 2;
        return new Place.Rim(north, side, south, side);
    }
}

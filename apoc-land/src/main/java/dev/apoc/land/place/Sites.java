package dev.apoc.land.place;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * Finds the ground a place wants ({@link Place.Site}). First over a whole cell by the climate alone, which costs next to
 * nothing; then each good spot, the best first, on the true ground.
 */
public final class Sites {
    /** The height of a part that is left out. */
    public static final int OUT = Integer.MIN_VALUE;
    /** So far apart are the spots tried in a cell, and the columns looked at in one by the climate alone; and on the true ground. */
    static final int NET = 8, STEP = 4;
    /** By so much a spot may be off by the climate alone, which is not sure of the last blocks. */
    private static final int LOOSE = 3;
    /** How many spots of a cell are kept, and how far they are apart. */
    private static final int MOST = 32, APART = 16;
    /** How uneven the ground under a part may be that is else left out. */
    private static final int UNEVEN = 5;
    /** Of so many looks at the open land before a place all but this many have to find it low. */
    private static final int LOOKS = 10, HIGHER = 3;

    private Sites() {}

    /**
     * A spot that will do.
     *
     * @param seats the height of y 0 for each part, or {@link #OUT}
     * @param worst what is against it: the least is the best
     * @param off   how far its edges are off the land at most
     */
    public record Found(Frame frame, int[] seats, double worst, int off) {
        /** The height its whole frame goes by: that of the first part there is. */
        public int y() {
            return Arrays.stream(seats).filter(y -> y != OUT).findFirst().orElseThrow();
        }

        /** How far round it the land is made to meet it. */
        public int bank() {
            return Math.min(Rims.BANK, off + 3);
        }
    }

    /** The spots of a cell of {@code cell} blocks from {@code west, north} on, {@code margin} inside it, that look as if they would do, the best first; of those alike the {@code dice} choose. */
    static List<Found> sweep(Place place, int west, int north, Ground rough, long dice) {
        List<Found> all = new ArrayList<>();
        int margin = place.size().margin, cell = place.size().cell;
        for (Rotation turn : Rotation.values()) {
            boolean across = turn == Rotation.CLOCKWISE_90 || turn == Rotation.COUNTERCLOCKWISE_90;
            int wide = across ? place.deep() : place.wide(), deep = across ? place.wide() : place.deep();
            for (int x = west + margin; x + wide <= west + cell - margin; x += NET) for (int z = north + margin; z + deep <= north + cell - margin; z += NET)
                look(place, new Frame(x, z, place.wide(), place.deep(), turn), rough, NET, LOOSE).ifPresent(all::add);
        }
        all.sort(Comparator.comparingDouble(Found::worst).thenComparingLong(f -> it.unimi.dsi.fastutil.HashCommon.murmurHash3(dice ^ f.frame().west() * 0x9E3779B97F4A7C15L ^ f.frame().north() * 0xC2B2AE3D27D4EB4FL ^ f.frame().turn().ordinal())));
        List<Found> best = new ArrayList<>();
        for (Found f : all) {
            if (best.size() == MOST) break;
            if (best.stream().noneMatch(b -> Math.abs(b.frame().west() - f.frame().west()) < APART && Math.abs(b.frame().north() - f.frame().north()) < APART)) best.add(f);
        }
        return best;
    }

    /** Whether that very spot will do on the true ground. */
    public static Optional<Found> look(Place place, Frame frame, Ground ground) {
        return look(place, frame, ground, STEP, 0);
    }

    private static Optional<Found> look(Place place, Frame frame, Ground ground, int step, int loose) {
        Try it = new Try(place, frame, ground, step, loose);
        return it.fits() ? Optional.of(new Found(frame, it.seats, it.worst, it.off)) : Optional.empty();
    }

    /** One look at one spot. */
    private static final class Try {
        final Place place;
        final Place.Site site;
        final Frame frame;
        final Ground ground;
        final int step, loose;
        final int[] seats;
        double worst;
        int off, looks, wet;

        Try(Place place, Frame frame, Ground ground, int step, int loose) {
            this.place = place;
            this.site = place.site();
            this.frame = frame;
            this.ground = ground;
            this.step = step;
            this.loose = loose;
            this.seats = new int[place.parts().size()];
        }

        boolean fits() {
            Arrays.fill(seats, OUT);
            if (site.type() == Place.Kind.SLOPE ? !slope() : !seat(Place.Seat.ONE, site.slope())) return false;
            if (!seat(Place.Seat.WATER, site.slope() == 0 ? site.side() : site.slope()) || !seat(Place.Seat.LOW, site.slope() == 0 ? site.side() : site.slope())) return false;
            for (int i = 0; i < seats.length; i++) if ((place.parts().get(i).seat() == Place.Seat.OWN || place.parts().get(i).optional()) && !own(i)) return false;
            if (Arrays.stream(seats).allMatch(y -> y == OUT) || !together()) return false;
            if (site.water().isPresent() && (wet < site.water().get().least() * looks || wet > site.water().get().most() * looks)) return false;
            if (!edges()) return false;
            if (site.open().isPresent() && !open(site.open().get())) return false;
            if (site.high()) worst = -Arrays.stream(seats).filter(y -> y != OUT).findFirst().orElseThrow();
            return true;
        }

        private int top(int x, int z) {
            return ground.surface(frame.x(x, z), frame.z(x, z));
        }

        /** The lowest and the highest ground under what {@code part} takes, and the highest water on it; null if it is wet where it is not to be, or uneven by more than {@code most}. */
        private int[] under(Place.Part part, int most, int[] so) {
            int west = part.at().getX(), north = part.at().getZ(), wide = part.wide(), deep = part.deep();
            // The corners first: they are the likeliest to differ.
            for (int x : new int[] {0, wide - 1}) for (int z : new int[] {0, deep - 1}) if (!at(west + x, north + z, most, so)) return null;
            for (int x = 0; x < wide; x += step) for (int z = 0; z < deep; z += step) if ((x != 0 || z != 0) && !at(west + x, north + z, most, so)) return null;
            return so;
        }

        private boolean at(int x, int z, int most, int[] so) {
            int wx = frame.x(x, z), wz = frame.z(x, z), top = ground.surface(wx, wz);
            so[0] = Math.min(so[0], top);
            so[1] = Math.max(so[1], top);
            if (so[1] - so[0] > most + loose) return false;
            looks++;
            if (top > ground.sea() && site.water().isEmpty() || !ground.wet(wx, wz)) return true;
            wet++;
            so[2] = Math.max(so[2], top);
            return site.water().isPresent() && top - ground.floor(wx, wz) <= site.water().get().deep() + loose;
        }

        /** All parts of that seat at one height: midway between the lowest and the highest ground under them, the lowest, or the water's. */
        private boolean seat(Place.Seat seat, int most) {
            int[] so = {Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
            for (Place.Part part : place.parts()) if (part.seat() == seat && part.mast().isEmpty() && !part.optional() && under(part, most, so) == null) return false;
            if (so[0] == Integer.MAX_VALUE) return true;
            if (seat == Place.Seat.WATER && so[2] == Integer.MIN_VALUE) return false;
            int y = switch (seat) {
                case WATER -> so[2];
                case LOW -> so[0];
                default -> Math.floorDiv(so[0] + so[1], 2);
            };
            worst += so[1] - so[0];
            for (int i = 0; i < seats.length; i++) if (place.parts().get(i).seat() == seat) seats[i] = y;
            return true;
        }

        private boolean own(int i) {
            Place.Part part = place.parts().get(i);
            if (part.mast().isPresent()) return true;
            int[] so = {Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
            if (under(part, part.optional() ? UNEVEN : site.slope() == 0 ? site.side() : site.slope(), so) == null) {
                seats[i] = OUT;
                return part.optional();
            }
            if (part.seat() != Place.Seat.OWN) return true;
            seats[i] = Math.floorDiv(so[0] + so[1], 2);
            worst += so[1] - so[0];
            return true;
        }

        /** Its parts not too far apart in height, and no two of them further than the bank between them can climb. */
        private boolean together() {
            int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
            for (int i = 0; i < seats.length; i++) {
                if (seats[i] == OUT) continue;
                low = Math.min(low, seats[i]);
                high = Math.max(high, seats[i]);
                Place.Part a = place.parts().get(i);
                for (int j = 0; j < i; j++) {
                    Place.Part b = place.parts().get(j);
                    if (seats[j] == OUT || seats[j] == seats[i]) continue;
                    int gap = Math.max(gap(a.at().getX(), a.wide(), b.at().getX(), b.wide()), gap(a.at().getZ(), a.deep(), b.at().getZ(), b.deep()));
                    if (Math.abs(seats[i] - seats[j]) > gap + 1 + loose) return false;
                }
            }
            return high - low <= site.spread() + loose;
        }

        /** How many blocks lie between two stretches. */
        private static int gap(int a, int wide, int b, int broad) {
            return Math.max(0, Math.max(a - b - broad, b - a - wide));
        }

        /** The back row so much higher than the front, each row even enough, and the height at which its edges are the least off the land. */
        private boolean slope() {
            int wide = 1, deep = STEP;
            for (Place.Part part : place.parts()) {
                if (part.seat() != Place.Seat.ONE) continue;
                wide = Math.max(wide, part.at().getX() + part.wide());
                deep = Math.max(deep, part.at().getZ() + part.deep());
            }
            double rise = median(0, wide) - median(deep - 1, wide);
            if (rise < site.rise().getFirst() - loose || rise > site.rise().getLast() + loose) return false;
            for (int z = 0; ; z = Math.min(z + step, deep - 1)) {
                int[] so = {Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
                for (int x = 0; ; x = Math.min(x + step, wide - 1)) {
                    if (!at(x, z, site.side(), so)) return false;
                    if (x == wide - 1) break;
                }
                if (z == deep - 1) break;
            }
            // Its edges as they are at y 0.
            for (int i = 0; i < seats.length; i++) if (place.parts().get(i).seat() == Place.Seat.ONE) seats[i] = 0;
            double sum = 0;
            int count = 0;
            for (Rims.Column c : rims()) {
                sum += ground.surface(c.x(), c.z()) - c.y();
                count++;
            }
            int y = (int) Math.round(count == 0 ? median(deep - 1, wide) : sum / count);
            for (int i = 0; i < seats.length; i++) if (seats[i] == 0) seats[i] = y;
            return true;
        }

        /** The middle height of a row and the one three further in. */
        private double median(int z, int wide) {
            List<Integer> row = new ArrayList<>();
            for (int in = 0; in < STEP; in += STEP - 1) for (int x = 0; x < wide; x += step) row.add(top(x, z == 0 ? in : z - in));
            row.sort(null);
            return (row.get((row.size() - 1) / 2) + row.get(row.size() / 2)) / 2.0;
        }

        /** Every so many of its edge columns, and the last. */
        private List<Rims.Column> rims() {
            List<Rims.Column> all = new Rims(place, frame, seats, new int[seats.length]).columns(), some = new ArrayList<>();
            for (int i = 0; i < all.size(); i++) if (i % step == 0 || i == all.size() - 1) some.add(all.get(i));
            return some;
        }

        /** How far its edges are off the land; on a slope no further than it says. */
        private boolean edges() {
            double squares = 0;
            int count = 0;
            for (Rims.Column c : rims()) {
                int by = Math.abs(ground.surface(c.x(), c.z()) - c.y());
                if (site.type() == Place.Kind.SLOPE && by > site.dig() + loose) return false;
                off = Math.max(off, by);
                squares += by * by;
                count++;
            }
            if (site.type() == Place.Kind.SLOPE) worst += squares / Math.max(1, count);
            return true;
        }

        /** The land low before it, on the side it says or on any; the lower the better. Or water, the more the better. */
        private boolean open(Place.Open open) {
            if (open.wet()) {
                int most = -1;
                for (Direction side : open.side().map(List::of).orElse(List.of(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST))) most = Math.max(most, water(open, side));
                worst -= most;
                return most >= 0;
            }
            double lowest = Double.MAX_VALUE;
            for (Direction side : open.side().map(List::of).orElse(List.of(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST))) {
                int y = Arrays.stream(seats).filter(s -> s != OUT).findFirst().orElseThrow(), higher = 0;
                double sum = 0;
                for (int i = 0; i < LOOKS && higher <= HIGHER; i++) {
                    int out = open.from() + (open.to() - open.from()) * i / (LOOKS - 1);
                    int x = side == Direction.EAST ? place.wide() - 1 + out : side == Direction.WEST ? -out : place.wide() / 2, z = side == Direction.SOUTH ? place.deep() - 1 + out : side == Direction.NORTH ? -out : place.deep() / 2;
                    int by = top(x, z) - y;
                    if (by > -open.below() + loose) higher++;
                    sum += by;
                }
                if (higher <= HIGHER) lowest = Math.min(lowest, sum / LOOKS);
            }
            if (lowest == Double.MAX_VALUE) return false;
            worst = lowest;
            return true;
        }

        /** How many looks out of that side find water, before its middle and before either end; -1 if it is land before one of them. */
        private int water(Place.Open open, Direction side) {
            int all = 0, along = side.getAxis() == Direction.Axis.Z ? place.wide() : place.deep();
            for (int at : new int[] {along / 2, along / 8, along - 1 - along / 8}) {
                int dry = 0;
                for (int i = 0; i < LOOKS; i++) {
                    int out = open.from() + (open.to() - open.from()) * i / (LOOKS - 1);
                    int x = side == Direction.EAST ? place.wide() - 1 + out : side == Direction.WEST ? -out : at, z = side == Direction.SOUTH ? place.deep() - 1 + out : side == Direction.NORTH ? -out : at;
                    if (!ground.wet(frame.x(x, z), frame.z(x, z)) && ++dry > HIGHER) return -1;
                }
                all += LOOKS - dry;
            }
            return all;
        }
    }
}

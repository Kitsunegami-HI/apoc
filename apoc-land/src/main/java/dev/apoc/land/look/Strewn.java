package dev.apoc.land.look;

import dev.apoc.land.place.Contour;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * What stands in the land and is wider than a column: old trees, and the small things of several blocks a look strews ({@link Look.Pieces}). Each
 * has ground of its own, which is made level for it, and nothing else grows there. Whether there is one, and where, goes by the seed, the noise and
 * the plans of what is built, never by what stands there already: so the chunks round it know of it as well as its own, which puts up
 * all of it, and it is the same whichever of them is first.
 */
final class Strewn {
    /**
     * How far from a chunk the middle of one may be whose ground still reaches into it: from there on nothing is known of the land, as no chunk but the
     * next is there. And how far off one is looked for that others keep off, of those there are many of and of those there are few.
     */
    private static final int NEAR = 8, MANY = 17, FEW = 28;
    /** Of what stands closer than this there are many. */
    private static final int CLOSE = 32;
    /** Half the ground of an old tree, with a column round its roots; and of one of four trunks. */
    private static final int ROOTS = 3, TRUNKS = 1;
    /** How uneven it may be under those, how much lower the ground round the roots, and how deep under made ground what is there is made to be of the land. */
    private static final int UNEVEN = 3, FALL = 3, SOIL = 8;

    /** One that the dice say, before anybody looks at the land. */
    private record One(Look look, @Nullable Look.Stand tree, @Nullable Look.Pieces piece, int every, int x, int z, long dice) {
        /** How far from its middle its ground goes, and how far it may be moved to where the land is more level. */
        int half() {
            return piece != null ? NEAR - 2 : tree.parts().isPresent() ? ROOTS : TRUNKS;
        }

        int moves() {
            return piece != null ? 2 : every < CLOSE ? 1 : 3;
        }

        int room() {
            return piece != null ? piece.room() : tree.room();
        }

        int off(int x, int z) {
            return Math.max(Math.abs(x - this.x), Math.abs(z - this.z));
        }

        /** Whether {@code other} goes before it where there is no room for both: what is rarer does. */
        boolean yields(One other) {
            if (other == this || other.look == look && other.tree == tree && other.piece == piece || other.off(x, z) > half() + other.half() + moves() + other.moves()) return false;
            return other.every != every ? other.every > every : other.dice > dice;
        }
    }

    /**
     * One where it stands.
     *
     * @param foot   the lowest block of its middle over the ground
     * @param ground the columns it takes, and how high the ground of each is to be
     */
    private record Seat(One one, BlockPos foot, Rotation turn, @Nullable Drawn drawn, Map<Long, Integer> ground) {}

    private final WorldGenLevel level;
    private final ChunkPos chunk;
    private final Built built;
    private final Look.Here looks;
    private final Map<Long, Integer> told = new HashMap<>();
    /** Those whose ground may reach into the chunk, and those too far off to tell whether they are there. */
    private final List<Seat> seats = new ArrayList<>();
    private final List<One> off = new ArrayList<>();
    private final Set<Long> taken = new HashSet<>();

    Strewn(WorldGenLevel level, ChunkPos chunk, Built built, Look.Here looks) {
        this.level = level;
        this.chunk = chunk;
        this.built = built;
        this.looks = looks;
        List<One> all = new ArrayList<>();
        for (Look look : looks.all()) {
            for (int i = 0; i < look.trees().size(); i++) {
                Look.Stand s = look.trees().get(i);
                if (s.shape().big()) find(all, look, s, null, i, s.every(), 2 * (s.parts().isPresent() ? ROOTS : TRUNKS) + 3, s.chance(), s.rest(), s.wide());
            }
            for (int i = 0; i < look.pieces().size(); i++) {
                Look.Pieces p = look.pieces().get(i);
                find(all, look, null, p, 100 + i, p.every(), 2 * NEAR, p.chance(), p.rest(), p.wide());
            }
        }
        for (One one : all) {
            if (all.stream().anyMatch(one::yields)) continue;
            if (away(one.x, one.z) > NEAR) {
                off.add(one);
                continue;
            }
            Seat its = one.piece != null ? piece(one) : tree(one);
            if (its == null || !free(its)) continue;
            seats.add(its);
            taken.addAll(its.ground.keySet());
        }
    }

    /** How far outside the chunk a column is. */
    private int away(int x, int z) {
        return Math.max(Math.max(chunk.getMinBlockX() - x, x - chunk.getMaxBlockX()), Math.max(chunk.getMinBlockZ() - z, z - chunk.getMaxBlockZ()));
    }

    /** One in each square of {@code every} blocks, as of all trees, but no two of them closer than {@code apart}. */
    private void find(List<One> all, Look look, @Nullable Look.Stand tree, @Nullable Look.Pieces piece, int n, int every, int apart, float chance, float rest, int wide) {
        long seed = level.getSeed() + 211 * n;
        int far = every < CLOSE ? MANY : FEW, room = Math.max(1, every - apart);
        for (int i = Math.floorDiv(chunk.getMinBlockX() - far, every); i <= Math.floorDiv(chunk.getMaxBlockX() + far, every); i++) for (int k = Math.floorDiv(chunk.getMinBlockZ() - far, every); k <= Math.floorDiv(chunk.getMaxBlockZ() + far, every); k++) {
            long dice = Patches.dice(seed, i, 23, k);
            int x = i * every + (int) (room * Patches.roll(dice, 0)), z = k * every + (int) (room * Patches.roll(dice, 1));
            if (away(x, z) > far || !CoverFeature.thick(seed, x, z, dice, chance, rest, wide) || !looks.off(look, x, z)) continue;
            all.add(new One(look, tree, piece, every, x, z, Patches.dice(level.getSeed() + n, x, 41, z)));
        }
    }

    /** How high the land of a column is, from before anything grew on it. */
    private int told(int x, int z) {
        return told.computeIfAbsent(ChunkPos.asLong(x, z), c -> level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z) > level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z) ? Contour.NONE : Relief.told(level, built, x, z));
    }

    /** The lowest and the highest of these columns; null if one of them is no dry land. */
    private @Nullable int[] span(Iterable<BlockPos> columns, int x, int z) {
        int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
        for (BlockPos c : columns) {
            int y = told(x + c.getX(), z + c.getZ());
            if (y == Contour.NONE) return null;
            low = Math.min(low, y);
            high = Math.max(high, y);
        }
        return new int[] {low, high};
    }

    /** Whether a path that is kept clear runs within {@code half} blocks. */
    private boolean path(Look look, int x, int z, float half) {
        return look.ground().paths().filter(p -> p.step().isPresent() && GroundFeature.path(p, level.getSeed(), x, z) < p.wide() / 2 + half).isPresent();
    }

    /** Where near there an old tree has the most level ground; null if it is nowhere level enough. */
    private @Nullable Seat tree(One one) {
        boolean roots = one.tree.parts().isPresent();
        List<BlockPos> under = new ArrayList<>();
        BlockPos.betweenClosed(roots ? -2 : 0, 0, roots ? -2 : 0, roots ? 2 : 1, 0, roots ? 2 : 1).forEach(c -> under.add(c.immutable()));
        int best = Integer.MAX_VALUE, mx = 0, mz = 0;
        int[] so = null;
        for (int dx = -one.moves(); dx <= one.moves(); dx++) for (int dz = -one.moves(); dz <= one.moves(); dz++) {
            int[] its = span(under, one.x + dx, one.z + dz);
            if (its == null || its[1] - its[0] > UNEVEN || path(one.look, one.x + dx, one.z + dz, one.half() + 1)) continue;
            int worse = 100 * (its[1] - its[0]) + dx * dx + dz * dz;
            if (worse >= best) continue;
            best = worse;
            mx = dx;
            mz = dz;
            so = its;
        }
        if (so == null) return null;
        int x = one.x + mx, z = one.z + mz, y = so[1];
        Map<Long, Integer> ground = new HashMap<>();
        if (!roots) {
            // Each of its trunks goes down to what it stands on.
            for (BlockPos c : under) ground.put(ChunkPos.asLong(x + c.getX(), z + c.getZ()), told(x + c.getX(), z + c.getZ()));
            return new Seat(one, new BlockPos(x, y + 1, z), Rotation.NONE, null, ground);
        }
        // On a slope the hill is cut away by one behind it, and before it the earth its roots hold is as high as they are.
        if (so[1] - so[0] > 1) y--;
        for (int dx = -ROOTS; dx <= ROOTS; dx++) for (int dz = -ROOTS; dz <= ROOTS; dz++) {
            int its = told(x + dx, z + dz);
            boolean round = Math.max(Math.abs(dx), Math.abs(dz)) == ROOTS;
            if (its == Contour.NONE || round && its < y - 1 - FALL) return null;
            if (!round || Math.abs(dx) + Math.abs(dz) < 2 * ROOTS) ground.put(ChunkPos.asLong(x + dx, z + dz), round ? Math.max(its, y - 1) : y);
        }
        if (one.tree.before().isPresent()) {
            Direction to = before(one);
            ground.put(ChunkPos.asLong(x + ROOTS * to.getStepX(), z + ROOTS * to.getStepZ()), y);
        }
        return new Seat(one, new BlockPos(x, y + 1, z), Rotation.NONE, null, ground);
    }

    private static Direction before(One one) {
        return Direction.from2DDataValue((int) (4 * Patches.roll(one.dice, 4)));
    }

    /** A small thing, turned and moved to where the ground under it is most level; null if that is nowhere level enough. */
    private @Nullable Seat piece(One one) {
        ResourceLocation id = one.piece.templates().get((int) (one.piece.templates().size() * Patches.roll(one.dice, 0)));
        int first = (int) (4 * Patches.roll(one.dice, 1)), best = Integer.MAX_VALUE;
        Seat its = null;
        for (int t = 0; t < 4; t++) {
            Rotation turn = Rotation.values()[first + t & 3];
            Drawn drawn = Drawn.of(level, id, turn);
            Set<BlockPos> under = new HashSet<>();
            drawn.blocks().keySet().forEach(at -> under.add(at.atY(0)));
            for (int dx = -one.moves(); dx <= one.moves(); dx++) for (int dz = -one.moves(); dz <= one.moves(); dz++) {
                int[] so = span(under, one.x + dx, one.z + dz);
                if (so == null || so[0] > so[1] || so[1] - so[0] > one.piece.slope() || path(one.look, one.x + dx, one.z + dz, one.half())) continue;
                int worse = 100 * (so[1] - so[0]) + 10 * t + dx * dx + dz * dz;
                if (worse >= best) continue;
                best = worse;
                its = new Seat(one, new BlockPos(one.x + dx, so[1] + 1, one.z + dz), turn, drawn, Map.of());
            }
        }
        return its == null ? null : new Seat(one, its.foot, its.turn, its.drawn, settled(its));
    }

    /** How high the ground of each column of a small thing is to be: what hangs together stands level, as high as most of the land under it; all else on what is there. */
    private Map<Long, Integer> settled(Seat seat) {
        Map<BlockPos, Set<BlockPos>> things = new HashMap<>();
        seat.drawn.blocks().forEach((at, state) -> {
            BlockPos column = at.atY(0);
            Set<BlockPos> its = things.computeIfAbsent(column, c -> new HashSet<>(Set.of(c)));
            if (at.getY() == 0 || !state.blocksMotion()) return;
            for (Direction way : Direction.Plane.HORIZONTAL) {
                BlockState beside = seat.drawn.blocks().get(at.relative(way));
                Set<BlockPos> other = beside != null && beside.blocksMotion() ? things.computeIfAbsent(column.relative(way), c -> new HashSet<>(Set.of(c))) : its;
                if (other == its) continue;
                Set<BlockPos> both = its;
                both.addAll(other);
                both.forEach(c -> things.put(c, both));
                its = both;
            }
        });
        Map<Long, Integer> ground = new HashMap<>();
        for (Set<BlockPos> thing : new HashSet<>(things.values())) {
            Map<Integer, Integer> count = new HashMap<>();
            thing.forEach(c -> count.merge(told(seat.foot.getX() + c.getX(), seat.foot.getZ() + c.getZ()), 1, Integer::sum));
            int y = count.entrySet().stream().max(Comparator.<Map.Entry<Integer, Integer>>comparingInt(Map.Entry::getValue).thenComparingInt(Map.Entry::getKey)).orElseThrow().getKey();
            thing.forEach(c -> ground.put(ChunkPos.asLong(seat.foot.getX() + c.getX(), seat.foot.getZ() + c.getZ()), y));
        }
        return ground;
    }

    /** Whether nothing is built there or will be, by all plans, and it hides nothing one is to see. */
    private boolean free(Seat seat) {
        One one = seat.one;
        int reach = one.tree != null ? Trees.reach(one.tree) : one.half(), high = one.tree != null ? Trees.high(one.tree, one.dice) : seat.drawn.high();
        return built.open(seat.foot, high + 2, reach) && !built.hides(seat.foot, high, reach);
    }

    /** Whether the column is ground of one of them. */
    boolean takes(int x, int z) {
        return taken.contains(ChunkPos.asLong(x, z));
    }

    /** Whether it is or may be: of those too far off nobody can tell. */
    boolean mayTake(int x, int z) {
        return takes(x, z) || off.stream().anyMatch(one -> one.off(x, z) <= one.half() + one.moves());
    }

    /** Whether a tree there would be too near to one of them, or on a path that is kept clear. */
    boolean near(Look look, Look.Stand stand, int x, int z) {
        int more = stand.shape().crown() && stand.shape() != Look.Shape.DEAD ? 1 : Trees.reach(stand);
        for (One one : off) if (one.off(x, z) <= one.half() + one.moves() + one.room() + more) return true;
        for (Seat seat : seats) if (Math.max(Math.abs(x - seat.foot.getX()), Math.abs(z - seat.foot.getZ())) <= seat.one.half() + seat.one.room() + more) return true;
        return path(look, x, z, 0.5f);
    }

    /** Puts up those whose middle is in the chunk. */
    void place() {
        for (Seat seat : seats) if (new ChunkPos(seat.foot).equals(chunk) && lies(seat)) {
            BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
            seat.ground.forEach((c, y) -> level(seat.one.look.ground(), at, ChunkPos.getX(c), ChunkPos.getZ(c), y));
            seat.ground.forEach((c, y) -> bare(seat, at, ChunkPos.getX(c), ChunkPos.getZ(c), y));
            if (seat.one.tree != null) grow(seat);
            else seat.drawn.blocks().forEach((p, state) -> {
                int x = seat.foot.getX() + p.getX(), z = seat.foot.getZ() + p.getZ();
                at.set(x, seat.ground.get(ChunkPos.asLong(x, z)) + p.getY(), z);
                if (state.blocksMotion() || state.canSurvive(level, at)) level.setBlock(at, state, Block.UPDATE_CLIENTS);
            });
        }
    }

    /** Whether the land is as it was told: a town next to it, or a building of another mod's, may have changed it without a word. */
    private boolean lies(Seat seat) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (long c : seat.ground.keySet()) {
            int x = ChunkPos.getX(c), z = ChunkPos.getZ(c), y = told(x, z);
            for (int up = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1; up > y; up--) {
                BlockState there = level.getBlockState(at.set(x, up, z));
                if (!there.is(Trees.TREES) && there.blocksMotion()) return false;
            }
            if (!level.getBlockState(at.set(x, y, z)).is(Built.NATURAL)) return false;
        }
        return true;
    }

    /** Makes the ground of a column as high as it is to be, and all of it under that the land's own, whether that chunk has laid its land already or will. */
    private void level(Look.Ground ground, BlockPos.MutableBlockPos at, int x, int z, int to) {
        int was = told(x, z);
        for (int y = Math.max(to, was) + 1; !level.getBlockState(at.set(x, y, z)).isAir() && !level.getBlockState(at).is(Trees.TREES); y++) level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        if (was == to) return;
        for (int y = was; y > to; y--) level.setBlock(at.set(x, y, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        for (int y = was; y < to; y++) level.setBlock(at.set(x, y, z), ground.under(), Block.UPDATE_CLIENTS);
        for (int y = Math.min(was, to) - 1, last = y - SOIL; y > last; y--) if (level.getBlockState(at.set(x, y, z)).is(GroundFeature.EARTH) || ground.has(level.getBlockState(at))) level.setBlock(at, ground.under(), Block.UPDATE_CLIENTS);
        GroundFeature.cut(level, ground, at, x, to, z, false);
    }

    /** Where a column was cut down, what shows of those beside it is the land's own as well. A chunk that is not made yet sees to that as it lays its land. */
    private void bare(Seat seat, BlockPos.MutableBlockPos at, int x, int z, int to) {
        for (Direction way : Direction.Plane.HORIZONTAL) {
            int bx = x + way.getStepX(), bz = z + way.getStepZ();
            ChunkPos its = new ChunkPos(bx >> 4, bz >> 4);
            if (seat.ground.containsKey(ChunkPos.asLong(bx, bz)) || !its.equals(chunk) && !built.made(its)) continue;
            for (int y = told(x, z); y > to; y--) if (level.getBlockState(at.set(bx, y, bz)).is(GroundFeature.EARTH)) level.setBlock(at, seat.one.look.ground().under(), Block.UPDATE_CLIENTS);
        }
    }

    /** An old tree, and what grows on the ground it holds. */
    private void grow(Seat seat) {
        Look.Stand stand = seat.one.tree;
        Trees.old(level, seat.foot, stand, seat.one.dice, built::shut);
        if (stand.parts().isEmpty()) return;
        stand.before().ifPresent(its -> {
            Direction to = before(seat.one);
            BlockPos at = seat.foot.relative(to, ROOTS);
            seat.one.look.ground().paths().ifPresent(p -> level.setBlock(at.below(), p.block(), Block.UPDATE_CLIENTS));
            its.place(level, at, seat.one.dice, Map.of("facing", to.getSerializedName()));
        });
        seat.ground.keySet().stream().sorted().forEach(c -> {
            BlockPos at = new BlockPos(ChunkPos.getX(c), seat.ground.get(c) + 1, ChunkPos.getZ(c));
            if (!level.getBlockState(at).isAir()) return;
            long dice = Patches.dice(level.getSeed(), at.getX(), 19, at.getZ());
            Growth its = CoverFeature.grown(level, seat.one.look, at, built, null);
            if (its != null) its.place(level, at, dice);
        });
    }
}

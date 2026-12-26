package dev.apoc.city.dressing;

import dev.apoc.city.ApocCity;
import dev.apoc.city.lost.Lot;
import it.unimi.dsi.fastutil.HashCommon;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import mcjty.lostcities.worldgen.IDimensionInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;

/**
 * Grows ivy and weeds over a town and litters it, by the rules of its config, once The Lost Cities has built it. A wall is
 * most often the edge of its chunk and what grows on it is in the next one, which may not be built yet, and would be built
 * over it; so a column is dressed by whichever of the chunks it has to do with is made last. What grows where comes from
 * the place alone ({@link Patches}), so that it does not matter which that is.
 */
public final class TownDressing extends Feature<Dressing> {
    /** What nothing grows up, though it is a wall by its shape: the ground, a tree. */
    static final TagKey<Block> NO_WALL = TagKey.create(Registries.BLOCK, ApocCity.id("no_wall"));
    /** How far a highway goes up or down within a chunk. */
    private static final int RAMP = 7;
    /** How far from a building that has come down its rubble lies; and the furthest that a column is looked round from. */
    private static final int RUBBLE = 3;
    /** The lowest and the highest that something may jut out over the ground to have anything hang from it. */
    private static final int LEAST_ROOM = 3, MOST_ROOM = 24;
    /** The most layers of snow before a door or a low passage: whoever stands on more than two does not fit under its lintel. */
    private static final int DOORSTEP = 2;
    private static final ResourceLocation IVY = ResourceLocation.fromNamespaceAndPath("apoc_facility", "ivy");

    public TownDressing() {
        super(Dressing.CODEC);
    }

    @Override
    public boolean place(FeaturePlaceContext<Dressing> context) {
        ChunkPos here = new ChunkPos(context.origin());
        Work work = new Work(context.level(), context.config(), here);
        boolean any = work.carried();
        if (!work.town()) return any;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        any |= work.vines();
        for (int x = here.getMinBlockX() - RUBBLE; x <= here.getMaxBlockX() + RUBBLE; x++) for (int z = here.getMinBlockZ() - RUBBLE; z <= here.getMaxBlockZ() + RUBBLE; z++) if (work.mine(x, z)) any |= work.dress(at.set(x, 0, z));
        if (context.config().loudspeakers().isPresent()) any |= context.config().loudspeakers().get().raise(context.level(), work.of, here);
        return any;
    }

    /** One chunk's turn. */
    static final class Work {
        private final WorldGenLevel level;
        private final Dressing dressing;
        private final ChunkPos here;
        private final IDimensionInfo of;
        private final Map<ChunkPos, Lot> lots = new HashMap<>();
        private final Map<ChunkPos, Boolean> done = new HashMap<>();

        Work(WorldGenLevel level, Dressing dressing, ChunkPos here) {
            this.level = level;
            this.dressing = dressing;
            this.here = here;
            this.of = Lot.info(level);
        }

        boolean town() {
            return of != null && ChunkPos.rangeClosed(here, 1).anyMatch(c -> lot(c).town());
        }

        private Lot lot(ChunkPos chunk) {
            return lots.computeIfAbsent(chunk, c -> Lot.of(level, of, c));
        }

        private Lot lot(BlockPos pos) {
            return lot(new ChunkPos(pos));
        }

        /** Whether the column is in town, near enough to this chunk to have to do with it, and to no other that is still to be made. */
        boolean mine(int x, int z) {
            if (!lot(new ChunkPos(x >> 4, z >> 4)).town()) return false;
            return ChunkPos.rangeClosed(new ChunkPos(x - RUBBLE >> 4, z - RUBBLE >> 4), new ChunkPos(x + RUBBLE >> 4, z + RUBBLE >> 4)).allMatch(c -> c.equals(here) || done(c));
        }

        private boolean done(ChunkPos chunk) {
            return done.computeIfAbsent(chunk, c -> !(level instanceof WorldGenRegion region) || Lot.done(region, c));
        }

        /** In a jungle the land's own vines, of a bright green, are up every wall before we come: they become what grows here. */
        boolean vines() {
            if (!lot(here).town() || !(BuiltInRegistries.BLOCK.get(IVY) instanceof VineBlock ivy)) return false;
            ChunkAccess chunk = level.getChunk(here.x, here.z);
            boolean any = false;
            for (int i = 0; i < chunk.getSectionsCount(); i++) {
                if (!chunk.getSection(i).maybeHas(state -> state.is(Blocks.VINE))) continue;
                BlockPos low = here.getBlockAt(0, SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(i)), 0);
                for (BlockPos pos : BlockPos.betweenClosed(low, low.offset(15, 15, 15))) {
                    BlockState vine = level.getBlockState(pos);
                    if (vine.is(Blocks.VINE)) any |= level.setBlock(pos, ivy.withPropertiesOf(vine), Block.UPDATE_CLIENTS);
                }
            }
            return any;
        }

        /** A street's bridge and a highway outside the town are drawn with the same weeds as its streets: in the snow they go there too. */
        boolean carried() {
            if (dressing.snow().isEmpty() || of == null || lot(here).town() || !dressing.snow().get().lies(level, here.getBlockAt(8, level.getSeaLevel(), 8))) return false;
            int deck = Lot.carried(level, of, here);
            boolean any = false;
            if (deck != Lot.NO_DECK) for (BlockPos column : BlockPos.betweenClosed(here.getBlockAt(0, 0, 0), here.getBlockAt(15, 0, 15))) any |= dressing.snow().get().turn(level, column, deck);
            return any;
        }

        /** Clears away the ivy of a building that has no wall in the end: the next chunk has none there, or it has come down. */
        private boolean loose(BlockPos column, int ground) {
            boolean any = false;
            for (int y = level.getHeight(Heightmap.Types.WORLD_SURFACE, column.getX(), column.getZ()); y >= ground - 2; y--) {
                BlockPos pos = column.atY(y);
                BlockState ivy = level.getBlockState(pos), over = level.getBlockState(pos.above());
                if (ivy.getBlock() instanceof VineBlock && BuiltInRegistries.BLOCK.getKey(ivy.getBlock()).equals(IVY) && Direction.stream().filter(side -> side != Direction.DOWN && ivy.getValue(VineBlock.getPropertyForFace(side)))
                        .noneMatch(side -> VineBlock.isAcceptableNeighbour(level, pos.relative(side), side) || side != Direction.UP && over.is(ivy.getBlock()) && over.getValue(VineBlock.getPropertyForFace(side)))) {
                    any |= level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
            return any;
        }

        /** Dresses the column: what is on its walls, then one thing on its ground. */
        boolean dress(BlockPos column) {
            Lot lot = lot(column);
            boolean cleared = loose(column, lot.ground()), white = dressing.snow().isPresent() && dressing.snow().get().lies(level, column.atY(lot.ground()));
            if (white) cleared |= dressing.snow().get().turn(level, column, lot.ground());
            BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, column);
            // The game has laid its one layer of snow already: ours comes instead.
            if (white && level.getBlockState(top).is(Blocks.SNOW)) cleared |= level.setBlock(top, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            BlockPos foot = foot(column, lot.ground());
            // Under a street there may be a cellar, and one finds that first.
            if (white && top.getY() <= lot.ground() + 2) foot = top;
            if (white) cleared |= roof(dressing.snow().get(), column, foot);
            if (white) cleared |= freeze(dressing.snow().get(), column, foot);
            // Under a roof one is indoors, but not on a street: there it is an awning, or a highway.
            if (foot == null || lot.building() && level.getHeight(Heightmap.Types.MOTION_BLOCKING, foot.getX(), foot.getZ()) > foot.getY()) return cleared;
            Set<Direction> walls = EnumSet.noneOf(Direction.class);
            for (Direction side : Direction.Plane.HORIZONTAL) if (wall(foot, side)) walls.add(side);
            boolean corner = walls.stream().anyMatch(w -> walls.contains(w.getClockWise()));
            boolean any = cleared, taken = false;
            for (int i = 0; i < dressing.rules().size(); i++) {
                Rule rule = dressing.rules().get(i);
                if (white && !rule.snow()) continue;
                long seed = HashCommon.murmurHash3(level.getSeed() + i);
                if (rule.where() == Rule.Where.OVERHANG) {
                    any |= hang(rule, seed, foot);
                } else if (rule.where().onWall()) {
                    for (Direction wall : walls) any |= rule.where() == Rule.Where.WALL_UP ? up(rule, seed, foot, wall) : down(rule, seed, foot, wall);
                } else if (!taken && here(rule, foot, walls, corner)) {
                    taken = lie(rule, seed, foot, walls, corner);
                    any |= taken;
                }
            }
            if (white && !taken) any |= heap(dressing.snow().get(), foot, walls);
            return any;
        }

        /** What lies on top of a house, or of anything over the street: smooth, and less at its edges, where the wind takes it; so there is hardly any on a wall or a crate. On a highway it is as on a street. */
        private boolean roof(Snowfall snow, BlockPos column, BlockPos foot) {
            BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, column);
            if (foot != null && top.getY() <= foot.getY()) return false;
            int deck = lot(column).deck();
            float deep = deck != Lot.NO_DECK && Math.abs(top.getY() - deck) <= RAMP ? street(top) : 3 + 4 * Patches.waves(level.getSeed() + 71, top.getX(), top.getZ(), 6);
            for (Direction side : Direction.Plane.HORIZONTAL) {
                int next = level.getHeight(Heightmap.Types.MOTION_BLOCKING, top.getX() + side.getStepX(), top.getZ() + side.getStepZ());
                if (next < top.getY()) deep -= 1.6f;
                else if (next > top.getY() + 1) deep += 1.5f;
            }
            return lay(snow, top, deep);
        }

        /** Where one walks and drives: a layer, or two. Nothing can come up out of the ground where it lies deeper. */
        private float street(BlockPos at) {
            return 0.2f + 1.9f * Patches.waves(level.getSeed() + 73, at.getX(), at.getZ(), 7);
        }

        private boolean lay(Snowfall snow, BlockPos at, float deep) {
            return snow.lay(level, at, Direction.Plane.HORIZONTAL.stream().anyMatch(side -> low(at.relative(side))) ? Math.min(deep, DOORSTEP) : deep);
        }

        /** Whether one goes in there and has just room to stand: by a door, or under something two blocks up. */
        private boolean low(BlockPos at) {
            return level.getBlockState(at).is(BlockTags.DOORS) || !level.getBlockState(at).blocksMotion() && !level.getBlockState(at.above()).blocksMotion() && level.getBlockState(at.above(2)).blocksMotion();
        }

        /** On the ground under the open sky: thin where one drives, deep along the walls and in the corners, and round what stands about. */
        private boolean heap(Snowfall snow, BlockPos foot, Set<Direction> walls) {
            if (level.getHeight(Heightmap.Types.MOTION_BLOCKING, foot.getX(), foot.getZ()) > foot.getY() + 1) return false;
            float deep = street(foot), near = 0;
            for (Direction side : Direction.Plane.HORIZONTAL) {
                if (walls.contains(side)) near += 3.2f;
                else if (wall(foot.relative(side), side) || wall(foot.relative(side), side.getClockWise())) near += 0.6f;
                BlockState next = level.getBlockState(foot.relative(side));
                if (!walls.contains(side) && next.blocksMotion() && !next.is(Blocks.SNOW)) near += 2.6f;
            }
            long dice = Patches.dice(level.getSeed() + 89, foot.getX(), 13, foot.getZ());
            if (near == 0 && foot.getY() <= lot(foot).ground() + 1 && level.getBlockState(foot.below()).isFaceSturdy(level, foot.below(), Direction.UP) && Patches.roll(dice, 0) < snow.thin() && snow.sticks().place(level, foot, null, dice)) return true;
            return lay(snow, foot, deep + Math.min(near, 5) * (0.55f + 0.9f * Patches.waves(level.getSeed() + 79, foot.getX(), foot.getZ(), 4)));
        }

        /** Ice under the eave of the highest roof in the column, where it ends, and under what juts out lower down. */
        private boolean freeze(Snowfall snow, BlockPos column, BlockPos foot) {
            BlockPos.MutableBlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, column).below().mutable();
            int least = foot == null ? lot(column).ground() : foot.getY();
            boolean any = false;
            while (at.getY() > least) {
                while (at.getY() > least && !Growth.free(level, at)) at.move(Direction.DOWN);
                BlockPos under = at.above();
                int room = 0;
                while (at.getY() >= least && room < MOST_ROOM && Growth.free(level, at)) {
                    at.move(Direction.DOWN);
                    room++;
                }
                if (room >= LEAST_ROOM) any |= hang(snow, under);
                if (any || room == MOST_ROOM) break;
            }
            return any;
        }

        private boolean hang(Snowfall snow, BlockPos under) {
            if (!level.getBlockState(under).isFaceSturdy(level, under, Direction.DOWN)) return false;
            long dice = Patches.dice(level.getSeed() + 83, under.getX(), under.getY(), under.getZ());
            if (Patches.roll(dice, 0) >= snow.frozen()) return false;
            for (Direction side : Direction.Plane.HORIZONTAL) {
                // Beside the ice itself there is the open sky: under a roof that goes down in steps the next step is there, and that is the loft.
                if (level.getHeight(Heightmap.Types.MOTION_BLOCKING, under.getX() + side.getStepX(), under.getZ() + side.getStepZ()) >= under.getY()) continue;
                int all = snow.ice().stream().mapToInt(Growth::weight).sum(), at = (int) (Patches.roll(dice, 1) * all);
                for (Growth ice : snow.ice()) if ((at -= ice.weight()) < 0) return ice.place(level, under.below(), side.getOpposite(), dice);
            }
            return false;
        }

        /** The first block over the ground one could stand in; null if there is none near the town's level. */
        private BlockPos foot(BlockPos column, int ground) {
            for (int y = ground - 2; y <= ground + 5; y++) {
                BlockPos pos = column.atY(y);
                if (Growth.free(level, pos) && Growth.free(level, pos.above()) && level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)) return pos;
            }
            return null;
        }

        /** Whether {@code pos} is at a wall on that side. */
        private boolean wall(BlockPos pos, Direction side) {
            BlockPos at = pos.relative(side);
            BlockState state = level.getBlockState(at);
            return state.isFaceSturdy(level, at, side.getOpposite()) && !state.is(NO_WALL);
        }

        private float thick(Rule rule, long seed, BlockPos pos, Direction wall) {
            boolean alongX = wall.getAxis() == Direction.Axis.Z;
            long line = (long) (alongX ? pos.getZ() : pos.getX()) << 3 | wall.get2DDataValue();
            return Patches.along(seed, line, alongX ? pos.getX() : pos.getZ(), rule.patch(), rule.chance(wall, byCorner(pos, wall)) * (bank(pos, wall) ? rule.bank() : 1));
        }

        /** Whether what is behind the wall is ground: a street or a lot of the town that lies higher. */
        private boolean bank(BlockPos pos, Direction wall) {
            Lot behind = lot(pos.relative(wall));
            return behind.town() && behind.ground() > lot(pos).ground() && pos.getY() <= behind.ground() + 1;
        }

        /** Whether the wall ends or turns within two blocks. */
        private boolean byCorner(BlockPos pos, Direction wall) {
            for (Direction along : List.of(wall.getClockWise(), wall.getCounterClockWise())) for (int i = 1; i <= 2; i++) if (wall(pos.relative(along, i - 1), along) || !wall(pos.relative(along, i), wall)) return true;
            return false;
        }

        private boolean up(Rule rule, long seed, BlockPos foot, Direction wall) {
            float thick = thick(rule, seed, foot, wall);
            long dice = Patches.dice(seed, foot.getX(), wall.get2DDataValue(), foot.getZ());
            Optional<Growth> thing = thick > 0 ? rule.pick(dice >>> 48) : Optional.empty();
            return thing.isPresent() && grow(thing.get(), foot, wall, Direction.UP, rule.length(thick, Patches.roll(dice, 0)), dice);
        }

        private boolean down(Rule rule, long seed, BlockPos foot, Direction wall) {
            BlockPos over = foot.relative(wall);
            int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, over.getX(), over.getZ()) - 1;
            // Past a railing, or the slabs along the edge of a roof.
            for (int i = 0; i < 3 && !wall(foot.atY(top), wall); i++) top--;
            if (top < foot.getY() + LEAST_ROOM || !wall(foot.atY(top), wall)) return false;
            float thick = thick(rule, seed, foot.atY(top), wall);
            long dice = Patches.dice(seed, foot.getX(), 4 + wall.get2DDataValue(), foot.getZ());
            Optional<Growth> thing = thick > 0 ? rule.pick(dice >>> 48) : Optional.empty();
            return thing.isPresent() && grow(thing.get(), foot.atY(top), wall, Direction.DOWN, rule.length(thick, Patches.roll(dice, 0)), dice);
        }

        /** Along a wall, until it ends or something is in the way. */
        private boolean grow(Growth thing, BlockPos from, Direction wall, Direction way, int length, long dice) {
            int i = 0;
            while (i < length && wall(from.relative(way, i), wall) && thing.place(level, from.relative(way, i), wall, dice)) i++;
            return i > 0;
        }

        private boolean hang(Rule rule, long seed, BlockPos foot) {
            int room = 0;
            while (room < MOST_ROOM && Growth.free(level, foot.above(room))) room++;
            BlockPos under = foot.above(room);
            if (room < LEAST_ROOM || room == MOST_ROOM || !level.getBlockState(under).isFaceSturdy(level, under, Direction.DOWN) || !edge(under)) return false;
            long dice = Patches.dice(seed, foot.getX(), 8, foot.getZ());
            float thick = Patches.across(seed, foot.getX(), foot.getZ(), rule.patch(), rule.chance(null, false));
            Optional<Growth> thing = thick > 0 && Patches.roll(dice, 1) < rule.fill() ? rule.pick(dice >>> 48) : Optional.empty();
            if (thing.isEmpty()) return false;
            int length = Math.min(room - 2, rule.length(thick, Patches.roll(dice, 0))), i = 0;
            while (i < length && thing.get().place(level, under.below(i + 1), null, dice)) i++;
            return i > 0;
        }

        /** Whether what is overhead ends here: next to it is open sky. */
        private boolean edge(BlockPos over) {
            for (Direction side : Direction.Plane.HORIZONTAL) if (level.getHeight(Heightmap.Types.MOTION_BLOCKING, over.getX() + side.getStepX(), over.getZ() + side.getStepZ()) <= over.getY()) return true;
            return false;
        }

        /** Whether the ground here is of the kind of place the rule is for. */
        private boolean here(Rule rule, BlockPos foot, Set<Direction> walls, boolean corner) {
            BlockState ground = level.getBlockState(foot.below());
            if (rule.on().isPresent() && !ground.is(rule.on().get())) return false;
            return switch (rule.where()) {
                case WALL_FOOT -> !walls.isEmpty();
                case CORNER -> corner;
                case OPEN -> walls.isEmpty();
                case ROAD_EDGE -> kerb(foot, ground);
                case RUIN -> rubble(foot);
                case WALL_UP, WALL_DOWN, OVERHANG -> false;
            };
        }

        private boolean kerb(BlockPos foot, BlockState ground) {
            for (Direction side : Direction.Plane.HORIZONTAL) {
                BlockState next = level.getBlockState(foot.below().relative(side));
                if (!next.isAir() && !next.is(ground.getBlock()) && !wall(foot, side)) return true;
            }
            return false;
        }

        private boolean rubble(BlockPos foot) {
            for (Direction side : Direction.Plane.HORIZONTAL) {
                for (int i = 1; i <= RUBBLE; i++) {
                    if (!wall(foot.relative(side, i - 1), side)) continue;
                    if (lot(foot.relative(side, i)).ruined()) return true;
                    break;
                }
            }
            return false;
        }

        private boolean lie(Rule rule, long seed, BlockPos foot, Set<Direction> walls, boolean corner) {
            float chance = walls.isEmpty() ? rule.chance(null, false) : 0;
            for (Direction wall : walls) chance = Math.max(chance, rule.chance(wall, corner));
            float thick = Patches.across(seed, foot.getX(), foot.getZ(), rule.patch(), chance);
            long dice = Patches.dice(seed, foot.getX(), 12, foot.getZ());
            if (thick <= 0 || Patches.roll(dice, 0) >= rule.fill() * (0.35f + 0.65f * thick)) return false;
            return rule.pick(dice >>> 48).filter(t -> t.place(level, foot, null, dice)).isPresent();
        }
    }
}

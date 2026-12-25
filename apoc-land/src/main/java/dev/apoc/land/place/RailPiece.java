package dev.apoc.land.place;

import dev.apoc.land.ApocLand;
import dev.apoc.land.look.CoverFeature;
import dev.apoc.land.look.GroundFeature;
import dev.apoc.land.look.Look;
import dev.apoc.land.look.Patches;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.material.Fluids;

/**
 * A section of a railway as a piece of a structure, or what the road that crosses it takes on one side: the land is made to
 * meet it, then track, bridge, poles, halt, crossing and train are put there. What there is and where is {@link Railway}'s to say;
 * here is only which section it is.
 */
public final class RailPiece extends StructurePiece {
    private static final Map<String, Vec3i> SIZES = Map.of("railcar_end", new Vec3i(3, 3, 4), "railcar_door", new Vec3i(3, 3, 2), "railcar_saloon", new Vec3i(3, 3, 4), "rail_track_snow", new Vec3i(3, 1, 1),
            "rail_bridge", new Vec3i(3, 2, 1), "halt_house", new Vec3i(3, 3, 5), "station_board", new Vec3i(3, 2, 1), "level_crossing_signal_snow", new Vec3i(3, 3, 1), "snow_pole", new Vec3i(1, 4, 1));
    /** From pole to pole, how far they stand from the middle of the track, how many have broken off, and between how many the wires are gone. */
    private static final int POLES = 32, BESIDE = 4;
    private static final float BROKEN = 0.08f, BARE = 0.14f;
    /** From pier to pier of a bridge. */
    private static final int PIERS = 12;
    /** So many blocks before its end the track goes under the snow. */
    private static final int LOST = 9;
    /** How wide the road is to each side of its middle, and where the poles are that show its edge. */
    private static final int LANE = 2, EDGE = 4;
    /** How often there is somebody at a halt, and by a train that stands in the open. */
    private static final float AT_HALT = 0.35f, BY_TRAIN = 0.5f;

    private final Railway.Slot slot;

    private RailPiece(Railway.Slot slot, BoundingBox box) {
        super(ApocLand.RAILS.get(), 0, box);
        this.slot = slot;
    }

    public RailPiece(CompoundTag tag) {
        super(ApocLand.RAILS.get(), tag);
        slot = new Railway.Slot(tag.getInt("Row"), tag.getInt("Section"));
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        tag.putInt("Row", slot.row());
        tag.putInt("Section", slot.i());
    }

    static List<StructurePiece> of(Railway rails, Railway.Section section) {
        BoundingBox box = section.box();
        // The first pole carries the wires of the section before too, be they higher.
        int high = Math.max(box.maxY(), rails.next(section.slot(), -1).map(s -> s.wires() + 1).orElse(box.maxY()));
        int west = rails.next(section.slot(), -1).isPresent() ? 0 : Railway.BANK + 1, east = rails.next(section.slot(), 1).isPresent() ? 0 : Railway.BANK + 1;
        List<StructurePiece> all = new ArrayList<>(List.of(new RailPiece(section.slot(), new BoundingBox(box.minX() - west, box.minY(), box.minZ(), box.maxX() + east, high, box.maxZ()))));
        if (section.kind() == Railway.Kind.CROSSING) for (int way = -1; way <= 1; way += 2) {
            int low = Integer.MAX_VALUE, top = Integer.MIN_VALUE;
            for (int y : section.road()) if (y != Contour.NONE) {
                low = Math.min(low, y);
                top = Math.max(top, y);
            }
            int near = section.line() + way * (Railway.WIDE + 1), far = section.line() + way * Railway.ROAD;
            all.add(new RailPiece(section.slot(), new BoundingBox(section.middle() - EDGE - 2, low, Math.min(near, far), section.middle() + EDGE + 2, top + 5, Math.max(near, far))));
        }
        return all;
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random, BoundingBox chunk, ChunkPos at, BlockPos pivot) {
        Railway rails = Railway.of(level.getLevel());
        rails.section(slot).ifPresent(section -> new Work(level, rails, section, chunk, boundingBox).build());
    }

    /** What is done of it in one chunk. */
    private static final class Work {
        private final WorldGenLevel level;
        private final Railway rails;
        private final Railway.Section its;
        /** Of the chunk that is made what this piece takes. */
        private final BoundingBox here;
        private final int line, start;
        /** From the track toward the platforms: 1 south, -1 north; and that as a direction. */
        private final int side;
        private final Direction toward;
        private final BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();

        Work(WorldGenLevel level, Railway rails, Railway.Section its, BoundingBox chunk, BoundingBox box) {
            this.level = level;
            this.rails = rails;
            this.its = its;
            here = new BoundingBox(Math.max(chunk.minX(), box.minX()), chunk.minY(), Math.max(chunk.minZ(), box.minZ()), Math.min(chunk.maxX(), box.maxX()), chunk.maxY(), Math.min(chunk.maxZ(), box.maxZ()));
            line = its.line();
            start = its.slot().start();
            toward = rails.side(its.slot().row());
            side = toward.getStepZ();
        }

        void build() {
            if (here.minX() > here.maxX() || here.minZ() > here.maxZ()) return;
            Look.Here looks = new Look.Here(level);
            for (int x = here.minX(); x <= here.maxX(); x++) for (int z = here.minZ(); z <= here.maxZ(); z++) {
                int top = GroundFeature.top(level, x, z);
                // Where the game had powder snow the land has ground now, higher than the height it kept.
                while (level.getBlockState(at.set(x, top + 1, z)).is(CoverFeature.GROUND)) top++;
                int to = shaped(x, z, top);
                if (to == Contour.NONE || to == top) continue;
                // Water beside it stays; what the plan did not know of under the track itself is filled.
                if (!level.getFluidState(at.set(x, top + 1, z)).isEmpty() && !(lies(x, z) && to > top)) continue;
                Shaping.meet(level, looks, at, x, z, top, to, false);
            }
            for (int x = Math.max(its.first(), here.minX()); x <= Math.min(its.last(), here.maxX()); x++) track(x);
            poles();
            if (its.kind() == Railway.Kind.HALT) halt();
            if (its.kind() == Railway.Kind.CROSSING) crossing();
            if (its.hasTrain()) train();
        }

        // --- The land ---

        private boolean ground(int x) {
            return there(x).filter(s -> !s.bridged(x)).isPresent();
        }

        /** The section of this line whose track goes through there; none beyond its end. */
        private Optional<Railway.Section> there(int x) {
            return (x >= start && x < start + Railway.SECTION ? Optional.of(its) : rails.next(its.slot(), Math.floorDiv(x, Railway.SECTION) - its.slot().i())).filter(s -> s.laid(x));
        }

        private int height(int x) {
            return there(x).orElse(its).height(x);
        }

        /** Whether the ground of the track itself is there, or that of the halt. */
        private boolean lies(int x, int z) {
            int to = side * (z - line);
            return Math.abs(to) <= 2 && ground(x) || its.kind() == Railway.Kind.HALT && to >= 2 && to <= Railway.HALT && x >= its.middle() - Railway.PLATFORM / 2 && x < its.middle() + Railway.PLATFORM / 2;
        }

        /** How high the land is to be there, {@code top} high before; {@link Contour#NONE} where it stays. */
        private int shaped(int x, int z, int top) {
            double least = Railway.BANK + 0.5;
            int y = Contour.NONE, off = z - line, aside = Math.max(0, Math.abs(off) - 2);
            for (int i = -Railway.BANK; i <= Railway.BANK; i++) {
                double away = Math.hypot(i, aside);
                if (away >= least || !ground(x + i)) continue;
                least = away;
                y = height(x + i);
            }
            if (its.kind() == Railway.Kind.HALT) {
                int m = its.middle(), dx = Math.max(0, Math.max(m - Railway.PLATFORM / 2 - x, x - m - Railway.PLATFORM / 2 + 1)), to = side * off;
                // Under the boards it is as low as the track, behind them as high as they are.
                if (dx == 0 && to >= 2 && to <= 4) return its.height(m);
                double away = Math.hypot(dx, to < 5 ? 5 - to : Math.max(0, to - Railway.HALT));
                if (away < least && to >= 3) {
                    least = away;
                    y = its.height(m) + 1;
                }
            }
            if (its.kind() == Railway.Kind.CROSSING && Math.abs(off) <= Railway.ROAD && its.road()[Railway.ROAD + off] != Contour.NONE) {
                // Beside the track it is level as far as the signals stand.
                double away = Math.max(0, Math.abs(x - its.middle()) - (Math.abs(off) <= 4 ? EDGE + 1 : EDGE));
                if (away <= least) {
                    least = away;
                    y = its.road()[Railway.ROAD + off];
                }
            }
            int far = (int) least, to = y == Contour.NONE ? top : far == 0 ? y : Rims.met(top, y - far, y + far, far, Railway.BANK);
            // Under a bridge the land is what it was; but a hill that comes up beside it does not lie on the rails.
            if (there(x).filter(s -> s.bridged(x)).isPresent()) return Math.min(to, height(x) - 1 + aside);
            return y == Contour.NONE ? y : to;
        }

        // --- What is put there ---

        private static Block block(String id) {
            return BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath("apoc_facility", id)).orElse(null);
        }

        private void put(BlockPos pos, BlockState state) {
            if (here.isInside(pos)) level.setBlock(pos, Rope.with(state, "waterlogged", level.getFluidState(pos).is(Fluids.WATER)), Block.UPDATE_CLIENTS);
        }

        private void put(BlockPos pos, String id, Direction facing) {
            Block block = here.isInside(pos) ? block(id) : null;
            if (block != null) put(pos, Rope.with(block.defaultBlockState(), "facing", facing));
        }

        /** Something of several blocks; {@code corner}: its lowest one in front on the left, as one who looks out of it has it. */
        private void big(String id, BlockPos corner, Direction facing, int variant) {
            MastPart.Big big = new MastPart.Big(id, SIZES.get(id), corner, facing);
            if (!big.box().intersects(here)) return;
            Block block = block(id);
            if (block == null) return;
            BlockState state = Rope.with(block.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, facing), "variant", variant);
            Property<?> part = block.getStateDefinition().getProperty("part");
            for (Comparable<?> n : part.getPossibleValues()) put(big.cell((Integer) n), Rope.with(state, "part", (Integer) n));
        }

        private void drift(int x, int y, int z, int layers) {
            Block block = layers <= 0 ? null : block("snow_drift");
            if (block == null || !here.isInside(at.set(x, y, z)) || !level.getBlockState(at).isAir() || !level.getBlockState(at.below()).isFaceSturdy(level, at.below(), Direction.UP)) return;
            put(at.immutable(), Rope.with(block.defaultBlockState(), "layers", Math.min(8, layers)));
        }

        private float waves(int of, int x, int z, int wide) {
            return Patches.waves(level.getSeed() + 811 + of, x, z, wide);
        }

        /** Where raid brings somebody in once a player comes near, by a chance; his feet are there. Without raid nobody comes. */
        private void somebody(BlockPos pos, int most, float chance) {
            Block marker = here.isInside(pos) ? BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath("apoc_raid", "spawn_marker")).orElse(null) : null;
            if (marker == null || !level.getBlockState(pos).isAir()) return;
            level.setBlock(pos, marker.defaultBlockState(), Block.UPDATE_CLIENTS);
            BlockEntity its = level.getBlockEntity(pos);
            if (its == null) return;
            CompoundTag tag = new CompoundTag();
            ListTag count = new ListTag();
            count.add(IntTag.valueOf(1));
            count.add(IntTag.valueOf(most));
            tag.put("count", count);
            tag.putInt("radius", 3);
            tag.putInt("reach", 96);
            tag.putFloat("chance", chance);
            its.loadWithComponents(tag, level.registryAccess());
        }

        // --- The track ---

        /** How deep the snow lies on the track, in eighths: over each step, where it ends, before and behind the train, and here and there. */
        private int buried(int x) {
            int deep = Mth.ceil((waves(0, x, 7 * line, 21) - 0.76f) / 0.24f * 5);
            for (int i = -4; i <= 3; i++) {
                if (there(x + i).isEmpty() || there(x + i + 1).isEmpty() || height(x + i) == height(x + i + 1)) continue;
                // A step from x + i to the next; on its low side the snow comes up to the high one.
                boolean low = i >= 0 == height(x + i) < height(x + i + 1);
                int away = i >= 0 ? i : -i - 1;
                deep = Math.max(deep, low ? 8 - 2 * away : 5 - 2 * away);
            }
            for (int i = 1; i <= LOST; i++) if (there(x + i).isEmpty() || there(x - i).isEmpty()) deep = Math.max(deep, LOST + 1 - i);
            if (its.hasTrain()) {
                int off = x < its.train() - Railway.TRAIN / 2 ? its.train() - Railway.TRAIN / 2 - x : x - its.train() - Railway.TRAIN / 2 + 1;
                deep = off <= 0 ? 0 : Math.max(deep, 6 - off);
            }
            return its.kind() == Railway.Kind.CROSSING && Math.abs(x - its.middle()) <= LANE + 1 ? 0 : Math.clamp(deep, 0, 8);
        }

        private void track(int x) {
            int y = its.height(x);
            if (its.bridged(x)) {
                big("rail_bridge", new BlockPos(x, y, line - 1), Direction.EAST, 0);
                if (Math.floorMod(x, PIERS) == PIERS / 2) pier(x, y);
                return;
            }
            int deep = buried(x);
            if (deep >= 3) {
                for (int z = -1; z <= 1; z++) drift(x, y + 1, line + z, deep - (z != 0 && Patches.roll(Patches.dice(level.getSeed(), x, 113, line + z), 0) < 0.4f ? 1 : 0));
                for (int z = -2; z <= 2; z += 4) drift(x, y + 1, line + z, deep - 2);
                return;
            }
            float lying = waves(1, x, 5 * line, 27);
            boolean road = its.kind() == Railway.Kind.CROSSING && Math.abs(x - its.middle()) <= LANE;
            big("rail_track_snow", new BlockPos(x, y + 1, line - 1), Direction.EAST, deep > 0 || road ? 2 : lying < 0.42f ? 0 : lying < 0.66f ? 1 : 2);
        }

        /** What a bridge stands on, down to the ground. */
        private void pier(int x, int y) {
            Block block = block("weathered_concrete");
            if (block == null) return;
            for (int z = line - 1; z <= line + 1; z++) for (int down = y - 1; down > y - 32 && here.isInside(at.set(x, down, z)) && !level.getBlockState(at).blocksMotion(); down--) level.setBlock(at, block.defaultBlockState(), Block.UPDATE_CLIENTS);
        }

        // --- Poles and wires ---

        private int wires(int by) {
            return rails.next(its.slot(), by).map(Railway.Section::wires).orElse(Contour.NONE);
        }

        private boolean broken(int x) {
            return Patches.roll(Patches.dice(level.getSeed(), x, 127, line), 0) < BROKEN;
        }

        private void poles() {
            int z = line - side * BESIDE, wires = wires(0), before = wires(-1);
            pole(start, z, before == Contour.NONE ? wires : before, wires);
            pole(start + POLES, z, wires, wires);
            if (rails.next(its.slot(), 1).isEmpty()) pole(start + Railway.SECTION, z, wires, wires);
            for (int from = start; from < start + Railway.SECTION; from += POLES) {
                if (broken(from) || broken(from + POLES) || Patches.roll(Patches.dice(level.getSeed(), from, 131, line), 0) < BARE) continue;
                for (int x = from + 1; x < from + POLES; x++) put(new BlockPos(x, wires, z), "telegraph_wires", Direction.EAST);
            }
        }

        /** One that carries the wires of two sections, be they as high or not. */
        private void pole(int x, int z, int one, int other) {
            if (!here.isInside(at.set(x, one, z))) return;
            int foot = GroundFeature.top(level, x, z) + 1, top = broken(x) ? foot + 1 : Math.max(one, other);
            // Where the land was heaped up the height that is kept is the old one.
            while (level.getBlockState(at.set(x, foot, z)).blocksMotion()) foot++;
            for (int y = foot; y <= top; y++) put(new BlockPos(x, y, z), !broken(x) && (y == one || y == other) ? "telegraph_pole_arms" : "telegraph_pole", Direction.EAST);
        }

        // --- The halt ---

        private void halt() {
            int m = its.middle(), y = its.height(m) + 1, first = m - Railway.PLATFORM / 2;
            Direction out = toward.getOpposite(), along = out.getCounterClockWise();
            for (int x = first; x < first + Railway.PLATFORM; x++) for (int off = 2; off <= 4; off++) put(new BlockPos(x, y, line + side * off), "halt_deck", out);
            // The waiting room has its door on the right of its front, the board is read from the track.
            big("halt_house", new BlockPos(along == Direction.WEST ? m - 5 : m - 1, y + 1, line + side * 7), along, 0);
            big("station_board", new BlockPos(out == Direction.NORTH ? m + 2 : m + 4, y + 1, line + side * 4), out, Math.floorMod(its.slot().stretch(), 3));
            put(new BlockPos(m - 6, y + 1, line + side * 3), "left_suitcase", out);
            somebody(new BlockPos(m + 5, y + 1, line + side * 3), 1, AT_HALT);
            for (int x = first - 1; x <= first + Railway.PLATFORM; x++) for (int off = 5; off <= 9; off++) {
                float deep = waves(2, x, off, 5) * 4 + (off - 7);
                if (off != 5 || x < m - 5 || x > m) drift(x, y + 1, line + side * off, (int) deep);
            }
        }

        // --- The road ---

        private void crossing() {
            int m = its.middle(), y = its.height(m) + 1;
            Block road = block("asphalt_road");
            for (int off = -Railway.ROAD; off <= Railway.ROAD; off++) {
                int high = its.road()[Railway.ROAD + off], z = line + off;
                if (high == Contour.NONE || Math.abs(off) <= 1) continue;
                for (int x = m - LANE; x <= m + LANE; x++) {
                    if (road != null && here.isInside(at.set(x, high, z))) level.setBlock(at, road.defaultBlockState(), Block.UPDATE_CLIENTS);
                    // Two ruts, where somebody drove once more; toward its ends it is gone under the snow, and so is each step.
                    int deep = Math.max((Math.abs(x - m) == 1 ? 0 : 1) + Mth.floor(waves(3, x, z, 6) * 2) - 1 + Math.max(0, Math.abs(off) - 16) / 2, step(off));
                    drift(x, high + 1, z, deep);
                }
                // What a plough threw up.
                for (int way = -1; way <= 1; way += 2) if (Math.abs(off) > 4) for (int k = LANE + 1; k <= EDGE; k++) drift(m + way * k, high + 1, z, (int) (3 + waves(4, m + way * k, z, 5) * 4) - (k == LANE + 1 ? 2 : 0));
            }
            big("level_crossing_signal_snow", new BlockPos(m - 3, y, line + 3), Direction.SOUTH, 0);
            big("level_crossing_signal_snow", new BlockPos(m + 3, y, line - 3), Direction.NORTH, 0);
            for (int way = -1; way <= 1; way += 2) for (int off = 8; off <= Railway.ROAD; off += 8) for (int edge = -1; edge <= 1; edge += 2) {
                int high = its.road()[Railway.ROAD + way * off];
                // Its arrow hangs out over the road.
                if (high != Contour.NONE) stake(m + edge * EDGE, high + 1, line + way * off, edge > 0 ? Direction.WEST : Direction.EAST);
            }
        }

        /** How deep the snow lies on the road there for it goes up a block beside it. */
        private int step(int off) {
            int high = its.road()[Railway.ROAD + off];
            for (int by = 1; by <= 2; by++) for (int way = -1; way <= 1; way += 2)
                if (Math.abs(off + way * by) <= Railway.ROAD && its.road()[Railway.ROAD + off + way * by] > high && its.road()[Railway.ROAD + off + way * by] != Contour.NONE) return by == 1 ? 8 : 4;
            return 0;
        }

        private void stake(int x, int y, int z, Direction over) {
            if (here.isInside(at.set(x, y, z))) level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            big("snow_pole", new BlockPos(x, y, z), over, 0);
        }

        // --- The train ---

        /** Two ends, two vestibules, two saloons. The door that stands open is toward the platforms, and one gets in there over the snow. */
        private void train() {
            Direction front = toward.getCounterClockWise(), back = front.getOpposite();
            int y = its.height(its.train()) + 2, x = front == Direction.EAST ? its.train() + Railway.TRAIN / 2 - 1 : its.train() - Railway.TRAIN / 2;
            BlockPos corner = new BlockPos(x, y, line).relative(front.getClockWise(), -1);
            big("railcar_end", corner, front, 0);
            big("railcar_door", corner.relative(back, 4), front, 0);
            big("railcar_saloon", corner.relative(back, 6), front, 0);
            big("railcar_saloon", corner.relative(back, 10), front, 1);
            big("railcar_door", corner.relative(back, 14), front, 1);
            // The other end looks back along the line.
            big("railcar_end", corner.relative(back, 19).relative(front.getClockWise(), 2), back, 1);
            boolean halt = its.kind() == Railway.Kind.HALT;
            for (int i = 0; i < Railway.TRAIN; i++) for (int way = -1; way <= 1; way += 2) {
                int at = x + i * back.getStepX();
                if (halt && way == side && Math.abs(at - its.middle()) <= Railway.PLATFORM / 2) continue;
                boolean door = way == side && (i == 4 || i == 5);
                int deep = door ? 5 : 3 + (int) (waves(5, at, way, 6) * 5);
                for (int off = 2; off <= 4; off++) drift(at, y - 1, line + way * off, deep - (off - 2) * 2);
            }
            // Out in the open; at the halt there is somebody already, or nobody.
            if (!halt) somebody(new BlockPos(x + 7 * back.getStepX(), y, line + side * 3), 2, BY_TRAIN);
        }
    }
}

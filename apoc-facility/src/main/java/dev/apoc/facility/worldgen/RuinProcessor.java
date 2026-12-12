package dev.apoc.facility.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityBlocks;
import dev.apoc.facility.military.FixedWeaponBlock;
import dev.apoc.facility.military.FloorDecalBlock;
import dev.apoc.facility.military.HorizontalPropBlock;
import dev.apoc.facility.military.IndustrialShelfBlock;
import dev.apoc.facility.military.MilitaryBlocks;
import dev.apoc.facility.military.PowerState;
import dev.apoc.facility.military.SandbagBlock;
import dev.apoc.facility.military.SurfaceDecalBlock;
import dev.apoc.facility.military.TentWallBlock;
import dev.apoc.facility.military.WeaponRackBlock;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.block.state.properties.WallSide;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;

/**
 * Makes a ruin of a building as it is generated, so the overrun ones need no template of their own: lamps and machines
 * dead, weapons wrecked, sandbags torn, doors down, holes in the walls ({@code #apoc_facility:ruin/walls}) with rubble
 * about them, tents and nets in tatters ({@code #apoc_facility:ruin/torn}), glass, papers, scorch marks, bullet holes.
 *
 * <p>A locked room is left as it is: whatever can be reached from outside only through what cannot be broken. So is all
 * that cannot be broken, and everything it has no rule for (containers, say).
 *
 * <p>{@code {"processor_type": "apoc_facility:ruin", "breaches": 3}}: how many holes.
 */
public final class RuinProcessor extends StructureProcessor {
    public static final TagKey<Block> WALLS = TagKey.create(Registries.BLOCK, ApocFacility.id("ruin/walls"));
    public static final TagKey<Block> TORN = TagKey.create(Registries.BLOCK, ApocFacility.id("ruin/torn"));
    public static final TagKey<Block> MOUNTED = TagKey.create(Registries.BLOCK, ApocFacility.id("ruin/mounted"));

    public static final MapCodec<RuinProcessor> CODEC = Codec.intRange(0, 16).optionalFieldOf("breaches", 3).xmap(RuinProcessor::new, p -> p.breaches);

    private final int breaches;

    public RuinProcessor(int breaches) {
        this.breaches = breaches;
    }

    @Override
    public List<StructureBlockInfo> finalizeProcessing(ServerLevelAccessor level, BlockPos offset, BlockPos pos, List<StructureBlockInfo> template,
                                                       List<StructureBlockInfo> placed, StructurePlaceSettings settings) {
        // The building is placed a chunk at a time, and all of it comes by here each time: it must fare the same.
        return template.size() == placed.size() && !template.isEmpty() ? new Ruin(template, placed, RandomSource.create(Mth.getSeed(offset))).of(breaches) : placed;
    }

    @Override
    protected StructureProcessorType<?> getType() {
        return FacilityProcessors.RUIN.get();
    }

    /** One building: its blocks where the template has them, not turned. Cells it has nothing for are the land's. */
    private static final class Ruin {
        private final List<StructureBlockInfo> template, placed;
        private final RandomSource random;
        /** The template's corner, and its size with a margin of one all round. */
        private final int x0, y0, z0, sx, sy, sz;
        private final BlockState[] states;
        /** Whether a cell can be got to from outside. */
        private final boolean[] open;
        private final boolean[] byHole;

        Ruin(List<StructureBlockInfo> template, List<StructureBlockInfo> placed, RandomSource random) {
            this.template = template;
            this.placed = placed;
            this.random = random;
            int ax = Integer.MAX_VALUE, ay = ax, az = ax, bx = Integer.MIN_VALUE, by = bx, bz = bx;
            for (StructureBlockInfo info : template) {
                BlockPos p = info.pos();
                ax = Math.min(ax, p.getX());
                ay = Math.min(ay, p.getY());
                az = Math.min(az, p.getZ());
                bx = Math.max(bx, p.getX());
                by = Math.max(by, p.getY());
                bz = Math.max(bz, p.getZ());
            }
            x0 = ax - 1;
            y0 = ay - 1;
            z0 = az - 1;
            sx = bx - ax + 3;
            sy = by - ay + 3;
            sz = bz - az + 3;
            states = new BlockState[sx * sy * sz];
            open = new boolean[states.length];
            byHole = new boolean[states.length];
            for (int i = 0; i < placed.size(); i++) states[index(template.get(i).pos())] = placed.get(i).state();
            flood();
        }

        private int index(BlockPos p) {
            return p.getX() - x0 + sx * (p.getY() - y0 + sy * (p.getZ() - z0));
        }

        private BlockPos at(int i) {
            return new BlockPos(x0 + i % sx, y0 + i / sx % sy, z0 + i / sx / sy);
        }

        private boolean within(BlockPos p) {
            return p.getX() >= x0 && p.getX() < x0 + sx && p.getY() >= y0 && p.getY() < y0 + sy && p.getZ() >= z0 && p.getZ() < z0 + sz;
        }

        private BlockState get(BlockPos p) {
            return within(p) ? states[index(p)] : null;
        }

        private static boolean unbreakable(BlockState state) {
            return state != null && state.getDestroySpeed(EmptyBlockGetter.INSTANCE, BlockPos.ZERO) < 0;
        }

        private static boolean solid(BlockState state) {
            return state != null && state.isSolidRender(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
        }

        private boolean wall(BlockPos p) {
            BlockState state = get(p);
            return state != null && state.is(WALLS);
        }

        private static boolean free(BlockState state) {
            return state == null || state.isAir();
        }

        /** Out from the margin, through whatever can be broken. */
        private void flood() {
            ArrayDeque<BlockPos> todo = new ArrayDeque<>(List.of(new BlockPos(x0, y0, z0)));
            open[0] = true;
            while (!todo.isEmpty()) {
                BlockPos p = todo.remove();
                for (Direction to : Direction.values()) {
                    BlockPos next = p.relative(to);
                    if (!within(next)) continue;
                    int i = index(next);
                    if (open[i] || unbreakable(states[i])) continue;
                    open[i] = true;
                    todo.add(next);
                }
            }
        }

        private boolean chance(double of) {
            return random.nextDouble() < of;
        }

        List<StructureBlockInfo> of(int breaches) {
            for (int i = 0; i < states.length; i++) if (open[i] && states[i] != null) wreck(i);
            breach(breaches);
            for (int i = 0; i < states.length; i++) if (open[i] && states[i] != null && states[i].isAir()) litter(i);

            List<StructureBlockInfo> out = new ArrayList<>(placed.size());
            for (int i = 0; i < placed.size(); i++) {
                StructureBlockInfo was = placed.get(i);
                BlockState state = states[index(template.get(i).pos())];
                out.add(state == was.state() ? was : new StructureBlockInfo(was.pos(), state, state.is(was.state().getBlock()) ? was.nbt() : null));
            }
            return out;
        }

        /** What has become of one block. */
        private void wreck(int i) {
            BlockState s = states[i];
            if (s.is(TORN) && chance(0.25)) {
                states[i] = Blocks.AIR.defaultBlockState();
                return;
            }
            if (s.is(BlockTags.WOODEN_DOORS) && s.hasProperty(DoorBlock.HALF)) {
                if (s.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER) door(i, s);
                return;
            }
            if (s.hasProperty(PowerState.STATE) && !s.is(FacilityBlocks.SAFEHOUSE_GENERATOR.get())) {
                if (s.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
                    if (s.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.LOWER) {
                        PowerState ruined = chance(0.7) ? PowerState.BROKEN : PowerState.OFF;
                        states[i] = s.setValue(PowerState.STATE, ruined);
                        BlockPos above = at(i).above();
                        BlockState aboveState = get(above);
                        if (aboveState != null && aboveState.is(s.getBlock())
                                && aboveState.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER) {
                            states[index(above)] = aboveState.setValue(PowerState.STATE, ruined);
                        }
                    }
                    return;
                }
                s = s.setValue(PowerState.STATE, chance(0.7) ? PowerState.BROKEN : PowerState.OFF);
            }
            if (s.hasProperty(FixedWeaponBlock.BROKEN)) s = s.setValue(FixedWeaponBlock.BROKEN, chance(0.8));
            if (s.hasProperty(SandbagBlock.DAMAGED)) s = s.setValue(SandbagBlock.DAMAGED, chance(0.7));
            // A stocked one is a container, and those are left as they are.
            if (s.hasProperty(IndustrialShelfBlock.CONDITION) && s.getValue(IndustrialShelfBlock.CONDITION) == IndustrialShelfBlock.Condition.EMPTY && chance(0.5)) {
                s = s.setValue(IndustrialShelfBlock.CONDITION, IndustrialShelfBlock.Condition.COLLAPSED);
            }
            if (s.hasProperty(WeaponRackBlock.DISPLAY)) s = s.setValue(WeaponRackBlock.DISPLAY, WeaponRackBlock.Display.EMPTY);
            if (s.getBlock() instanceof TentWallBlock && chance(0.3)) s = s.setValue(TentWallBlock.OPEN, true);
            states[i] = s;
        }

        /** Down, or standing open. */
        private void door(int lower, BlockState s) {
            BlockPos above = at(lower).above();
            boolean whole = get(above) != null && get(above).is(s.getBlock());
            boolean down = chance(0.7);
            states[lower] = down ? MilitaryBlocks.FALLEN_DOOR.get().defaultBlockState().setValue(HorizontalPropBlock.FACING, s.getValue(DoorBlock.FACING))
                    : s.setValue(DoorBlock.OPEN, true);
            if (whole) states[index(above)] = down ? Blocks.AIR.defaultBlockState() : get(above).setValue(DoorBlock.OPEN, true);
        }

        /** Holes in the walls: round a block of one that has room on both its sides, and more of the wall over it. */
        private void breach(int count) {
            List<BlockPos> walls = new ArrayList<>();
            for (int i = 0; i < states.length; i++) {
                if (!open[i] || states[i] == null || !states[i].is(WALLS)) continue;
                BlockPos p = at(i);
                // A wall, not a post: it goes on to both sides and up.
                boolean across = wall(p.north()) && wall(p.south()) && through(p, Direction.EAST);
                boolean along = wall(p.west()) && wall(p.east()) && through(p, Direction.SOUTH);
                if ((across || along) && wall(p.above())) walls.add(p);
            }
            for (int n = 0; n < count && !walls.isEmpty(); n++) {
                BlockPos middle = walls.get(random.nextInt(walls.size()));
                double radius = 1.9 + 1.2 * random.nextDouble();
                for (BlockPos p : BlockPos.betweenClosed(middle.offset(-5, -5, -5), middle.offset(5, 5, 5))) {
                    if (!within(p)) continue;
                    double d = Math.sqrt(p.distSqr(middle));
                    int i = index(p);
                    if (d <= 5) byHole[i] = true;
                    // A ragged edge; and the floor, which is wall too in places, stays.
                    boolean takes = open[i] && states[i] != null && (states[i].is(WALLS) || states[i].is(MOUNTED));
                    // A ragged edge; and what is under the hole stays, as it may be the floor.
                    if (takes && p.getY() >= middle.getY() && d <= radius + random.nextDouble() * 0.6) knock(p.immutable());
                }
                walls.removeIf(p -> p.distSqr(middle) < 64 || free(get(p)));
            }
        }

        /** Whether there is room on both sides of the wall at {@code p}, which may be two blocks thick. */
        private boolean through(BlockPos p, Direction out) {
            BlockPos one = p.relative(out), other = p.relative(out.getOpposite());
            return free(get(one)) && (free(get(other)) || wall(other) && free(get(other.relative(out.getOpposite()))))
                    || free(get(other)) && wall(one) && free(get(one.relative(out)));
        }

        /** Takes one block out of a wall; what was joined to it is not any more. */
        private void knock(BlockPos p) {
            states[index(p)] = Blocks.AIR.defaultBlockState();
            for (Direction to : Direction.Plane.HORIZONTAL) {
                BlockPos next = p.relative(to);
                BlockState s = get(next);
                if (s == null) continue;
                BooleanProperty joined = PipeBlock.PROPERTY_BY_DIRECTION.get(to.getOpposite());
                EnumProperty<WallSide> side = SIDES.get(to.getOpposite());
                if (s.hasProperty(joined)) states[index(next)] = s.setValue(joined, false);
                else if (s.hasProperty(side)) states[index(next)] = s.setValue(side, WallSide.NONE);
            }
        }

        private static final Map<Direction, EnumProperty<WallSide>> SIDES = Map.of(Direction.NORTH, WallBlock.NORTH_WALL, Direction.EAST, WallBlock.EAST_WALL,
                Direction.SOUTH, WallBlock.SOUTH_WALL, Direction.WEST, WallBlock.WEST_WALL);

        /** What lies about, or marks the walls, in an empty cell. */
        private void litter(int i) {
            BlockPos p = at(i);
            boolean hole = byHole[i];
            if (solid(get(p.below()))) {
                boolean indoors = false;
                for (int up = 1; up <= 6 && !indoors; up++) indoors = solid(get(p.above(up)));
                if (hole && chance(0.22)) {
                    states[i] = MilitaryBlocks.WEATHERED_CONCRETE_SLAB.get().defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
                } else if (chance(hole ? 0.25 : indoors ? 0.08 : 0.04)) {
                    Direction any = Direction.Plane.HORIZONTAL.getRandomDirection(random);
                    double which = random.nextDouble();
                    if (which < 0.15) states[i] = decal(MilitaryBlocks.SURFACE_CRACKS.get(), AttachFace.FLOOR, any);
                    else if (which < 0.6 || !indoors) states[i] = MilitaryBlocks.ASH_SCORCH_DECAL.get().defaultBlockState().setValue(FloorDecalBlock.FACING, any);
                    else if (which < 0.85) states[i] = MilitaryBlocks.SCATTERED_PAPERS.get().defaultBlockState().setValue(FloorDecalBlock.FACING, any);
                    else states[i] = MilitaryBlocks.BROKEN_GLASS_DEBRIS.get().defaultBlockState().setValue(FloorDecalBlock.FACING, any);
                }
                if (!states[i].isAir()) return;
            }
            // Webs in the corners under a ceiling.
            if (solid(get(p.above())) && chance(0.1) && solids(p) >= 2) {
                states[i] = Blocks.COBWEB.defaultBlockState();
                return;
            }
            for (Direction to : Direction.Plane.HORIZONTAL) {
                if (!solid(get(p.relative(to))) || !chance(hole ? 0.15 : 0.04)) continue;
                states[i] = decal(chance(0.8) ? MilitaryBlocks.BULLET_HOLES.get() : MilitaryBlocks.SURFACE_CRACKS.get(), AttachFace.WALL, to.getOpposite());
                return;
            }
        }

        /** How many of the four blocks round {@code p} are solid. */
        private int solids(BlockPos p) {
            return (int) Direction.Plane.HORIZONTAL.stream().filter(to -> solid(get(p.relative(to)))).count();
        }

        private static BlockState decal(Block block, AttachFace face, Direction facing) {
            return block.defaultBlockState().setValue(SurfaceDecalBlock.FACE, face).setValue(SurfaceDecalBlock.FACING, facing);
        }
    }
}

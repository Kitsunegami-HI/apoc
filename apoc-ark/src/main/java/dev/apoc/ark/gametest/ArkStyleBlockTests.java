package dev.apoc.ark.gametest;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.block.ArkBlocks;
import dev.apoc.ark.block.BridgeStation;
import dev.apoc.ark.block.ArkPillarBlock;
import dev.apoc.ark.block.ArkStyleBlocks;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(ApocArk.MODID)
@PrefixGameTestTemplate(false)
public final class ArkStyleBlockTests {
    private static final String ROOM = "gametest/room";

    private ArkStyleBlockTests() {}

    @GameTest(template = ROOM)
    public static void buildersCanFindEveryMaterial(GameTestHelper h) {
        CreativeModeTab tab = BuiltInRegistries.CREATIVE_MODE_TAB.get(ApocArk.id("ark_building"));
        h.assertTrue(tab != null, "missing building tab");
        tab.buildContents(new CreativeModeTab.ItemDisplayParameters(h.getLevel().enabledFeatures(), false, h.getLevel().registryAccess()));
        h.assertTrue(tab.getIconItem().is(ArkStyleBlocks.RUNE_PANEL.get().asItem()), "wrong building tab icon");
        h.assertTrue(ArkStyleBlocks.BUILDING_BLOCKS.size() == 36, "expected 36 building materials and cuts");
        for (var entry : ArkStyleBlocks.BUILDING_BLOCKS) {
            Block block = entry.get();
            h.assertTrue(block.asItem() instanceof BlockItem item && item.getBlock() == block, "missing block item for " + entry.getId());
            h.assertTrue(tab.getDisplayItems().stream().anyMatch(stack -> stack.is(block.asItem())), "missing from building tab: " + entry.getId());
        }
        h.succeed();
    }

    @GameTest(template = ROOM)
    public static void diamondPickRecoversMaterials(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ItemStack pick = new ItemStack(Items.DIAMOND_PICKAXE);
        ItemStack silk = pick.copy();
        silk.enchant(level.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.SILK_TOUCH), 1);
        for (var entry : ArkStyleBlocks.BUILDING_BLOCKS) {
            BlockState state = entry.get().defaultBlockState();
            h.assertTrue(state.is(BlockTags.MINEABLE_WITH_PICKAXE) && pick.isCorrectToolForDrops(state), "pickaxe tag missing for " + state);
            if (state.is(ArkStyleBlocks.GLASS.get()) || state.is(ArkStyleBlocks.GLASS_PANE.get())) {
                checkDrop(h, state, pick, 0);
                checkDrop(h, state, silk, 1);
            } else {
                checkDrop(h, state, pick, 1);
            }
            if (entry.get() instanceof SlabBlock) {
                checkDrop(h, state.setValue(SlabBlock.TYPE, SlabType.TOP), pick, 1);
                checkDrop(h, state.setValue(SlabBlock.TYPE, SlabType.DOUBLE), pick, 2);
            }
        }
        h.succeed();
    }

    private static void checkDrop(GameTestHelper h, BlockState state, ItemStack tool, int expected) {
        List<ItemStack> drops = Block.getDrops(state, h.getLevel(), h.absolutePos(new BlockPos(2, 1, 2)), null, null, tool);
        boolean matches = expected == 0 ? drops.isEmpty()
                : drops.size() == 1 && drops.getFirst().is(state.getBlock().asItem()) && drops.getFirst().getCount() == expected;
        h.assertTrue(matches, state + " dropped " + drops + " with " + tool + ", expected " + expected);
    }

    @GameTest(template = ROOM)
    public static void fixturesGiveLightAndWindowsPassIt(GameTestHelper h) {
        BlockPos pos = h.absolutePos(new BlockPos(2, 1, 2));
        record Light(Block block, int level) {}
        for (Light light : List.of(new Light(ArkStyleBlocks.RUNE_PANEL.get(), 6), new Light(ArkStyleBlocks.COMPASS_TILES.get(), 6),
                new Light(ArkStyleBlocks.LIGHT_PANEL.get(), 15), new Light(ArkStyleBlocks.LAMP.get(), 14))) {
            BlockState state = light.block().defaultBlockState();
            h.assertTrue(state.getLightEmission(h.getLevel(), pos) == light.level(), "wrong light emission for " + state);
        }
        for (Block glass : List.of(ArkStyleBlocks.GLASS.get(), ArkStyleBlocks.GLASS_PANE.get(),
                ArkStyleBlocks.ARCH_SHOULDER.get(), ArkStyleBlocks.ARCH_KEYSTONE.get())) {
            BlockState state = glass.defaultBlockState();
            h.assertTrue(!state.canOcclude() && state.getLightBlock(h.getLevel(), pos) == 0
                    && state.propagatesSkylightDown(h.getLevel(), pos), glass + " blocks the light");
        }
        h.succeed();
    }

    @GameTest(template = ROOM)
    public static void inlaysAndArchesTurnWithTheBuilder(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Player player = h.makeMockPlayer(GameType.CREATIVE);
        BlockPos support = h.absolutePos(new BlockPos(2, 1, 2));
        level.setBlockAndUpdate(support, Blocks.STONE.defaultBlockState());
        for (Block block : List.of(ArkStyleBlocks.STONE_TILES_INLAID.get(), ArkStyleBlocks.STONE_TILES_CORNER.get(),
                ArkStyleBlocks.ARCH_SHOULDER.get(), ArkStyleBlocks.ARCH_KEYSTONE.get())) {
            for (Direction facing : Direction.Plane.HORIZONTAL) {
                player.setYRot(facing.toYRot());
                place(h, player, block, support, Direction.UP);
                BlockState state = level.getBlockState(support.above());
                h.assertTrue(state.getValue(HorizontalDirectionalBlock.FACING) == facing.getOpposite(), "wrong facing for " + state);
                level.removeBlock(support.above(), false);
            }
        }
        h.succeed();
    }

    @GameTest(template = ROOM)
    public static void panesAndRailsConnectOnPlacement(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Player player = h.makeMockPlayer(GameType.CREATIVE);
        BlockPos floor = h.absolutePos(new BlockPos(2, 0, 2));
        for (Block block : List.of(ArkStyleBlocks.GLASS_PANE.get(), ArkStyleBlocks.RAILING.get())) {
            level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(floor.east(), Blocks.STONE.defaultBlockState());
            place(h, player, block, floor, Direction.UP);
            place(h, player, block, floor.east(), Direction.UP);
            BlockPos first = floor.above();
            h.assertTrue(level.getBlockState(first).getValue(IronBarsBlock.EAST), block + " did not join its new neighbour");
            h.assertTrue(level.getBlockState(first.east()).getValue(IronBarsBlock.WEST), block + " was placed without its connection");
            level.removeBlock(first.east(), false);
            h.assertFalse(level.getBlockState(first).getValue(IronBarsBlock.EAST), block + " kept a removed connection");
            level.removeBlock(first, false);
        }
        h.succeed();
    }

    @GameTest(template = ROOM)
    public static void standingLampRestsOnFloorOrTabletop(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Player player = h.makeMockPlayer(GameType.CREATIVE);
        BlockPos support = h.absolutePos(new BlockPos(2, 1, 2));
        for (BlockState top : List.of(ArkStyleBlocks.STONE_TILES.get().defaultBlockState(),
                ArkStyleBlocks.POLISHED_STONE_SLAB.get().defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP))) {
            level.setBlockAndUpdate(support, top);
            place(h, player, ArkStyleBlocks.LAMP.get(), support, Direction.UP);
            level.removeBlock(support, false);
            h.assertTrue(level.getBlockState(support.above()).isAir(), "lamp stayed in the air without its support");
        }
        h.succeed();
    }

    @GameTest(template = ROOM)
    public static void pillarAndDiffuserFollowTheClickedFace(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Player player = h.makeMockPlayer(GameType.CREATIVE);
        BlockPos support = h.absolutePos(new BlockPos(3, 2, 3));
        level.setBlockAndUpdate(support, Blocks.STONE.defaultBlockState());
        for (Direction face : Direction.values()) {
            BlockPos placed = support.relative(face);
            place(h, player, ArkStyleBlocks.PILLAR.get(), support, face);
            h.assertTrue(level.getBlockState(placed).getValue(RotatedPillarBlock.AXIS) == face.getAxis(), "wrong pillar axis on " + face);
            level.removeBlock(placed, false);
            place(h, player, ArkStyleBlocks.LIGHT_PANEL.get(), support, face);
            h.assertTrue(level.getBlockState(placed).getValue(DirectionalBlock.FACING) == face, "wrong diffuser face on " + face);
            level.removeBlock(placed, false);
        }
        h.succeed();
    }

    @GameTest(template = ROOM)
    public static void pillarCollarsFollowTheEndsOfEachRun(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Player player = h.makeMockPlayer(GameType.CREATIVE);
        ArkPillarBlock pillar = ArkStyleBlocks.PILLAR.get();
        BlockPos first = h.absolutePos(new BlockPos(2, 2, 2));
        for (Direction along : List.of(Direction.UP, Direction.EAST, Direction.SOUTH)) {
            BlockPos support = first.relative(along.getOpposite());
            BlockPos middle = first.relative(along);
            BlockPos last = middle.relative(along);
            level.setBlockAndUpdate(support, Blocks.STONE.defaultBlockState());
            place(h, player, pillar, support, along);
            checkEnds(h, level.getBlockState(first), true, true);
            place(h, player, pillar, first, along);
            place(h, player, pillar, middle, along);
            checkEnds(h, level.getBlockState(first), true, false);
            checkEnds(h, level.getBlockState(middle), false, false);
            checkEnds(h, level.getBlockState(last), false, true);

            level.removeBlock(middle, false);
            checkEnds(h, level.getBlockState(first), true, true);
            checkEnds(h, level.getBlockState(last), true, true);
            Direction.Axis across = along == Direction.UP ? Direction.Axis.X : Direction.Axis.Y;
            level.setBlockAndUpdate(middle, pillar.defaultBlockState().setValue(ArkPillarBlock.AXIS, across));
            for (BlockPos pos : List.of(first, middle, last)) checkEnds(h, level.getBlockState(pos), true, true);
            for (BlockPos pos : List.of(support, first, middle, last)) level.removeBlock(pos, false);
        }
        h.succeed();
    }

    @GameTest(template = ROOM)
    public static void pillarCollarsRefreshOnNeighbourUpdatesAndTurnWithStructures(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos middle = h.absolutePos(new BlockPos(3, 2, 3));
        BlockState beam = ArkStyleBlocks.PILLAR.get().defaultBlockState().setValue(ArkPillarBlock.AXIS, Direction.Axis.Z);
        // Simulate a saved row with no end properties, then change a block beside it.
        for (BlockPos pos : List.of(middle.north(), middle, middle.south())) {
            level.setBlock(pos, beam, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
        checkEnds(h, level.getBlockState(middle), true, true);
        level.setBlockAndUpdate(middle.east(), Blocks.STONE.defaultBlockState());
        checkEnds(h, level.getBlockState(middle), false, false);
        BlockState north = level.getBlockState(middle.north());
        checkEnds(h, north, true, false);
        checkEnds(h, north.mirror(Mirror.LEFT_RIGHT), false, true);
        BlockState east = north.rotate(Rotation.CLOCKWISE_90);
        h.assertTrue(east.getValue(ArkPillarBlock.AXIS) == Direction.Axis.X, "beam did not turn east");
        checkEnds(h, east, false, true);
        h.succeed();
    }

    @GameTest(template = ROOM)
    public static void bridgeStationsPlaceAndBreakAsOne(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Player player = h.makeMockPlayer(GameType.CREATIVE);
        BlockPos support = h.absolutePos(new BlockPos(3, 1, 3));
        level.setBlockAndUpdate(support, Blocks.STONE.defaultBlockState());
        BlockPos center = support.above();
        Block table = ArkBlocks.CHART_TABLE.get();
        Block console = ArkBlocks.BRIDGE_CONSOLE.get();
        BlockPos obstruction = center.offset(2, 0, 2);
        level.setBlockAndUpdate(obstruction, Blocks.STONE.defaultBlockState());
        BlockHitResult hit = new BlockHitResult(support.getCenter().add(0, .5, 0), Direction.UP, support, false);
        h.assertTrue(table.getStateForPlacement(new BlockPlaceContext(player, InteractionHand.MAIN_HAND, new ItemStack(table), hit)) == null,
                "would cover an occupied cell");
        level.removeBlock(obstruction, false);
        for (Direction front : Direction.Plane.HORIZONTAL) {
            player.setYRot(front.getOpposite().toYRot());
            for (Block block : List.of(table, console)) {
                place(h, player, block, support, Direction.UP);
                int count = 0;
                for (BlockPos p : BlockPos.betweenClosed(center.offset(-2, 0, -2), center.offset(2, 0, 2))) {
                    if (BridgeStation.connected(level, p)) count++;
                }
                h.assertTrue(count == (block == table ? 25 : 3), "wrong panel count for " + block + " " + front);
                level.removeBlock(center.relative(front.getClockWise()), false);
                for (BlockPos p : BlockPos.betweenClosed(center.offset(-2, 0, -2), center.offset(2, 0, 2))) {
                    h.assertFalse(level.getBlockState(p).getBlock() instanceof BridgeStation, "orphan panel " + p);
                }
            }
        }
        h.succeed();
    }

    private static void checkEnds(GameTestHelper h, BlockState state, boolean negative, boolean positive) {
        h.assertTrue(state.is(ArkStyleBlocks.PILLAR.get()) && state.getValue(ArkPillarBlock.NEGATIVE_END) == negative
                && state.getValue(ArkPillarBlock.POSITIVE_END) == positive, "wrong pillar ends on " + state);
    }

    private static void place(GameTestHelper h, Player player, Block block, BlockPos support, Direction face) {
        ItemStack stack = new ItemStack(block);
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(support).relative(face, 0.5), face, support, false);
        BlockPlaceContext context = new BlockPlaceContext(player, InteractionHand.MAIN_HAND, stack, hit);
        h.assertTrue(((BlockItem) stack.getItem()).place(context).consumesAction(), "could not place " + block + " on " + face);
        h.assertTrue(h.getLevel().getBlockState(support.relative(face)).is(block), "missing placed " + block);
    }
}

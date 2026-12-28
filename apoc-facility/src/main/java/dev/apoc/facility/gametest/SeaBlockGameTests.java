package dev.apoc.facility.gametest;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.kit.BigBlock;
import dev.apoc.facility.kit.PropBlock;
import dev.apoc.facility.land.LandBlocks;
import dev.apoc.facility.military.PowerState;
import dev.apoc.facility.sea.FloatLanternBlock;
import dev.apoc.facility.sea.SeaBlocks;
import dev.apoc.facility.sea.SeaLooks;
import dev.apoc.facility.sea.ThinIceBlock;
import dev.apoc.lib.tag.ApocTags;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** What is out at sea ({@link SeaBlocks}): what each of them does. What holds for all of a kind is in {@link KitBlockGameTests}. */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class SeaBlockGameTests {
    private static final String EMPTY = "gametest/empty", ROOM = "gametest/empty_48", BATCH = "sea_blocks";

    private SeaBlockGameTests() {}

    // --- Thin ice ---

    private static final BlockPos ICE = new BlockPos(24, 6, 24);

    /** A pool five deep and seven wide, thin ice on it from bank to bank, and nobody starts before its chunk ticks: whoever is put down there earlier does not even fall. */
    private static GameTestSequence pool(GameTestHelper h) {
        for (BlockPos at : BlockPos.betweenClosed(ICE.offset(-4, -5, -4), ICE.offset(4, 0, 4))) {
            boolean bank = Math.abs(at.getX() - ICE.getX()) == 4 || Math.abs(at.getZ() - ICE.getZ()) == 4 || at.getY() == ICE.getY() - 5;
            h.setBlock(at, bank ? Blocks.STONE.defaultBlockState() : at.getY() == ICE.getY() ? SeaBlocks.THIN_ICE.get().defaultBlockState() : Blocks.WATER.defaultBlockState());
        }
        return h.startSequence().thenWaitUntil(() -> h.assertTrue(h.getLevel().isPositionEntityTicking(h.absolutePos(ICE)), "nothing ticks here yet"));
    }

    private static int cracks(GameTestHelper h, BlockPos at) {
        BlockState state = h.getBlockState(at);
        h.assertTrue(state.is(SeaBlocks.THIN_ICE), "there is no ice at " + at + " but " + state);
        return state.getValue(ThinIceBlock.CRACKS);
    }

    private static boolean open(GameTestHelper h, BlockPos at) {
        return h.getBlockState(at).is(Blocks.WATER) && h.getBlockState(at).getFluidState().isSource();
    }

    private static LivingEntity husk(GameTestHelper h, double x, double z) {
        LivingEntity husk = h.spawnWithNoFreeWill(EntityType.HUSK, new Vec3(x, ICE.getY() + 1, z));
        husk.setYRot(0);
        return husk;
    }

    /** A monster that stands on it is in the water after four times 0.7 s, and where it stood there is water again; the ice beside it is whole. */
    @GameTest(template = ROOM, batch = BATCH, timeoutTicks = 300)
    public static void thinIceGivesWayUnderAMonster(GameTestHelper h) {
        LivingEntity[] husk = new LivingEntity[1];
        pool(h).thenExecute(() -> husk[0] = husk(h, ICE.getX() + 0.5, ICE.getZ() + 0.5))
                .thenWaitUntil(() -> h.assertTrue(husk[0].onGround(), "it has not come down"))
                .thenIdle(ThinIceBlock.GIVES * 3 + 4).thenExecute(() -> h.assertValueEqual(cracks(h, ICE), 3, "how far it has given way after three times"))
                .thenIdle(ThinIceBlock.GIVES + 6).thenExecute(() -> {
                    h.assertTrue(open(h, ICE), "the ice holds: " + h.getBlockState(ICE));
                    h.assertTrue(husk[0].getY() < h.absolutePos(ICE).getY() + 0.9, "it still stands there");
                    for (Direction side : Direction.Plane.HORIZONTAL) h.assertValueEqual(cracks(h, ICE.relative(side)), 0, "the ice to the " + side);
                }).thenSucceed();
    }

    /** Between two blocks one is held up by neither of them alone: both go together. */
    @GameTest(template = ROOM, batch = BATCH, timeoutTicks = 300)
    public static void thinIceGivesWayUnderAllOfIt(GameTestHelper h) {
        LivingEntity[] husk = new LivingEntity[1];
        pool(h).thenExecute(() -> husk[0] = husk(h, ICE.getX(), ICE.getZ() + 0.5))
                .thenWaitUntil(() -> h.assertTrue(husk[0].onGround(), "it has not come down"))
                .thenIdle(ThinIceBlock.GIVES * 4 + 8).thenExecute(() -> h.assertTrue(open(h, ICE) && open(h, ICE.west()), "it is held up yet: " + h.getBlockState(ICE) + ", " + h.getBlockState(ICE.west())))
                .thenSucceed();
    }

    /** Whoever crouches does it no harm, by the key as players do or by how they hold themselves as companions do, nor whoever lies, awake or senseless, for as long as they like; and what is no creature weighs nothing. */
    @GameTest(template = ROOM, batch = BATCH, timeoutTicks = 300)
    public static void thinIceHoldsWhoeverSneaksOrLies(GameTestHelper h) {
        LivingEntity[] husk = new LivingEntity[4];
        pool(h).thenExecute(() -> {
            husk[0] = husk(h, ICE.getX() + 0.5, ICE.getZ() + 0.5);
            husk[0].setShiftKeyDown(true);
            Pose[] low = {Pose.CROUCHING, Pose.SWIMMING, Pose.SLEEPING};
            for (int i = 0; i < 3; i++) {
                husk[i + 1] = husk(h, ICE.getX() - 1.5, ICE.getZ() - 1.5 + 2 * i);
                husk[i + 1].setPose(low[i]);
            }
            h.spawnItem(Items.ANVIL, new Vec3(ICE.getX() + 2.5, ICE.getY() + 1, ICE.getZ() + 0.5));
        }).thenIdle(ThinIceBlock.GIVES * 5).thenExecute(() -> {
            for (LivingEntity one : husk) h.assertTrue(one.onGround(), one + " (" + one.getPose() + ") is not on it");
            for (BlockPos at : BlockPos.betweenClosed(ICE.offset(-3, 0, -3), ICE.offset(3, 0, 3))) h.assertValueEqual(cracks(h, at), 0, "the ice at " + at);
            husk[0].setShiftKeyDown(false);                             // and now it stands up
        }).thenIdle(ThinIceBlock.GIVES * 4 + 8).thenExecute(() -> h.assertTrue(open(h, ICE), "it holds one who stood up")).thenSucceed();
    }

    /**
     * It holds no player who stays, but one who sneaks; and where he only runs over it, it cracks once behind him, and stays so.
     * The game steps on what is under a player each tick; under this one, whom no connection ticks, the test does.
     */
    @GameTest(template = ROOM, batch = BATCH, timeoutTicks = 300)
    public static void thinIceUnderAPlayer(GameTestHelper h) {
        @SuppressWarnings("removal")
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        BlockPos stays = ICE.offset(-2, 0, 0), sneaks = ICE.offset(0, 0, -2), runs = ICE.offset(2, 0, 0);
        pool(h).thenExecute(() -> {
            step(h, player, sneaks, true);
            step(h, player, runs, false);
            step(h, player, stays, false);
            h.onEachTick(() -> SeaBlocks.THIN_ICE.get().stepOn(h.getLevel(), h.absolutePos(stays), h.getBlockState(stays), player));
        }).thenIdle(ThinIceBlock.GIVES * 4 + 4).thenExecute(() -> {
            try {
                h.assertTrue(open(h, stays), "it holds one who stays: " + h.getBlockState(stays));
                h.assertValueEqual(cracks(h, runs), 1, "the ice he ran over");
                h.assertValueEqual(cracks(h, sneaks), 0, "the ice he sneaked over");
            } finally {
                player.discard();
                h.getLevel().getServer().getPlayerList().remove(player);
            }
        }).thenSucceed();
    }

    private static void step(GameTestHelper h, ServerPlayer player, BlockPos on, boolean sneaking) {
        BlockPos at = h.absolutePos(on);
        player.moveTo(at.getX() + 0.5, at.getY() + 1, at.getZ() + 0.5);
        player.setShiftKeyDown(sneaking);
        player.setOnGround(true);
        SeaBlocks.THIN_ICE.get().stepOn(h.getLevel(), at, h.getBlockState(on), player);
    }

    /** Broken it leaves its water, or nothing where it was put down dry; and snow does not lie on it, nor on black ice, nor does anything melt them. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void iceLeavesTheWaterItLayOn(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Player player = h.makeMockPlayer(GameType.CREATIVE);
        BlockPos at = new BlockPos(1, 2, 1);
        h.setBlock(at.below(), Blocks.STONE);
        for (boolean wet : new boolean[] {true, false}) {
            h.setBlock(at, wet ? Blocks.WATER : Blocks.AIR);
            BlockState ice = putDown(h, player, SeaBlocks.THIN_ICE.get(), at, Direction.NORTH);
            h.assertTrue(ice.is(SeaBlocks.THIN_ICE) && ice.getValue(ThinIceBlock.WATERLOGGED) == wet && ice.getFluidState().is(Fluids.WATER) == wet, (wet ? "on water" : "on land") + " it is " + ice);
            level.destroyBlock(h.absolutePos(at), true);
            h.assertTrue(wet ? open(h, at) : h.getBlockState(at).isAir(), "it left " + h.getBlockState(at));
        }
        for (Block ice : List.of(SeaBlocks.THIN_ICE.get(), SeaBlocks.CLEAR_ICE.get(), SeaBlocks.FLOAT_LANTERN.get())) {
            h.setBlock(at, ice);
            h.assertTrue(!Blocks.SNOW.defaultBlockState().canSurvive(level, h.absolutePos(at.above())), "snow lies on " + ice);
            h.assertTrue(!ice.defaultBlockState().isRandomlyTicking(), ice + " may melt");
        }
        h.succeed();
    }

    /** Whoever digs himself a hole through ice that lies on the sea has it full of water, and so can climb out of it again; over anything else there is nothing left. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void iceDugOutOverWaterLeavesWater(GameTestHelper h) {
        @SuppressWarnings("removal")
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        BlockPos at = new BlockPos(1, 2, 1);
        try {
            for (Block ice : List.of(SeaBlocks.CLEAR_ICE.get(), SeaBlocks.FLOAT_LANTERN.get(), LandBlocks.SHORE_ICE.get())) {
                for (Block under : List.of(Blocks.WATER, Blocks.STONE)) {
                    h.setBlock(at.below(), under);
                    h.setBlock(at, ice);
                    h.assertTrue(player.gameMode.destroyBlock(h.absolutePos(at)), "he cannot dig out " + ice);
                    h.assertTrue(under == Blocks.WATER ? open(h, at) : h.getBlockState(at).isAir(), ice + " over " + under + " left " + h.getBlockState(at));
                }
            }
        } finally {
            player.discard();
            h.getLevel().getServer().getPlayerList().remove(player);
        }
        h.succeed();
    }

    // --- The hatch ---

    /** A room of stone with a hatch in its roof and two blocks of water over all of it. */
    private static void sunkRoom(GameTestHelper h, BlockState hatch) {
        for (BlockPos at : BlockPos.betweenClosed(0, 1, 0, 4, 7, 4)) {
            boolean wall = at.getX() == 0 || at.getX() == 4 || at.getZ() == 0 || at.getZ() == 4 || at.getY() == 1 || at.getY() == 5;
            h.setBlock(at, at.getY() == 5 && at.getX() == 2 && at.getZ() == 2 ? hatch : wall ? Blocks.STONE.defaultBlockState() : at.getY() > 5 ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState());
        }
    }

    /** Water over a hatch stays there, however its lid lies; it opens by hand, and as with the game's doors none comes in then either: one climbs in and out of a dry room. */
    @GameTest(template = EMPTY, batch = BATCH, timeoutTicks = 200)
    public static void aHatchKeepsTheSeaOut(GameTestHelper h) {
        BlockPos at = new BlockPos(2, 5, 2);
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        BlockState shut = SeaBlocks.WATERTIGHT_HATCH.get().defaultBlockState();
        Runnable dry = () -> {
            for (BlockPos in : BlockPos.betweenClosed(1, 2, 1, 3, 4, 3)) h.assertTrue(h.getBlockState(in).isAir(), "there is " + h.getBlockState(in) + " at " + in + " under " + h.getBlockState(at));
            h.assertTrue(h.getBlockState(at).is(SeaBlocks.WATERTIGHT_HATCH) && h.getBlockState(at).getFluidState().isEmpty(), "the hatch is " + h.getBlockState(at));
            h.assertTrue(open(h, at.above()), "the water over it is gone");
        };
        Runnable use = () -> {
            BlockPos hatch = h.absolutePos(at);
            boolean was = h.getBlockState(at).getValue(TrapDoorBlock.OPEN);
            h.getBlockState(at).useWithoutItem(h.getLevel(), player, new BlockHitResult(Vec3.atCenterOf(hatch), Direction.DOWN, hatch, false));
            h.assertTrue(h.getBlockState(at).getValue(TrapDoorBlock.OPEN) != was, "it does not turn by hand");
            h.assertValueEqual(h.getBlockState(at).isLadder(h.getLevel(), hatch, player), !was, "whether one climbs by it");
        };
        GameTestSequence sequence = h.startSequence();
        for (Half half : Half.values()) {
            sequence.thenExecute(() -> sunkRoom(h, shut.setValue(TrapDoorBlock.HALF, half))).thenIdle(30).thenExecute(dry).thenExecute(use).thenIdle(30).thenExecute(dry).thenExecute(use).thenExecute(dry);
        }
        sequence.thenSucceed();
    }

    /** The lid of one in a deck stands up over it, on the side its hinge is, and leaves the whole of the hole; that of one in a floor stands in its own block. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void anOpenHatchLeavesRoom(GameTestHelper h) {
        BlockPos at = h.absolutePos(new BlockPos(1, 1, 1));
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            BlockState open = SeaBlocks.WATERTIGHT_HATCH.get().defaultBlockState().setValue(TrapDoorBlock.OPEN, true).setValue(TrapDoorBlock.FACING, facing);
            AABB deck = open.setValue(TrapDoorBlock.HALF, Half.TOP).getCollisionShape(h.getLevel(), at).bounds(), floor = open.getCollisionShape(h.getLevel(), at).bounds();
            h.assertTrue(deck.minY == 1 && deck.maxY <= 2 && floor.minY == 0 && floor.maxY == 1, "facing " + facing + " the lids are " + deck + " and " + floor);
            for (AABB lid : List.of(deck, floor)) h.assertTrue(lid.getCenter().subtract(0.5, 0, 0.5).dot(Vec3.atLowerCornerOf(facing.getNormal())) < -0.3, "facing " + facing + " the lid is not behind the hole: " + lid);
        }
        h.succeed();
    }

    /** Put down in water, by hand or with a structure, it has none in it; nor does a lantern that is frozen in. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void aHatchTakesNoWaterIn(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos at = new BlockPos(1, 2, 1);
        Player player = h.makeMockPlayer(GameType.CREATIVE);
        h.setBlock(at.below(), Blocks.STONE);
        h.setBlock(at, Blocks.WATER);
        BlockState put = putDown(h, player, SeaBlocks.WATERTIGHT_HATCH.get(), at, Direction.NORTH);
        h.assertTrue(put.is(SeaBlocks.WATERTIGHT_HATCH) && put.getFluidState().isEmpty(), "by hand it is " + put);
        for (Block dry : List.of(SeaBlocks.WATERTIGHT_HATCH.get(), SeaBlocks.FLOAT_LANTERN.get(), SeaBlocks.RADIATOR.get())) {
            StructureTemplate template = new StructureTemplate();
            h.setBlock(at, dry);
            template.fillFromWorld(level, h.absolutePos(at), new Vec3i(1, 1, 1), false, Blocks.STRUCTURE_VOID);
            h.setBlock(at, Blocks.WATER);
            template.placeInWorld(level, h.absolutePos(at), h.absolutePos(at), new StructurePlaceSettings().setLiquidSettings(LiquidSettings.APPLY_WATERLOGGING), RandomSource.create(0), Block.UPDATE_ALL);
            // The radiator is there to show that structures do fill what lets itself be filled.
            h.assertTrue(h.getBlockState(at).is(dry) && h.getBlockState(at).getFluidState().isEmpty() == (dry != SeaBlocks.RADIATOR.get()), "with a structure it is " + h.getBlockState(at));
        }
        h.succeed();
    }

    // --- Fuel ---

    /** Fuel is as it is: of one state, always as bright as anything is, whole to the water round it; and it takes a pickaxe. That it keeps the water over it open is apoc-land's to show. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void fuelShinesAndNeverChanges(GameTestHelper h) {
        Block fuel = SeaBlocks.FUEL_LATTICE.get();
        BlockState state = fuel.defaultBlockState();
        BlockPos at = h.absolutePos(new BlockPos(1, 2, 1));
        h.assertTrue(fuel.getStateDefinition().getPossibleStates().size() == 1 && !state.isRandomlyTicking() && !state.hasBlockEntity(), "it may change: " + fuel.getStateDefinition().getPossibleStates());
        h.assertValueEqual(state.getLightEmission(h.getLevel(), at), 15, "its light");
        h.assertTrue(state.isSolidRender(h.getLevel(), at) && state.is(BlockTags.MINEABLE_WITH_PICKAXE), "it is no whole block, or no pickaxe's");
        h.succeed();
    }

    // --- In the water ---

    /** Puts {@code block} down by its item on what is below {@code at}, for it to face {@code facing}. */
    private static BlockState putDown(GameTestHelper h, Player player, Block block, BlockPos at, Direction facing) {
        player.setYRot(facing.getOpposite().toYRot());
        BlockPos floor = h.absolutePos(at.below());
        ItemStack stack = new ItemStack(block);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        stack.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(floor).add(0, 0.5, 0), Direction.UP, floor, false)));
        return h.getBlockState(at);
    }

    /** Whatever stands in water has it round it, and is still there when that has settled. */
    @GameTest(template = ROOM, batch = BATCH, timeoutTicks = 200)
    public static void whatStandsInWaterStaysThere(GameTestHelper h) {
        Player player = h.makeMockPlayer(GameType.CREATIVE);
        List<Block> all = List.of(SeaBlocks.NAV_BUOY.get(), SeaBlocks.LIFEBOAT.get(), SeaBlocks.SHIP_NAME.get(), SeaBlocks.HAND_AIR_PUMP.get(), LandBlocks.STATION_BOARD.get(),
                SeaBlocks.ROUTE_FLAG.get(), SeaBlocks.RADIATOR.get(), SeaBlocks.FLOAT_LANTERN.get(), SeaBlocks.THIN_ICE.get());
        for (BlockPos at : BlockPos.betweenClosed(1, 1, 1, 46, 5, 9)) {
            boolean bank = at.getX() == 1 || at.getX() == 46 || at.getZ() == 1 || at.getZ() == 9 || at.getY() == 1;
            h.setBlock(at, bank ? Blocks.STONE : Blocks.WATER);
        }
        List<BlockPos> stand = new ArrayList<>();
        for (int i = 0; i < all.size(); i++) {
            BlockPos at = new BlockPos(3 + 5 * i, 2, 3);
            BlockState there = putDown(h, player, all.get(i), at, Direction.NORTH);
            h.assertTrue(there.is(all.get(i)) && there.getFluidState().isSource(), all.get(i) + " went down as " + there);
            stand.add(at);
        }
        h.runAfterDelay(60, () -> {
            for (int i = 0; i < all.size(); i++) {
                BlockState there = h.getBlockState(stand.get(i));
                h.assertTrue(there.is(all.get(i)) && there.getFluidState().isSource(), all.get(i) + " is now " + there);
                if (all.get(i) instanceof BigBlock big) h.assertTrue(big.isWhole(h.getLevel(), h.absolutePos(stand.get(i)), there), big + " is not all there");
            }
            h.succeed();
        });
    }

    /** Let go on water a lantern floats, and one walks and rows through it; found in the ice, that fills its block. One of them is lit, and gives a little light. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void aLanternFloatsOrIsFrozenIn(GameTestHelper h) {
        BlockPos at = new BlockPos(1, 2, 1);
        Player player = h.makeMockPlayer(GameType.CREATIVE);
        h.setBlock(at.below(), Blocks.STONE);
        for (boolean wet : new boolean[] {true, false}) {
            h.setBlock(at, wet ? Blocks.WATER : Blocks.AIR);
            BlockState there = putDown(h, player, SeaBlocks.FLOAT_LANTERN.get(), at, Direction.EAST);
            h.assertTrue(there.is(SeaBlocks.FLOAT_LANTERN) && there.getValue(FloatLanternBlock.FROZEN) != wet && there.getValue(PropBlock.FACING) == Direction.EAST, (wet ? "in water" : "on land") + " it is " + there);
            h.assertTrue(there.getCollisionShape(h.getLevel(), h.absolutePos(at)).isEmpty() == wet && there.isFaceSturdy(h.getLevel(), h.absolutePos(at), Direction.UP) != wet, "one bumps into " + there);
        }
        for (BlockState state : SeaBlocks.FLOAT_LANTERN.get().getStateDefinition().getPossibleStates()) {
            h.assertValueEqual(state.getLightEmission(), state.getValue(FloatLanternBlock.SAYS.property()) == SeaLooks.Lantern.LIT ? 8 : 0, "the light of " + state);
        }
        h.succeed();
    }

    /** A buoy that is on shines from its one lamp, at the top of it; one that is off or broken does not. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void aBuoyHasOneLamp(GameTestHelper h) {
        BigBlock buoy = SeaBlocks.NAV_BUOY.get();
        for (BlockState state : buoy.getStateDefinition().getPossibleStates()) {
            BlockPos cell = buoy.cell(BlockPos.ZERO, Direction.NORTH, state.getValue(buoy.part()));
            boolean lamp = state.getValue(PowerState.STATE) == PowerState.ON && cell.equals(new BlockPos(0, 2, 0));
            h.assertValueEqual(state.getLightEmission(), lamp ? 12 : 0, "the light of " + state);
        }
        h.assertTrue(buoy.defaultBlockState().getValue(PowerState.STATE) == PowerState.ON, "it is put down unlit");
        h.succeed();
    }

    /** Shut when it is put up, a radiator is turned on and off by hand; one that burst is not. It gives no light. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void aRadiatorIsTurnedByHand(GameTestHelper h) {
        BlockPos wall = new BlockPos(1, 2, 1), at = wall.north();
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        h.setBlock(wall, Blocks.STONE);
        ItemStack stack = new ItemStack(SeaBlocks.RADIATOR.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        BlockPos on = h.absolutePos(wall), used = h.absolutePos(at);
        stack.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(on).relative(Direction.NORTH, 0.5), Direction.NORTH, on, false)));
        h.assertTrue(h.getBlockState(at).is(SeaBlocks.RADIATOR) && h.getBlockState(at).getValue(BlockStateProperties.HORIZONTAL_FACING) == Direction.NORTH, "it is put up as " + h.getBlockState(at));
        for (PowerState want : List.of(PowerState.OFF, PowerState.ON, PowerState.OFF)) {
            h.assertTrue(h.getBlockState(at).getValue(PowerState.STATE) == want && h.getBlockState(at).getLightEmission() == 0, "it is " + h.getBlockState(at) + ", not " + want);
            h.getBlockState(at).useWithoutItem(h.getLevel(), player, new BlockHitResult(Vec3.atCenterOf(used), Direction.NORTH, used, false));
        }
        h.setBlock(at, h.getBlockState(at).setValue(PowerState.STATE, PowerState.BROKEN));
        h.getBlockState(at).useWithoutItem(h.getLevel(), player, new BlockHitResult(Vec3.atCenterOf(used), Direction.NORTH, used, false));
        h.assertTrue(h.getBlockState(at).getValue(PowerState.STATE) == PowerState.BROKEN, "a burst one turns on");
        h.succeed();
    }

    /** A hatch goes by the tags of the game's trapdoors, and to those that break doors it is one. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void aHatchIsATrapdoorToAll(GameTestHelper h) {
        BlockState hatch = SeaBlocks.WATERTIGHT_HATCH.get().defaultBlockState();
        h.assertTrue(hatch.is(BlockTags.TRAPDOORS) && hatch.is(ApocTags.Blocks.DOORLIKE) && hatch.is(ApocTags.Blocks.BREAKABLE), "it is not in its tags");
        h.succeed();
    }
}

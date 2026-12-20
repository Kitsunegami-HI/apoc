package dev.apoc.facility.gametest;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityBlocks;
import dev.apoc.facility.FacilityItems;
import dev.apoc.facility.coastal.CoastalBlocks;
import dev.apoc.facility.coastal.FishingSkiffWreckBlock;
import dev.apoc.facility.coastal.PortSignBlock;
import dev.apoc.facility.military.ContainerShellBlockEntity;
import dev.apoc.facility.military.HeavyBunkerDoorBlock;
import dev.apoc.facility.military.IndustrialShelfBlock;
import dev.apoc.facility.military.PowerState;
import dev.apoc.facility.military.PowerStateBlock;
import dev.apoc.facility.security.AccessLock;
import dev.apoc.facility.security.KeycardReaderBlock;
import dev.apoc.facility.security.LockMode;
import dev.apoc.facility.security.SecurityDoorBlock;
import dev.apoc.facility.security.SecurityLockBlockEntity;
import dev.apoc.facility.wreck.WreckVehicleBlock;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** GameTests for Phase-4 architectural indestructible enclosure blocks, industrial/port keycards, and 36 coastal blocks. */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class CoastalBlockGameTests {
    private static final String EMPTY = "gametest/empty", ROOM = "gametest/empty_48", BATCH = "coastal_blocks";

    private CoastalBlockGameTests() {}

    @GameTest(template = EMPTY, batch = BATCH)
    public static void architecturalVaultBlocksAreIndestructibleAndGlassSkipsInnerFaces(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        ItemStack pickaxe = new ItemStack(Items.NETHERITE_PICKAXE);
        BlockPos abs = h.absolutePos(new BlockPos(2, 2, 2));

        List<Block> archBlocks = List.of(
                FacilityBlocks.REINFORCED_SECURITY_GLASS.get(),
                FacilityBlocks.REINFORCED_ARCHITECTURAL_WALL.get(),
                FacilityBlocks.REINFORCED_ARCHITECTURAL_PANEL.get(),
                FacilityBlocks.REINFORCED_ARCHITECTURAL_FLOOR.get(),
                FacilityBlocks.REINFORCED_ARCHITECTURAL_CEILING.get()
        );
        for (Block block : archBlocks) {
            BlockState st = block.defaultBlockState();
            h.assertTrue(st.getDestroySpeed(level, abs) < 0.0f, block + " must be unbreakable");
            h.assertTrue(st.is(BlockTags.WITHER_IMMUNE), block + " must be wither immune");
            h.assertTrue(st.is(BlockTags.DRAGON_IMMUNE), block + " must be dragon immune");
            h.assertFalse(st.isPathfindable(PathComputationType.LAND), block + " must not be pathfindable");
            h.assertTrue(Block.getDrops(st, level, abs, null, player, pickaxe).isEmpty(),
                    block + " must drop nothing");
        }

        BlockState glass = FacilityBlocks.REINFORCED_SECURITY_GLASS.get().defaultBlockState();
        h.assertTrue(glass.skipRendering(glass, Direction.EAST),
                "adjacent reinforced_security_glass must cull shared inner faces");
        h.assertFalse(glass.skipRendering(FacilityBlocks.REINFORCED_ARCHITECTURAL_WALL.get().defaultBlockState(), Direction.EAST),
                "security glass must keep face against solid wall");
        h.succeed();
    }

    @GameTest(template = ROOM, batch = BATCH)
    public static void industrialKeycardsUnlockOnlyMatchingCategories(GameTestHelper h) {
        checkCardPair(h, new BlockPos(4, 2, 4), "industrial_ops",
                FacilityItems.INDUSTRIAL_WORKER_CARD.get(),
                List.of(FacilityItems.INDUSTRIAL_CUSTOMS_CARD.get(), FacilityItems.INDUSTRIAL_MASTER_CARD.get(), FacilityItems.BUNKER_RED_KEYCARD.get()));
        checkCardPair(h, new BlockPos(10, 2, 4), "industrial_customs",
                FacilityItems.INDUSTRIAL_CUSTOMS_CARD.get(),
                List.of(FacilityItems.INDUSTRIAL_WORKER_CARD.get(), FacilityItems.INDUSTRIAL_MASTER_CARD.get(), FacilityItems.BUNKER_RED_KEYCARD.get()));
        checkCardPair(h, new BlockPos(16, 2, 4), "industrial_director",
                FacilityItems.INDUSTRIAL_MASTER_CARD.get(),
                List.of(FacilityItems.INDUSTRIAL_WORKER_CARD.get(), FacilityItems.INDUSTRIAL_CUSTOMS_CARD.get(), FacilityItems.BUNKER_RED_KEYCARD.get()));
        h.succeed();
    }

    @GameTest(template = ROOM, batch = BATCH)
    public static void allCoastalBlocksDropNothingAndBehaveCorrectly(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        ItemStack pickaxe = new ItemStack(Items.NETHERITE_PICKAXE);
        BlockPos abs = h.absolutePos(new BlockPos(2, 2, 2));

        List<Block> blocks = CoastalBlocks.allBlocks();
        h.assertTrue(blocks.size() == 36, "Expected 36 coastal blocks, got " + blocks.size());
        for (Block block : blocks) {
            h.assertTrue(Block.getDrops(block.defaultBlockState(), level, abs, null, player, pickaxe).isEmpty(),
                    block + " must drop nothing");
        }

        // All 9 searchable containers attach ContainerShellBlockEntity and preserve loot mark components
        List<Block> containers = List.of(
                CoastalBlocks.INDUSTRIAL_TOOLBOX.get(),
                CoastalBlocks.MECHANICAL_PARTS_CRATE.get(),
                CoastalBlocks.MARINE_JUNCTION_CABINET.get(),
                CoastalBlocks.SHIPPING_CRATE.get(),
                CoastalBlocks.EXPORT_SUPPLY_PALLET.get(),
                CoastalBlocks.CARGO_RACK.get(),
                CoastalBlocks.CREW_LOCKER.get(),
                CoastalBlocks.CUSTOMS_FILE_CABINET.get(),
                CoastalBlocks.CONTRABAND_CASE.get()
        );
        for (int i = 0; i < containers.size(); i++) {
            BlockPos cp = new BlockPos(2 + i, 2, 10);
            h.setBlock(cp, containers.get(i).defaultBlockState());
            DataComponentMap mark = DataComponentMap.builder().set(DataComponents.CUSTOM_NAME, Component.literal("cargo-" + i)).build();
            var be = level.getBlockEntity(h.absolutePos(cp));
            h.assertTrue(be instanceof ContainerShellBlockEntity, containers.get(i) + " missing ContainerShellBlockEntity");
            be.setComponents(mark);
            h.assertTrue(mark.equals(level.getBlockEntity(h.absolutePos(cp)).components()),
                    containers.get(i) + " failed to preserve DataComponentMap");
            h.assertTrue(KeycardGameTests.isContainer(h.getBlockState(cp)),
                    containers.get(i) + " not recognized by KeycardGameTests.isContainer");
        }

        // cargo_rack condition=empty is decorative, not searchable
        BlockPos emptyRack = new BlockPos(12, 2, 10);
        h.setBlock(emptyRack, CoastalBlocks.CARGO_RACK.get().defaultBlockState()
                .setValue(IndustrialShelfBlock.CONDITION, IndustrialShelfBlock.Condition.EMPTY));
        h.assertFalse(KeycardGameTests.isContainer(h.getBlockState(emptyRack)), "empty cargo_rack must not be searchable");

        // PortSignBlock cycles cleanly through all 6 symbols
        BlockPos signPos = new BlockPos(2, 2, 14);
        h.setBlock(signPos, CoastalBlocks.PORT_WAYFINDING_SIGN.get().defaultBlockState());
        PortSignBlock.Symbol startSym = h.getBlockState(signPos).getValue(PortSignBlock.SYMBOL);
        for (int i = 0; i < 6; i++) {
            useBlock(h, player, signPos, ItemStack.EMPTY);
        }
        h.assertTrue(h.getBlockState(signPos).getValue(PortSignBlock.SYMBOL) == startSym,
                "port_wayfinding_sign should cycle back after 6 clicks");

        // Lighthouse beacon & port strobe emit light when on, 0 when off
        BlockPos beaconPos = new BlockPos(4, 2, 14);
        h.setBlock(beaconPos, CoastalBlocks.LIGHTHOUSE_BEACON_LAMP.get().defaultBlockState());
        h.assertTrue(h.getBlockState(beaconPos).getLightEmission() == 15, "lighthouse beacon must emit light 15");
        useBlock(h, player, beaconPos, ItemStack.EMPTY);
        h.assertTrue(h.getBlockState(beaconPos).getValue(PowerStateBlock.STATE) == PowerState.OFF
                && h.getBlockState(beaconPos).getLightEmission() == 0, "lighthouse beacon must turn off");

        BlockPos strobePos = new BlockPos(6, 2, 14);
        h.setBlock(strobePos, CoastalBlocks.PORT_WARNING_STROBE.get().defaultBlockState());
        h.assertTrue(h.getBlockState(strobePos).getLightEmission() == 11, "port warning strobe must emit light 11");

        // shipping_container_door toggles manually and matches HeavyBunkerDoorBlock orientation (EAST_THICK closed -> SOUTH_THICK open)
        BlockPos doorPos = new BlockPos(8, 2, 14);
        h.setBlock(doorPos, CoastalBlocks.SHIPPING_CONTAINER_DOOR.get().defaultBlockState()
                .setValue(HeavyBunkerDoorBlock.FACING, Direction.EAST)
                .setValue(HeavyBunkerDoorBlock.HINGE, net.minecraft.world.level.block.state.properties.DoorHingeSide.LEFT)
                .setValue(HeavyBunkerDoorBlock.HALF, DoubleBlockHalf.LOWER));
        h.setBlock(doorPos.above(), CoastalBlocks.SHIPPING_CONTAINER_DOOR.get().defaultBlockState()
                .setValue(HeavyBunkerDoorBlock.FACING, Direction.EAST)
                .setValue(HeavyBunkerDoorBlock.HINGE, net.minecraft.world.level.block.state.properties.DoorHingeSide.LEFT)
                .setValue(HeavyBunkerDoorBlock.HALF, DoubleBlockHalf.UPPER));
        var closedBounds = h.getBlockState(doorPos).getShape(h.getLevel(), h.absolutePos(doorPos)).bounds();
        h.assertTrue(closedBounds.maxX <= 0.25 + 1e-6 && closedBounds.maxZ >= 0.99,
                "Closed shipping_container_door facing=east must lie along west edge (EAST_THICK), got " + closedBounds);
        useBlock(h, player, doorPos, ItemStack.EMPTY);
        h.assertTrue(h.getBlockState(doorPos).getValue(DoorBlock.OPEN), "shipping_container_door must open on right-click");
        var openBounds = h.getBlockState(doorPos).getShape(h.getLevel(), h.absolutePos(doorPos)).bounds();
        h.assertTrue(openBounds.maxZ <= 0.25 + 1e-6 && openBounds.maxX >= 0.99,
                "Open shipping_container_door facing=east,hinge=left must swing to north edge (SOUTH_THICK), got " + openBounds);

        // Multi-cell wrecks place all cells and break cleanly together (plus skiff waterlogging in water)
        placeAndVerifyWreck(h, CoastalBlocks.FORKLIFT_WRECK.get(), new BlockPos(14, 2, 14), 12);
        placeAndVerifyWreck(h, CoastalBlocks.FISHING_SKIFF_WRECK.get(), new BlockPos(20, 2, 14), 16);
        BlockPos wetOrigin = new BlockPos(20, 2, 20);
        FishingSkiffWreckBlock skiff = CoastalBlocks.FISHING_SKIFF_WRECK.get();
        for (int p = 0; p < 16; p++) {
            BlockPos cell = skiff.cell(wetOrigin, Direction.NORTH, p);
            if ((p / 2) % 2 == 0) h.setBlock(cell, Blocks.WATER.defaultBlockState());
            else h.setBlock(cell, Blocks.AIR.defaultBlockState());
        }
        h.setBlock(wetOrigin.below(), Blocks.SAND.defaultBlockState());
        player.setYRot(0f);
        BlockPos wetFloor = h.absolutePos(wetOrigin.below());
        ItemStack skiffStack = new ItemStack(skiff.asItem());
        player.setItemInHand(InteractionHand.MAIN_HAND, skiffStack);
        skiffStack.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(wetFloor).add(0, 0.5, 0), Direction.UP, wetFloor, false)));
        BlockPos absWet = h.absolutePos(wetOrigin);
        h.assertTrue(level.getBlockState(absWet).is(skiff)
                && level.getBlockState(absWet).getValue(FishingSkiffWreckBlock.WATERLOGGED),
                "Lower fishing_skiff_wreck cells placed in water must be waterlogged");
        h.assertFalse(level.getBlockState(absWet.above()).getValue(FishingSkiffWreckBlock.WATERLOGGED),
                "Upper fishing_skiff_wreck cells in air must stay dry");
        level.destroyBlock(absWet, false);
        h.assertTrue(level.getBlockState(absWet.south()).is(Blocks.WATER),
                "Breaking waterlogged fishing_skiff_wreck must restore water in lower cells");

        h.succeed();
    }

    private static void checkCardPair(
            GameTestHelper h, BlockPos doorPos, String category, Item validCard, List<Item> invalidCards) {
        ServerLevel level = h.getLevel();
        BlockPos readerPos = doorPos.east().above();
        h.setBlock(doorPos, FacilityBlocks.BLAST_AIRLOCK_DOOR.get().defaultBlockState()
                .setValue(SecurityDoorBlock.FACING, Direction.SOUTH)
                .setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
        h.setBlock(doorPos.above(), FacilityBlocks.BLAST_AIRLOCK_DOOR.get().defaultBlockState()
                .setValue(SecurityDoorBlock.FACING, Direction.SOUTH)
                .setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        h.setBlock(readerPos, FacilityBlocks.KEYCARD_READER.get().defaultBlockState()
                .setValue(KeycardReaderBlock.FACING, Direction.SOUTH));
        ((SecurityLockBlockEntity) level.getBlockEntity(h.absolutePos(readerPos)))
                .setLock(new AccessLock(Optional.empty(), List.of(ApocFacility.id(category)), LockMode.KEYCARD_ONLY, 0));

        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        for (Item wrong : invalidCards) {
            useBlock(h, player, readerPos, new ItemStack(wrong));
            h.assertFalse(h.getBlockState(doorPos).getValue(DoorBlock.OPEN),
                    wrong + " must NOT unlock " + category);
        }
        useBlock(h, player, readerPos, new ItemStack(validCard));
        h.assertTrue(h.getBlockState(doorPos).getValue(DoorBlock.OPEN),
                validCard + " must unlock " + category);
    }

    private static void placeAndVerifyWreck(GameTestHelper h, WreckVehicleBlock wreck, BlockPos relOrigin, int expectedCells) {
        ServerLevel level = h.getLevel();
        h.setBlock(relOrigin.below(), Blocks.STONE.defaultBlockState());
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        player.setYRot(0f);
        BlockPos floor = h.absolutePos(relOrigin.below());
        ItemStack stack = new ItemStack(wreck.asItem());
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        stack.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(floor).add(0, 0.5, 0), Direction.UP, floor, false)));
        BlockPos absOrigin = h.absolutePos(relOrigin);
        h.assertTrue(wreck.cells() == expectedCells, wreck + " cell count mismatch: " + wreck.cells());
        h.assertTrue(wreck.isWhole(level, absOrigin, level.getBlockState(absOrigin)),
                wreck + " must report isWhole() after item placement (" + expectedCells + " cells)");
        level.destroyBlock(absOrigin, false);
        for (int p = 0; p < expectedCells; p++) {
            h.assertTrue(level.getBlockState(wreck.cell(absOrigin, Direction.NORTH, p)).isAir(),
                    wreck + " cell " + p + " left after breaking one cell");
        }
    }

    private static void useBlock(GameTestHelper h, Player player, BlockPos relPos, ItemStack stack) {
        BlockPos abs = h.absolutePos(relPos);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(abs), Direction.NORTH, abs, false);
        BlockState state = h.getLevel().getBlockState(abs);
        var res = state.useItemOn(stack, h.getLevel(), player, InteractionHand.MAIN_HAND, hit);
        if (!res.consumesAction()) {
            state.useWithoutItem(h.getLevel(), player, hit);
        }
    }
}

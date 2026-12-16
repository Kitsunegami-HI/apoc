package dev.apoc.facility.gametest;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.commercial.BoxTruckWreckBlock;
import dev.apoc.facility.commercial.CommercialBlocks;
import dev.apoc.facility.commercial.MallSignBlock;
import dev.apoc.facility.commercial.SedanWreckBlock;
import dev.apoc.facility.military.ContainerShellBlockEntity;
import dev.apoc.facility.military.PowerState;
import dev.apoc.facility.military.PowerStateBlock;
import dev.apoc.facility.worldgen.RuinProcessor;
import dev.apoc.facility.wreck.WreckVehicleBlock;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** GameTests covering the Phase-3 commercial hypermarket block kit, lit container props, and wrecked vehicles. */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class CommercialBlockGameTests {
    private static final String EMPTY = "gametest/empty", ROOM = "gametest/empty_48";

    private CommercialBlockGameTests() {}

    @GameTest(template = EMPTY)
    public static void allCommercialBlocksDropNothing(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        BlockPos abs = h.absolutePos(new BlockPos(2, 2, 2));
        ItemStack pickaxe = new ItemStack(Items.NETHERITE_PICKAXE);
        List<Block> blocks = CommercialBlocks.allBlocks();
        h.assertTrue(blocks.size() == 36, "Expected 36 commercial blocks, got " + blocks.size());
        for (Block block : blocks) {
            List<ItemStack> drops = Block.getDrops(block.defaultBlockState(), level, abs, null, player, pickaxe);
            h.assertTrue(drops.isEmpty(), block + " must have noLootTable() and drop nothing");
        }
        h.succeed();
    }

    @GameTest(template = EMPTY)
    public static void litContainersAndMallPropsBehaveCorrectly(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Player player = h.makeMockPlayer(GameType.SURVIVAL);

        // 1. LitContainerPropBlock keeps ContainerShellBlockEntity data when toggled OFF/ON and across RuinProcessor
        BlockPos cooler = new BlockPos(2, 2, 2);
        h.setBlock(cooler, CommercialBlocks.DISPLAY_COOLER.get().defaultBlockState());
        h.assertTrue(h.getBlockState(cooler).getValue(PowerStateBlock.STATE) == PowerState.ON, "cooler starts ON");
        DataComponentMap kept = DataComponentMap.builder().set(DataComponents.CUSTOM_NAME, Component.literal("drinks")).build();
        level.getBlockEntity(h.absolutePos(cooler)).setComponents(kept);
        useBlock(h, player, cooler);
        h.assertTrue(h.getBlockState(cooler).getValue(PowerStateBlock.STATE) == PowerState.OFF, "cooler toggles OFF");
        h.assertTrue(level.getBlockEntity(h.absolutePos(cooler)) instanceof ContainerShellBlockEntity shell
                && kept.equals(shell.components()), "cooler shell keeps loot mark after toggle");

        StructureTemplate tpl = new StructureTemplate();
        tpl.fillFromWorld(level, h.absolutePos(cooler), new Vec3i(1, 1, 1), false, null);
        BlockPos ruinedAt = h.absolutePos(new BlockPos(4, 2, 2));
        tpl.placeInWorld(level, ruinedAt, ruinedAt, new StructurePlaceSettings().addProcessor(new RuinProcessor(0)),
                RandomSource.create(1), Block.UPDATE_CLIENTS);
        h.assertTrue(level.getBlockEntity(ruinedAt) instanceof ContainerShellBlockEntity rShell
                && kept.equals(rShell.components()), "ruined display_cooler keeps ContainerShellBlockEntity marks");

        // 2. Security EAS gate has empty collision shape; storefront glass connects to solid neighbor
        BlockPos gate = new BlockPos(3, 2, 4);
        h.setBlock(gate, CommercialBlocks.SECURITY_EAS_GATE.get());
        h.assertTrue(h.getBlockState(gate).getCollisionShape(level, h.absolutePos(gate)).isEmpty(),
                "security_eas_gate must be pass-through");

        BlockPos wall = new BlockPos(5, 2, 4);
        BlockPos glass = new BlockPos(6, 2, 4);
        h.setBlock(wall, CommercialBlocks.MALL_CLADDING_IVORY.get());
        h.setBlock(glass, CommercialBlocks.MALL_STOREFRONT_GLASS.get().getStateForPlacement(
                new net.minecraft.world.item.context.BlockPlaceContext(
                        player, InteractionHand.MAIN_HAND, ItemStack.EMPTY,
                        new BlockHitResult(Vec3.atCenterOf(h.absolutePos(glass)), Direction.EAST, h.absolutePos(wall), false))));
        h.assertTrue(h.getBlockState(glass).getValue(IronBarsBlock.WEST),
                "mall_storefront_glass should connect to adjacent mall_cladding_ivory");

        // 3. MallSignBlock accepts all 6 graphical symbols cleanly
        BlockPos sign = new BlockPos(2, 2, 5);
        for (MallSignBlock.Symbol sym : MallSignBlock.Symbol.values()) {
            h.setBlock(sign, CommercialBlocks.MALL_WAYFINDING_SIGN.get().defaultBlockState().setValue(MallSignBlock.SYMBOL, sym));
            h.assertTrue(h.getBlockState(sign).getValue(MallSignBlock.SYMBOL) == sym, "symbol mismatch: " + sym);
        }
        h.succeed();
    }

    @GameTest(template = ROOM, timeoutTicks = 200)
    public static void sedanAndBoxTruckWrecksPlaceBreakAndSurviveWater(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        SedanWreckBlock sedan = CommercialBlocks.SEDAN_WRECK.get();
        BoxTruckWreckBlock truck = CommercialBlocks.BOX_TRUCK_WRECK.get();

        // 1. Place 2x2x4 sedan_wreck, check 16 cells + single-cell break clears all without drops
        BlockPos sedanOrigin = new BlockPos(4, 2, 4);
        putVehicle(h, sedanOrigin, sedan.asItem());
        h.assertTrue(sedan.isWhole(level, h.absolutePos(sedanOrigin), h.getBlockState(sedanOrigin)), "sedan_wreck must be whole");
        h.assertTrue(h.getBlockState(sedanOrigin.east().above().south(3)).getValue(SedanWreckBlock.PART) == 15,
                "sedan_wreck back-right-top cell must be part=15");
        level.destroyBlock(h.absolutePos(sedanOrigin.south(2)), true);
        for (int p = 0; p < sedan.cells(); p++) {
            h.assertTrue(h.getBlockState(sedan.cell(sedanOrigin, Direction.NORTH, p)).isAir(),
                    "sedan cell left after breaking: " + p);
        }

        // 2. Place 2x3x5 box_truck_wreck, check 30 cells + fluid immunity over hood
        BlockPos truckOrigin = new BlockPos(12, 2, 8);
        putVehicle(h, truckOrigin, truck.asItem());
        h.assertTrue(truck.isWhole(level, h.absolutePos(truckOrigin), h.getBlockState(truckOrigin)), "box_truck_wreck must be whole");
        h.assertTrue(h.getBlockState(truckOrigin.east().above(2).south(4)).getValue(BoxTruckWreckBlock.PART) == 29,
                "box_truck_wreck back-right-top cell must be part=29");

        BlockPos spring = truckOrigin.above(2).north();
        for (BlockPos wall : new BlockPos[]{spring.below(), spring.north(), spring.east(), spring.west()}) {
            h.setBlock(wall, Blocks.STONE.defaultBlockState());
        }
        h.setBlock(spring, Blocks.WATER.defaultBlockState());
        h.runAfterDelay(80, () -> {
            h.assertTrue(truck.isWhole(h.getLevel(), h.absolutePos(truckOrigin), h.getBlockState(truckOrigin)),
                    "water washed away box_truck_wreck");
            AABB around = new AABB(h.absolutePos(sedanOrigin)).inflate(10);
            h.assertTrue(level.getEntitiesOfClass(ItemEntity.class, around).isEmpty(), "wrecked vehicles dropped items");
            h.succeed();
        });
    }

    private static void putVehicle(GameTestHelper h, BlockPos origin, Item item) {
        h.setBlock(origin.below(), Blocks.STONE.defaultBlockState());
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        player.setYRot(0f);
        BlockPos floor = h.absolutePos(origin.below());
        ItemStack stack = new ItemStack(item);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        stack.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(floor).add(0, 0.5, 0), Direction.UP, floor, false)));
    }

    private static void useBlock(GameTestHelper h, Player player, BlockPos rel) {
        BlockPos abs = h.absolutePos(rel);
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(abs), Direction.NORTH, abs, false);
        BlockState st = h.getLevel().getBlockState(abs);
        if (!st.useItemOn(ItemStack.EMPTY, h.getLevel(), player, InteractionHand.MAIN_HAND, hit).consumesAction()) {
            st.useWithoutItem(h.getLevel(), player, hit);
        }
    }
}

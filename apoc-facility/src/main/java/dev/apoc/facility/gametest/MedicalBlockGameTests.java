package dev.apoc.facility.gametest;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.medical.BioSpecimenTankBlock;
import dev.apoc.facility.medical.BloodDecalBlock;
import dev.apoc.facility.medical.MedicalBlocks;
import dev.apoc.facility.military.BulkheadDoorBlock;
import dev.apoc.facility.military.ContainerShellBlockEntity;
import dev.apoc.facility.military.HeavyBunkerDoorBlock;
import dev.apoc.facility.military.IndustrialShelfBlock;
import dev.apoc.facility.military.PowerState;
import dev.apoc.facility.military.PowerStateBlock;
import dev.apoc.facility.military.TentWallBlock;
import dev.apoc.facility.worldgen.RuinProcessor;
import dev.apoc.lib.event.NoiseEvent;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** GameTests covering the Phase-2 medical, quarantine-containment, and underground bio-lab block kit. */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class MedicalBlockGameTests {

    private MedicalBlockGameTests() {}

    @GameTest(template = "gametest/empty")
    public static void allMedicalBlocksDropNothing(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        BlockPos abs = h.absolutePos(new BlockPos(2, 2, 2));
        ItemStack pickaxe = new ItemStack(Items.NETHERITE_PICKAXE);
        List<Block> blocks = MedicalBlocks.allBlocks();
        h.assertTrue(blocks.size() == 49, "Expected 49 medical/quarantine/biolab blocks, got " + blocks.size());
        for (Block block : blocks) {
            List<ItemStack> drops = Block.getDrops(block.defaultBlockState(), level, abs, null, player, pickaxe);
            h.assertTrue(drops.isEmpty(), block + " must have noLootTable() and drop nothing");
        }
        h.succeed();
    }

    @GameTest(template = "gametest/empty")
    public static void hospitalAndCleanroomDoorsOperate(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Player player = h.makeMockPlayer(GameType.SURVIVAL);

        // 1. 1x2 -> 2x2 paired hospital swing door opens together and ignores redstone
        BlockPos leftBase = new BlockPos(2, 2, 2);
        BlockPos rightBase = new BlockPos(3, 2, 2);
        h.setBlock(leftBase, MedicalBlocks.HOSPITAL_SWING_DOOR.get().defaultBlockState()
                .setValue(HeavyBunkerDoorBlock.FACING, Direction.NORTH)
                .setValue(HeavyBunkerDoorBlock.HINGE, DoorHingeSide.LEFT)
                .setValue(HeavyBunkerDoorBlock.HALF, DoubleBlockHalf.LOWER));
        h.setBlock(leftBase.above(), MedicalBlocks.HOSPITAL_SWING_DOOR.get().defaultBlockState()
                .setValue(HeavyBunkerDoorBlock.FACING, Direction.NORTH)
                .setValue(HeavyBunkerDoorBlock.HINGE, DoorHingeSide.LEFT)
                .setValue(HeavyBunkerDoorBlock.HALF, DoubleBlockHalf.UPPER));
        h.setBlock(rightBase, MedicalBlocks.HOSPITAL_SWING_DOOR.get().defaultBlockState()
                .setValue(HeavyBunkerDoorBlock.FACING, Direction.NORTH)
                .setValue(HeavyBunkerDoorBlock.HINGE, DoorHingeSide.RIGHT)
                .setValue(HeavyBunkerDoorBlock.HALF, DoubleBlockHalf.LOWER));
        h.setBlock(rightBase.above(), MedicalBlocks.HOSPITAL_SWING_DOOR.get().defaultBlockState()
                .setValue(HeavyBunkerDoorBlock.FACING, Direction.NORTH)
                .setValue(HeavyBunkerDoorBlock.HINGE, DoorHingeSide.RIGHT)
                .setValue(HeavyBunkerDoorBlock.HALF, DoubleBlockHalf.UPPER));

        h.setBlock(leftBase.west(), Blocks.REDSTONE_BLOCK);
        h.assertFalse(h.getBlockState(leftBase).getValue(HeavyBunkerDoorBlock.OPEN),
                "hospital swing door must ignore redstone");

        useBlock(h, player, leftBase, ItemStack.EMPTY);
        h.assertTrue(h.getBlockState(leftBase).getValue(HeavyBunkerDoorBlock.OPEN),
                "left hospital swing door leaf should open");
        h.assertTrue(h.getBlockState(rightBase).getValue(HeavyBunkerDoorBlock.OPEN),
                "paired right hospital swing door leaf must open together");

        // 2. 2x3 cleanroom airlock door 6-cell placement, open/close collision toggle, and 6-cell break cleanup
        h.setBlock(new BlockPos(7, 1, 7), Blocks.STONE.defaultBlockState());
        h.setBlock(new BlockPos(8, 1, 7), Blocks.STONE.defaultBlockState());
        player.setYRot(0f); // facing NORTH, columns expand +X
        BlockPos absSupport = h.absolutePos(new BlockPos(7, 1, 7));
        ItemStack stack = new ItemStack(MedicalBlocks.CLEANROOM_AIRLOCK_DOOR.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        stack.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(absSupport).add(0, 0.5, 0), Direction.UP, absSupport, false)));
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);

        BlockPos doorOrigin = new BlockPos(7, 2, 7);
        for (int dx = 0; dx < 2; dx++) {
            for (int dy = 0; dy < 3; dy++) {
                h.assertBlockPresent(MedicalBlocks.CLEANROOM_AIRLOCK_DOOR.get(), doorOrigin.offset(dx, dy, 0));
            }
        }
        h.assertFalse(h.getBlockState(doorOrigin.above()).getCollisionShape(level, h.absolutePos(doorOrigin.above())).isEmpty(),
                "closed cleanroom airlock door must have collision");
        useBlock(h, player, doorOrigin.above(), ItemStack.EMPTY);
        for (int dx = 0; dx < 2; dx++) {
            for (int dy = 0; dy < 3; dy++) {
                BlockPos cell = doorOrigin.offset(dx, dy, 0);
                h.assertTrue(h.getBlockState(cell).getValue(BulkheadDoorBlock.OPEN),
                        "cleanroom airlock cell " + cell + " must open");
                h.assertTrue(h.getBlockState(cell).getCollisionShape(level, h.absolutePos(cell)).isEmpty(),
                        "open cleanroom airlock cell " + cell + " must clear collision");
            }
        }
        level.destroyBlock(h.absolutePos(doorOrigin), false);
        h.assertBlockPresent(Blocks.AIR, doorOrigin.offset(1, 2, 0));
        h.succeed();
    }

    @GameTest(template = "gametest/empty")
    public static void specimenTankSyncsHalvesAndRuinState(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Player player = h.makeMockPlayer(GameType.SURVIVAL);

        // Place 1x2 tank via item useOn
        h.setBlock(new BlockPos(2, 1, 2), Blocks.STONE.defaultBlockState());
        BlockPos absFloor = h.absolutePos(new BlockPos(2, 1, 2));
        ItemStack stack = new ItemStack(MedicalBlocks.BIO_SPECIMEN_TANK.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        stack.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(absFloor).add(0, 0.5, 0), Direction.UP, absFloor, false)));
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);

        BlockPos lower = new BlockPos(2, 2, 2);
        BlockPos upper = lower.above();
        h.assertBlockPresent(MedicalBlocks.BIO_SPECIMEN_TANK.get(), lower);
        h.assertBlockPresent(MedicalBlocks.BIO_SPECIMEN_TANK.get(), upper);
        h.assertTrue(h.getBlockState(lower).getValue(BioSpecimenTankBlock.HALF) == DoubleBlockHalf.LOWER, "lower half mismatch");
        h.assertTrue(h.getBlockState(upper).getValue(BioSpecimenTankBlock.HALF) == DoubleBlockHalf.UPPER, "upper half mismatch");
        h.assertTrue(h.getBlockState(lower).getValue(BioSpecimenTankBlock.STATE) == PowerState.ON, "tank must default ON");
        h.assertTrue(h.getBlockState(lower).getLightEmission() == 13, "ON tank must emit light 13");

        // Click upper half: both halves switch OFF (light 0)
        useBlock(h, player, upper, ItemStack.EMPTY);
        h.assertTrue(h.getBlockState(lower).getValue(BioSpecimenTankBlock.STATE) == PowerState.OFF, "lower must switch OFF with upper");
        h.assertTrue(h.getBlockState(upper).getValue(BioSpecimenTankBlock.STATE) == PowerState.OFF, "upper must switch OFF");
        h.assertTrue(h.getBlockState(lower).getLightEmission() == 0, "OFF tank must emit 0 light");

        // BROKEN stays BROKEN and still emits flickering level 13
        h.setBlock(lower, h.getBlockState(lower).setValue(BioSpecimenTankBlock.STATE, PowerState.BROKEN));
        h.setBlock(upper, h.getBlockState(upper).setValue(BioSpecimenTankBlock.STATE, PowerState.BROKEN));
        useBlock(h, player, lower, ItemStack.EMPTY);
        h.assertTrue(h.getBlockState(lower).getValue(BioSpecimenTankBlock.STATE) == PowerState.BROKEN, "BROKEN must stay BROKEN");
        h.assertTrue(h.getBlockState(upper).getValue(BioSpecimenTankBlock.STATE) == PowerState.BROKEN, "upper BROKEN must stay BROKEN");
        h.assertTrue(h.getBlockState(lower).getLightEmission() == 13, "BROKEN tank must retain light level 13");

        // RuinProcessor keeps LOWER and UPPER in identical non-ON PowerState
        h.setBlock(lower, MedicalBlocks.BIO_SPECIMEN_TANK.get().defaultBlockState().setValue(BioSpecimenTankBlock.HALF, DoubleBlockHalf.LOWER));
        h.setBlock(upper, MedicalBlocks.BIO_SPECIMEN_TANK.get().defaultBlockState().setValue(BioSpecimenTankBlock.HALF, DoubleBlockHalf.UPPER));
        StructureTemplate tpl = new StructureTemplate();
        tpl.fillFromWorld(level, h.absolutePos(lower), new Vec3i(1, 2, 1), false, null);
        // The ruin's dice come from where the template goes, so each try goes somewhere else; placed with known shapes, so
        // the halves' own updates cannot even them out afterwards and only the processor keeps them alike.
        for (int seed = 1; seed <= 8; seed++) {
            BlockPos dest = new BlockPos(6, 2 + 3 * (seed - 1), 2);
            BlockPos absDest = h.absolutePos(dest);
            tpl.placeInWorld(level, absDest, absDest,
                    new StructurePlaceSettings().setKnownShape(true).addProcessor(new RuinProcessor(0)),
                    RandomSource.create(seed), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            PowerState loSt = h.getBlockState(dest).getValue(BioSpecimenTankBlock.STATE);
            PowerState hiSt = h.getBlockState(dest.above()).getValue(BioSpecimenTankBlock.STATE);
            h.assertTrue(loSt != PowerState.ON, "ruined tank must not remain ON (seed " + seed + ")");
            h.assertTrue(loSt == hiSt, "ruined tank halves must share PowerState (" + loSt + " vs " + hiSt + ")");
        }

        // Breaking lower destroys upper
        level.destroyBlock(h.absolutePos(lower), false);
        h.assertBlockPresent(Blocks.AIR, upper);
        h.succeed();
    }

    @GameTest(template = "gametest/empty")
    public static void quarantineScaffoldingTarpAndPassThroughProps(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Player player = h.makeMockPlayer(GameType.SURVIVAL);

        // 1. steel_scaffolding: climbable tag, top deck solid when standing above & not descending, empty laterally
        BlockPos scafRel = new BlockPos(1, 2, 1);
        BlockPos scafAbs = h.absolutePos(scafRel);
        h.setBlock(scafRel, MedicalBlocks.STEEL_SCAFFOLDING.get());
        BlockState scaf = h.getBlockState(scafRel);
        h.assertTrue(scaf.is(BlockTags.CLIMBABLE), "steel_scaffolding must be in #minecraft:climbable");
        var zombie = h.spawn(EntityType.ZOMBIE, new BlockPos(1, 4, 1));
        zombie.setPos(scafAbs.getX() + 0.5, scafAbs.getY() + 1.01, scafAbs.getZ() + 0.5);
        zombie.setShiftKeyDown(false);
        h.assertFalse(scaf.getCollisionShape(level, scafAbs, CollisionContext.of(zombie)).isEmpty(),
                "entity standing above scaffolding must collide with top catwalk deck");
        zombie.setShiftKeyDown(true);
        h.assertTrue(scaf.getCollisionShape(level, scafAbs, CollisionContext.of(zombie)).isEmpty(),
                "descending entity must pass down through scaffolding");
        zombie.setShiftKeyDown(false);
        zombie.setPos(scafAbs.getX() + 0.5, scafAbs.getY() + 0.1, scafAbs.getZ() + 0.5);
        h.assertTrue(scaf.getCollisionShape(level, scafAbs, CollisionContext.of(zombie)).isEmpty(),
                "entity inside or climbing laterally must have empty lateral collision");
        // Without this a player holding sneak inside it hangs there, as on a ladder, and cannot get down.
        h.assertTrue(scaf.isScaffolding(zombie), "steel_scaffolding must count as scaffolding, so sneaking climbs down it");

        // 2. quarantine_tarp has solid collision when closed and toggles OPEN
        BlockPos tarpRel = new BlockPos(3, 2, 1);
        h.setBlock(tarpRel, MedicalBlocks.QUARANTINE_TARP.get());
        h.assertFalse(h.getBlockState(tarpRel).getCollisionShape(level, h.absolutePos(tarpRel)).isEmpty(),
                "closed quarantine_tarp must keep solid collision");
        useBlock(h, player, tarpRel, ItemStack.EMPTY);
        h.assertTrue(h.getBlockState(tarpRel).getValue(TentWallBlock.OPEN), "quarantine_tarp should toggle OPEN");

        // 3. pass-through curtains & decon arch have empty collision
        for (int i = 0; i < 3; i++) {
            Block b = List.of(MedicalBlocks.WARD_CURTAIN.get(),
                    MedicalBlocks.QUARANTINE_STRIP_CURTAIN.get(),
                    MedicalBlocks.DECON_SHOWER_FRAME.get()).get(i);
            BlockPos p = new BlockPos(5 + i, 2, 1);
            h.setBlock(p, b);
            h.assertTrue(h.getBlockState(p).getCollisionShape(level, h.absolutePos(p)).isEmpty(),
                    b + " must be walk-through with empty collision");
        }

        // 4. blood_decal has empty collision, connects horizontally, stacks 1..3, and is replaceable by other blocks
        BlockPos decalRel = new BlockPos(2, 2, 3);
        BlockPos decalSouthRel = new BlockPos(2, 2, 4);
        h.setBlock(decalRel, MedicalBlocks.BLOOD_DECAL.get());
        h.setBlock(decalSouthRel, MedicalBlocks.BLOOD_DECAL.get());
        BlockPos decalAbs = h.absolutePos(decalRel);
        BlockState decalState = h.getBlockState(decalRel);
        h.assertTrue(decalState.getCollisionShape(level, decalAbs).isEmpty(), "blood_decal must have empty collision");
        h.assertTrue(decalState.getValue(BloodDecalBlock.SOUTH), "blood_decal must connect SOUTH to adjacent decal");
        h.assertTrue(h.getBlockState(decalSouthRel).getValue(BloodDecalBlock.NORTH), "adjacent blood_decal must connect NORTH");

        ItemStack bloodStack = new ItemStack(MedicalBlocks.BLOOD_DECAL.get());
        BlockHitResult decalHit = new BlockHitResult(Vec3.atCenterOf(decalAbs), Direction.UP, decalAbs, false);
        for (int expectedAmount = 2; expectedAmount <= 3; expectedAmount++) {
            BlockPlaceContext stackCtx = new BlockPlaceContext(player, InteractionHand.MAIN_HAND, bloodStack, decalHit);
            h.assertTrue(h.getBlockState(decalRel).canBeReplaced(stackCtx),
                    "blood_decal must stack to " + expectedAmount);
            h.setBlock(decalRel, MedicalBlocks.BLOOD_DECAL.get().getStateForPlacement(stackCtx));
            h.assertTrue(h.getBlockState(decalRel).getValue(BloodDecalBlock.AMOUNT) == expectedAmount,
                    "blood_decal amount should be " + expectedAmount);
        }
        BlockPlaceContext capCtx = new BlockPlaceContext(player, InteractionHand.MAIN_HAND, bloodStack, decalHit);
        h.assertFalse(h.getBlockState(decalRel).canBeReplaced(capCtx), "blood_decal must cap at amount=3");

        BlockPlaceContext stoneCtx = new BlockPlaceContext(
                player, InteractionHand.MAIN_HAND, new ItemStack(Blocks.STONE), decalHit);
        h.assertTrue(h.getBlockState(decalRel).canBeReplaced(stoneCtx), "blood_decal must be replaceable by other blocks");
        h.succeed();
    }

    @GameTest(template = "gametest/empty")
    public static void medicalPowerPropsSilentAndSearchableContainersRegistered(GameTestHelper h) {
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        AtomicInteger noises = new AtomicInteger();
        Consumer<NoiseEvent> listener = e -> noises.incrementAndGet();
        NeoForge.EVENT_BUS.addListener(listener);
        try {
            Block[] powerBlocks = {
                    MedicalBlocks.XRAY_LIGHTBOX.get(),
                    MedicalBlocks.HEPA_AIR_SCRUBBER.get(),
                    MedicalBlocks.CLEANROOM_LIGHT_PANEL.get(),
                    MedicalBlocks.BIOSAFETY_CABINET.get(),
                    MedicalBlocks.BIO_INCUBATOR.get(),
            };
            for (int i = 0; i < powerBlocks.length; i++) {
                BlockPos rel = new BlockPos(1 + i, 2, 4);
                Block blk = powerBlocks[i];
                h.assertTrue(blk instanceof PowerStateBlock, blk + " must extend PowerStateBlock");
                h.setBlock(rel, blk.defaultBlockState());
                PowerState initial = h.getBlockState(rel).getValue(PowerState.STATE);
                useBlock(h, player, rel, ItemStack.EMPTY);
                h.assertTrue(h.getBlockState(rel).getValue(PowerState.STATE) != initial, blk + " should toggle ON <-> OFF");

                h.setBlock(rel, blk.defaultBlockState().setValue(PowerState.STATE, PowerState.BROKEN));
                useBlock(h, player, rel, ItemStack.EMPTY);
                h.assertTrue(h.getBlockState(rel).getValue(PowerState.STATE) == PowerState.BROKEN,
                        blk + " must stay BROKEN when clicked");
                if (blk == MedicalBlocks.XRAY_LIGHTBOX.get() || blk == MedicalBlocks.CLEANROOM_LIGHT_PANEL.get()) {
                    h.assertTrue(h.getBlockState(rel).getLightEmission() > 0, blk + " still glows when broken, so it can flicker");
                }
            }
            h.assertTrue(noises.get() == 0, "medical power props must not emit NoiseEvents");
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
        }

        // Verify pharmacy_glass_cabinet & searchable medical containers use ContainerShellBlockEntity
        BlockState stocked = MedicalBlocks.PHARMACY_GLASS_CABINET.get().defaultBlockState();
        h.assertTrue(stocked.getValue(IndustrialShelfBlock.CONDITION) == IndustrialShelfBlock.Condition.STOCKED,
                "pharmacy_glass_cabinet default condition should be STOCKED");
        var entity = ((EntityBlock) MedicalBlocks.PHARMACY_GLASS_CABINET.get()).newBlockEntity(BlockPos.ZERO, stocked);
        h.assertTrue(entity instanceof ContainerShellBlockEntity,
                "pharmacy_glass_cabinet must attach ContainerShellBlockEntity");
        h.succeed();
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

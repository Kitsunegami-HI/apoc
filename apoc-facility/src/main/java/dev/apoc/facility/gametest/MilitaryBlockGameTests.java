package dev.apoc.facility.gametest;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.military.BarrierGateBlock;
import dev.apoc.facility.military.BarrierGatePoleBlock;
import dev.apoc.facility.military.ContainerShellBlockEntity;
import dev.apoc.facility.military.MilitaryBlocks;
import dev.apoc.facility.military.PowerState;
import dev.apoc.facility.military.PowerStateBlock;
import dev.apoc.facility.military.RazorWireBlock;
import dev.apoc.facility.military.SandbagBlock;
import dev.apoc.facility.military.TentWallBlock;
import dev.apoc.lib.event.NoiseEvent;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** GameTests covering fortifications, sandbag-only drops, shelter collision, decal replaceability, and power states. */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class MilitaryBlockGameTests {

    @GameTest(template = "gametest/empty")
    public static void fortificationInteractions(GameTestHelper h) {
        // 1. Sandbag stacking 1 -> 2 layers
        BlockPos sbPos = new BlockPos(1, 2, 1);
        h.setBlock(sbPos, MilitaryBlocks.SANDBAG.get().defaultBlockState().setValue(SandbagBlock.LAYERS, 1));
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        ItemStack sbStack = new ItemStack(MilitaryBlocks.SANDBAG.get(), 3);
        useBlock(h, player, sbPos, sbStack);
        h.assertTrue(h.getBlockState(sbPos).getValue(SandbagBlock.LAYERS) == 2, "sandbag should stack to 2 layers");
        h.assertTrue(sbStack.getCount() == 2, "stacking sandbag should consume 1 item");

        // 2. Razor wire damage + MedicalApi absent fallback (Slowness)
        Zombie zombie = h.spawn(EntityType.ZOMBIE, new BlockPos(2, 2, 1));
        float hpBefore = zombie.getHealth();
        RazorWireBlock.applyWireHarm(h.getLevel(), zombie);
        h.assertTrue(zombie.getHealth() < hpBefore, "razor wire should deal cut damage");
        h.assertTrue(zombie.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "razor wire should apply Slowness fallback");

        // 3. Barrier gate syncs pole
        BlockPos gatePos = new BlockPos(1, 2, 3);
        BlockPos polePos = new BlockPos(2, 2, 3);
        h.setBlock(gatePos, MilitaryBlocks.BARRIER_GATE.get().defaultBlockState().setValue(BarrierGateBlock.FACING, Direction.NORTH));
        h.setBlock(polePos, MilitaryBlocks.BARRIER_GATE_POLE.get().defaultBlockState().setValue(BarrierGatePoleBlock.FACING, Direction.NORTH));
        useBlock(h, player, gatePos, ItemStack.EMPTY);
        h.assertTrue(h.getBlockState(gatePos).getValue(BarrierGateBlock.OPEN), "barrier gate should open");
        h.assertTrue(h.getBlockState(polePos).getValue(BarrierGatePoleBlock.OPEN), "barrier gate pole should open with gate");
        h.succeed();
    }

    @GameTest(template = "gametest/empty")
    public static void onlySandbagDropsLoot(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        BlockPos abs = h.absolutePos(new BlockPos(2, 2, 2));

        List<ItemStack> sb1 = Block.getDrops(
                MilitaryBlocks.SANDBAG.get().defaultBlockState().setValue(SandbagBlock.LAYERS, 1),
                level, abs, null, player, ItemStack.EMPTY);
        h.assertTrue(sb1.size() == 1 && sb1.getFirst().is(MilitaryBlocks.SANDBAG.get().asItem()) && sb1.getFirst().getCount() == 1,
                "1-layer sandbag must drop 1 sandbag");

        List<ItemStack> sb3 = Block.getDrops(
                MilitaryBlocks.SANDBAG.get().defaultBlockState().setValue(SandbagBlock.LAYERS, 3),
                level, abs, null, player, ItemStack.EMPTY);
        h.assertTrue(sb3.size() == 1 && sb3.getFirst().is(MilitaryBlocks.SANDBAG.get().asItem()) && sb3.getFirst().getCount() == 3,
                "3-layer sandbag must drop 3 sandbags");

        Block[] noDropBlocks = {
                MilitaryBlocks.GABION_BARRIER.get(),
                MilitaryBlocks.JERSEY_BARRIER.get(),
                MilitaryBlocks.EQUIPMENT_CRATE.get(),
                MilitaryBlocks.AMMO_CRATE.get(),
                MilitaryBlocks.WEAPON_CASE_LEFT.get(),
                MilitaryBlocks.TRANSIT_CASE.get(),
                MilitaryBlocks.FLOODLIGHT.get(),
                MilitaryBlocks.FIELD_GENERATOR.get(),
                MilitaryBlocks.TALL_LOCKER_BOTTOM.get(),
                MilitaryBlocks.BULLET_HOLES.get(),
                MilitaryBlocks.WEATHERED_CONCRETE_SLAB.get(),
                MilitaryBlocks.METAL_CATWALK.get(),
                MilitaryBlocks.HAZMAT_RACK.get(),
                MilitaryBlocks.IV_STAND.get(),
                MilitaryBlocks.STEEL_FOOTLOCKER.get(),
                MilitaryBlocks.FIRST_AID_KIT.get(),
        };
        ItemStack pickaxe = new ItemStack(Items.NETHERITE_PICKAXE);
        for (Block block : noDropBlocks) {
            List<ItemStack> drops = Block.getDrops(block.defaultBlockState(), level, abs, null, player, pickaxe);
            h.assertTrue(drops.isEmpty(), block + " must have noLootTable() and drop nothing");
        }
        h.succeed();
    }

    @GameTest(template = "gametest/empty")
    public static void decalsAreNoCollisionAndReplaceable(GameTestHelper h) {
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        Block[] decals = {
                MilitaryBlocks.BULLET_HOLES.get(),
                MilitaryBlocks.SURFACE_CRACKS.get(),
                MilitaryBlocks.BROKEN_GLASS_DEBRIS.get(),
                MilitaryBlocks.SCATTERED_PAPERS.get(),
                MilitaryBlocks.ASH_SCORCH_DECAL.get(),
        };
        for (int i = 0; i < decals.length; i++) {
            BlockPos rel = new BlockPos(1 + i, 2, 1);
            h.setBlock(rel, decals[i]);
            BlockPos abs = h.absolutePos(rel);
            BlockState st = h.getBlockState(rel);
            h.assertTrue(st.getCollisionShape(h.getLevel(), abs).isEmpty(), decals[i] + " must have empty collision");
            BlockPlaceContext ctx = new BlockPlaceContext(
                    player, InteractionHand.MAIN_HAND, new ItemStack(Blocks.STONE),
                    new BlockHitResult(Vec3.atCenterOf(abs), Direction.UP, abs, false));
            h.assertTrue(st.canBeReplaced(ctx), decals[i] + " must be replaceable");
        }
        h.succeed();
    }

    @GameTest(template = "gametest/empty")
    public static void tentAndCamoNetHaveCollision(GameTestHelper h) {
        Block[] shelterBlocks = {
                MilitaryBlocks.CAMOUFLAGE_NET.get(),
                MilitaryBlocks.MILITARY_TENT_ROOF.get(),
                MilitaryBlocks.MILITARY_TENT_WALL.get(),
                MilitaryBlocks.METAL_CATWALK.get(),
                MilitaryBlocks.WEATHERED_CONCRETE_SLAB.get(),
                MilitaryBlocks.WEATHERED_CONCRETE_STAIRS.get(),
                MilitaryBlocks.WEATHERED_CONCRETE_WALL.get(),
        };
        for (int i = 0; i < shelterBlocks.length; i++) {
            BlockPos rel = new BlockPos(1 + i, 2, 2);
            h.setBlock(rel, shelterBlocks[i]);
            BlockPos abs = h.absolutePos(rel);
            h.assertFalse(h.getBlockState(rel).getCollisionShape(h.getLevel(), abs).isEmpty(),
                    shelterBlocks[i] + " must keep solid collision for ash-storm shelter");
        }

        // Opening tent wall parts the curtain into two thin side jambs
        BlockPos wallRel = new BlockPos(3, 2, 2);
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        useBlock(h, player, wallRel, ItemStack.EMPTY);
        h.assertTrue(h.getBlockState(wallRel).getValue(TentWallBlock.OPEN), "tent wall should toggle OPEN");
        h.succeed();
    }

    @GameTest(template = "gametest/empty")
    public static void powerStatesUnifiedAndSilent(GameTestHelper h) {
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        AtomicInteger noises = new AtomicInteger();
        Consumer<NoiseEvent> listener = e -> noises.incrementAndGet();
        NeoForge.EVENT_BUS.addListener(listener);
        try {
            Block[] powerBlocks = {
                    MilitaryBlocks.FLOODLIGHT.get(),
                    MilitaryBlocks.INDUSTRIAL_LAMP.get(),
                    MilitaryBlocks.EMERGENCY_BEACON.get(),
                    MilitaryBlocks.EXIT_SIGN.get(),
                    MilitaryBlocks.RUGGED_TERMINAL.get(),
                    MilitaryBlocks.FIELD_GENERATOR.get(),
                    MilitaryBlocks.INFRARED_SENSOR.get(),
                    MilitaryBlocks.BROADCAST_SPEAKER.get(),
                    MilitaryBlocks.SEARCHLIGHT.get(),
                    MilitaryBlocks.SURGICAL_LAMP.get(),
                    MilitaryBlocks.VITAL_MONITOR.get(),
                    MilitaryBlocks.FIELD_STOVE.get(),
            };
            for (int i = 0; i < powerBlocks.length; i++) {
                BlockPos rel = new BlockPos(1 + (i % 4), 2, 3 + (i / 4));
                Block blk = powerBlocks[i];
                h.assertTrue(blk instanceof PowerStateBlock, blk + " must extend PowerStateBlock");
                h.setBlock(rel, blk.defaultBlockState());
                PowerState initial = h.getBlockState(rel).getValue(PowerState.STATE);
                useBlock(h, player, rel, ItemStack.EMPTY);
                PowerState toggled = h.getBlockState(rel).getValue(PowerState.STATE);
                h.assertTrue(toggled != initial, blk + " should toggle ON <-> OFF");

                // Broken state stays broken on click
                h.setBlock(rel, blk.defaultBlockState().setValue(PowerState.STATE, PowerState.BROKEN));
                useBlock(h, player, rel, ItemStack.EMPTY);
                h.assertTrue(h.getBlockState(rel).getValue(PowerState.STATE) == PowerState.BROKEN,
                        blk + " must stay BROKEN when clicked");
            }
            h.assertTrue(noises.get() == 0, "military power props must not emit sourceless NoiseEvents yet");
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
        }
        h.succeed();
    }

    @GameTest(template = "gametest/empty")
    public static void multiBlockContainersUseDistinctIds(GameTestHelper h) {
        h.assertFalse(
                BuiltInRegistries.BLOCK.getKey(MilitaryBlocks.WEAPON_CASE_LEFT.get())
                        .equals(BuiltInRegistries.BLOCK.getKey(MilitaryBlocks.WEAPON_CASE_RIGHT.get())),
                "2-long weapon case must use two distinct block IDs");
        h.assertFalse(
                BuiltInRegistries.BLOCK.getKey(MilitaryBlocks.TALL_LOCKER_BOTTOM.get())
                        .equals(BuiltInRegistries.BLOCK.getKey(MilitaryBlocks.TALL_LOCKER_TOP.get())),
                "2-tall locker must use two distinct block IDs");
        // They hold nothing of their own: their block entity is only somewhere for other mods' data (raid's loot marks).
        for (Block block : List.of(MilitaryBlocks.TALL_LOCKER_BOTTOM.get(), MilitaryBlocks.EQUIPMENT_CRATE.get())) {
            BlockEntity entity = block instanceof EntityBlock holder ? holder.newBlockEntity(BlockPos.ZERO, block.defaultBlockState()) : null;
            h.assertTrue(entity instanceof ContainerShellBlockEntity && !(entity instanceof Container),
                    block + " should have a shell block entity holding nothing, not " + entity);
        }
        h.succeed();
    }

    @GameTest(template = "gametest/empty")
    public static void fixedWeaponsMatchContract(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        ItemStack pickaxe = new ItemStack(Items.NETHERITE_PICKAXE);
        BlockPos abs = h.absolutePos(new BlockPos(2, 2, 2));
        Block[] weapons = {
                MilitaryBlocks.HEAVY_MACHINE_GUN.get(),
                MilitaryBlocks.MORTAR.get(),
                MilitaryBlocks.AUTO_TURRET.get(),
        };
        for (Block weapon : weapons) {
            BlockState def = weapon.defaultBlockState();
            h.assertTrue(def.getProperties().size() == 2, weapon + " must only declare facing and broken properties");
            h.assertTrue(def.hasBlockEntity() == (weapon == MilitaryBlocks.HEAVY_MACHINE_GUN.get()), weapon + ": only the machine gun fires, with a BlockEntity");
            h.assertTrue(Block.getDrops(def, level, abs, null, player, pickaxe).isEmpty(),
                    weapon + " must have noLootTable()");
            h.assertFalse(def.isValidSpawn(level, abs, EntityType.ZOMBIE),
                    weapon + " must disallow mob spawning");
        }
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

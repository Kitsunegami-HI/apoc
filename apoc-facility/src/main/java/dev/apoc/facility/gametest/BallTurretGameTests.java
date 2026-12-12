package dev.apoc.facility.gametest;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityConfig;
import dev.apoc.facility.military.MilitaryBlocks;
import dev.apoc.facility.weapon.BallTurretBlock;
import dev.apoc.facility.weapon.BallTurretBlockEntity;
import dev.apoc.facility.weapon.BallTurretPartBlock;
import dev.apoc.facility.weapon.BallTurretSeat;
import dev.apoc.facility.weapon.FixedWeapons;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.lib.tag.ApocTags;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Ark Twin Anti-Aircraft Ball Turret: 3x3x3 placement, curved walk-in & hatch collision, climbable ladder shaft,
 * seat control & pitch clamping, alternating twin-barrel hitscan with flak splash, and heat/overheat lockout.
 */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class BallTurretGameTests {
    private static final String RANGE = "gametest/empty_48";
    private static final BlockPos CORE_UPRIGHT = new BlockPos(24, 1, 40);
    private static final BlockPos CORE_UNDERSLUNG = new BlockPos(24, 7, 40);

    private BallTurretGameTests() {}

    /** Upright placement occupies 27 cells with an open rear doorway and tears down all 27 when any part breaks. */
    @GameTest(template = RANGE, batch = "aa-upright")
    public static void uprightPlacementCollisionAndCleanup(GameTestHelper h) {
        ServerPlayer placer = player(h, new Vec3(24.5, 0, 44.5), 180, 0);
        try {
            BlockPos deck = h.absolutePos(new BlockPos(24, -1, 40));
            BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(deck), Direction.UP, deck, false);
            InteractionResult placed = new ItemStack(MilitaryBlocks.ARK_AA_TURRET.get())
                    .useOn(new BlockPlaceContext(placer, InteractionHand.MAIN_HAND,
                            new ItemStack(MilitaryBlocks.ARK_AA_TURRET.get()), hit));
            h.assertTrue(placed.consumesAction(), "upright turret item failed to place on deck");

            ServerLevel level = h.getLevel();
            BlockPos absCore = h.absolutePos(CORE_UPRIGHT);
            h.assertTrue(level.getBlockState(absCore).getBlock() instanceof BallTurretBlock b && !b.hanging(),
                    "core block missing at " + absCore);

            int parts = 0;
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (dx == 0 && dy == 0 && dz == 0) continue;
                        if (level.getBlockState(absCore.offset(dx, dy, dz)).getBlock() instanceof BallTurretPartBlock) {
                            parts++;
                        }
                    }
                }
            }
            h.assertTrue(parts == 26, "expected 26 turret parts, got " + parts);

            // Facing north -> rear doorway is south (+Z) at (0, 0, +1) mid and (0, -1, +1) threshold floor
            BlockPos doorwayMid = absCore.south();
            BlockPos doorwayFloor = absCore.south().below();
            BlockPos frontWall = absCore.north();
            h.assertTrue(level.getBlockState(doorwayMid).getCollisionShape(level, doorwayMid).isEmpty(),
                    "rear doorway must have empty collision");
            h.assertTrue(level.getBlockState(doorwayFloor).getCollisionShape(level, doorwayFloor).max(Direction.Axis.Y) <= 0.25,
                    "rear doorway floor should be walkable step");
            h.assertFalse(level.getBlockState(frontWall).getCollisionShape(level, frontWall).isEmpty(),
                    "front shell should have solid curved collision");

            // Breaking any single part tears down all 27 blocks cleanly
            level.removeBlock(frontWall, false);
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        h.assertTrue(level.getBlockState(absCore.offset(dx, dy, dz)).isAir(),
                                "leftover block after teardown at " + dx + "," + dy + "," + dz);
                    }
                }
            }
        } finally {
            leave(placer);
        }
        h.succeed();
    }

    /** Water walled in against the open rear doorway stays out: no cell is washed out, so the turret stands. */
    @GameTest(template = RANGE, batch = "aa-upright", timeoutTicks = 200)
    public static void waterDoesNotWashATurretAway(GameTestHelper h) {
        ServerPlayer placer = player(h, new Vec3(24.5, 0, 44.5), 180, 0);
        try {
            BlockPos deck = h.absolutePos(new BlockPos(24, -1, 40));
            BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(deck), Direction.UP, deck, false);
            ItemStack stack = new ItemStack(MilitaryBlocks.ARK_AA_TURRET.get());
            h.assertTrue(stack.useOn(new BlockPlaceContext(placer, InteractionHand.MAIN_HAND, stack, hit)).consumesAction(),
                    "upright turret item failed to place on deck");
        } finally {
            leave(placer);
        }
        BlockPos doorway = CORE_UPRIGHT.south(), spring = doorway.south();
        // Walled in but for the side toward the doorway: water goes where it can fall first, so give it nowhere else.
        for (BlockPos wall : new BlockPos[] {spring.below(), spring.south(), spring.east(), spring.west()}) {
            h.setBlock(wall, Blocks.STONE.defaultBlockState());
        }
        h.setBlock(spring, Blocks.WATER.defaultBlockState());
        h.runAfterDelay(100, () -> {
            h.assertTrue(h.getBlockState(CORE_UPRIGHT).getBlock() instanceof BallTurretBlock, "water washed the turret away");
            h.assertTrue(h.getBlockState(doorway).getBlock() instanceof BallTurretPartBlock, "water took the doorway");
            h.succeed();
        });
    }

    /** Underslung placement bolts flush beneath a hull block, has a climbable hatch shaft, and solid glass floor. */
    @GameTest(template = RANGE, batch = "aa-underslung")
    public static void underslungPlacementFloorAndHatch(GameTestHelper h) {
        h.setBlock(CORE_UNDERSLUNG.above(2), Blocks.IRON_BLOCK);
        ServerPlayer placer = player(h, new Vec3(24.5, 5, 43.5), 180, -30);
        try {
            BlockPos ceiling = h.absolutePos(CORE_UNDERSLUNG.above(2));
            BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(ceiling), Direction.DOWN, ceiling, false);
            ItemStack stack = new ItemStack(MilitaryBlocks.ARK_AA_TURRET_UNDERSLUNG.get());
            InteractionResult placed = stack.useOn(new BlockPlaceContext(placer, InteractionHand.MAIN_HAND, stack, hit));
            h.assertTrue(placed.consumesAction(), "underslung turret failed to place under hull");

            ServerLevel level = h.getLevel();
            BlockPos absCore = h.absolutePos(CORE_UNDERSLUNG);
            BlockState coreState = level.getBlockState(absCore);
            h.assertTrue(coreState.getBlock() instanceof BallTurretBlock b && b.hanging(),
                    "underslung core not centered 2 blocks below hull");

            BlockPos bottomFloor = absCore.below();
            BlockPos topHatch = absCore.above();
            BlockState floorState = level.getBlockState(bottomFloor);
            BlockState hatchState = level.getBlockState(topHatch);

            h.assertFalse(floorState.getCollisionShape(level, bottomFloor).isEmpty(),
                    "underslung bottom center must be solid so player cannot fall");
            h.assertTrue(hatchState.getCollisionShape(level, topHatch).isEmpty(),
                    "underslung top hatch must be open to enter from hull");
            h.assertTrue(hatchState.isLadder(level, topHatch, placer)
                    && coreState.isLadder(level, absCore, placer)
                    && floorState.isLadder(level, bottomFloor, placer),
                    "entire center column of underslung turret must be climbable");
        } finally {
            leave(placer);
        }
        h.succeed();
    }

    /** Chair mounting respects PlayerActionEvent, seats player, clamps pitch by variant, and dismounts on cabin floor. */
    @GameTest(template = RANGE, batch = "aa-seat")
    public static void manningPitchClampSafeDismountAndActionBlock(GameTestHelper h) {
        placeDirect(h, CORE_UPRIGHT, false);
        ServerPlayer gunner = player(h, new Vec3(24.5, 0, 41.0), 180, 0);
        Consumer<PlayerActionEvent> refuse = e -> {
            if (e.player() == gunner && e.action().equals(FixedWeapons.ACTION)) e.setCanceled(true);
        };
        NeoForge.EVENT_BUS.addListener(refuse);
        try {
            // Denied by PlayerActionEvent
            useSeatPart(h, CORE_UPRIGHT, gunner);
            h.assertFalse(gunner.isPassenger(), "should not man turret when PlayerActionEvent is canceled");
            NeoForge.EVENT_BUS.unregister(refuse);

            // Allowed -> seats inside sphere with sitting pose
            BlockPos doorwayMid = h.absolutePos(CORE_UPRIGHT).south();
            h.assertTrue(h.getLevel().getBlockState(doorwayMid).getCollisionShape(h.getLevel(), doorwayMid).isEmpty(),
                    "doorway should be open before manning");

            useSeatPart(h, CORE_UPRIGHT, gunner);
            h.assertTrue(gunner.getVehicle() instanceof BallTurretSeat, "right-clicking chair part should mount BallTurretSeat");
            BallTurretSeat seat = (BallTurretSeat) gunner.getVehicle();
            h.assertTrue(seat.shouldRiderSit(), "gunner should sit in turret chair");
            h.assertFalse(h.getLevel().getBlockState(doorwayMid).getCollisionShape(h.getLevel(), doorwayMid).isEmpty(),
                    "doorway collision should seal while manned");

            // Rotate away from home while manned, then verify dismount homes aim back to FACING and reopens doorway
            BallTurretBlockEntity be = h.getBlockEntity(CORE_UPRIGHT);
            be.point(45.0F, -20.0F);
            gunner.stopRiding();
            h.assertTrue(near(be.yaw(), Direction.NORTH.toYRot()) && near(be.pitch(), 0.0F),
                    "turret should reset aim to home facing on dismount, got yaw=" + be.yaw() + " pitch=" + be.pitch());
            h.assertTrue(h.getLevel().getBlockState(doorwayMid).getCollisionShape(h.getLevel(), doorwayMid).isEmpty(),
                    "doorway should reopen after dismount");

            // Yaw is unconstrained (360°); pitch clamped [-85, +15] upright and [-15, +85] underslung
            h.assertTrue(near(BallTurretSeat.clampPitch(-90.0F, false), -85.0F), "upright min pitch clamp wrong");
            h.assertTrue(near(BallTurretSeat.clampPitch(45.0F, false), 15.0F), "upright max pitch clamp wrong");
            h.assertTrue(near(BallTurretSeat.clampPitch(-60.0F, true), -15.0F), "underslung min pitch clamp wrong");
            h.assertTrue(near(BallTurretSeat.clampPitch(90.0F, true), 85.0F), "underslung max pitch clamp wrong");

            // Dismount lands safely on cabin floor inside turret
            Vec3 dismount = seat.getDismountLocationForPassenger(gunner);
            Vec3 expectedFloor = Vec3.atLowerCornerOf(h.absolutePos(CORE_UPRIGHT)).add(0.5, -0.875, 0.5);
            h.assertTrue(dismount.distanceTo(expectedFloor) < 0.05, "dismount missed cabin floor: " + dismount);
        } finally {
            NeoForge.EVENT_BUS.unregister(refuse);
            leave(gunner);
        }
        h.succeed();
    }

    /** Alternates left/right barrels, clears own 3x3x3 hull, deals direct + flak splash damage, emits noise, and overheats at 100%. */
    @GameTest(template = RANGE, batch = "aa-fire")
    public static void twinFireFlakSelfClearanceNoiseAndOverheat(GameTestHelper h) {
        placeDirect(h, CORE_UPRIGHT, false);
        ServerPlayer gunner = player(h, new Vec3(24.5, 0, 41.0), 180, 0);
        // Primary target straight north within range; nearby bystander within flak splash radius (2.0 blocks)
        IronGolem primary = golem(h, 24.5, 0, 30.5);
        IronGolem bystander = golem(h, 26.2, 0, 30.5);
        List<NoiseEvent> noises = new ArrayList<>();
        Consumer<NoiseEvent> hear = e -> {
            if (e.source() == gunner && e.kind().equals(FixedWeapons.AA_NOISE)) noises.add(e);
        };
        NeoForge.EVENT_BUS.addListener(hear);

        useSeatPart(h, CORE_UPRIGHT, gunner);
        BallTurretSeat seat = (BallTurretSeat) gunner.getVehicle();
        gunner.lookAt(EntityAnchorArgument.Anchor.EYES, primary.getBoundingBox().getCenter());
        BallTurretBlockEntity be = h.getBlockEntity(CORE_UPRIGHT);

        // First shot should use left barrel (nextLeft=true -> flips to false)
        h.assertTrue(be.nextBarrelLeft(), "first barrel should be left");
        h.assertFalse(be.nextBarrelLeft(), "second barrel should alternate to right");

        // Pre-heat near 100% so two shots drive it into overheat lockout (heatPerShot = 2.8)
        CompoundTag hotTag = new CompoundTag();
        hotTag.putFloat("heat", 96.0F);
        hotTag.putBoolean("overheated", false);
        be.loadWithComponents(hotTag, h.getLevel().registryAccess());

        seat.pull(gunner, true);
        h.runAfterDelay(6, () -> {
            try {
                float pLost = lost(primary);
                float bLost = lost(bystander);
                h.assertTrue(pLost >= FacilityConfig.arkAaTurretDamage() * 2.0F - 0.1F,
                        "expected at least 2 direct hits (~28 dmg) clearing own hull, lost=" + pLost);
                h.assertTrue(bLost > 0.0F, "flak splash should hurt nearby bystander, lost=" + bLost);
                h.assertTrue(be.overheated(), "turret should lock in overheat state after hitting 100%");
                DamageSource src = primary.getLastDamageSource();
                h.assertTrue(src != null && src.is(DamageTypeTags.IS_PROJECTILE) && src.is(ApocTags.DamageTypes.PIERCING),
                        "AA damage type missing expected tags: " + src);
                h.assertFalse(noises.isEmpty(), "firing should emit aa_turret NoiseEvent");

                // While overheated, pulling trigger does not fire again (simulate 1s cooling -> still >0 and locked)
                float snapshot = lost(primary);
                seat.pull(gunner, true);
                h.runAfterDelay(5, () -> {
                    try {
                        h.assertTrue(near(lost(primary), snapshot), "overheated turret fired before cooling to 0%");

                        // Force-cool back to 0 and verify next tick clears lockout and fires again
                        CompoundTag coolTag = new CompoundTag();
                        coolTag.putFloat("heat", 0.5F);
                        coolTag.putBoolean("overheated", true);
                        be.loadWithComponents(coolTag, h.getLevel().registryAccess());
                        h.runAfterDelay(4, () -> {
                            try {
                                h.assertFalse(be.overheated(), "turret did not clear overheat at 0%");
                                seat.pull(gunner, true);
                                h.runAfterDelay(3, () -> {
                                    try {
                                        h.assertTrue(lost(primary) > snapshot, "cooled turret failed to resume fire");
                                    } finally {
                                        NeoForge.EVENT_BUS.unregister(hear);
                                        leave(gunner);
                                    }
                                    h.succeed();
                                });
                            } catch (RuntimeException e) {
                                NeoForge.EVENT_BUS.unregister(hear);
                                leave(gunner);
                                throw e;
                            }
                        });
                    } catch (RuntimeException e) {
                        NeoForge.EVENT_BUS.unregister(hear);
                        leave(gunner);
                        throw e;
                    }
                });
            } catch (RuntimeException e) {
                NeoForge.EVENT_BUS.unregister(hear);
                leave(gunner);
                throw e;
            }
        });
    }

    private static void placeDirect(GameTestHelper h, BlockPos relCore, boolean hanging) {
        BlockPos absCore = h.absolutePos(relCore);
        BlockState coreState = (hanging ? MilitaryBlocks.ARK_AA_TURRET_UNDERSLUNG.get() : MilitaryBlocks.ARK_AA_TURRET.get())
                .defaultBlockState().setValue(BallTurretBlock.FACING, Direction.NORTH);
        h.getLevel().setBlock(absCore, coreState, 3);
        BallTurretBlock.placeParts(h.getLevel(), absCore, Direction.NORTH, hanging);
    }

    private static void useSeatPart(GameTestHelper h, BlockPos relCore, ServerPlayer player) {
        BlockPos absCore = h.absolutePos(relCore);
        BlockPos chairPos = absCore.below();
        h.getLevel().getBlockState(chairPos).useWithoutItem(
                h.getLevel(), player, new BlockHitResult(Vec3.atCenterOf(chairPos), Direction.UP, chairPos, false));
    }

    private static ServerPlayer player(GameTestHelper h, Vec3 relPos, float yaw, float pitch) {
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        Vec3 abs = h.absoluteVec(relPos);
        player.moveTo(abs.x, abs.y, abs.z, yaw, pitch);
        return player;
    }

    private static IronGolem golem(GameTestHelper h, double x, double y, double z) {
        IronGolem golem = h.spawn(EntityType.IRON_GOLEM, new Vec3(x, y, z));
        golem.setNoAi(true);
        return golem;
    }

    private static float lost(IronGolem golem) {
        return golem.getMaxHealth() - golem.getHealth();
    }

    private static boolean near(float a, float b) {
        return Math.abs(a - b) < 1e-3F;
    }

    private static void leave(ServerPlayer... players) {
        for (ServerPlayer p : players) {
            p.stopRiding();
            p.server.getPlayerList().remove(p);
        }
    }
}

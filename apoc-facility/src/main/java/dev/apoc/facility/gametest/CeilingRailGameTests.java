package dev.apoc.facility.gametest;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.military.CeilingRailBlock;
import dev.apoc.facility.military.CeilingRailBlock.Mount;
import dev.apoc.facility.military.CeilingRailNetwork;
import dev.apoc.facility.military.MilitaryBlocks;
import dev.apoc.facility.military.RailMotorBlock;
import dev.apoc.lib.event.AreaStrikeEvent;
import dev.apoc.lib.event.BuildingRenewedEvent;
import dev.apoc.lib.event.PlayerActionEvent;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * GameTests for {@link CeilingRailBlock} and {@link RailMotorBlock}: zero-collision traversal, 4-way & dy=±1
 * doorway connections, flush/drop/suspended mounts, bounded BFS power propagation, sneak-shutoff gated by
 * {@link PlayerActionEvent}, gunfire motor damage, and blast deformation without ceiling craters.
 */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class CeilingRailGameTests {
    private static final String AREA = "gametest/empty_48", BATCH = "ceiling_rail";

    private CeilingRailGameTests() {}

    @GameTest(template = AREA, batch = BATCH)
    public static void railConnectsFourWaysAndMountsByRoomHeight(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockState rail = MilitaryBlocks.CEILING_RAIL.get().defaultBlockState();

        // No survival mining tool boost and extremely high destroy speed (50.0F, 1200.0F blast resistance)
        h.assertFalse(rail.is(BlockTags.MINEABLE_WITH_PICKAXE), "ceiling_rail must not have a pickaxe speed boost");
        h.assertFalse(rail.is(BlockTags.MINEABLE_WITH_AXE), "ceiling_rail must not have an axe speed boost");
        h.assertTrue(rail.getDestroySpeed(level, h.absolutePos(new BlockPos(2, 2, 2))) >= 50.0F,
                "ceiling_rail must mine very slowly in survival");

        // Build a 3-tall corridor (x=2..4, floor y=1, air y=2..4, ceiling y=5) joining a 4-tall hall (x=5..7, air y=2..5, ceiling y=6)
        for (int x = 2; x <= 7; x++) {
            for (int z = 2; z <= 6; z++) {
                h.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
                h.setBlock(new BlockPos(x, x <= 4 ? 5 : 6, z), Blocks.STONE);
            }
        }

        // Crossroad in 3-tall corridor at (3, 4, 4)
        BlockPos center3 = new BlockPos(3, 4, 4);
        h.setBlock(center3, rail);
        h.setBlock(center3.north(), rail);
        h.setBlock(center3.south(), rail);
        h.setBlock(center3.west(), rail);
        h.setBlock(center3.east(), rail); // (4, 4, 4) — doorway side of 3-tall corridor

        // 4-tall hall rail at floor+3 (5, 5, 4) stepping up dy=+1 from (4, 4, 4), plus (6, 5, 4)
        BlockPos hall4Drop = new BlockPos(5, 5, 4);
        BlockPos hall4Next = new BlockPos(6, 5, 4);
        h.setBlock(hall4Drop, rail);
        h.setBlock(hall4Next, rail);

        // Suspended rail at floor+2 inside 4-tall hall (7, 4, 2) with 1 air block below ceiling y=6
        BlockPos hall4Suspended = new BlockPos(7, 4, 2);
        h.setBlock(hall4Suspended, rail);

        BlockState cState = h.getBlockState(center3);
        h.assertTrue(cState.getCollisionShape(level, h.absolutePos(center3)).isEmpty(), "ceiling_rail must have empty collision");
        h.assertTrue(cState.getValue(CeilingRailBlock.NORTH) && cState.getValue(CeilingRailBlock.EAST)
                        && cState.getValue(CeilingRailBlock.SOUTH) && cState.getValue(CeilingRailBlock.WEST),
                "crossroad should connect all 4 directions: " + cState);
        h.assertTrue(cState.getValue(CeilingRailBlock.MOUNT) == Mount.FLUSH, "3-tall rail should be FLUSH: " + cState);

        BlockState door3State = h.getBlockState(center3.east());
        BlockState door4State = h.getBlockState(hall4Drop);
        h.assertTrue(door3State.getValue(CeilingRailBlock.EAST), "3-tall doorway rail must step-connect EAST to 4-tall hall");
        h.assertTrue(door4State.getValue(CeilingRailBlock.WEST) && door4State.getValue(CeilingRailBlock.EAST),
                "4-tall doorway rail must step-connect WEST and level-connect EAST: " + door4State);
        h.assertTrue(door4State.getValue(CeilingRailBlock.MOUNT) == Mount.DROP, "4-tall floor+3 rail should auto-DROP: " + door4State);
        h.assertTrue(door4State.getCollisionShape(level, h.absolutePos(hall4Drop)).isEmpty(), "DROP rail must still have empty collision");

        BlockState suspState = h.getBlockState(hall4Suspended);
        h.assertTrue(suspState.getValue(CeilingRailBlock.MOUNT) == Mount.SUSPENDED,
                "4-tall floor+2 rail should auto-SUSPEND upward to ceiling: " + suspState);

        // Rotation & mirror permutation check for Jigsaw placement
        BlockState ne = rail.setValue(CeilingRailBlock.NORTH, true).setValue(CeilingRailBlock.EAST, true);
        BlockState rot90 = ne.rotate(Rotation.CLOCKWISE_90);
        h.assertTrue(rot90.getValue(CeilingRailBlock.EAST) && rot90.getValue(CeilingRailBlock.SOUTH)
                        && !rot90.getValue(CeilingRailBlock.NORTH) && !rot90.getValue(CeilingRailBlock.WEST),
                "CW_90 should rotate N+E to E+S: " + rot90);
        BlockState mirLR = ne.mirror(Mirror.LEFT_RIGHT);
        h.assertTrue(mirLR.getValue(CeilingRailBlock.SOUTH) && mirLR.getValue(CeilingRailBlock.EAST)
                        && !mirLR.getValue(CeilingRailBlock.NORTH),
                "LEFT_RIGHT mirror should flip N to S: " + mirLR);

        h.succeed();
    }

    @GameTest(template = AREA, batch = BATCH)
    public static void motorPowersNetworkAndSneakShutoffRespectsPlayerAction(GameTestHelper h) {
        BlockState rail = MilitaryBlocks.CEILING_RAIL.get().defaultBlockState();
        BlockState motor = MilitaryBlocks.RAIL_MOTOR.get().defaultBlockState();

        // Build an L-shaped rail line (x=10..14, z=10 and z=10..12 at x=14)
        for (int x = 10; x <= 14; x++) h.setBlock(new BlockPos(x, 4, 10), rail);
        for (int z = 11; z <= 12; z++) h.setBlock(new BlockPos(14, 4, z), rail);

        // Unpowered until a rail_motor attaches
        h.assertFalse(h.getBlockState(new BlockPos(10, 4, 10)).getValue(CeilingRailBlock.POWERED),
                "rail without motor must be unpowered");

        BlockPos motor1 = new BlockPos(9, 4, 10);
        h.setBlock(motor1, motor);
        h.assertTrue(h.getBlockState(motor1).getLightEmission() == 7, "powered motor should emit indicator light 7");
        h.assertTrue(h.getBlockState(new BlockPos(10, 4, 10)).getValue(CeilingRailBlock.POWERED), "near rail must energize");
        h.assertTrue(h.getBlockState(new BlockPos(14, 4, 12)).getValue(CeilingRailBlock.POWERED), "far rail must energize");

        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        BlockPos absMotor1 = h.absolutePos(motor1);
        BlockHitResult hit1 = new BlockHitResult(Vec3.atCenterOf(absMotor1), Direction.SOUTH, absMotor1, false);

        // Standing (non-sneaking) right-click must NOT turn off motor
        player.setShiftKeyDown(false);
        h.getBlockState(motor1).useWithoutItem(h.getLevel(), player, hit1);
        h.assertTrue(h.getBlockState(motor1).getValue(RailMotorBlock.POWERED), "standing right-click must not shut off motor");

        // Sneaking right-click vetoed by PlayerActionEvent must NOT turn off motor
        player.setShiftKeyDown(true);
        Consumer<PlayerActionEvent> veto = e -> {
            if (e.action().equals(RailMotorBlock.SHUTOFF_ACTION)) e.setCanceled(true);
        };
        NeoForge.EVENT_BUS.addListener(veto);
        try {
            InteractionResult res = h.getBlockState(motor1).useWithoutItem(h.getLevel(), player, hit1);
            h.assertTrue(res == InteractionResult.FAIL, "vetoed shutoff should return FAIL");
            h.assertTrue(h.getBlockState(motor1).getValue(RailMotorBlock.POWERED), "vetoed shutoff must keep motor on");
        } finally {
            NeoForge.EVENT_BUS.unregister(veto);
        }

        // Add a redundant second motor at the far end; shutting off motor1 keeps network powered
        BlockPos motor2 = new BlockPos(14, 4, 13);
        h.setBlock(motor2, motor);
        h.getBlockState(motor1).useWithoutItem(h.getLevel(), player, hit1);
        h.assertFalse(h.getBlockState(motor1).getValue(RailMotorBlock.POWERED), "sneak right-click must shut off motor1");
        h.assertTrue(h.getBlockState(motor1).getLightEmission() == 0, "shut-off motor indicator light must extinguish");
        h.assertTrue(h.getBlockState(new BlockPos(10, 4, 10)).getValue(CeilingRailBlock.POWERED),
                "network must stay powered while redundant motor2 is still on");

        // Shut off motor2 -> entire network immediately de-energizes
        BlockPos absMotor2 = h.absolutePos(motor2);
        h.getBlockState(motor2).useWithoutItem(h.getLevel(), player,
                new BlockHitResult(Vec3.atCenterOf(absMotor2), Direction.SOUTH, absMotor2, false));
        h.assertFalse(h.getBlockState(motor2).getValue(RailMotorBlock.POWERED), "motor2 must shut off");
        h.assertFalse(h.getBlockState(new BlockPos(10, 4, 10)).getValue(CeilingRailBlock.POWERED),
                "near rail must de-energize when last motor shuts off");
        h.assertFalse(h.getBlockState(new BlockPos(14, 4, 12)).getValue(CeilingRailBlock.POWERED),
                "far rail must de-energize when last motor shuts off");

        h.succeed();
    }

    /**
     * A building put back has its rails working again. It is put back a chunk at a time: rails that come back before
     * their motor have no power, and get it with that.
     */
    @GameTest(template = AREA, batch = BATCH)
    public static void railsRunOnceTheirBuildingIsPutBack(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockState rail = MilitaryBlocks.CEILING_RAIL.get().defaultBlockState();
        List<BlockPos> rails = new ArrayList<>();
        for (int x = 10; x <= 14; x++) h.setBlock(new BlockPos(x, 4, 10), rail);
        BlockPos motor = h.absolutePos(new BlockPos(9, 4, 10));
        level.setBlockAndUpdate(motor, MilitaryBlocks.RAIL_MOTOR.get().defaultBlockState());
        Map<BlockPos, BlockState> built = new LinkedHashMap<>();
        for (int x = 10; x <= 14; x++) {
            BlockPos at = h.absolutePos(new BlockPos(x, 4, 10));
            rails.add(at);
            built.put(at, level.getBlockState(at));
        }
        built.put(motor, level.getBlockState(motor));
        h.assertTrue(built.values().stream().allMatch(s -> s.getValue(BlockStateProperties.POWERED)), "the rails had no power to begin with");

        CeilingRailNetwork.applyBlast(level, Vec3.atCenterOf(motor.above()), 4.2F, null);
        h.assertTrue(level.getBlockState(motor).getValue(RailMotorBlock.BROKEN) && level.getBlockState(rails.getFirst()).getValue(CeilingRailBlock.BROKEN), "the blast broke nothing");
        h.assertFalse(level.getBlockState(rails.getLast()).getValue(CeilingRailBlock.POWERED), "with its motor broken the last rail has power");

        putBack(level, built, rails.subList(0, 3));
        h.assertTrue(rails.stream().noneMatch(p -> level.getBlockState(p).getValue(CeilingRailBlock.POWERED)), "rails without a motor have power");
        putBack(level, built, List.of(rails.get(3), motor));
        for (BlockPos p : built.keySet()) h.assertTrue(level.getBlockState(p) == built.get(p), "at " + h.relativePos(p) + " there is " + level.getBlockState(p) + ", not " + built.get(p));
        h.succeed();
    }

    /** Puts {@code places} back as apoc-raid does. */
    private static void putBack(ServerLevel level, Map<BlockPos, BlockState> built, List<BlockPos> places) {
        for (BlockPos p : places) level.setBlock(p, built.get(p), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        NeoForge.EVENT_BUS.post(new BuildingRenewedEvent(level, places.getFirst(), places));
    }

    @GameTest(template = AREA, batch = BATCH)
    public static void blockInDoorwayStepPartsPowerAndClearingItJoinsAgain(GameTestHelper h) {
        // A 3-tall corridor (x=2..4: floor y=1, ceiling y=5) opening into a 4-tall hall (x=5..7: ceiling y=6)
        for (int x = 2; x <= 7; x++) {
            h.setBlock(new BlockPos(x, 1, 4), Blocks.STONE);
            h.setBlock(new BlockPos(x, x <= 4 ? 5 : 6, 4), Blocks.STONE);
        }
        BlockState rail = MilitaryBlocks.CEILING_RAIL.get().defaultBlockState();
        BlockPos corridor = new BlockPos(3, 4, 4);
        h.setBlock(corridor, rail);
        h.setBlock(new BlockPos(4, 4, 4), rail);
        h.setBlock(new BlockPos(5, 5, 4), rail);
        h.setBlock(new BlockPos(6, 5, 4), MilitaryBlocks.RAIL_MOTOR.get().defaultBlockState());
        h.assertTrue(h.getBlockState(corridor).getValue(CeilingRailBlock.POWERED),
                "corridor rail must be powered from the hall's motor through the doorway step");

        // A block put under the hall rail, in the step, parts the corridor from the motor; taking it out joins them again
        BlockPos step = new BlockPos(5, 4, 4);
        h.setBlock(step, Blocks.STONE);
        h.startSequence()
                .thenWaitUntil(() -> h.assertFalse(h.getBlockState(corridor).getValue(CeilingRailBlock.POWERED),
                        "corridor rail parted from every motor must lose power"))
                .thenExecute(() -> h.setBlock(step, Blocks.AIR))
                .thenWaitUntil(() -> h.assertTrue(h.getBlockState(corridor).getValue(CeilingRailBlock.POWERED),
                        "corridor rail joined to the motor again must be powered"))
                .thenSucceed();
    }

    @GameTest(template = AREA, batch = BATCH)
    public static void gunfireBreaksMotorButPassesThroughRail(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos railPos = new BlockPos(20, 4, 10);
        BlockPos motorPos = new BlockPos(21, 4, 10);
        h.setBlock(railPos, MilitaryBlocks.CEILING_RAIL.get().defaultBlockState());
        h.setBlock(motorPos, MilitaryBlocks.RAIL_MOTOR.get().defaultBlockState());
        h.assertTrue(h.getBlockState(railPos).getValue(CeilingRailBlock.POWERED), "rail must start powered");

        // Collider raycast (used by TaCZ EntityKineticBullet & vanilla Projectile) passes right through ceiling_rail and hits rail_motor
        Vec3 start = Vec3.atCenterOf(h.absolutePos(railPos)).add(-1.0, 0.25, 0.0);
        Vec3 end = Vec3.atCenterOf(h.absolutePos(motorPos)).add(1.0, 0.25, 0.0);
        BlockHitResult clip = level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
        h.assertTrue(clip.getType() == HitResult.Type.BLOCK && clip.getBlockPos().equals(h.absolutePos(motorPos)),
                "bullet collider raycast must pass through ceiling_rail and strike rail_motor, got " + clip.getBlockPos());

        // Projectile impact breaks rail_motor and de-energizes connected rail
        Arrow arrow = new Arrow(EntityType.ARROW, level);
        h.getBlockState(motorPos).onProjectileHit(level, h.getBlockState(motorPos), clip, arrow);
        BlockState afterMotor = h.getBlockState(motorPos);
        h.assertTrue(afterMotor.getValue(RailMotorBlock.BROKEN) && !afterMotor.getValue(RailMotorBlock.POWERED),
                "projectile hit must break rail_motor: " + afterMotor);
        h.assertFalse(h.getBlockState(railPos).getValue(CeilingRailBlock.POWERED),
                "rail must lose power after motor is shot out");

        // Hitscan helper (MachineGun / BallTurretWeapon) also breaks an intact motor
        BlockPos motor2 = new BlockPos(23, 4, 10);
        h.setBlock(motor2, MilitaryBlocks.RAIL_MOTOR.get().defaultBlockState());
        h.assertTrue(RailMotorBlock.onWeaponHit(level, null, h.absolutePos(motor2)), "hitscan weapon hit must break motor");
        h.assertTrue(h.getBlockState(motor2).getValue(RailMotorBlock.BROKEN), "motor2 must be broken after hitscan");

        h.succeed();
    }

    @GameTest(template = AREA, batch = BATCH)
    public static void explosionsSeverRailWithoutCratersAndSplitPower(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        // Build a 3-tall corridor x=2..14, z=20 (floor y=1, air y=2..4, solid stone ceiling y=5)
        for (int x = 2; x <= 14; x++) {
            h.setBlock(new BlockPos(x, 1, 20), Blocks.STONE);
            h.setBlock(new BlockPos(x, 5, 20), Blocks.STONE);
        }
        BlockPos motorWest = new BlockPos(2, 4, 20);
        h.setBlock(motorWest, MilitaryBlocks.RAIL_MOTOR.get().defaultBlockState());
        for (int x = 3; x <= 14; x++) {
            h.setBlock(new BlockPos(x, 4, 20), MilitaryBlocks.CEILING_RAIL.get().defaultBlockState());
        }
        h.assertTrue(h.getBlockState(new BlockPos(14, 4, 20)).getValue(CeilingRailBlock.POWERED),
                "east end rail must start powered by west motor");

        // 1. AreaStrikeEvent (apoc-gear grenade/C2/C4) below x=8 breaks mid-span rail without touching stone ceiling
        //    (upstream x=3 is >5m away so it stays intact & powered; downstream x=14 is severed and loses power)
        Vec3 grenadeAt = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(8, 2, 20))).add(0, 0.2, 0);
        AreaStrikeEvent.post(level, grenadeAt, 5.0F, 28.0F, ApocFacility.id("test_grenade"), null);

        BlockState midRail = h.getBlockState(new BlockPos(8, 4, 20));
        h.assertTrue(midRail.is(MilitaryBlocks.CEILING_RAIL.get()), "blast must keep ceiling_rail block in place");
        h.assertTrue(midRail.getValue(CeilingRailBlock.BROKEN) && !midRail.getValue(CeilingRailBlock.POWERED),
                "mid-span rail must become broken=true, powered=false: " + midRail);
        h.assertBlockPresent(Blocks.STONE, new BlockPos(8, 5, 20));
        h.assertTrue(h.getBlockState(new BlockPos(3, 4, 20)).getValue(CeilingRailBlock.POWERED),
                "west upstream segment connected to motor must remain powered");
        h.assertFalse(h.getBlockState(new BlockPos(14, 4, 20)).getValue(CeilingRailBlock.POWERED),
                "east isolated segment severed from motor must immediately lose power");

        // 2. Real vanilla TNT explosion must NOT delete ceiling_rail or rail_motor into air, and must flip both to broken=true
        BlockPos tntRail = new BlockPos(30, 4, 20);
        BlockPos tntMotor = new BlockPos(31, 4, 20);
        h.setBlock(tntRail, MilitaryBlocks.CEILING_RAIL.get().defaultBlockState());
        h.setBlock(tntMotor, MilitaryBlocks.RAIL_MOTOR.get().defaultBlockState());
        Vec3 tntPos = Vec3.atCenterOf(h.absolutePos(new BlockPos(30, 2, 20)));
        level.explode(null, tntPos.x, tntPos.y, tntPos.z, 3.0F, Level.ExplosionInteraction.TNT);

        BlockState rAfter = h.getBlockState(tntRail);
        BlockState mAfter = h.getBlockState(tntMotor);
        h.assertTrue(rAfter.is(MilitaryBlocks.CEILING_RAIL.get()) && rAfter.getValue(CeilingRailBlock.BROKEN)
                        && !rAfter.getValue(CeilingRailBlock.POWERED),
                "TNT explosion must deform ceiling_rail in place without blowing a hole: " + rAfter);
        h.assertTrue(mAfter.is(MilitaryBlocks.RAIL_MOTOR.get()) && mAfter.getValue(RailMotorBlock.BROKEN)
                        && !mAfter.getValue(RailMotorBlock.POWERED),
                "TNT explosion must break rail_motor in place without deleting it: " + mAfter);

        h.succeed();
    }
}

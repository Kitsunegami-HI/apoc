package dev.apoc.facility.gametest;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityBlocks;
import dev.apoc.facility.FacilityConfig;
import dev.apoc.facility.military.MilitaryBlocks;
import dev.apoc.facility.military.PowerState;
import dev.apoc.facility.military.WireMeshFenceBlock;
import dev.apoc.facility.safehouse.RepellerBlock;
import dev.apoc.facility.safehouse.SafehouseGateBlock;
import dev.apoc.lib.event.RepelEvent;
import dev.apoc.lib.service.SafehouseQuery;
import dev.apoc.lib.tag.ApocTags;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * What runs off a safehouse's generator: its gate, its fences and its repeller. A batch to each: a generator reaches the
 * tests about it too. The generators are taken away again, as in {@link SafehouseGameTests}.
 */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class SafehousePowerGameTests {
    private static final String EMPTY = "gametest/empty";
    private static final BlockPos GENERATOR = new BlockPos(1, 2, 1);
    /** The lower left of a gate two wide and two high, across the room. */
    private static final BlockPos GATE = new BlockPos(2, 2, 3);

    private SafehousePowerGameTests() {}

    private static void generator(GameTestHelper h, PowerState state) {
        h.setBlock(GENERATOR, FacilityBlocks.SAFEHOUSE_GENERATOR.get().defaultBlockState().setValue(PowerState.STATE, state));
    }

    private static List<BlockPos> gate() {
        return List.of(GATE, GATE.east(), GATE.above(), GATE.east().above());
    }

    private static boolean open(GameTestHelper h) {
        long up = gate().stream().filter(p -> h.getBlockState(p).getValue(SafehouseGateBlock.OPEN)).count();
        h.assertTrue(up == 0 || up == 4, up + " of its four panels are up");
        return up == 4;
    }

    /** Someone who only goes where they are put, standing against the gate's inside, or in it. */
    private static <T extends Mob> T at(GameTestHelper h, EntityType<T> type, double z) {
        T who = h.spawnWithNoFreeWill(type, new Vec3(3, 2, z));
        who.setNoGravity(true);
        return who;
    }

    /** A step that gets nowhere, for the blocks it is in to find it. */
    private static void touch(LivingEntity who) {
        who.move(MoverType.SELF, new Vec3(0, 0, 0.001));
    }

    /**
     * It stands open till the generator starts, and again once it is broken. Shut, it goes up for whoever touches it or uses
     * it, and comes down a while after they are gone; not for the infected.
     */
    @GameTest(template = EMPTY, batch = "safehouse-gate", timeoutTicks = 300)
    public static void theGateGoesUpForAllButTheInfected(GameTestHelper h) {
        for (BlockPos p : gate()) h.setBlock(p, FacilityBlocks.SAFEHOUSE_GATE.get());
        generator(h, PowerState.OFF);
        h.assertTrue(open(h), "with no power it is shut");
        h.assertTrue(h.getBlockState(GATE).getCollisionShape(h.getLevel(), h.absolutePos(GATE)).isEmpty(), "open, it is in the way");
        h.assertFalse(h.getBlockState(GATE).getValue(SafehouseGateBlock.TOP), "a panel with one over it counts as the topmost");

        generator(h, PowerState.ON);
        h.assertFalse(open(h), "the generator started, and it stands open");
        BlockState shut = h.getBlockState(GATE);
        h.assertTrue(shut.getBlockPathType(h.getLevel(), h.absolutePos(GATE), null) == PathType.DOOR_WOOD_CLOSED, "nobody takes it for a door");
        h.assertTrue(shut.is(ApocTags.Blocks.DOORLIKE) && shut.is(ApocTags.Blocks.BREAKABLE), "the infected do not take it for one");

        var husk = at(h, EntityType.HUSK, 3.1);
        touch(husk);
        h.assertFalse(open(h), "it went up for an infected");
        husk.discard();
        var villager = at(h, EntityType.VILLAGER, 3.1);
        touch(villager);
        h.assertTrue(open(h), "it did not go up for a villager");
        h.startSequence()
                .thenIdle(SafehouseGateBlock.OPEN_TICKS + 15)
                .thenExecute(() -> {
                    h.assertTrue(open(h), "it came down on someone");
                    villager.discard();
                })
                .thenIdle(12)
                .thenExecute(() -> {
                    h.assertFalse(open(h), "with nobody in it, it stayed up");
                    Player player = h.makeMockPlayer(GameType.SURVIVAL);
                    BlockPos top = h.absolutePos(GATE.east().above());
                    h.getLevel().getBlockState(top).useWithoutItem(h.getLevel(), player, new BlockHitResult(Vec3.atCenterOf(top), Direction.NORTH, top, false));
                    h.assertTrue(open(h), "used, it did not go up");
                })
                .thenIdle(SafehouseGateBlock.OPEN_TICKS + 2)
                .thenExecute(() -> {
                    h.assertFalse(open(h), "used, it stayed up");
                    SafehouseQuery.get().hit(h.getLevel(), h.absolutePos(GENERATOR), FacilityConfig.safehouseGeneratorDurability(), null);
                    h.assertTrue(open(h), "the generator broke, and it is still shut");
                    h.setBlock(GENERATOR, Blocks.AIR);
                })
                .thenSucceed();
    }

    /** The fence shocks whoever touches it while the generator runs, and no one else. */
    @GameTest(template = EMPTY, batch = "safehouse-fence")
    public static void theFenceIsLive(GameTestHelper h) {
        BlockPos fence = new BlockPos(3, 2, 3);
        h.setBlock(fence, MilitaryBlocks.WIRE_MESH_FENCE.get());
        generator(h, PowerState.OFF);
        var beside = at(h, EntityType.VILLAGER, 3.0);
        beside.setPos(h.absoluteVec(new Vec3(3.5, 2, 2.9)));
        float health = beside.getHealth();
        touch(beside);
        h.assertTrue(beside.getHealth() == health && !h.getBlockState(fence).getValue(WireMeshFenceBlock.LIVE), "a dead fence hurt them");

        generator(h, PowerState.ON);
        h.assertTrue(h.getBlockState(fence).getValue(WireMeshFenceBlock.LIVE), "the generator started, and the fence is dead");
        touch(beside);
        h.assertTrue(beside.getHealth() == health - FacilityConfig.fenceDamage(), "it took " + (health - beside.getHealth()) + " off them");
        touch(beside);
        h.assertTrue(beside.getHealth() == health - FacilityConfig.fenceDamage(), "it hit twice at once");
        BlockPos placed = fence.above();
        h.setBlock(placed, MilitaryBlocks.WIRE_MESH_FENCE.get());
        beside.setPos(h.absoluteVec(new Vec3(3.5, 3, 2.9)));
        beside.invulnerableTime = 0;
        touch(beside);
        h.assertTrue(h.getBlockState(placed).getValue(WireMeshFenceBlock.LIVE) && beside.getHealth() < health - FacilityConfig.fenceDamage(),
                "one that did not know of the power did not find out");

        h.setBlock(GENERATOR, Blocks.AIR);
        h.assertFalse(h.getBlockState(fence).getValue(WireMeshFenceBlock.LIVE), "with the generator gone it is live");
        beside.discard();
        h.succeed();
    }

    /** The repeller sends its pulse a second after the generator starts, as far and as long as the config says, then not for a while. */
    @GameTest(template = EMPTY, batch = "safehouse-repeller", timeoutTicks = 200)
    public static void theRepellerPulses(GameTestHelper h) {
        BlockPos repeller = new BlockPos(3, 2, 3);
        List<RepelEvent> pulses = new ArrayList<>();
        Consumer<RepelEvent> heard = e -> {
            if (e.level() == h.getLevel() && e.from().equals(Vec3.atCenterOf(h.absolutePos(repeller)))) pulses.add(e);
        };
        NeoForge.EVENT_BUS.addListener(RepelEvent.class, heard);
        h.setBlock(repeller, FacilityBlocks.INFECTED_REPELLER.get());
        generator(h, PowerState.OFF);
        h.startSequence()
                .thenIdle(45)
                .thenExecute(() -> {
                    h.assertTrue(pulses.isEmpty(), "with no power it pulsed");
                    generator(h, PowerState.ON);
                    h.assertTrue(h.getBlockState(repeller).getValue(RepellerBlock.POWERED), "the generator started, and it is dead");
                })
                .thenIdle(60)
                .thenExecute(() -> {
                    NeoForge.EVENT_BUS.unregister(heard);
                    h.setBlock(GENERATOR, Blocks.AIR);
                    h.assertTrue(pulses.size() == 1, "in three seconds it pulsed " + pulses.size() + " times");
                    RepelEvent pulse = pulses.getFirst();
                    h.assertTrue(pulse.radius() == FacilityConfig.repellerRadius() && pulse.ticks() == FacilityConfig.repelledSeconds() * 20,
                            "it reaches " + pulse.radius() + " for " + pulse.ticks());
                    h.assertFalse(h.getBlockState(repeller).getValue(RepellerBlock.POWERED), "with the generator gone it runs");
                })
                .thenSucceed();
    }
}

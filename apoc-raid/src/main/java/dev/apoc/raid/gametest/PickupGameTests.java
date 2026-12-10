package dev.apoc.raid.gametest;

import static dev.apoc.raid.gametest.ExtractionGameTests.BATCH;

import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.event.PickupEvent;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.lib.service.PickupQuery;
import dev.apoc.lib.service.SafehouseQuery;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.extraction.Camps;
import dev.apoc.raid.extraction.ExtractionPoint;
import dev.apoc.raid.extraction.Extractions;
import dev.apoc.raid.extraction.PickupBeaconBlock;
import dev.apoc.raid.extraction.Pickups;
import dev.apoc.raid.extraction.Safehouses;
import dev.apoc.raid.sortie.Sorties;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Pickups, the way out of a camp or a safehouse. As in {@link ExtractionGameTests}, whose batch turns the extraction
 * layer on, the tests look at the calls at the game times they choose. The beacons stand well above the ground, clear of
 * the region's scattered points.
 */
@GameTestHolder(ApocRaid.MODID)
@PrefixGameTestTemplate(false)
public final class PickupGameTests {
    private static final String EMPTY = "gametest/empty";
    private static final BlockPos BEACON = new BlockPos(1, 12, 1);

    private PickupGameTests() {}

    private static void put(GameTestHelper h, boolean safehouse) {
        h.setBlock(BEACON, Extractions.PICKUP_BEACON.get().defaultBlockState().setValue(PickupBeaconBlock.SAFEHOUSE, safehouse));
    }

    /** Right-clicks the beacon, from above. */
    private static void use(GameTestHelper h, ServerPlayer player) {
        BlockPos at = h.absolutePos(BEACON);
        h.getLevel().getBlockState(at).useWithoutItem(h.getLevel(), player, new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
    }

    /** A player on a sortie, standing {@code dx, dy, dz} from the middle of the pad's floor: on top of the beacon. */
    private static ServerPlayer at(GameTestHelper h, double dx, double dy, double dz) {
        ServerPlayer player = ExtractionGameTests.onSortie(h, h.absolutePos(BEACON), 1.5, 1, 1.5);
        Vec3 middle = Vec3.atBottomCenterOf(h.absolutePos(BEACON.above()));
        player.moveTo(middle.x + dx, middle.y + dy, middle.z + dz);
        return player;
    }

    private static boolean out(ServerPlayer player) {
        return !Sorties.current(player).active();
    }

    /** What the pickups of the test's own beacon are told of, by name. */
    private static final class Heard implements AutoCloseable {
        private final List<String> all = new ArrayList<>();
        private Set<ServerPlayer> taken = Set.of();
        private final Consumer<PickupEvent.Called> called;
        private final Consumer<PickupEvent.Departed> departed;
        private final Consumer<PickupEvent.Cancelled> cancelled;

        Heard(GameTestHelper h) {
            BlockPos at = h.absolutePos(BEACON);
            called = e -> {
                if (e.pad().beacon().equals(at)) all.add("called by " + e.by().getScoreboardName() + ", " + e.arrivesIn() + ", " + e.leavesIn());
            };
            departed = e -> {
                if (!e.pad().beacon().equals(at)) return;
                all.add("departed");
                taken = Set.copyOf(e.taken());
            };
            cancelled = e -> {
                if (e.pad().beacon().equals(at)) all.add("cancelled");
            };
            NeoForge.EVENT_BUS.addListener(PickupEvent.Called.class, called);
            NeoForge.EVENT_BUS.addListener(PickupEvent.Departed.class, departed);
            NeoForge.EVENT_BUS.addListener(PickupEvent.Cancelled.class, cancelled);
        }

        @Override
        public void close() {
            NeoForge.EVENT_BUS.unregister(called);
            NeoForge.EVENT_BUS.unregister(departed);
            NeoForge.EVENT_BUS.unregister(cancelled);
        }
    }

    /** Takes the beacon away, and the pickup called to it, and the players off. */
    private static void cleanUp(GameTestHelper h, ServerPlayer... players) {
        h.setBlock(BEACON, Blocks.AIR);
        Pickups.tick(h.getLevel(), h.absolutePos(BEACON), 0);
        for (ServerPlayer p : players) RaidTestPlayers.leave(p);
    }

    /**
     * Called, with no craft to come, the pickup takes everyone on a sortie who stands on the pad as it leaves, not before: the stranger in its
     * corner and the downed, but nobody a step off it, a floor up or a floor down, not the caller who walked off, and nobody
     * who is on no sortie. Using the beacon again meanwhile starts nothing over.
     */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void whoStandsOnThePadLeaves(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos at = h.absolutePos(BEACON);
        double edge = RaidConfig.padRadius() + 0.5;
        put(h, false);
        ServerPlayer caller = at(h, 1, 0, 0);
        ServerPlayer stranger = at(h, edge - 0.1, 1, 0.1 - edge);
        ServerPlayer downed = at(h, 0, 0, 0);
        ServerPlayer beside = at(h, edge + 0.1, 0, 0);
        ServerPlayer upstairs = at(h, 1, 4, 0);
        ServerPlayer downstairs = at(h, 1, -3, 0);
        ServerPlayer visitor = at(h, 0, 0, 2);
        Sorties.abandon(visitor);
        try (Heard heard = new Heard(h)) {
            SortieTestHooks.recordNoise();
            long now = level.getGameTime();
            use(h, caller);
            List<NoiseEvent> noises = SortieTestHooks.stopNoise();
            int arrives = RaidConfig.callSeconds() * 20;
            int leaves = arrives + RaidConfig.staySeconds() * 20;
            h.assertTrue(heard.all.equals(List.of("called by " + caller.getScoreboardName() + ", " + arrives + ", " + leaves)), "called, it was told " + heard.all);
            h.assertTrue(noises.stream().anyMatch(n -> n.kind().equals(Pickups.PICKUP) && n.loudness() == (float) RaidConfig.callLoudness()),
                    "no noise of the call: " + noises);
            caller.moveTo(caller.getX() + 30, caller.getY(), caller.getZ());
            Pickups.tick(level, at, now + arrives);
            Pickups.call(stranger, at, now + arrives);
            SortieTestHooks.refuse = Extractions.START_EXTRACTION; // downed, as apoc-medical would have it
            Pickups.tick(level, at, now + leaves - 1);
            h.assertTrue(!out(stranger) && !out(downed) && Pickups.called(level, at), "it left early");
            Pickups.tick(level, at, now + leaves);
            h.assertTrue(out(stranger), "a stranger on the pad stayed behind");
            h.assertTrue(out(downed), "one downed on the pad stayed behind");
            h.assertFalse(out(beside), "one beside the pad was taken");
            h.assertFalse(out(upstairs), "one a floor above the pad was taken");
            h.assertFalse(out(downstairs), "one a floor below the pad was taken");
            h.assertFalse(out(caller), "the caller was taken from far off the pad");
            h.assertFalse(Pickups.called(level, at), "it is still there");
            h.assertTrue(heard.all.size() == 2 && heard.all.getLast().equals("departed"), "in all, it was told " + heard.all);
            h.assertTrue(heard.taken.equals(Set.of(stranger, downed)), "it took " + heard.taken);
        } finally {
            SortieTestHooks.refuse = null;
            SortieTestHooks.stopNoise();
            cleanUp(h, caller, stranger, downed, beside, upstairs, downstairs, visitor);
        }
        h.succeed();
    }

    /** With a craft to come for them, it takes those in it, and nobody else on the pad; empty, it leaves all the same. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void whoIsInTheCraftLeaves(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos at = h.absolutePos(BEACON);
        put(h, false);
        ServerPlayer inside = at(h, 1, 1, 0), outside = at(h, 0, 0, 0), visitor = at(h, 1, 1, 1);
        Sorties.abandon(visitor);
        Set<ServerPlayer> aboard = new HashSet<>(Set.of(inside, visitor));
        try (Heard heard = new Heard(h)) {
            Pickups.setTestCraft((pad, player) -> pad.equals(Pickups.pad(at)) && aboard.contains(player));
            int leaves = (RaidConfig.callSeconds() + RaidConfig.staySeconds()) * 20;
            long now = level.getGameTime();
            Pickups.call(outside, at, now);
            Pickups.tick(level, at, now + leaves);
            h.assertTrue(out(inside), "one in the craft stayed behind");
            h.assertFalse(out(outside), "one on the pad, but not in the craft, was taken");
            h.assertTrue(heard.taken.equals(Set.of(inside)), "it took " + heard.taken);
            aboard.clear();
            Pickups.call(outside, at, now);
            Pickups.tick(level, at, now + leaves);
            h.assertTrue(heard.all.size() == 4 && heard.all.getLast().equals("departed") && heard.taken.isEmpty(), "empty, it was told " + heard.all);
            h.assertFalse(Pickups.called(level, at) || out(outside), "empty, it stays, or takes someone");
        } finally {
            Pickups.setTestCraft(null);
            cleanUp(h, inside, outside, visitor);
        }
        h.succeed();
    }

    /**
     * A craft that takes its time to be off takes those who are still in it by then, and at once whom it cannot have in it
     * as it flies. Its beacon gone meanwhile does not call it off, and it is not called again before.
     */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void theCraftTakesItsTime(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos at = h.absolutePos(BEACON);
        put(h, false);
        ServerPlayer stays = at(h, 1, 1, 0), steps = at(h, 1, 1, 1), downed = at(h, 0, 1, 0);
        Set<ServerPlayer> aboard = new HashSet<>(Set.of(stays, steps, downed));
        List<Integer> left = new ArrayList<>();
        Consumer<PickupEvent.Leaving> craft = e -> {
            if (!e.pad().beacon().equals(at)) return;
            left.add(e.aboard().size());
            e.take(60);
            e.take(20);
            aboard.remove(downed);
        };
        NeoForge.EVENT_BUS.addListener(PickupEvent.Leaving.class, craft);
        try (Heard heard = new Heard(h)) {
            Pickups.setTestCraft((pad, player) -> aboard.contains(player));
            long now = level.getGameTime(), leaves = now + (RaidConfig.callSeconds() + RaidConfig.staySeconds()) * 20L;
            Pickups.call(stays, at, now);
            Pickups.tick(level, at, leaves);
            h.assertTrue(left.equals(List.of(3)), "as it left, it was told " + left);
            h.assertTrue(out(downed), "one it cannot fly with stayed behind");
            h.setBlock(BEACON, Blocks.AIR);
            aboard.remove(steps);
            Pickups.call(stays, at, leaves + 30);
            Pickups.tick(level, at, leaves + 59);
            h.assertTrue(!out(stays) && Pickups.called(level, at) && heard.all.size() == 1, "it was off early: " + heard.all);
            Pickups.tick(level, at, leaves + 60);
            h.assertTrue(left.size() == 1 && heard.all.size() == 2 && heard.all.getLast().equals("departed"), "in all, it was told " + heard.all);
            h.assertTrue(out(stays) && heard.taken.equals(Set.of(stays, downed)), "it took " + heard.taken);
            h.assertFalse(out(steps) || Pickups.called(level, at), "it took one who had got out, or is still there");
        } finally {
            NeoForge.EVENT_BUS.unregister(craft);
            Pickups.setTestCraft(null);
            cleanUp(h, stays, steps, downed);
        }
        h.succeed();
    }

    /** Coming down in the camp or a safehouse, and staying: nobody is taken until someone calls. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void nobodyLeavesUncalled(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos at = h.absolutePos(BEACON);
        put(h, true);
        ServerPlayer player = at(h, 1, 0, 1);
        try (Heard heard = new Heard(h)) {
            Camps.setTestAnchorage(GlobalPos.of(level.dimension(), at));
            Safehouses.setTestQuery(ExtractionGameTests.safehouses(level, List.of(new SafehouseQuery.Safehouse(at, 32))));
            for (long t = 0; t <= 2000; t += 5) {
                Extractions.tick(player, t);
                Pickups.tick(level, at, t);
            }
            h.assertFalse(out(player), "one who only stood there was taken");
            h.assertFalse(Extractions.countingDown(player), "a countdown runs in the camp");
            h.assertTrue(heard.all.isEmpty(), "uncalled, it was told " + heard.all);
        } finally {
            Camps.setTestAnchorage(null);
            Safehouses.setTestQuery(null);
            cleanUp(h, player);
        }
        h.succeed();
    }

    /** Only someone on a sortie calls, and whom no mod holds back (as apoc-medical does the downed). */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void whoMayCall(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos at = h.absolutePos(BEACON);
        put(h, false);
        ServerPlayer player = at(h, 1, 0, 0);
        try {
            SortieTestHooks.refuse = Extractions.START_EXTRACTION;
            use(h, player);
            h.assertFalse(Pickups.called(level, at), "one held back called a pickup");
            SortieTestHooks.refuse = null;
            Sorties.abandon(player);
            use(h, player);
            h.assertFalse(Pickups.called(level, at), "one on no sortie called a pickup");
            Sorties.start(player, at);
            use(h, player);
            h.assertTrue(Pickups.called(level, at), "one on a sortie could not call a pickup");
        } finally {
            SortieTestHooks.refuse = null;
            cleanUp(h, player);
        }
        h.succeed();
    }

    /**
     * A safehouse's beacon works only in a safehouse that is on: off, or somewhere else, it calls nothing; falling, the
     * safehouse calls off the pickup on its way. Any other beacon works anywhere.
     */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void aSafehousesPadNeedsItOn(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos at = h.absolutePos(BEACON);
        PickupQuery.Pad pad = new PickupQuery.Pad(at, RaidConfig.padRadius());
        List<SafehouseQuery.Safehouse> on = new ArrayList<>();
        put(h, true);
        ServerPlayer player = at(h, 1, 0, 0);
        try (Heard heard = new Heard(h)) {
            Safehouses.setTestQuery(ExtractionGameTests.safehouses(level, on));
            on.add(new SafehouseQuery.Safehouse(at.offset(40, 0, 0), 32));
            use(h, player);
            h.assertFalse(Pickups.called(level, at), "with its safehouse off, the beacon called a pickup");
            h.assertFalse(PickupQuery.get().pads(level).contains(pad), "with its safehouse off, the pad is listed");

            on.add(new SafehouseQuery.Safehouse(at.offset(10, -20, 0), 32));
            h.assertTrue(PickupQuery.get().pads(level).contains(pad), "with its safehouse on, the pad is not listed");
            use(h, player);
            h.assertTrue(Pickups.called(level, at), "with its safehouse on, the beacon called nothing");
            on.removeLast();
            long late = level.getGameTime() + (RaidConfig.callSeconds() + RaidConfig.staySeconds()) * 20L;
            Pickups.tick(level, at, late);
            h.assertFalse(Pickups.called(level, at), "its safehouse fallen, the pickup still comes");
            h.assertFalse(out(player), "its safehouse fallen, the pickup took the player");
            h.assertTrue(heard.all.size() == 2 && heard.all.getLast().equals("cancelled"), "in all, it was told " + heard.all);

            put(h, false);
            h.assertTrue(PickupQuery.get().pads(level).contains(pad), "a beacon that is no safehouse's is not listed");
            use(h, player);
            h.assertTrue(Pickups.called(level, at), "a beacon that is no safehouse's called nothing");
            h.setBlock(BEACON, Blocks.AIR);
            h.assertFalse(PickupQuery.get().pads(level).contains(pad), "a pad without its beacon is listed");
            Pickups.tick(level, at, late);
            h.assertFalse(Pickups.called(level, at) || out(player), "its beacon gone, the pickup still comes");
        } finally {
            Safehouses.setTestQuery(null);
            cleanUp(h, player);
        }
        h.succeed();
    }

    /** A beacon that comes with its chunk (a building's) is listed once it loads; nobody in survival breaks one. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void aBuildingsBeaconIsListed(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        PickupQuery.Pad pad = Pickups.pad(h.absolutePos(BEACON));
        // As the world's generation puts blocks, without a word to them: there is only its block entity loading, next tick.
        level.captureBlockSnapshots = true;
        try {
            put(h, false);
        } finally {
            level.captureBlockSnapshots = false;
            level.capturedBlockSnapshots.clear();
        }
        h.runAfterDelay(2, () -> {
            try {
                h.assertTrue(PickupQuery.get().pads(level).contains(pad), "a beacon that came with the chunk is not listed");
                h.assertTrue(h.getBlockState(BEACON).getDestroySpeed(level, pad.beacon()) < 0, "a beacon can be mined");
            } finally {
                cleanUp(h);
            }
            h.succeed();
        });
    }

    /**
     * The camp gets a beacon if it has none within reach: in the ground near the anchorage, where it is lowest, flush with
     * it, and not in place of a barrel.
     */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void theCampGetsABeacon(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        // Far from every test's structures, whose pits and walls the ground would be looked for among.
        BlockPos camp = RegionPos.of(h.absolutePos(BEACON)).offset(20, 20).center(0);
        int reach = ExtractionPoint.SETTLE;
        List<BlockPos> near = new ArrayList<>();
        try {
            Camps.setTestAnchorage(GlobalPos.of(level.dimension(), camp));
            for (int dx = -reach; dx <= reach; dx += reach) {
                for (int dz = -reach; dz <= reach; dz += reach) level.getChunk(camp.offset(dx, 0, dz));
            }
            // The ground there is flat; a barrel in one pit, and an empty one a little farther off.
            BlockPos ground = camp.atY(level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, camp.getX(), camp.getZ()) - 1);
            BlockState earth = level.getBlockState(ground);
            BlockPos barrel = ground.below(), pit = ground.offset(3, 0, 0);
            level.setBlockAndUpdate(ground, Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(barrel, Blocks.BARREL.defaultBlockState());
            level.setBlockAndUpdate(pit, Blocks.AIR.defaultBlockState());
            Camps.keepABeacon(level.getServer());
            h.assertTrue(level.getBlockState(barrel).is(Blocks.BARREL), "the camp's beacon took a barrel's place");
            near = beaconsNear(level, camp);
            h.assertTrue(near.equals(List.of(pit.below())), "the lowest ground is at " + pit.below() + ", and the camp has beacons at " + near);
            BlockPos at = near.getFirst();
            h.assertTrue(level.getBlockState(at).isCollisionShapeFullBlock(level, at), "the camp's beacon cannot be stood on");
            for (BlockPos dug : List.of(ground, barrel, pit)) level.setBlockAndUpdate(dug, earth);
            Camps.keepABeacon(level.getServer());
            h.assertTrue(beaconsNear(level, camp).equals(near), "the camp, which has a beacon, got another");

            // A building's own, at the edge of reach.
            level.setBlockAndUpdate(at, earth);
            BlockPos own = camp.offset(reach, level.getSeaLevel(), -reach);
            level.setBlockAndUpdate(own, Extractions.PICKUP_BEACON.get().defaultBlockState());
            Camps.keepABeacon(level.getServer());
            near = beaconsNear(level, camp);
            h.assertTrue(near.equals(List.of(own)), "the camp, which brought its own beacon, has them at " + near);
        } finally {
            Camps.setTestAnchorage(null);
            for (BlockPos at : beaconsNear(level, camp)) level.removeBlock(at, false);
        }
        h.succeed();
    }

    private static List<BlockPos> beaconsNear(ServerLevel level, BlockPos camp) {
        return Pickups.pads(level).stream().map(PickupQuery.Pad::beacon).filter(at -> at.atY(0).closerThan(camp.atY(0), 32)).toList();
    }
}

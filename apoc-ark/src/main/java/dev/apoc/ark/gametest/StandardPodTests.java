package dev.apoc.ark.gametest;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.ArkMilestones;
import dev.apoc.ark.block.ArkBlocks;
import dev.apoc.ark.item.ArkItems;
import dev.apoc.ark.landing.LandingSites;
import dev.apoc.ark.landing.PodLaunches;
import dev.apoc.ark.landing.PodPayloads;
import dev.apoc.ark.landing.PodScreens;
import dev.apoc.ark.protect.FreeBuildZone;
import dev.apoc.ark.ship.ArkHull;
import dev.apoc.ark.ship.ArkPoint;
import dev.apoc.ark.ship.ArkState;
import dev.apoc.ark.ship.ArkTravel;
import dev.apoc.lib.event.LandingEvent;
import dev.apoc.map.SurveyReport;
import dev.apoc.map.TerrainSummary;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The standard pod: a point picked on the map, in batch {@value ArkDimensionTests#SHIP} (the nether is the ark with the
 * placeholder hull; the surface is the flat test overworld, the landing area x and z 0 to 512). apoc-map surveys a
 * freshly generated chunk only once it is saved, and pre-generation is off in the batch, so each test generates and
 * surveys the ground around its point first. Each test has its own point.
 */
@GameTestHolder(ApocArk.MODID)
@PrefixGameTestTemplate(false)
public final class StandardPodTests {
    private static final String ROOM = "gametest/room";
    private static final int TIMEOUT = 600;

    private StandardPodTests() {}

    private static ServerLevel surface(GameTestHelper h) {
        return h.getLevel().getServer().getLevel(ArkConfig.ship().surface());
    }

    /** A player in the pod bay with two drop pods. */
    static ServerPlayer atThePodBay(GameTestHelper h) {
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        player.getInventory().add(new ItemStack(ArkItems.DROP_POD.get(), 2));
        ArkState.Spot bay = ArkState.get(h.getLevel().getServer()).spot(ArkPoint.POD_BAY).orElseThrow(() -> new IllegalStateException("no pod bay"));
        if (!ArkTravel.bringAboard(player, bay, ApocArk.id("gametest"))) throw new IllegalStateException("could not bring the player aboard");
        return player;
    }

    /** Generates the chunks within reach of {@code pick} and surveys them. */
    private static CompletableFuture<SurveyReport> prepare(GameTestHelper h, BlockPos pick) {
        ServerLevel surface = surface(h);
        ChunkPos from = new ChunkPos(pick.offset(-PodLaunches.NEAR - 1, 0, -PodLaunches.NEAR - 1));
        ChunkPos to = new ChunkPos(pick.offset(PodLaunches.NEAR + 1, 0, PodLaunches.NEAR + 1));
        for (int cx = from.x; cx <= to.x; cx++) {
            for (int cz = from.z; cz <= to.z; cz++) surface.getChunk(cx, cz);
        }
        return TerrainSummary.survey(surface, from, to);
    }

    /** Water on every column from {@code min} to {@code max} (x and z), standing where one would stand. */
    private static void flood(ServerLevel level, int minX, int minZ, int maxX, int maxZ) {
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                int feet = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                level.setBlock(new BlockPos(x, feet, z), Blocks.WATER.defaultBlockState(), 2);
            }
        }
    }

    private static BlockPos top(ServerLevel level, int x, int z) {
        return new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1, z);
    }

    /** A picked point one can stand on is landed on, not the dip dug near it, and one of the two drop pods is used up. */
    @GameTest(template = ROOM, batch = ArkDimensionTests.SHIP, timeoutTicks = TIMEOUT)
    public static void standardPodLandsNearThePick(GameTestHelper h) {
        AtomicReference<BlockPos> dug = new AtomicReference<>();
        AtomicReference<BlockState> ground = new AtomicReference<>();
        ServerPlayer player = atThePodBay(h);
        BlockPos pick = new BlockPos(200, 0, 200);
        CompletableFuture<SurveyReport> surveyed = prepare(h, pick);
        AtomicBoolean launched = new AtomicBoolean();
        AtomicReference<LandingEvent> landed = new AtomicReference<>();
        Consumer<LandingEvent> listener = e -> {
            if (e.player() == player) landed.set(e);
        };
        NeoForge.EVENT_BUS.addListener(listener);
        h.succeedWhen(() -> {
            if (!launched.get()) {
                h.assertTrue(surveyed.isDone(), "the ground is still being surveyed");
                surface(h).getChunk(pick.offset(4, 0, 0));
                dug.set(top(surface(h), pick.getX() + 4, pick.getZ()));
                ground.set(surface(h).getBlockState(dug.get()));
                surface(h).setBlock(dug.get(), Blocks.AIR.defaultBlockState(), 3);
                h.assertTrue(PodLaunches.launchStandard(player, pick.getX(), pick.getZ()), "the standard pod did not launch");
                launched.set(true);
            }
            h.assertTrue(landed.get() != null, "the pod has not landed");
            surface(h).setBlock(dug.get(), ground.get(), 3);
            NeoForge.EVENT_BUS.unregister(listener);
            ServerLevel surface = surface(h);
            BlockPos at = player.blockPosition();
            h.assertTrue(player.level() == surface, "the player is not on the surface");
            int dx = at.getX() - pick.getX(), dz = at.getZ() - pick.getZ();
            h.assertTrue(dx == 0 && dz == 0, "the pod landed at " + at + ", not on the pick " + pick);
            h.assertTrue(LandingSites.standable(surface, at.below()), "the pod landed somewhere one cannot stand, at " + at);
            h.assertTrue(landed.get().pod().equals(PodLaunches.STANDARD) && landed.get().landing().equals(at),
                    "the landing event does not say where and how the player landed");
            h.assertTrue(PodLaunches.dropPods(player) == 1, "of two drop pods, " + PodLaunches.dropPods(player) + " are left after one launch");
            h.assertTrue(TestPlayers.has(player, ArkMilestones.DROP_POD), "no milestone for the drop");
        });
    }

    /**
     * The site is spoilt while the pod seals: its chunk stayed loaded, the drop checks the site again, and the pod lands
     * somewhere else. Magma rather than water, which would run all round.
     */
    @GameTest(template = ROOM, batch = ArkDimensionTests.SHIP, timeoutTicks = TIMEOUT)
    public static void spoiltSiteIsLookedForAgain(GameTestHelper h) {
        ServerPlayer player = atThePodBay(h);
        ServerLevel surface = surface(h);
        BlockPos pick = new BlockPos(100, 0, 100);
        CompletableFuture<SurveyReport> surveyed = prepare(h, pick);
        AtomicBoolean launched = new AtomicBoolean();
        AtomicReference<BlockPos> spoilt = new AtomicReference<>();
        AtomicReference<BlockState> ground = new AtomicReference<>();
        h.succeedWhen(() -> {
            if (!launched.get()) {
                h.assertTrue(surveyed.isDone(), "the ground is still being surveyed");
                h.assertTrue(PodLaunches.launchStandard(player, pick.getX(), pick.getZ()), "the standard pod did not launch");
                launched.set(true);
            }
            if (spoilt.get() == null) {
                BlockPos site = PodLaunches.site(player).orElse(null);
                h.assertTrue(site != null, "no site yet");
                h.assertTrue(PodLaunches.ticketChunks(player).contains(new ChunkPos(site)), "the launch let the site's chunk go before the drop");
                ground.set(surface.getBlockState(site.below()));
                surface.setBlock(site.below(), Blocks.MAGMA_BLOCK.defaultBlockState(), 3);
                spoilt.set(site);
            }
            h.assertTrue(player.level() == surface, "the pod has not landed");
            BlockPos at = player.blockPosition();
            h.assertFalse(at.equals(spoilt.get()), "the pod landed on the magma that spoilt its site");
            h.assertTrue(LandingSites.standable(surface, at.below()), "the pod landed somewhere one cannot stand, at " + at);
            surface.setBlock(spoilt.get().below(), ground.get(), 3);
        });
    }

    @GameTest(template = ROOM)
    public static void dropPodsCanBeCrafted(GameTestHelper h) {
        h.assertTrue(h.getLevel().getRecipeManager().byKey(ApocArk.id("drop_pod"))
                .map(r -> r.value().getResultItem(h.getLevel().registryAccess()).is(ArkItems.DROP_POD.get())).orElse(false), "there is no recipe for a drop pod");
        h.succeed();
    }

    /** Two pods bound for the same ground: one called off lets go of its chunks, and the other's stay loaded. */
    @GameTest(template = ROOM, batch = ArkDimensionTests.SHIP, timeoutTicks = TIMEOUT)
    public static void aLaunchCalledOffLeavesAnothersChunksLoaded(GameTestHelper h) {
        ServerPlayer leaver = atThePodBay(h), stayer = atThePodBay(h);
        BlockPos pick = new BlockPos(400, 0, 100);
        CompletableFuture<SurveyReport> surveyed = prepare(h, pick);
        AtomicBoolean launched = new AtomicBoolean(), left = new AtomicBoolean();
        h.succeedWhen(() -> {
            if (!launched.get()) {
                h.assertTrue(surveyed.isDone(), "the ground is still being surveyed");
                h.assertTrue(PodLaunches.launchStandard(leaver, pick.getX(), pick.getZ()) && PodLaunches.launchStandard(stayer, pick.getX(), pick.getZ()),
                        "the standard pods did not launch");
                launched.set(true);
            }
            if (!left.get()) {
                h.assertTrue(PodLaunches.site(leaver).isPresent() && PodLaunches.site(leaver).equals(PodLaunches.site(stayer)), "no sites yet");
                BlockPos home = h.absolutePos(new BlockPos(3, 1, 3));
                leaver.teleportTo(h.getLevel(), home.getX() + 0.5, home.getY(), home.getZ() + 0.5, Set.of(), 0, 0);
                left.set(true);
            }
            h.assertFalse(PodLaunches.launching(leaver), "the launch went on after the player left");
            h.assertTrue(PodLaunches.launching(stayer), "the other launch is over already");
            ChunkPos chunk = new ChunkPos(PodLaunches.site(stayer).orElseThrow());
            h.assertTrue(PodDropTests.holdsTicket(surface(h), chunk), "the launch called off let go of the other's chunk " + chunk);
        });
    }

    /** With no drop pod there is no picking a site, only the camp; with one thrown away as the pod seals, no drop. */
    @GameTest(template = ROOM, batch = ArkDimensionTests.SHIP, timeoutTicks = TIMEOUT)
    public static void standardPodNeedsADropPod(GameTestHelper h) {
        BlockPos pick = new BlockPos(100, 0, 300);
        CompletableFuture<SurveyReport> surveyed = prepare(h, pick);
        ServerPlayer without = atThePodBay(h), careless = atThePodBay(h);
        BlockPos bay = careless.blockPosition();
        without.getInventory().clearContent();
        AtomicBoolean launched = new AtomicBoolean();
        h.succeedWhen(() -> {
            if (!launched.get()) {
                h.assertTrue(surveyed.isDone(), "the ground is still being surveyed");
                h.assertFalse(PodLaunches.launchStandard(without, pick.getX(), pick.getZ()), "a standard pod launched without a drop pod");
                h.assertFalse(PodLaunches.launching(without), "a refused launch is on its way");
                h.assertTrue(PodLaunches.launchToCamp(without), "without a drop pod, the pod for the camp did not launch");
                h.assertTrue(PodLaunches.launchStandard(careless, pick.getX(), pick.getZ()), "the standard pod did not launch");
                careless.getInventory().clearContent();
                launched.set(true);
            }
            h.assertFalse(PodLaunches.launching(careless) || PodLaunches.launching(without), "the launches are still under way");
            h.assertTrue(careless.blockPosition().equals(bay), "a player who threw their drop pods away was dropped anyway");
            h.assertTrue(without.level() == surface(h), "the player without a drop pod did not get to the camp");
        });
    }

    /**
     * Batch {@value #UNSURVEYED}: the ark is anchored millions of blocks out, chosen afresh each run (the GameTest server
     * keeps its world from run to run, and anything a run loads there is surveyed when saved), so its ground cannot have
     * been surveyed by another test, an earlier run, or apoc-map's passive survey; pre-generation is off. The nether
     * stands in for the ark again, with the placeholder hull.
     */
    static final String UNSURVEYED = "apoc_ark.pod_unsurveyed";
    /** Chosen afresh for each run: the GameTest server keeps its world (run/world) from run to run. */
    static BlockPos farAnchor = new BlockPos(3_000_000, 0, -3_000_000);

    @BeforeBatch(batch = UNSURVEYED)
    public static void overUnsurveyedGround(ServerLevel level) {
        RandomSource random = RandomSource.create();
        farAnchor = new BlockPos((random.nextBoolean() ? 1 : -1) * (2_500_000 + random.nextInt(20_000_000)), 0,
                (random.nextBoolean() ? 1 : -1) * (2_500_000 + random.nextInt(20_000_000)));
        ArkConfig.override(new ArkConfig.Rules(Set.of(Level.NETHER), false, true, List.of(new FreeBuildZone(Level.NETHER, 0, 0, 20))));
        ArkConfig.overrideShip(ArkConfig.Ship.DEFAULT.inDimension(Level.NETHER).over(Level.OVERWORLD, farAnchor.getX(), farAnchor.getZ(), 256));
        ArkConfig.overridePregen(ArkConfig.Pregen.OFF);
        if (!ArkHull.place(level.getServer())) throw new IllegalStateException("could not place the hull in the stand-in ark");
    }

    @AfterBatch(batch = UNSURVEYED)
    public static void afterUnsurveyed(ServerLevel level) {
        ArkConfig.overridePregen(null);
        ArkConfig.overrideShip(null);
        ArkConfig.override(null);
    }

    /** Ground nobody has surveyed (it does not even exist): the map shows nothing there, and the pod refuses it. */
    @GameTest(template = ROOM, batch = UNSURVEYED)
    public static void standardPodNeedsSurveyedGround(GameTestHelper h) {
        ServerPlayer player = atThePodBay(h);
        BlockPos pick = farAnchor;
        h.assertFalse(surface(h).hasChunk(pick.getX() >> 4, pick.getZ() >> 4), "the test's far ground is loaded: something reached it");
        h.assertFalse(TerrainSummary.surveyed(surface(h), new ChunkPos(pick)), "the test's far ground was surveyed");
        h.assertFalse(PodLaunches.launchStandard(player, pick.getX(), pick.getZ()), "a standard pod launched for unsurveyed ground");
        h.assertFalse(PodLaunches.launching(player), "a refused launch is on its way");
        h.succeed();
    }

    @GameTest(template = ROOM, batch = ArkDimensionTests.SHIP)
    public static void standardPodNeedsAPointInTheLandingArea(GameTestHelper h) {
        ServerPlayer player = atThePodBay(h);
        h.assertFalse(PodLaunches.launchStandard(player, -100, 100), "a standard pod launched for a point outside the landing area");
        h.assertFalse(PodLaunches.launching(player), "a refused launch is on its way");
        h.succeed();
    }

    /** Water all round the pick: nothing to stand on within reach, so the launch is called off and the player stays. */
    @GameTest(template = ROOM, batch = ArkDimensionTests.SHIP, timeoutTicks = TIMEOUT)
    public static void standardPodWithNowhereNearToStand(GameTestHelper h) {
        ServerPlayer player = atThePodBay(h);
        BlockPos bay = player.blockPosition();
        BlockPos pick = new BlockPos(300, 0, 300);
        int r = PodLaunches.NEAR + 1;
        CompletableFuture<SurveyReport> surveyed = prepare(h, pick);
        AtomicBoolean launched = new AtomicBoolean();
        h.succeedWhen(() -> {
            if (!launched.get()) {
                h.assertTrue(surveyed.isDone(), "the ground is still being surveyed");
                flood(surface(h), pick.getX() - r, pick.getZ() - r, pick.getX() + r, pick.getZ() + r);
                h.assertTrue(PodLaunches.launchStandard(player, pick.getX(), pick.getZ()), "the standard pod did not launch");
                launched.set(true);
            }
            h.assertFalse(PodLaunches.launching(player), "the launch is still under way");
            h.assertTrue(player.blockPosition().equals(bay), "the player left the pod bay with nowhere to stand");
            h.assertTrue(PodLaunches.dropPods(player) == 2, "a launch called off used up a drop pod");
        });
    }

    /**
     * Ground to stand on only outside the landing area, near a pick just inside its edge: the pod does not go there.
     * The area starts at x = 0; the pick is on that edge and everything within reach on the area's side is water.
     */
    @GameTest(template = ROOM, batch = ArkDimensionTests.SHIP, timeoutTicks = TIMEOUT)
    public static void standardPodNeverLeavesTheLandingArea(GameTestHelper h) {
        ServerPlayer player = atThePodBay(h);
        BlockPos bay = player.blockPosition();
        BlockPos pick = new BlockPos(0, 0, 400);
        int r = PodLaunches.NEAR + 1;
        CompletableFuture<SurveyReport> surveyed = prepare(h, pick);
        AtomicBoolean launched = new AtomicBoolean();
        h.succeedWhen(() -> {
            if (!launched.get()) {
                h.assertTrue(surveyed.isDone(), "the ground is still being surveyed");
                ServerLevel surface = surface(h);
                flood(surface, 0, pick.getZ() - r, r, pick.getZ() + r);
                h.assertTrue(LandingSites.standable(surface, top(surface, -10, pick.getZ())), "no dry ground just outside the area to tempt the pod");
                h.assertTrue(PodLaunches.launchStandard(player, pick.getX(), pick.getZ()), "the standard pod did not launch");
                launched.set(true);
            }
            h.assertFalse(PodLaunches.launching(player), "the launch is still under way");
            h.assertTrue(player.blockPosition().equals(bay), "the pod left the landing area to land");
        });
    }

    /** The pod screen's answer counts only from a player standing at a landing pod. */
    @GameTest(template = ROOM, batch = ArkDimensionTests.SHIP, timeoutTicks = TIMEOUT)
    public static void podChoiceNeedsThePodAtHand(GameTestHelper h) {
        ArkState state = ArkState.get(h.getLevel().getServer());
        BlockPos bay = state.spot(ArkPoint.POD_BAY).orElseThrow().pos();
        ServerLevel ark = h.getLevel().getServer().getLevel(state.dimension().orElseThrow());
        BlockPos pod = null;
        for (BlockPos p : BlockPos.betweenClosed(bay.offset(-5, -1, -5), bay.offset(5, 2, 5))) {
            if (ark.getBlockState(p).is(ArkBlocks.LANDING_POD.get())) {
                pod = p.immutable();
                break;
            }
        }
        h.assertTrue(pod != null, "no landing pod in the pod bay");
        BlockPos pick = new BlockPos(440, 0, 60);
        CompletableFuture<SurveyReport> surveyed = prepare(h, pick);
        PodPayloads.PodChoice choice = new PodPayloads.PodChoice(pod, PodLaunches.STANDARD, pick);

        ServerPlayer far = h.makeMockServerPlayerInLevel();
        ArkTravel.bringAboard(far, state.spot(ArkPoint.ARRIVALS).orElseThrow(), ApocArk.id("gametest"));
        h.assertFalse(PodScreens.choose(far, choice), "a choice from across the ark launched a pod");
        h.assertFalse(PodLaunches.launching(far), "a refused choice is on its way");
        h.assertFalse(PodScreens.choose(far, new PodPayloads.PodChoice(far.blockPosition().below(), PodLaunches.STANDARD, pick)),
                "a choice naming a block that is no pod launched one");

        ServerPlayer near = atThePodBay(h);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(surveyed.isDone(), "the ground has not been surveyed"))
                .thenExecute(() -> {
                    h.assertFalse(PodScreens.choose(near, new PodPayloads.PodChoice(choice.pod(), PodLaunches.CAMP, BlockPos.ZERO)), "a pod launched for the camp: the ferry goes there");
                    h.assertTrue(PodScreens.choose(near, choice), "a choice at the pod did not launch it");
                    h.assertTrue(PodLaunches.launching(near), "the chosen pod is not on its way");
                    // Call it off: this test is about the choice, not the landing.
                    BlockPos home = h.absolutePos(new BlockPos(3, 1, 3));
                    near.teleportTo(h.getLevel(), home.getX() + 0.5, home.getY(), home.getZ() + 0.5, Set.of(), 0, 0);
                })
                .thenWaitUntil(() -> h.assertFalse(PodLaunches.launching(near), "the launch went on after the player left"))
                .thenSucceed();
    }
}

package dev.apoc.ark.gametest;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.landing.LandingArea;
import dev.apoc.ark.landing.LandingSites;
import dev.apoc.ark.landing.PodLaunches;
import dev.apoc.ark.ship.ArkPoint;
import dev.apoc.ark.ship.ArkState;
import dev.apoc.ark.ship.ArkTravel;
import dev.apoc.lib.attach.TravelPermit;
import dev.apoc.lib.event.LandingEvent;
import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.lib.service.ArkQuery;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Landing pods and the way back, in batch {@value ArkDimensionTests#SHIP} (the nether stands in for the ark, with the
 * placeholder hull on it; the surface is the flat test overworld, the landing area x and z 0 to 512). The way back is what apoc-raid's
 * extraction does: ask {@link ArkQuery#returnPoint}, grant a permit, teleport.
 */
@GameTestHolder(ApocArk.MODID)
@PrefixGameTestTemplate(false)
public final class PodTests {
    private static final String ROOM = "gametest/room";
    private static final int LANDING_TIMEOUT = 600;

    private PodTests() {}

    private static ServerPlayer aboard(GameTestHelper h, ArkPoint at) {
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        ArkState.Spot spot = ArkState.get(h.getLevel().getServer()).spot(at).orElseThrow(() -> new IllegalStateException("no " + at.id()));
        if (!ArkTravel.bringAboard(player, spot, ApocArk.id("gametest"))) throw new IllegalStateException("could not bring the player aboard");
        return player;
    }

    @GameTest(template = ROOM, batch = ArkDimensionTests.SHIP, timeoutTicks = LANDING_TIMEOUT)
    public static void emergencyPodLandsInTheLandingArea(GameTestHelper h) {
        ServerPlayer player = aboard(h, ArkPoint.POD_BAY);
        AtomicReference<LandingEvent> landed = new AtomicReference<>();
        Consumer<LandingEvent> listener = e -> {
            if (e.player() == player) landed.set(e);
        };
        NeoForge.EVENT_BUS.addListener(listener);
        h.assertTrue(PodLaunches.launch(player, PodLaunches.EMERGENCY), "the emergency pod did not launch");
        h.assertFalse(PodLaunches.launch(player, PodLaunches.EMERGENCY), "a second pod launched while the first was on its way");
        long launched = h.getTick();
        h.succeedWhen(() -> {
            h.assertTrue(landed.get() != null, "the pod has not landed");
            NeoForge.EVENT_BUS.unregister(listener);
            ServerLevel surface = h.getLevel().getServer().getLevel(ArkConfig.ship().surface());
            h.assertTrue(player.level() == surface, "the player is not on the surface");
            BlockPos at = player.blockPosition();
            h.assertTrue(LandingArea.current(h.getLevel().getServer()).orElseThrow().contains(at), "the pod landed outside the landing area, at " + at);
            h.assertTrue(LandingSites.standable(surface, at.below()), "the pod landed somewhere one cannot stand, at " + at);
            h.assertTrue(landed.get().landing().equals(at) && landed.get().pod().equals(PodLaunches.EMERGENCY),
                    "the landing event does not say where and how the player landed");
            h.assertFalse(PodLaunches.launching(player), "the launch outlived the landing");
            h.assertTrue(h.getTick() - launched >= 40, "the pod dropped before the sealing shot had run");
        });
    }

    @GameTest(template = ROOM, batch = ArkDimensionTests.SHIP)
    public static void podLaunchesOnlyFromAboard(GameTestHelper h) {
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        h.assertFalse(PodLaunches.launch(player, PodLaunches.EMERGENCY), "a pod launched from the surface");
        h.assertFalse(PodLaunches.launching(player), "a refused launch is on its way");
        h.succeed();
    }

    /** Another mod (a downed player's whitelist, a safe zone) refuses the launch through {@link PlayerActionEvent}. */
    @GameTest(template = ROOM, batch = ArkDimensionTests.SHIP)
    public static void podLaunchCanBeRefused(GameTestHelper h) {
        ServerPlayer player = aboard(h, ArkPoint.POD_BAY);
        Consumer<PlayerActionEvent> veto = e -> {
            if (e.player() == player && e.action().equals(PodLaunches.LAUNCH_ACTION)) e.deny(Component.literal("no"));
        };
        NeoForge.EVENT_BUS.addListener(veto);
        try {
            h.assertFalse(PodLaunches.launch(player, PodLaunches.EMERGENCY), "a refused launch went ahead");
            h.assertFalse(PodLaunches.launching(player), "a refused launch is on its way");
        } finally {
            NeoForge.EVENT_BUS.unregister(veto);
        }
        h.succeed();
    }

    /** Leaving the ark while the pod seals calls the launch off. */
    @GameTest(template = ROOM, batch = ArkDimensionTests.SHIP)
    public static void podLaunchCalledOffWhenThePlayerLeaves(GameTestHelper h) {
        ServerPlayer player = aboard(h, ArkPoint.POD_BAY);
        h.assertTrue(PodLaunches.launch(player, PodLaunches.EMERGENCY), "the emergency pod did not launch");
        BlockPos home = h.absolutePos(new BlockPos(3, 1, 3));
        player.teleportTo(h.getLevel(), home.getX() + 0.5, home.getY(), home.getZ() + 0.5, java.util.Set.of(), 0, 0);
        h.succeedWhen(() -> {
            h.assertFalse(PodLaunches.launching(player), "the launch went on after the player left the ark");
            h.assertTrue(player.level() == h.getLevel() && player.blockPosition().equals(home), "the player was dropped anyway");
        });
    }

    // ---- The way back (apoc-raid starts it; apoc-ark says where).

    @GameTest(template = ROOM, batch = ArkDimensionTests.SHIP)
    public static void extractionComesBackToTheArrivalsHall(GameTestHelper h) {
        comesBackTo(h, ArkQuery.Return.EXTRACTED, ArkPoint.ARRIVALS);
    }

    @GameTest(template = ROOM, batch = ArkDimensionTests.SHIP)
    public static void infectedComeBackToQuarantine(GameTestHelper h) {
        comesBackTo(h, ArkQuery.Return.INFECTED, ArkPoint.QUARANTINE);
    }

    @GameTest(template = ROOM, batch = ArkDimensionTests.SHIP)
    public static void casualtiesComeBackToTheInfirmary(GameTestHelper h) {
        comesBackTo(h, ArkQuery.Return.CASUALTY, ArkPoint.INFIRMARY);
    }

    private static void comesBackTo(GameTestHelper h, ArkQuery.Return reason, ArkPoint expected) {
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        Optional<GlobalPos> point = ArkQuery.get().returnPoint(player, reason);
        h.assertTrue(point.isPresent(), "no return point for " + reason.getSerializedName());
        ServerLevel ark = h.getLevel().getServer().getLevel(point.get().dimension());
        h.assertTrue(ark != null && ark.dimension() == Level.NETHER, "the return point is not in the (stand-in) ark");
        TravelPermit.grant(player, ark.dimension(), 100, ApocArk.id("gametest"));
        BlockPos p = point.get().pos();
        player.teleportTo(ark, p.getX() + 0.5, p.getY(), p.getZ() + 0.5, java.util.Set.of(), 0, 0);
        h.assertTrue(player.level() == ark, "the player did not come aboard");
        BlockPos spot = ArkState.get(h.getLevel().getServer()).spot(expected).orElseThrow().pos();
        h.assertTrue(player.blockPosition().equals(spot), reason.getSerializedName() + " came back to " + player.blockPosition() + ", not " + expected.id());
        h.assertTrue(ark.getBlockState(spot.below()).isFaceSturdy(ark, spot.below(), Direction.UP)
                && ark.getBlockState(spot).isAir() && ark.getBlockState(spot.above()).isAir(), "the return point is not somewhere to stand");
        h.assertFalse(TravelPermit.holds(player, ark.dimension()), "the permit outlived the trip");
        h.succeed();
    }
}

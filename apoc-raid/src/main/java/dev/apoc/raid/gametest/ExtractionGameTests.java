package dev.apoc.raid.gametest;

import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.raid.extraction.Camps;
import dev.apoc.raid.extraction.ExtractionDensity;
import dev.apoc.raid.extraction.ExtractionMarkerBlockEntity;
import dev.apoc.raid.extraction.ExtractionPoint;
import dev.apoc.raid.extraction.Requirement;
import dev.apoc.raid.extraction.ScatteredPoints;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.extraction.ExtractionPoints;
import dev.apoc.raid.extraction.Extractions;
import dev.apoc.raid.sortie.Intel;
import dev.apoc.raid.sortie.Sorties;
import dev.apoc.raid.squad.Squads;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Fixed extraction points and signal extraction (design doc: apoc-raid, sortie and extraction). The batch turns the
 * extraction layer on with the whole overworld as the risk zone. Test players are not ticked, so the tests look at them
 * with {@link Extractions#tick} at the game times they choose.
 */
@GameTestHolder(ApocRaid.MODID)
@PrefixGameTestTemplate(false)
public final class ExtractionGameTests {
    private static final String EMPTY = "gametest/empty";
    private static final String BATCH = "apoc_raid_extraction";
    private static final BlockPos MARKER = new BlockPos(1, 0, 1);
    private static boolean wasEnabled;
    private static List<? extends String> wasDimensions;
    private static double wasDistance;

    private ExtractionGameTests() {}

    @BeforeBatch(batch = BATCH)
    public static void layerOn(ServerLevel level) {
        wasEnabled = RaidConfig.SORTIE_ENABLED.get();
        wasDimensions = RaidConfig.RISK_DIMENSIONS.get();
        wasDistance = RaidConfig.RISK_MIN_DISTANCE.get();
        RaidConfig.SORTIE_ENABLED.set(true);
        RaidConfig.RISK_DIMENSIONS.set(List.of(Level.OVERWORLD.location().toString()));
        RaidConfig.RISK_MIN_DISTANCE.set(0.0);
    }

    @AfterBatch(batch = BATCH)
    public static void layerOff(ServerLevel level) {
        RaidTestPlayers.leaveAll();
        RaidConfig.SORTIE_ENABLED.set(wasEnabled);
        RaidConfig.RISK_DIMENSIONS.set(wasDimensions);
        RaidConfig.RISK_MIN_DISTANCE.set(wasDistance);
    }

    /** Takes the test's marker out again, so its point leaves the index. */
    private static void removeMarker(GameTestHelper h) {
        h.setBlock(MARKER, Blocks.AIR);
    }

    /** A player on a fresh sortie that landed at {@code landing} (absolute), standing at {@code x, y, z} in the test. */
    private static ServerPlayer onSortie(GameTestHelper h, BlockPos landing, double x, double y, double z) {
        ServerPlayer player = RaidTestPlayers.at(h, x, y, z);
        Sorties.abandon(player);
        Sorties.start(player, landing);
        return player;
    }

    private static void squad(Squads squads, ServerPlayer a, ServerPlayer b) {
        squads.invite(a.getUUID(), b.getUUID(), 0, 4);
        squads.accept(b.getUUID(), 0, 4);
    }

    private static void cleanUp(Squads squads, ServerPlayer... players) {
        for (ServerPlayer p : players) {
            squads.leave(p.getUUID());
            RaidTestPlayers.leave(p);
        }
    }

    /** Scattered points: the same every time for a region, as many as the density says, inside the region's margin. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void scatteredPointsAreStable(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        RegionPos region = RegionPos.of(h.absolutePos(MARKER));
        List<ExtractionPoint> points = ScatteredPoints.in(level, region);
        int expected = ExtractionDensity.forRegion(RegionQuery.get().at(level, region.center(64)).regionType()).points();
        h.assertTrue(points.size() == expected, points.size() + " scattered points, not " + expected);
        h.assertTrue(points.equals(ScatteredPoints.in(level, region)), "a second look scattered them differently");
        for (ExtractionPoint p : points) {
            BlockPos at = p.id().pos();
            h.assertTrue(RegionPos.of(at).equals(region), p + " lies outside its region");
            h.assertTrue(at.getX() - region.minBlockX() >= ScatteredPoints.MARGIN && at.getZ() - region.minBlockZ() >= ScatteredPoints.MARGIN
                    && region.minBlockX() + RegionPos.sizeBlocks() - at.getX() > ScatteredPoints.MARGIN
                    && region.minBlockZ() + RegionPos.sizeBlocks() - at.getZ() > ScatteredPoints.MARGIN, p + " is inside the margin");
            h.assertTrue(p.kind() == ExtractionPoint.Kind.SCATTERED, p + " is not a scattered point");
        }
        h.assertTrue(ScatteredPoints.in(level.getServer().getLevel(Level.NETHER), region).isEmpty(), "the nether, not a risk dimension, has points");
        h.succeed();
    }

    /** Standing at a scattered point (its surface loaded) for fixedSeconds extracts, and spends it. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void scatteredPointExtracts(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Squads squads = Squads.of(level.getServer());
        ServerPlayer player = onSortie(h, h.absolutePos(MARKER), 1.5, 1, 1.5);
        try {
            List<ExtractionPoint> points = ScatteredPoints.in(level, RegionPos.of(player.blockPosition()));
            h.assertFalse(points.isEmpty(), "the region has no scattered points");
            ExtractionPoint point = points.stream().filter(p -> p.requires() == Requirement.NONE).findFirst().orElse(points.getFirst());
            if (point.requires() == Requirement.KEY) player.getInventory().setItem(0, new ItemStack(Extractions.EXTRACTION_KEY.get()));
            if (point.requires() == Requirement.INTEL) {
                ItemStack intel = new ItemStack(Intel.FIELD_NOTES.get());
                Intel.stampWith(h.getLevel().getServer(), intel, Sorties.current(player).id());
                player.getInventory().setItem(0, intel);
            }
            BlockPos column = point.id().pos();
            level.getChunk(column.getX() >> 4, column.getZ() >> 4);
            Vec3 centre = point.centre(level);
            h.assertTrue(centre != null, "the point's surface is not loaded");
            player.moveTo(centre.x, centre.y, centre.z);
            long now = 5_000;
            Extractions.tick(player, now);
            h.assertTrue(Extractions.countingDown(player), "standing at " + point + " started no countdown");
            Extractions.tick(player, now + RaidConfig.fixedSeconds() * 20L);
            h.assertFalse(Sorties.current(player).active(), "not extracted at the scattered point");
            long epoch = RegionQuery.get().at(level, column).epoch();
            h.assertTrue(ExtractionPoints.of(level.getServer()).spentIn(point.id(), epoch), "the scattered point was not spent");
        } finally {
            cleanUp(squads, player);
        }
        h.succeed();
    }

    /** Standing in a marker's circle for fixedSeconds extracts the player and the squadmates in it, not a stranger; then it is spent. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void standingInTheCircleExtracts(GameTestHelper h) {
        h.setBlock(MARKER, Extractions.MARKER.get());
        BlockPos marker = h.absolutePos(MARKER);
        GlobalPos point = GlobalPos.of(h.getLevel().dimension(), marker);
        Squads squads = Squads.of(h.getLevel().getServer());
        ServerPlayer player = onSortie(h, marker, 1.5, 1, 1.5);
        ServerPlayer mate = onSortie(h, marker, 2.5, 1, 1.5);
        ServerPlayer stranger = onSortie(h, marker, 0.5, 1, 1.5);
        ServerPlayer late = onSortie(h, marker, 1.5, 1, 0.5);
        try {
            squad(squads, player, mate);
            ExtractionPoints points = ExtractionPoints.of(h.getLevel().getServer());
            h.assertTrue(points.marker(point).isPresent(), "the marker did not register its point");
            long t = 1_000;
            int ticks = RaidConfig.fixedSeconds() * 20;
            Extractions.tick(player, t);
            h.assertTrue(Extractions.countingDown(player), "standing in an open marker's circle started no countdown");
            Extractions.tick(player, t + ticks - 1);
            h.assertTrue(Sorties.current(player).active(), "extracted before " + RaidConfig.fixedSeconds() + " s");
            Extractions.tick(player, t + ticks);
            h.assertFalse(Sorties.current(player).active(), "not extracted after " + RaidConfig.fixedSeconds() + " s");
            h.assertFalse(Sorties.current(mate).active(), "the squadmate in the circle did not go along");
            h.assertTrue(Sorties.current(stranger).active(), "a stranger in the circle went along");
            long epoch = RegionQuery.get().at(h.getLevel(), marker).epoch();
            h.assertTrue(points.spentIn(point, epoch), "the point was not spent");
            Extractions.tick(late, t + ticks + 5);
            h.assertFalse(Extractions.countingDown(late), "a spent point started a countdown");
            h.assertFalse(points.spentIn(point, epoch + 1), "the point is spent in the next epoch too");
        } finally {
            removeMarker(h);
            cleanUp(squads, player, mate, stranger, late);
        }
        h.succeed();
    }

    /** Stepping out of the circle stops the countdown; coming back starts it over. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void steppingOutStartsOver(GameTestHelper h) {
        h.setBlock(MARKER, Extractions.MARKER.get());
        BlockPos marker = h.absolutePos(MARKER);
        Squads squads = Squads.of(h.getLevel().getServer());
        ServerPlayer player = onSortie(h, marker, 1.5, 1, 1.5);
        try {
            int ticks = RaidConfig.fixedSeconds() * 20;
            Extractions.tick(player, 0);
            h.assertTrue(Extractions.countingDown(player), "no countdown in the circle");
            Vec3 in = player.position();
            player.moveTo(in.x + 20, in.y, in.z);
            Extractions.tick(player, 100);
            h.assertFalse(Extractions.countingDown(player), "the countdown went on outside the circle");
            player.moveTo(in.x, in.y, in.z);
            Extractions.tick(player, 150);
            Extractions.tick(player, ticks);
            h.assertTrue(Sorties.current(player).active(), "the time outside the circle counted");
            Extractions.tick(player, 150 + ticks);
            h.assertFalse(Sorties.current(player).active(), "the new countdown did not finish");
        } finally {
            removeMarker(h);
            cleanUp(squads, player);
        }
        h.succeed();
    }

    /** A point that wants a key opens to a key (one used up); one that wants intel opens to intel from the sortie (kept). */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void keysAndIntel(GameTestHelper h) {
        h.setBlock(MARKER, Extractions.MARKER.get());
        ExtractionMarkerBlockEntity marker = h.getBlockEntity(MARKER);
        BlockPos at = h.absolutePos(MARKER);
        Squads squads = Squads.of(h.getLevel().getServer());
        ServerPlayer keyless = onSortie(h, at, 1.5, 1, 1.5);
        ServerPlayer withKey = onSortie(h, at, 1.5, 1, 1.5);
        ServerPlayer withIntel = onSortie(h, at, 1.5, 1, 1.5);
        try {
            marker.setRequires(Requirement.INTEL);
            withIntel.getInventory().setItem(0, new ItemStack(Extractions.EXTRACTION_KEY.get()));
            Extractions.tick(withIntel, 10_000);
            h.assertFalse(Extractions.countingDown(withIntel), "a key opened a point that wants intel");
            ItemStack intel = new ItemStack(Intel.FIELD_NOTES.get());
            Intel.stampWith(h.getLevel().getServer(), intel, Sorties.current(withIntel).id());
            withIntel.getInventory().setItem(1, intel);
            Extractions.tick(withIntel, 10_005);
            h.assertTrue(Extractions.countingDown(withIntel), "intel from the sortie did not open the point");
            h.assertTrue(withIntel.getInventory().getItem(1).is(Intel.FIELD_NOTES.get()), "opening the point took the intel");

            marker.setRequires(Requirement.KEY);
            Extractions.tick(keyless, 0);
            h.assertFalse(Extractions.countingDown(keyless), "a key point started a countdown without a key");
            withKey.getInventory().setItem(0, new ItemStack(Extractions.EXTRACTION_KEY.get(), 2));
            Extractions.tick(withKey, 0);
            h.assertTrue(Extractions.countingDown(withKey), "a key did not open the point");
            Extractions.tick(withKey, RaidConfig.fixedSeconds() * 20L);
            h.assertFalse(Sorties.current(withKey).active(), "the key holder did not extract");
            h.assertTrue(withKey.getInventory().getItem(0).getCount() == 1, "extracting used " + (2 - withKey.getInventory().getItem(0).getCount()) + " keys, not 1");
        } finally {
            removeMarker(h);
            cleanUp(squads, keyless, withKey, withIntel);
        }
        h.succeed();
    }

    /** The camp under the ark: always open, never spent, and (campSafeZone) a safe zone in region queries. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void campIsAlwaysOpenAndSafe(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos camp = h.absolutePos(MARKER);
        Squads squads = Squads.of(level.getServer());
        ServerPlayer first = onSortie(h, camp, 1.5, 0, 1.5);
        ServerPlayer second = onSortie(h, camp, 1.5, 0, 1.5);
        boolean wasSafe = RaidConfig.CAMP_SAFE_ZONE.get();
        try {
            h.assertTrue(Camps.point(level.getServer()).isEmpty(), "a camp without an ark");
            Camps.setTestAnchorage(GlobalPos.of(level.dimension(), camp));
            ExtractionPoint point = Camps.point(level.getServer()).orElseThrow();
            Vec3 centre = point.centre(level);
            first.moveTo(centre.x, centre.y, centre.z);
            second.moveTo(centre.x, centre.y, centre.z);
            Extractions.tick(first, 0);
            Extractions.tick(first, RaidConfig.fixedSeconds() * 20L);
            h.assertFalse(Sorties.current(first).active(), "the camp did not extract");
            Extractions.tick(second, 1_000);
            h.assertTrue(Extractions.countingDown(second), "the camp was spent by one extraction");
            h.assertTrue(RegionQuery.get().at(level, camp).safeZone(), "the camp is not a safe zone");
            RaidConfig.CAMP_SAFE_ZONE.set(false);
            h.assertFalse(RegionQuery.get().at(level, camp).safeZone(), "campSafeZone off, the camp is still a safe zone");
        } finally {
            RaidConfig.CAMP_SAFE_ZONE.set(wasSafe);
            Camps.setTestAnchorage(null);
            cleanUp(squads, first, second);
        }
        h.succeed();
    }

    /**
     * A flare needs a sortie and open sky; fired, it is used up, makes its noise, and after signalSeconds extracts the
     * firer and the squadmates near it.
     */
    @GameTest(template = EMPTY, batch = BATCH, skyAccess = true)
    public static void signalFlareExtracts(GameTestHelper h) {
        Squads squads = Squads.of(h.getLevel().getServer());
        BlockPos landing = h.absolutePos(MARKER);
        ServerPlayer player = onSortie(h, landing, 1.5, 0, 1.5);
        ServerPlayer mate = onSortie(h, landing, 2.5, 0, 1.5);
        ServerPlayer farMate = onSortie(h, landing, 1.5, 0, 1.5);
        try {
            squad(squads, player, mate);
            squads.invite(player.getUUID(), farMate.getUUID(), 0, 4);
            squads.accept(farMate.getUUID(), 0, 4);
            player.setGameMode(GameType.SURVIVAL);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Extractions.SIGNAL_FLARE.get(), 2));
            h.setBlock(1, 2, 1, Blocks.STONE);
            player.getMainHandItem().use(h.getLevel(), player, InteractionHand.MAIN_HAND);
            h.assertFalse(Extractions.signalling(player), "a flare fired under a roof");
            h.assertTrue(player.getMainHandItem().getCount() == 2, "a flare that did not fire was used up");
            h.setBlock(1, 2, 1, Blocks.AIR);
            SortieTestHooks.recordNoise();
            player.getMainHandItem().use(h.getLevel(), player, InteractionHand.MAIN_HAND);
            List<NoiseEvent> noises = SortieTestHooks.stopNoise();
            h.assertTrue(Extractions.signalling(player), "the flare did not fire under open sky");
            h.assertTrue(player.getMainHandItem().getCount() == 1, "firing did not use the flare up");
            h.assertTrue(noises.stream().anyMatch(n -> n.kind().equals(Extractions.SIGNAL) && n.loudness() == (float) RaidConfig.signalLoudness()),
                    "no signal noise: " + noises);
            Vec3 at = farMate.position();
            farMate.moveTo(at.x + RaidConfig.signalRadius() + 10, at.y, at.z);
            long now = h.getLevel().getGameTime();
            long ticks = RaidConfig.signalSeconds() * 20L;
            Extractions.tick(player, now + ticks - 1);
            h.assertTrue(Sorties.current(player).active(), "extracted before " + RaidConfig.signalSeconds() + " s");
            Extractions.tick(player, now + ticks);
            h.assertFalse(Sorties.current(player).active(), "the firer was not picked up");
            h.assertFalse(Sorties.current(mate).active(), "the squadmate near the flare was not picked up");
            h.assertTrue(Sorties.current(farMate).active(), "a squadmate far from the flare was picked up");
        } finally {
            SortieTestHooks.stopNoise();
            cleanUp(squads, player, mate, farMate);
        }
        h.succeed();
    }

    /** No flare off a sortie, none twice, none when a mod refuses apoc_raid:fire_signal; wandering off loses the pickup. */
    @GameTest(template = EMPTY, batch = BATCH, skyAccess = true)
    public static void signalRefusalsAndLoss(GameTestHelper h) {
        Squads squads = Squads.of(h.getLevel().getServer());
        ServerPlayer player = onSortie(h, h.absolutePos(MARKER), 1.5, 0, 1.5);
        ServerPlayer idle = RaidTestPlayers.at(h, 1.5, 0, 1.5);
        try {
            Sorties.abandon(idle);
            h.assertFalse(Extractions.fireSignal(idle), "a flare fired off a sortie");
            SortieTestHooks.refuse = Extractions.FIRE_SIGNAL;
            try {
                h.assertFalse(Extractions.fireSignal(player), "a refused flare fired");
            } finally {
                SortieTestHooks.refuse = null;
            }
            h.assertTrue(Extractions.fireSignal(player), "the flare did not fire");
            h.assertFalse(Extractions.fireSignal(player), "a second flare fired while the first burns");
            Vec3 at = player.position();
            player.moveTo(at.x + RaidConfig.signalRadius() + 10, at.y, at.z);
            Extractions.tick(player, h.getLevel().getGameTime() + RaidConfig.signalSeconds() * 20L);
            h.assertTrue(Sorties.current(player).active(), "picked up far from the flare");
            h.assertFalse(Extractions.signalling(player), "the lost signal still burns");
        } finally {
            SortieTestHooks.refuse = null;
            cleanUp(squads, player, idle);
        }
        h.succeed();
    }
}

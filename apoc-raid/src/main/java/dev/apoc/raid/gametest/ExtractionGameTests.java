package dev.apoc.raid.gametest;

import dev.apoc.lib.event.NoiseEvent;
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
    /**
     * A batch of its own for the test that needs its marker open: a landing opens the two points of its region farthest
     * from it, so other tests' markers nearby would take its place.
     */
    private static final String ALONE = "apoc_raid_extraction_alone";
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

    @BeforeBatch(batch = ALONE)
    public static void layerOnAlone(ServerLevel level) {
        layerOn(level);
    }

    @AfterBatch(batch = ALONE)
    public static void layerOffAlone(ServerLevel level) {
        layerOff(level);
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

    /** A landing opens the two points of its region farthest from it. */
    @GameTest(template = EMPTY)
    public static void landingOpensTheFarthestTwo(GameTestHelper h) {
        BlockPos landing = new BlockPos(100, 64, 100);
        List<BlockPos> points = List.of(new BlockPos(110, 64, 100), new BlockPos(300, 64, 100), new BlockPos(100, 64, 20), new BlockPos(500, 64, 500));
        List<BlockPos> open = ExtractionPoints.open(points, landing, 2);
        h.assertTrue(open.equals(List.of(new BlockPos(500, 64, 500), new BlockPos(300, 64, 100))), "opened " + open);
        h.assertTrue(ExtractionPoints.open(points.subList(0, 1), landing, 2).size() == 1, "one point in the region did not open alone");
        h.succeed();
    }

    /**
     * Standing in an open point's circle for fixedSeconds extracts the player and the squadmates in the circle, not a
     * stranger; the point is then spent.
     */
    @GameTest(template = EMPTY, batch = ALONE)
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
            h.assertTrue(ExtractionPoints.of(h.getLevel().getServer()).get(point).isPresent(), "the marker did not register its point");
            long t = 1_000;
            int ticks = RaidConfig.fixedSeconds() * 20;
            Extractions.tick(player, t);
            h.assertTrue(Extractions.countingDown(player), "standing in an open point started no countdown");
            Extractions.tick(player, t + ticks - 1);
            h.assertTrue(Sorties.current(player).active(), "extracted before " + RaidConfig.fixedSeconds() + " s");
            Extractions.tick(player, t + ticks);
            h.assertFalse(Sorties.current(player).active(), "not extracted after " + RaidConfig.fixedSeconds() + " s");
            h.assertFalse(Sorties.current(mate).active(), "the squadmate in the circle did not go along");
            h.assertTrue(Sorties.current(stranger).active(), "a stranger in the circle went along");
            h.assertTrue(ExtractionPoints.of(h.getLevel().getServer()).get(point).map(p -> p.spentIn(0)).orElse(false), "the point was not spent");
            Extractions.tick(late, t + ticks + 5);
            h.assertFalse(Extractions.countingDown(late), "a spent point started a countdown");
            h.assertFalse(ExtractionPoints.of(h.getLevel().getServer()).get(point).get().spentIn(1), "the point is spent in the next epoch too");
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
            // A key, so the test does not hang on which points the landing opened.
            player.getInventory().setItem(0, new ItemStack(Extractions.EXTRACTION_KEY.get()));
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

    /** A point the landing did not open wants a key (one used up) or intel from the sortie (kept). */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void closedPointsWantAKeyOrIntel(GameTestHelper h) {
        h.setBlock(MARKER, Extractions.MARKER.get());
        BlockPos far = h.absolutePos(MARKER).offset(5_000, 0, 0);
        Squads squads = Squads.of(h.getLevel().getServer());
        ServerPlayer keyless = onSortie(h, far, 1.5, 1, 1.5);
        ServerPlayer withIntel = onSortie(h, far, 1.5, 1, 1.5);
        ServerPlayer withKey = onSortie(h, far, 1.5, 1, 1.5);
        try {
            Extractions.tick(keyless, 0);
            h.assertFalse(Extractions.countingDown(keyless), "a closed point started a countdown without key or intel");
            ItemStack intel = new ItemStack(Intel.FIELD_NOTES.get());
            Intel.stampWith(intel, Sorties.current(withIntel).id());
            withIntel.getInventory().setItem(0, intel);
            Extractions.tick(withIntel, 0);
            h.assertTrue(Extractions.countingDown(withIntel), "intel from the sortie did not open the point");
            withKey.getInventory().setItem(0, new ItemStack(Extractions.EXTRACTION_KEY.get(), 2));
            Extractions.tick(withKey, 0);
            h.assertTrue(Extractions.countingDown(withKey), "a key did not open the point");
            Extractions.tick(withKey, RaidConfig.fixedSeconds() * 20L);
            h.assertFalse(Sorties.current(withKey).active(), "the key holder did not extract");
            h.assertTrue(withKey.getInventory().getItem(0).getCount() == 1, "extracting used " + (2 - withKey.getInventory().getItem(0).getCount()) + " keys, not 1");
        } finally {
            removeMarker(h);
            cleanUp(squads, keyless, withIntel, withKey);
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

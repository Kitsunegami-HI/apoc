package dev.apoc.raid.gametest;

import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.lib.service.SafehouseQuery;
import dev.apoc.raid.extraction.Camps;
import dev.apoc.raid.extraction.ExtractionMarkerBlockEntity;
import dev.apoc.raid.extraction.ExtractionPoint;
import dev.apoc.raid.extraction.Requirement;
import dev.apoc.raid.extraction.Safehouses;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.director.Director;
import dev.apoc.raid.director.DirectorSettings;
import dev.apoc.raid.extraction.ExtractionPoints;
import dev.apoc.raid.extraction.ExtractionBeacons;
import dev.apoc.raid.extraction.Extractions;
import dev.apoc.raid.extraction.LitBeacon;
import dev.apoc.raid.sortie.Intel;
import dev.apoc.raid.sortie.Sorties;
import dev.apoc.raid.squad.Squads;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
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
    static final String BATCH = "apoc_raid_extraction";
    private static final BlockPos MARKER = new BlockPos(1, 0, 1);
    private static RaidConfig.SortieLayer wasLayer;
    private static List<? extends String> wasDimensions;
    private static double wasDistance;
    private static RaidConfig.SortieStart wasStart;

    private ExtractionGameTests() {}

    @BeforeBatch(batch = BATCH)
    public static void layerOn(ServerLevel level) {
        wasLayer = RaidConfig.SORTIE_LAYER.get();
        wasDimensions = RaidConfig.RISK_DIMENSIONS.get();
        wasDistance = RaidConfig.RISK_MIN_DISTANCE.get();
        RaidConfig.SORTIE_LAYER.set(RaidConfig.SortieLayer.ON);
        RaidConfig.RISK_DIMENSIONS.set(List.of(Level.OVERWORLD.location().toString()));
        RaidConfig.RISK_MIN_DISTANCE.set(0.0);
        // Being found in the risk zone starts the sortie here, as without apoc-ark: with it, auto would wait for a landing.
        wasStart = RaidConfig.SORTIE_START.get();
        RaidConfig.SORTIE_START.set(RaidConfig.SortieStart.ZONE);
    }

    @AfterBatch(batch = BATCH)
    public static void layerOff(ServerLevel level) {
        RaidTestPlayers.leaveAll();
        RaidConfig.SORTIE_LAYER.set(wasLayer);
        RaidConfig.RISK_DIMENSIONS.set(wasDimensions);
        RaidConfig.RISK_MIN_DISTANCE.set(wasDistance);
        RaidConfig.SORTIE_START.set(wasStart);
    }

    /** Takes the test's marker out again, so its point leaves the index. */
    private static void removeMarker(GameTestHelper h) {
        h.setBlock(MARKER, Blocks.AIR);
    }

    /** A player on a fresh sortie that landed at {@code landing} (absolute), standing at {@code x, y, z} in the test. */
    static ServerPlayer onSortie(GameTestHelper h, BlockPos landing, double x, double y, double z) {
        ServerPlayer player = RaidTestPlayers.at(h, x, y, z);
        Sorties.abandon(player);
        Sorties.start(player, landing);
        return player;
    }

    private static void squad(Squads squads, ServerPlayer a, ServerPlayer b) {
        squads.invite(a.getUUID(), b.getUUID(), 0, 4);
        squads.accept(b.getUUID(), 0, 4);
    }

    /** Safehouses that are on in {@code level}: those of {@code on}, whenever asked. */
    static SafehouseQuery safehouses(ServerLevel level, List<SafehouseQuery.Safehouse> on) {
        return new SafehouseQuery() {
            @Override
            public List<Safehouse> active(ServerLevel in) {
                return in == level ? on : List.of();
            }

            @Override
            public boolean hit(ServerLevel in, BlockPos at, float damage, Entity by) {
                return false;
            }
        };
    }

    private static void cleanUp(Squads squads, ServerPlayer... players) {
        for (ServerPlayer p : players) {
            squads.leave(p.getUUID());
            RaidTestPlayers.leave(p);
        }
    }

    /**
     * Standing in a marker's circle for fixedSeconds extracts the player and the squadmates in it, not a stranger; the
     * point stays open to the next sortie (each sortie uses a point once, which costs no one else anything).
     */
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
            Extractions.tick(late, t + ticks + 5);
            h.assertTrue(Extractions.countingDown(late), "one sortie's extraction closed the point to another sortie");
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

    /** Keys and intel in the chest rig or backpack (apoc-gear, here a stand-in) open a point as those in the inventory do. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void keysAndIntelInTheRig(GameTestHelper h) {
        h.setBlock(MARKER, Extractions.MARKER.get());
        ExtractionMarkerBlockEntity marker = h.getBlockEntity(MARKER);
        BlockPos at = h.absolutePos(MARKER);
        Squads squads = Squads.of(h.getLevel().getServer());
        StandInGear stand = StandInGear.install();
        ServerPlayer withKey = onSortie(h, at, 1.5, 1, 1.5);
        ServerPlayer withIntel = onSortie(h, at, 1.5, 1, 1.5);
        try {
            marker.setRequires(Requirement.INTEL);
            ItemStack intel = new ItemStack(Intel.FIELD_NOTES.get());
            Intel.stampWith(h.getLevel().getServer(), intel, Sorties.current(withIntel).id());
            stand.carried(withIntel).setStackInSlot(3, intel);
            Extractions.tick(withIntel, 10_000);
            h.assertTrue(Extractions.countingDown(withIntel), "intel in the rig did not open the point");

            marker.setRequires(Requirement.KEY);
            stand.carried(withKey).setStackInSlot(7, new ItemStack(Extractions.EXTRACTION_KEY.get(), 2));
            Extractions.tick(withKey, 0);
            h.assertTrue(Extractions.countingDown(withKey), "a key in the backpack did not open the point");
            Extractions.tick(withKey, RaidConfig.fixedSeconds() * 20L);
            h.assertFalse(Sorties.current(withKey).active(), "the key holder did not extract");
            h.assertTrue(stand.carried(withKey).getStackInSlot(7).getCount() == 1, "extracting left " + stand.carried(withKey).getStackInSlot(7) + " keys, not 1");
        } finally {
            StandInGear.remove();
            removeMarker(h);
            cleanUp(squads, withKey, withIntel);
        }
        h.succeed();
    }

    /**
     * The camp under the ark: the director spawns nothing within campNoSpawnRadius (campNoSpawn), but region queries do
     * not report it as a safe zone (owner, 2026-12-09).
     */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void campSpawnsNothing(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos camp = h.absolutePos(MARKER);
        boolean wasNoSpawn = RaidConfig.CAMP_NO_SPAWN.get();
        DirectorSettings director = DirectorSettings.DEFAULT.withNoSpawnZones(List.of());
        BlockPos outside = camp.offset(RaidConfig.campNoSpawnRadius() + 2, 0, 0);
        try {
            h.assertTrue(Director.veto(true, director, level, EntityType.ZOMBIE, camp) == Director.Veto.NONE, "no ark, and still no spawns");
            Camps.setTestAnchorage(GlobalPos.of(level.dimension(), camp));
            h.assertFalse(RegionQuery.get().at(level, camp).safeZone(), "the camp is reported as a safe zone");
            Director.Veto inCamp = Director.veto(true, director, level, EntityType.ZOMBIE, camp.above(20));
            h.assertTrue(inCamp == Director.Veto.NO_SPAWN_ZONE, "the director may spawn in the camp: " + inCamp);
            Director.Veto beyond = Director.veto(true, director, level, EntityType.ZOMBIE, outside);
            h.assertTrue(beyond == Director.Veto.NONE, "the director may not spawn outside the camp: " + beyond);
            RaidConfig.CAMP_NO_SPAWN.set(false);
            h.assertTrue(Director.veto(true, director, level, EntityType.ZOMBIE, camp) == Director.Veto.NONE, "campNoSpawn off, still no spawns");
        } finally {
            RaidConfig.CAMP_NO_SPAWN.set(wasNoSpawn);
            Camps.setTestAnchorage(null);
        }
        h.succeed();
    }

    /**
     * A safehouse that is on, as the camp: the director spawns nothing in it, though it does come for the players there.
     * Once it has fallen it is a place like any other.
     */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void safehousesSpawnNothing(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos generator = h.absolutePos(MARKER);
        int radius = 20;
        List<SafehouseQuery.Safehouse> on = new ArrayList<>();
        DirectorSettings director = DirectorSettings.DEFAULT.withNoSpawnZones(List.of());
        try {
            Safehouses.setTestQuery(safehouses(level, on));
            h.assertTrue(Director.veto(true, director, level, EntityType.ZOMBIE, generator) == Director.Veto.NONE, "none on, and still no spawns");
            on.add(new SafehouseQuery.Safehouse(generator, radius));
            h.assertTrue(Director.veto(true, director, level, EntityType.ZOMBIE, generator.offset(radius, 30, 0)) == Director.Veto.NO_SPAWN_ZONE,
                    "the director may spawn in the safehouse");
            h.assertTrue(Director.veto(true, director, level, EntityType.ZOMBIE, generator.offset(radius + 1, 0, 0)) == Director.Veto.NONE,
                    "the director may not spawn outside the safehouse");
            h.assertTrue(Director.visitVeto(true, director, level, generator) == Director.Veto.NONE, "the safehouse turns a visit away");

            on.clear();
            h.assertTrue(Director.veto(true, director, level, EntityType.ZOMBIE, generator) == Director.Veto.NONE, "fallen, and still no spawns");
        } finally {
            Safehouses.setTestQuery(null);
        }
        h.succeed();
    }

    /** Downed (here: a mod refusing the action) before the countdown ends, the one who started it does not get out by it. */
    @GameTest(template = EMPTY, batch = BATCH, skyAccess = true)
    public static void refusedAtTheEndGetsNoOneOut(GameTestHelper h) {
        h.setBlock(MARKER, Extractions.MARKER.get());
        Squads squads = Squads.of(h.getLevel().getServer());
        ServerPlayer walker = onSortie(h, h.absolutePos(MARKER), 1.5, 1, 1.5);
        ServerPlayer firer = onSortie(h, h.absolutePos(MARKER), 0.5, 0, 0.5);
        try {
            Extractions.tick(walker, 0);
            h.assertTrue(Extractions.countingDown(walker), "no countdown in the circle");
            h.assertTrue(Extractions.fireSignal(firer), "the flare did not fire");
            SortieTestHooks.refuse = Extractions.START_EXTRACTION;
            Extractions.tick(walker, RaidConfig.fixedSeconds() * 20L);
            h.assertTrue(Sorties.current(walker).active(), "downed at the end of the countdown, still extracted");
            h.assertFalse(Extractions.countingDown(walker), "the refused countdown was kept");
            SortieTestHooks.refuse = Extractions.FIRE_SIGNAL;
            Extractions.tick(firer, h.getLevel().getGameTime() + RaidConfig.signalSeconds() * 20L);
            h.assertTrue(Sorties.current(firer).active(), "downed at the pickup, still extracted by their own flare");
        } finally {
            SortieTestHooks.refuse = null;
            removeMarker(h);
            cleanUp(squads, walker, firer);
        }
        h.succeed();
    }

    /** A circle that crosses into the next region counts there too: a marker near a region's edge. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void circlesReachAcrossRegionEdges(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Squads squads = Squads.of(level.getServer());
        RegionPos region = RegionPos.of(h.absolutePos(MARKER)).offset(20, 0);
        BlockPos marker = new BlockPos(region.minBlockX() + 2, h.absolutePos(MARKER).getY() + 20, h.absolutePos(MARKER).getZ());
        BlockPos across = marker.offset(-5, 1, 0);
        ServerPlayer player = onSortie(h, h.absolutePos(MARKER), 1.5, 1, 1.5);
        try {
            level.setBlockAndUpdate(marker, Extractions.MARKER.get().defaultBlockState());
            if (level.getBlockEntity(marker) instanceof ExtractionMarkerBlockEntity m) m.setRadius(8);
            player.moveTo(across.getX() + 0.5, across.getY(), across.getZ() + 0.5);
            h.assertFalse(RegionPos.of(player.blockPosition()).equals(RegionPos.of(marker)), "the player is not across the edge");
            Extractions.tick(player, 0);
            h.assertTrue(Extractions.countingDown(player), "standing in the marker's circle across a region edge started nothing");
        } finally {
            level.removeBlock(marker, false);
            cleanUp(squads, player);
        }
        h.succeed();
    }

    /** A player counts only standing about on the circle's ground, not three blocks under it or four over it. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void theCircleIsOnItsGround(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ExtractionPoint point = new ExtractionPoint(GlobalPos.of(level.dimension(), h.absolutePos(MARKER)), 8, Requirement.NONE);
        h.assertTrue(point.holds(level, point.centre()), "standing at the centre is not in the circle");
        h.assertTrue(point.centre().equals(Vec3.atBottomCenterOf(h.absolutePos(MARKER).above())), "the circle is not on top of its marker");
        h.assertFalse(point.holds(level, point.centre().add(0, -3, 0)), "three blocks under the ground is in the circle");
        h.assertFalse(point.holds(level, point.centre().add(0, 4, 0)), "four blocks over the ground is in the circle");
        h.succeed();
    }

    /** Data merged into a placed marker reaches the index at once. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void markerDataReachesTheIndex(GameTestHelper h) {
        h.setBlock(MARKER, Extractions.MARKER.get());
        GlobalPos at = GlobalPos.of(h.getLevel().dimension(), h.absolutePos(MARKER));
        try {
            ExtractionMarkerBlockEntity marker = h.getBlockEntity(MARKER);
            CompoundTag data = marker.saveCustomOnly(h.getLevel().registryAccess());
            data.putString("requires", "key");
            data.putInt("radius", 99);
            marker.loadCustomOnly(data, h.getLevel().registryAccess());
            ExtractionPoint point = ExtractionPoints.of(h.getLevel().getServer()).marker(at).orElseThrow();
            h.assertTrue(point.requires() == Requirement.KEY, "the index still has " + point.requires());
            h.assertTrue(point.radius() == ExtractionPoints.MAX_RADIUS, "a radius of 99 was not capped: " + point.radius());
        } finally {
            removeMarker(h);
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

    /**
     * A beacon needs a sortie, but no open sky; set down, it is used up, hums, and after beaconSeconds extracts its owner
     * and the squadmates by it.
     */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void beaconExtracts(GameTestHelper h) {
        Squads squads = Squads.of(h.getLevel().getServer());
        BlockPos landing = h.absolutePos(MARKER);
        ServerPlayer player = onSortie(h, landing, 1.5, 0, 1.5);
        ServerPlayer mate = onSortie(h, landing, 2.5, 0, 1.5);
        ServerPlayer farMate = onSortie(h, landing, 1.5, 0, 1.5);
        ServerPlayer stranger = onSortie(h, landing, 0.5, 0, 1.5);
        try {
            squad(squads, player, mate);
            squad(squads, player, farMate);
            Vec3 at = player.position();
            farMate.moveTo(at.x + RaidConfig.beaconRadius() + 0.5, at.y, at.z);
            h.setBlock(1, 2, 1, Blocks.STONE);
            player.setGameMode(GameType.SURVIVAL);
            player.setOnGround(true);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ExtractionBeacons.ITEM.get()));
            player.getMainHandItem().use(h.getLevel(), player, InteractionHand.MAIN_HAND);
            h.assertTrue(ExtractionBeacons.burning(player) && player.getMainHandItem().isEmpty(), "not set down, or not used up");
            LitBeacon beacon = ExtractionBeacons.of(player);
            h.assertTrue(beacon.position().distanceTo(at) < 0.01, "it is at " + beacon.position() + ", not at " + at);
            long now = h.getLevel().getGameTime(), ticks = RaidConfig.beaconSeconds() * 20L;
            SortieTestHooks.recordNoise();
            Extractions.tick(player, now + 1);
            Extractions.tick(player, now + 20);
            List<NoiseEvent> noises = SortieTestHooks.stopNoise();
            h.assertTrue(noises.stream().filter(n -> n.kind().equals(ExtractionBeacons.BEACON) && n.loudness() == (float) RaidConfig.beaconLoudness()).count() == 1, "its hum: " + noises);
            Extractions.tick(player, now + ticks - 1);
            h.assertTrue(Sorties.current(player).active() && ExtractionBeacons.burning(player), "it did not wait its " + RaidConfig.beaconSeconds() + " s");
            Extractions.tick(player, now + ticks);
            h.assertFalse(Sorties.current(player).active(), "its owner was not extracted");
            h.assertFalse(Sorties.current(mate).active(), "the squadmate by it was not extracted");
            h.assertTrue(Sorties.current(farMate).active(), "a squadmate away from it was extracted");
            h.assertTrue(Sorties.current(stranger).active(), "a stranger was extracted");
            h.assertTrue(beacon.isRemoved() && !ExtractionBeacons.burning(player), "it still burns");
        } finally {
            SortieTestHooks.stopNoise();
            cleanUp(squads, player, mate, farMate, stranger);
        }
        h.succeed();
    }

    /**
     * No beacon off a sortie, in the air, twice, or when a mod refuses apoc_raid:light_beacon, and then it is not used up.
     * A shove does not put it out, walking off does, for good; so does being down as it ends.
     */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void beaconRefusalsAndLoss(GameTestHelper h) {
        Squads squads = Squads.of(h.getLevel().getServer());
        ServerPlayer player = onSortie(h, h.absolutePos(MARKER), 1.5, 0, 1.5);
        ServerPlayer idle = RaidTestPlayers.at(h, 1.5, 0, 1.5);
        try {
            Sorties.abandon(idle);
            idle.setOnGround(true);
            h.assertFalse(ExtractionBeacons.light(idle), "one was lit off a sortie");
            player.setGameMode(GameType.SURVIVAL);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ExtractionBeacons.ITEM.get()));
            player.setOnGround(false);
            player.getMainHandItem().use(h.getLevel(), player, InteractionHand.MAIN_HAND);
            h.assertTrue(!ExtractionBeacons.burning(player) && !player.getMainHandItem().isEmpty(), "one was lit in the air, or used up");
            player.setOnGround(true);
            SortieTestHooks.refuse = ExtractionBeacons.LIGHT_BEACON;
            h.assertFalse(ExtractionBeacons.light(player), "a refused beacon was lit");
            SortieTestHooks.refuse = null;
            h.assertTrue(ExtractionBeacons.light(player), "it was not lit");
            h.assertFalse(ExtractionBeacons.light(player), "a second was lit while the first burns");
            LitBeacon first = ExtractionBeacons.of(player);
            Vec3 at = player.position();
            long now = h.getLevel().getGameTime(), ticks = RaidConfig.beaconSeconds() * 20L;
            player.moveTo(at.x + 0.9, at.y, at.z);
            Extractions.tick(player, now + 10);
            h.assertTrue(ExtractionBeacons.burning(player), "a shove put it out");
            player.moveTo(at.x + 1.2, at.y, at.z);
            Extractions.tick(player, now + 20);
            h.assertTrue(!ExtractionBeacons.burning(player) && first.isRemoved(), "walked off it, it still burns");
            player.moveTo(at);
            Extractions.tick(player, now + ticks);
            h.assertTrue(Sorties.current(player).active(), "extracted by a beacon that had gone out");
            h.assertTrue(ExtractionBeacons.light(player), "no second one after the first went out");
            SortieTestHooks.refuse = ExtractionBeacons.LIGHT_BEACON;
            Extractions.tick(player, now + ticks);
            h.assertTrue(Sorties.current(player).active() && !ExtractionBeacons.burning(player), "down as it ended, still extracted by it");
        } finally {
            SortieTestHooks.refuse = null;
            cleanUp(squads, player, idle);
        }
        h.succeed();
    }
}

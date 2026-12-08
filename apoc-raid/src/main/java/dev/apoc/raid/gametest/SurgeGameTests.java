package dev.apoc.raid.gametest;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apoc.lib.attach.SpawnOrigin;
import dev.apoc.lib.event.SurgeEvent;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.lib.region.SurgePhase;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.director.Director;
import dev.apoc.raid.director.DirectorSettings;
import dev.apoc.raid.director.SpawnPool;
import dev.apoc.raid.region.Regions;
import dev.apoc.raid.surge.Surges;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.CanPlayerSleepEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The surge, v1. The tests drive the clock with {@code /apoc_raid surge}, each in a batch of its own (the clock is the
 * server's), and leave it calm. doMobSpawning is off on the GameTest server, so the waves the clock sends spawn nothing;
 * the burst a wave makes is tested on its own.
 */
@GameTestHolder(ApocRaid.MODID)
@PrefixGameTestTemplate(false)
@EventBusSubscriber(modid = ApocRaid.MODID)
public final class SurgeGameTests {
    private static final String EMPTY = "gametest/empty";
    private static final String ARENA = "gametest/arena";
    private static final List<SurgeEvent> HEARD = new ArrayList<>();
    private static final List<SpawnPool> SKELETONS = List.of(new SpawnPool(List.of(), List.of(), 1, 5,
            List.of(SpawnPool.Entry.of(ResourceLocation.withDefaultNamespace("skeleton"), 1))));

    private SurgeGameTests() {}

    @SubscribeEvent
    static synchronized void hearPhase(SurgeEvent.PhaseChanged event) {
        HEARD.add(event);
    }

    @SubscribeEvent
    static synchronized void hearWave(SurgeEvent.Wave event) {
        HEARD.add(event);
    }

    private static synchronized List<SurgeEvent> heardSince(int from) {
        return List.copyOf(HEARD.subList(from, HEARD.size()));
    }

    private static synchronized int heardSoFar() {
        return HEARD.size();
    }

    private static int surge(MinecraftServer server, String what) {
        CommandSourceStack source = server.createCommandSourceStack().withPermission(2).withSuppressedOutput();
        try {
            return server.getCommands().getDispatcher().execute("apoc_raid surge" + (what.isEmpty() ? "" : " " + what), source);
        } catch (CommandSyntaxException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * A surge goes warning, waves, ebb, aftermath, calm; each phase is posted as the lib's SurgeEvent and reported by
     * RegionQuery where regions are (calm elsewhere); the waves post Wave 1 as they begin; the aftermath ticks every
     * region's epoch over.
     */
    @GameTest(template = EMPTY, batch = "surge_phases")
    public static void aSurgeRunsItsPhases(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MinecraftServer server = level.getServer();
        ServerLevel nether = server.getLevel(Level.NETHER);
        BlockPos far = new RegionPos(9200, -9200).center(64);
        try {
            h.assertTrue(RaidConfig.surge().enabled(), "the surge clock is off in the config");
            surge(server, "stop");
            long epochBefore = RegionQuery.get().at(level, far).epoch();
            int from = heardSoFar();
            h.assertTrue(surge(server, "start") == 1, "/apoc_raid surge start failed");
            h.assertTrue(Surges.phase(server) == SurgePhase.WARNING, "start did not begin the warning");
            h.assertTrue(RegionQuery.get().at(level, far).surge() == SurgePhase.WARNING, "RegionQuery does not report the warning");
            h.assertTrue(nether != null && RegionQuery.get().at(nether, far).surge() == SurgePhase.CALM, "the nether is not calm");
            surge(server, "next");
            h.assertTrue(RegionQuery.get().at(level, far).surge() == SurgePhase.WAVE, "next did not begin the waves");
            h.assertTrue(Surges.status(server).wave() == 1, "the first wave did not come as the waves began");
            surge(server, "next");
            h.assertTrue(Surges.phase(server) == SurgePhase.EBB, "next did not begin the ebb");
            surge(server, "next");
            h.assertTrue(Surges.phase(server) == SurgePhase.AFTERMATH, "next did not begin the aftermath");
            h.assertTrue(RegionQuery.get().at(level, far).epoch() == epochBefore + 1, "the aftermath did not tick the epoch over");
            surge(server, "next");
            h.assertTrue(Surges.phase(server) == SurgePhase.CALM, "the aftermath did not end in calm");

            List<SurgeEvent> heard = heardSince(from);
            List<SurgePhase> phases = heard.stream().filter(e -> e instanceof SurgeEvent.PhaseChanged)
                    .map(e -> ((SurgeEvent.PhaseChanged) e).to()).toList();
            h.assertTrue(phases.equals(List.of(SurgePhase.WARNING, SurgePhase.WAVE, SurgePhase.EBB, SurgePhase.AFTERMATH, SurgePhase.CALM)),
                    "the phases posted were " + phases);
            h.assertTrue(heard.stream().anyMatch(e -> e instanceof SurgeEvent.Wave w && w.index() == 1), "Wave 1 was not posted");
            int number = Surges.status(server).surge();
            h.assertTrue(heard.stream().allMatch(e -> !(e instanceof SurgeEvent.PhaseChanged p) || p.season() == number),
                    "the phases did not all carry surge number " + number);
        } finally {
            surge(server, "stop");
        }
        h.succeed();
    }

    /**
     * Director monsters that come in during the waves are the surge's. At the end of the ebb those not fighting withdraw,
     * leave miasma in their region, and half of them are carried over to the next surge; one fighting stays.
     */
    @GameTest(template = ARENA, batch = "surge_withdraw")
    public static void surgeMonstersWithdrawAndHalfComeBack(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MinecraftServer server = level.getServer();
        ServerPlayer player = mockPlayer(h, new Vec3(8.5, 0, 8.5));
        List<Mob> mobs = new ArrayList<>();
        try {
            surge(server, "start");
            surge(server, "next");
            for (int i = 0; i < 4; i++) mobs.add(directorMob(h, 2 + i * 3, 2));
            for (Mob mob : mobs) h.assertTrue(mob.hasData(Surges.SURGE) && mob.getData(Surges.SURGE) > 0, "a wave's director monster is not the surge's");
            Mob fighting = mobs.get(0);
            fighting.setTarget(player);
            surge(server, "next");
            RegionPos region = RegionPos.of(mobs.get(1).blockPosition());
            float miasmaBefore = RegionQuery.get().at(level, mobs.get(1).blockPosition()).miasma();
            int debtBefore = Surges.status(server).debt();
            surge(server, "next");
            h.assertTrue(Surges.phase(server) == SurgePhase.AFTERMATH, "next did not begin the aftermath");
            for (Mob mob : mobs.subList(1, 4)) h.assertTrue(mob.isRemoved(), "a surge monster not fighting stayed");
            h.assertFalse(fighting.isRemoved(), "a surge monster in a fight withdrew");
            h.assertFalse(fighting.hasData(Surges.SURGE), "the monster that stayed is still counted as the surge's");
            h.assertTrue(Surges.status(server).debt() - debtBefore == 2, "3 withdrew, but " + (Surges.status(server).debt() - debtBefore)
                    + " were carried over (expected half, rounded: 2)");
            float miasmaAfter = Regions.stateAt(level, region, Regions.now(server), RaidConfig.regions()).miasma();
            long inRegion = mobs.subList(1, 4).stream().filter(m -> RegionPos.of(m.blockPosition()).equals(region)).count();
            double expected = inRegion * RaidConfig.surge().miasmaPerWithdrawn();
            h.assertTrue(miasmaAfter - miasmaBefore >= expected - 0.01, "withdrawing left " + (miasmaAfter - miasmaBefore) + " miasma, expected " + expected);
        } finally {
            surge(server, "stop");
            mobs.forEach(Entity::discard);
            server.getPlayerList().remove(player);
        }
        h.succeed();
    }

    /**
     * A wave's burst around a cluster (no apoc-mobs here, so the director makes it): up to the burst's size, and what
     * the last surge carried over comes even above a budget of nothing.
     */
    @GameTest(template = ARENA, batch = "surge_burst")
    public static void aWaveBurstsAroundPlayers(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer player = mockPlayer(h, new Vec3(8.5, 0, 8.5));
        List<Mob> spawned = new ArrayList<>();
        try {
            DirectorSettings none = settings(0);
            spawned.addAll(Surges.burst(level, List.of(player), none, SKELETONS, level.getRandom(), 3, 0));
            h.assertTrue(spawned.isEmpty(), "with a budget of nothing and nothing carried over, a wave spawned " + spawned.size());
            // Each look counts those already near; with 2 carried over, looks fill up to 2.
            for (int look = 0; look < 4 && spawned.size() < 2; look++) {
                spawned.addAll(Surges.burst(level, List.of(player), none, SKELETONS, level.getRandom(), 3, 2));
            }
            h.assertTrue(spawned.size() == 2, "2 carried over above a budget of nothing, but " + spawned.size() + " came");
            for (Mob mob : spawned) h.assertTrue(SpawnOrigin.get(mob).equals(Director.ORIGIN), "a wave's monster is not the director's");

            List<Mob> wave = new ArrayList<>();
            for (int look = 0; look < 4 && wave.size() < 3; look++) {
                wave.addAll(Surges.burst(level, List.of(player), settings(50), SKELETONS, level.getRandom(), 3 - wave.size(), 0));
            }
            spawned.addAll(wave);
            h.assertTrue(wave.size() == 3, "a wave of 3 per player brought " + wave.size());
        } finally {
            spawned.forEach(m -> m.getRootVehicle().getSelfAndPassengers().toList().forEach(Entity::discard));
            level.getServer().getPlayerList().remove(player);
        }
        h.succeed();
    }

    /** Nobody sleeps from the warning to the aftermath where the surge reaches; in the calm the bed is vanilla's again. */
    @GameTest(template = EMPTY, batch = "surge_sleep")
    public static void nobodySleepsThroughASurge(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        ServerPlayer player = mockPlayer(h, new Vec3(1.5, 0, 1.5));
        BlockPos bed = h.absolutePos(new BlockPos(1, 0, 1));
        try {
            surge(server, "start");
            CanPlayerSleepEvent during = NeoForge.EVENT_BUS.post(new CanPlayerSleepEvent(player, bed, null));
            h.assertTrue(during.getProblem() == Player.BedSleepingProblem.OTHER_PROBLEM, "a player could sleep as a surge came");
            surge(server, "next");
            surge(server, "next");
            surge(server, "next");
            CanPlayerSleepEvent after = NeoForge.EVENT_BUS.post(new CanPlayerSleepEvent(player, bed, null));
            h.assertTrue(after.getProblem() == null, "a player could not sleep in the aftermath: " + after.getProblem());
        } finally {
            surge(server, "stop");
            server.getPlayerList().remove(player);
        }
        h.succeed();
    }

    /** The director's numbers with the arena's distances (3-7 blocks), and {@code perPlayer} monsters wanted per player. */
    private static DirectorSettings settings(double perPlayer) {
        DirectorSettings d = DirectorSettings.DEFAULT;
        return new DirectorSettings(20, 40, 16, 3, 7, perPlayer, perPlayer, 4, 30, 60, 300, 96, 5 * 60_000L, 64, d.lightRules(),
                d.enabled(), d.dimensions(), List.of(), d.respectSafeZones(), d.enclosedCheck(), d.enclosedMaxCells(), 1_000_000,
                d.enclosedPlayerShare());
    }

    private static Mob directorMob(GameTestHelper h, double x, double z) {
        Mob mob = EntityType.ZOMBIE.create(h.getLevel());
        Vec3 at = h.absoluteVec(new Vec3(x + 0.5, 0, z + 0.5));
        mob.moveTo(at.x, at.y, at.z, 0, 0);
        SpawnOrigin.mark(mob, Director.ORIGIN);
        h.getLevel().addFreshEntity(mob);
        return mob;
    }

    @SuppressWarnings("removal")
    private static ServerPlayer mockPlayer(GameTestHelper h, Vec3 relative) {
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        Vec3 at = h.absoluteVec(relative);
        player.moveTo(at.x, at.y, at.z, 0, 0);
        return player;
    }
}

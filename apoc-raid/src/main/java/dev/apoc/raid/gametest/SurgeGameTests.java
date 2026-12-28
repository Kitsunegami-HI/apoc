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
import dev.apoc.raid.director.DirectorIndex;
import dev.apoc.raid.director.DirectorSettings;
import dev.apoc.raid.director.SpawnZone;
import dev.apoc.raid.director.SpawnPool;
import dev.apoc.raid.region.Regions;
import dev.apoc.raid.surge.SurgeRules;
import dev.apoc.raid.surge.Surges;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameRules;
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
    /** How many visits were waiting as each Wave was posted. */
    private static final List<Integer> WAITING_AT_WAVE = new ArrayList<>();
    private static final ResourceLocation HAVEN = ApocRaid.id("gametest/haven");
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
        WAITING_AT_WAVE.add(Surges.waiting());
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
            h.assertTrue(nether != null && RegionQuery.get().cycle(nether, far).isEmpty(), "somebody keeps a clock in the nether");
            RegionQuery.Cycle calm = RegionQuery.get().cycle(level, far).orElseThrow(() -> new AssertionError("nobody keeps a clock"));
            h.assertTrue(calm.until() == Surges.status(server).left() + (5 + 10 + 2) * 1200, "in the calm the next refresh is " + calm.until() + " ticks off");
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
            RegionQuery.Cycle fresh = RegionQuery.get().cycle(level, far).orElseThrow();
            h.assertTrue(fresh.since() == 0 && fresh.until() > 85 * 1200, "as the epoch ticks over it is " + fresh);
            surge(server, "next");
            h.assertTrue(Surges.phase(server) == SurgePhase.CALM, "the aftermath did not end in calm");

            List<SurgeEvent> heard = heardSince(from);
            List<SurgePhase> phases = heard.stream().filter(e -> e instanceof SurgeEvent.PhaseChanged)
                    .map(e -> ((SurgeEvent.PhaseChanged) e).to()).toList();
            h.assertTrue(phases.equals(List.of(SurgePhase.WARNING, SurgePhase.WAVE, SurgePhase.EBB, SurgePhase.AFTERMATH, SurgePhase.CALM)),
                    "the phases posted were " + phases);
            h.assertTrue(heard.stream().anyMatch(e -> e instanceof SurgeEvent.Wave w && w.index() == 1), "Wave 1 was not posted");
            int number = Surges.status(server).inSeason();
            h.assertTrue(heard.stream().allMatch(e -> !(e instanceof SurgeEvent.PhaseChanged p) || p.season() == number),
                    "the phases did not all carry surge number " + number);
        } finally {
            surge(server, "stop");
        }
        h.succeed();
    }

    /** The last surge of a season is the largest; after it comes the peace, and then a season begins anew. */
    @GameTest(template = EMPTY, batch = "surge_season")
    public static void aSeasonEndsInPeace(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        SurgeRules rules = RaidConfig.surge();
        int last = rules.season().surges();
        try {
            surge(server, "stop");
            do {
                surge(server, "stop");
                surge(server, "start");
            } while (Surges.status(server).inSeason() != last);
            h.assertTrue(Surges.scale(server) == 1, "a warning is as large as " + Surges.scale(server));
            surge(server, "next");
            h.assertTrue(Math.abs(Surges.scale(server) - Math.pow(rules.season().growth(), last - 1)) < 1.0e-9, "the last one's waves are as large as " + Surges.scale(server));
            for (int i = 0; i < 3; i++) surge(server, "next");
            double minutes = Surges.status(server).left() / (double) SurgeRules.TICKS_PER_MINUTE;
            h.assertTrue(Surges.phase(server) == SurgePhase.CALM && Math.abs(minutes - rules.season().peaceMinutes()) <= rules.calmJitterMinutes() + 1, "a peace of " + minutes + " minutes");
            surge(server, "start");
            surge(server, "next");
            h.assertTrue(Surges.status(server).inSeason() == 1 && Surges.scale(server) == 1, "the next season does not begin anew");
        } finally {
            surge(server, "stop");
        }
        h.succeed();
    }

    /**
     * Director monsters that come in during the waves are the surge's. At the end of the ebb those not fighting withdraw,
     * leave miasma in their region, and half of them are carried over to the next surge; one fighting stays, and so do
     * those that are someone's: named, made persistent, or carrying a rider that is not the director's.
     */
    @GameTest(template = ARENA, batch = "surge_withdraw")
    public static void surgeMonstersWithdrawAndHalfComeBack(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MinecraftServer server = level.getServer();
        ServerPlayer player = mockPlayer(h, new Vec3(8.5, 0, 8.5));
        List<Mob> mobs = new ArrayList<>();
        List<Mob> kept = new ArrayList<>();
        try {
            surge(server, "start");
            surge(server, "next");
            for (int i = 0; i < 4; i++) mobs.add(directorMob(h, 2 + i * 3, 2));
            for (Mob mob : mobs) h.assertTrue(mob.hasData(Surges.SURGE) && mob.getData(Surges.SURGE) > 0, "a wave's director monster is not the surge's");
            Mob fighting = mobs.get(0);
            fighting.setTarget(player);
            Mob named = directorMob(h, 2, 12);
            named.setCustomName(Component.literal("Kept"));
            Mob persistent = directorMob(h, 5, 12);
            persistent.setPersistenceRequired();
            Mob mount = directorMob(h, 8, 12);
            Mob rider = EntityType.SKELETON.create(level);
            rider.moveTo(mount.getX(), mount.getY(), mount.getZ(), 0, 0);
            level.addFreshEntity(rider);
            rider.startRiding(mount, true);
            kept.addAll(List.of(named, persistent, mount, rider));
            for (Mob mob : List.of(named, persistent, mount)) h.assertTrue(mob.getData(Surges.SURGE) > 0, "a wave's director monster is not the surge's");
            surge(server, "next");
            RegionPos region = RegionPos.of(mobs.get(1).blockPosition());
            float miasmaBefore = RegionQuery.get().at(level, mobs.get(1).blockPosition()).miasma();
            int debtBefore = Surges.status(server).debt();
            surge(server, "next");
            h.assertTrue(Surges.phase(server) == SurgePhase.AFTERMATH, "next did not begin the aftermath");
            for (Mob mob : mobs.subList(1, 4)) h.assertTrue(mob.isRemoved(), "a surge monster not fighting stayed");
            h.assertFalse(fighting.isRemoved(), "a surge monster in a fight withdrew");
            h.assertFalse(fighting.hasData(Surges.SURGE), "the monster that stayed is still counted as the surge's");
            for (Mob mob : kept) h.assertFalse(mob.isRemoved(), "a surge monster that is someone's withdrew: " + mob);
            h.assertTrue(rider.getVehicle() == mount, "the rider that is not the director's lost its mount");
            for (Mob mob : List.of(named, persistent, mount)) h.assertFalse(mob.hasData(Surges.SURGE), "a monster that stayed is still the surge's");
            h.assertTrue(Surges.status(server).debt() - debtBefore == 2, "3 withdrew, but " + (Surges.status(server).debt() - debtBefore)
                    + " were carried over (expected half, rounded: 2)");
            float miasmaAfter = Regions.stateAt(level, region, Regions.now(server), RaidConfig.regions()).miasma();
            long inRegion = mobs.subList(1, 4).stream().filter(m -> RegionPos.of(m.blockPosition()).equals(region)).count();
            double expected = inRegion * RaidConfig.surge().miasmaPerWithdrawn();
            h.assertTrue(miasmaAfter - miasmaBefore >= expected - 0.01, "withdrawing left " + (miasmaAfter - miasmaBefore) + " miasma, expected " + expected);
        } finally {
            surge(server, "stop");
            mobs.forEach(Entity::discard);
            kept.forEach(Entity::discard);
            server.getPlayerList().remove(player);
        }
        h.succeed();
    }

    /**
     * A wave's burst around a cluster (no apoc-mobs here, so the director makes it): up to the burst's size, and what
     * the last surge carried over comes even above a budget of nothing, counted as above it; where the budget has room,
     * nothing counts as above it.
     */
    @GameTest(template = ARENA, batch = "surge_burst")
    public static void aWaveBurstsAroundPlayers(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer player = mockPlayer(h, new Vec3(8.5, 0, 8.5));
        List<Mob> spawned = new ArrayList<>();
        try {
            DirectorSettings none = settings(0);
            spawned.addAll(Surges.burst(level, List.of(player), none, SKELETONS, level.getRandom(), 3, 0).spawned());
            h.assertTrue(spawned.isEmpty(), "with a budget of nothing and nothing carried over, a wave spawned " + spawned.size());
            // Each look counts those already near (these among them), so the allowance stays 2 as they come.
            int above = 0;
            for (int look = 0; look < 4 && spawned.size() < 2; look++) {
                Surges.Burst b = Surges.burst(level, List.of(player), none, SKELETONS, level.getRandom(), 3, 2);
                spawned.addAll(b.spawned());
                above += b.aboveBudget();
            }
            h.assertTrue(spawned.size() == 2, "2 carried over above a budget of nothing, but " + spawned.size() + " came");
            h.assertTrue(above == 2, "2 came above a budget of nothing, but " + above + " were counted as above it");
            for (Mob mob : spawned) h.assertTrue(SpawnOrigin.get(mob).equals(Director.ORIGIN), "a wave's monster is not the director's");

            List<Mob> wave = new ArrayList<>();
            int aboveRoomy = 0;
            for (int look = 0; look < 4 && wave.size() < 3; look++) {
                Surges.Burst b = Surges.burst(level, List.of(player), settings(50), SKELETONS, level.getRandom(), 3 - wave.size(), 2);
                wave.addAll(b.spawned());
                aboveRoomy += b.aboveBudget();
            }
            spawned.addAll(wave);
            h.assertTrue(wave.size() == 3, "a wave of 3 per player brought " + wave.size());
            h.assertTrue(aboveRoomy == 0, "the budget had room, but " + aboveRoomy + " were counted as above it");
        } finally {
            spawned.forEach(m -> m.getRootVehicle().getSelfAndPassengers().toList().forEach(Entity::discard));
            level.getServer().getPlayerList().remove(player);
        }
        h.succeed();
    }

    /**
     * A wave asks the director's vetoes at the cluster's centre before anything else, a horde from apoc-mobs included
     * (decision 17's order): in a safe zone, a no-spawn zone, a dimension the director is not on in, or with the director
     * off, nothing comes, not even what was carried over.
     */
    @GameTest(template = ARENA, batch = "surge_vetoes")
    public static void aWaveAsksTheVetoesFirst(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer player = mockPlayer(h, new Vec3(8.5, 0, 8.5));
        BlockPos at = player.blockPosition();
        RegionPos region = RegionPos.of(at);
        DirectorSettings open = settings(50);
        List<Mob> spawned = new ArrayList<>();
        try {
            Regions.pin(level, region, Optional.of(HAVEN));
            h.assertTrue(Director.veto(true, open, level, MobCategory.MONSTER, at) == Director.Veto.SAFE_ZONE, "the safe zone did not say no");
            spawned.addAll(nothingCame(h, Surges.burst(level, List.of(player), open, SKELETONS, level.getRandom(), 4, 2), "in a safe zone"));
            Regions.pin(level, region, Optional.empty());

            SpawnZone zone = new SpawnZone("test", level.dimension(), at, at, 4);
            DirectorSettings zoned = open.withNoSpawnZones(List.of(zone));
            h.assertTrue(Director.veto(true, zoned, level, MobCategory.MONSTER, at) == Director.Veto.NO_SPAWN_ZONE, "the no-spawn zone did not say no");
            spawned.addAll(nothingCame(h, Surges.burst(level, List.of(player), zoned, SKELETONS, level.getRandom(), 4, 2), "in a no-spawn zone"));
            DirectorSettings elsewhere = open.withSwitches(true, List.of(Level.NETHER.location()));
            spawned.addAll(nothingCame(h, Surges.burst(level, List.of(player), elsewhere, SKELETONS, level.getRandom(), 4, 2), "outside the director's dimensions"));
            DirectorSettings off = open.withSwitches(false, open.dimensions());
            spawned.addAll(nothingCame(h, Surges.burst(level, List.of(player), off, SKELETONS, level.getRandom(), 4, 2), "with the director off"));
            h.assertTrue(Director.veto(false, open, level, MobCategory.MONSTER, at) == Director.Veto.SERVER_NO_MONSTERS,
                    "spawn-monsters=false did not say no to a horde's monsters");
        } finally {
            Regions.pin(level, region, Optional.empty());
            spawned.forEach(Entity::discard);
            level.getServer().getPlayerList().remove(player);
        }
        h.succeed();
    }

    private static List<Mob> nothingCame(GameTestHelper h, Surges.Burst b, String where) {
        h.assertTrue(!b.horde() && b.spawned().isEmpty() && b.aboveBudget() == 0, "a wave came " + where + ": " + b);
        return b.spawned();
    }

    /**
     * What the last surge carried over is paid off only by monsters that came above the budget: a wave that can bring
     * nothing (a safe zone) leaves it owed; one that can, pays off what came, over several ticks if a look's cap is less.
     */
    @GameTest(template = ARENA, batch = "surge_carry_over", timeoutTicks = 200)
    public static void theCarryOverIsPaidOnlyByWhatComes(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MinecraftServer server = level.getServer();
        ServerPlayer player = mockPlayer(h, new Vec3(8.5, 0, 8.5));
        RegionPos region = RegionPos.of(player.blockPosition());
        GameRules.BooleanValue spawning = level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING);
        boolean wasSpawning = spawning.get();
        List<Mob> before = List.copyOf(DirectorIndex.in(level.dimension()));
        try {
            surge(server, "stop");
            // Owe some: six surge monsters withdraw, half of them carried over. They stand where the player does: a debt
            // is owed in the region it was left in, and a region's edge may run through the arena.
            for (int i = 0; i < 6; i++) directorMob(h, 8, 8).setData(Surges.SURGE, 1);
            Surges.withdraw(server, RaidConfig.surge());
            int owed = Surges.status(server).debt();
            h.assertTrue(owed >= 3, "six withdrew but only " + owed + " are owed");
            // Natural spawning on for this tick only, so the director's own looks never see it.
            spawning.set(true, server);

            Regions.pin(level, region, Optional.of(HAVEN));
            Surges.wave(server, settings(0));
            for (int t = 0; t < 10 && Surges.waiting() > 0; t++) Surges.visit(server, 2, settings(0));
            h.assertTrue(Surges.status(server).debt() == owed, "a wave into a safe zone paid off " + (owed - Surges.status(server).debt()));
            Regions.pin(level, region, Optional.empty());

            // A look brings 4 at most: the rest wait their turn on the queue.
            Surges.wave(server, settings(0));
            int looks = 1;
            for (; looks < 20 && Surges.waiting() > 0; looks++) Surges.visit(server, 2, settings(0));
            int came = (int) DirectorIndex.in(level.dimension()).stream().filter(m -> !before.contains(m)).count();
            h.assertTrue(came > 0, "nothing came above a budget of nothing, though " + owed + " were owed");
            h.assertTrue(Surges.status(server).debt() == owed - came, came + " came, but the debt went from " + owed + " to "
                    + Surges.status(server).debt());
            h.assertTrue(came <= 4 || looks > 1, came + " came in one look, above its cap of 4");
        } finally {
            spawning.set(wasSpawning, server);
            Regions.pin(level, region, Optional.empty());
            List.copyOf(DirectorIndex.in(level.dimension())).stream().filter(m -> !before.contains(m)).forEach(Entity::discard);
            surge(server, "stop");
            server.getPlayerList().remove(player);
        }
        h.succeed();
    }

    /**
     * The Wave event comes after raid has made its part of the wave: two clusters are visited at once, the rest wait their
     * turn (listeners see the queue already filled); when the waves end, what had not come yet does not.
     */
    @GameTest(template = EMPTY, batch = "surge_wave_order")
    public static void theWaveIsPostedAfterRaidHasMadeIt(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MinecraftServer server = level.getServer();
        List<ServerPlayer> players = new ArrayList<>();
        GameRules.BooleanValue spawning = level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING);
        boolean wasSpawning = spawning.get();
        List<Mob> before = List.copyOf(DirectorIndex.in(level.dimension()));
        try {
            double apart = RaidConfig.director().clusterRadius() * 3;
            for (int i = 0; i < 3; i++) players.add(mockPlayer(h, new Vec3(1.5 + i * apart, 0, 1.5)));
            surge(server, "stop");
            spawning.set(true, server);
            surge(server, "start");
            WAITING_AT_WAVE.clear();
            surge(server, "next");
            h.assertTrue(WAITING_AT_WAVE.size() == 1, "Wave 1 was posted " + WAITING_AT_WAVE.size() + " times");
            h.assertTrue(WAITING_AT_WAVE.get(0) >= 1, "three clusters, two visited at once, but " + WAITING_AT_WAVE.get(0)
                    + " were waiting as Wave was posted");
            surge(server, "next");
            h.assertTrue(Surges.waiting() == 0, "the ebb began with " + Surges.waiting() + " visits still waiting");
        } finally {
            spawning.set(wasSpawning, server);
            surge(server, "stop");
            List.copyOf(DirectorIndex.in(level.dimension())).stream().filter(m -> !before.contains(m)).forEach(Entity::discard);
            players.forEach(p -> server.getPlayerList().remove(p));
        }
        h.succeed();
    }

    /**
     * Switched off in the config, the surge is calm to everyone and the clock stands still; stop still works then, and
     * puts it back to calm for when it is switched on again.
     */
    @GameTest(template = EMPTY, batch = "surge_off")
    public static void switchedOffTheSurgeIsCalm(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        BlockPos far = new RegionPos(9300, -9300).center(64);
        try {
            surge(server, "start");
            surge(server, "next");
            RaidConfig.SURGE_ENABLED.set(false);
            h.assertTrue(Surges.phase(server) == SurgePhase.CALM, "the surge is off, but the phase is " + Surges.phase(server));
            h.assertTrue(RegionQuery.get().at(h.getLevel(), far).surge() == SurgePhase.CALM, "RegionQuery reports a surge while it is off");
            h.assertTrue(surge(server, "start") == 0, "start worked while the surge is off");
            h.assertTrue(surge(server, "stop") == 1, "stop did not work while the surge is off");
            RaidConfig.SURGE_ENABLED.set(true);
            h.assertTrue(Surges.phase(server) == SurgePhase.CALM, "switched on after a stop, the surge is " + Surges.phase(server));
        } finally {
            RaidConfig.SURGE_ENABLED.set(true);
            surge(server, "stop");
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
        ServerPlayer player = RaidTestPlayers.neutral(h.makeMockServerPlayerInLevel());
        Vec3 at = h.absoluteVec(relative);
        player.moveTo(at.x, at.y, at.z, 0, 0);
        return player;
    }
}

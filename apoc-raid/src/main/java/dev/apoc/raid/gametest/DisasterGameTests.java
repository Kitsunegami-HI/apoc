package dev.apoc.raid.gametest;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.serialization.JsonOps;
import dev.apoc.fx.AtmosphereOptions;
import dev.apoc.lib.attach.SpawnOrigin;
import dev.apoc.lib.body.Cold;
import dev.apoc.lib.event.ClimateEvent;
import dev.apoc.lib.event.DisasterEvent;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.director.Director;
import dev.apoc.raid.director.DirectorSettings;
import dev.apoc.raid.director.NoiseHeat;
import dev.apoc.raid.disaster.DisasterClock;
import dev.apoc.raid.disaster.DisasterEffect;
import dev.apoc.raid.disaster.DisasterKind;
import dev.apoc.raid.disaster.DisasterSky;
import dev.apoc.raid.disaster.DisasterWind;
import dev.apoc.raid.disaster.Disasters;
import dev.apoc.raid.disaster.Storm;
import dev.apoc.raid.loot.ContainerTypes;
import dev.apoc.raid.loot.LootContainerBlockEntity;
import dev.apoc.raid.region.Regions;
import dev.apoc.raid.surge.Surges;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.ReadOnlyScoreInfo;
import net.minecraft.world.scores.ScoreHolder;
import net.minecraft.world.scores.Scoreboard;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.util.ObfuscationReflectionHelper;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Map disasters (M2, the ash storm). The schedule is the server's, so each test is a batch of its own and leaves nothing
 * on. They drive it with {@code /apoc_raid disaster} and make its time pass with {@link Disasters#elapse}. The GameTest
 * data has a kind of its own, {@code apoc_raid:gametest/test_storm} (weight 0: it never comes by itself; no ramp; a drop
 * at every kill), whose warning hook ({@code #apoc:hooks/disaster/apoc_raid/gametest/test_storm/warning}) adds 1 to
 * {@code #disaster_warning} on the {@code apoc_raid_gametest} objective.
 */
@GameTestHolder(ApocRaid.MODID)
@PrefixGameTestTemplate(false)
@EventBusSubscriber(modid = ApocRaid.MODID)
public final class DisasterGameTests {
    private static final String EMPTY = "gametest/empty";
    private static final String ARENA = "gametest/arena";
    private static final long MIN = DisasterKind.TICKS_PER_MINUTE;
    private static final ResourceLocation TEST_STORM = ApocRaid.id("gametest/test_storm");
    /** Cold and nothing else: -30 degrees, half of it indoors. */
    private static final ResourceLocation TEST_COLD = ApocRaid.id("gametest/test_cold");
    /** The kinds that come by themselves (a weight above 0). */
    private static final List<ResourceLocation> NATURAL = List.of(Disasters.ASH_STORM, Disasters.COLD_WAVE, Disasters.ACID_RAIN);
    private static final List<DisasterEvent.PhaseChanged> HEARD = new ArrayList<>();

    private DisasterGameTests() {}

    @SubscribeEvent
    static synchronized void hear(DisasterEvent.PhaseChanged event) {
        HEARD.add(event);
    }

    private static synchronized List<DisasterEvent.PhaseChanged> heardSince(int from) {
        return List.copyOf(HEARD.subList(from, HEARD.size()));
    }

    private static synchronized int heardSoFar() {
        return HEARD.size();
    }

    private static int command(MinecraftServer server, String what) {
        CommandSourceStack source = server.createCommandSourceStack().withPermission(2).withSuppressedOutput();
        try {
            return server.getCommands().getDispatcher().execute("apoc_raid " + what, source);
        } catch (CommandSyntaxException e) {
            throw new IllegalStateException(e);
        }
    }

    private static int start(MinecraftServer server, ResourceLocation kind, BlockPos at) {
        return command(server, "disaster start " + kind + " " + at.getX() + " " + at.getY() + " " + at.getZ());
    }

    /**
     * The surge clock starts a calm afresh, so the test's disaster has a whole calm to run in (one that would outlast the
     * calm clears in time for the next surge).
     */
    private static void freshCalm(MinecraftServer server) {
        command(server, "surge stop");
    }

    /** Stops whatever is on, quietly: there may be nothing. */
    private static void stop(MinecraftServer server) {
        Disasters.stop(server);
    }

    private static List<RegionQuery.ActiveDisaster> on(ServerLevel level, BlockPos pos) {
        return RegionQuery.get().disasters(level, pos);
    }

    private static Optional<DisasterEvent.Phase> phaseAt(ServerLevel level, BlockPos pos) {
        return on(level, pos).stream().findFirst().map(RegionQuery.ActiveDisaster::phase);
    }

    private static int warningHooks(MinecraftServer server) {
        Scoreboard board = server.getScoreboard();
        Objective objective = board.getObjective("apoc_raid_gametest");
        if (objective == null) return 0;
        ReadOnlyScoreInfo score = board.getPlayerScoreInfo(ScoreHolder.forNameOnly("#disaster_warning"), objective);
        return score == null ? 0 : score.value();
    }

    /**
     * A disaster gathers over its eye, reaches the eye and then the ring around it a spread later, clears, and is over;
     * each whole phase is posted once, in order, the warning running the disaster's own hook. Reaching a region adds its
     * miasma there; the eye clearing ticks the eye's epoch over (not the ring's). Stopped, it posts the rest of its phases
     * in order and refreshes nothing.
     */
    @GameTest(template = EMPTY, batch = "disaster_phases")
    public static void aDisasterSpreadsAndDrawsBack(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MinecraftServer server = level.getServer();
        ServerLevel nether = server.getLevel(Level.NETHER);
        // Far from every test, and new each run (the GameTest world is kept between runs, and each run adds miasma here).
        RegionPos eye = RegionPos.of(h.absolutePos(BlockPos.ZERO)).offset(40, 40);
        BlockPos eyePos = eye.center(64);
        BlockPos ringPos = eye.offset(1, 0).center(64);
        BlockPos outside = eye.offset(2, 0).center(64);
        try {
            stop(server);
            freshCalm(server);
            h.assertTrue(RaidConfig.disasters().enabled(), "the disaster schedule is off in the config");
            // What an earlier run left (a region it chanced on again): miasma starts from nothing, so the arrival shows.
            Regions.add(level, eye, -100, 0);
            Regions.add(level, eye.offset(1, 0), -100, 0);
            int hooks = warningHooks(server);
            long eyeEpoch = RegionQuery.get().at(level, eyePos).epoch();
            long ringEpoch = RegionQuery.get().at(level, ringPos).epoch();
            float miasma = RegionQuery.get().at(level, eyePos).miasma();
            int from = heardSoFar();

            h.assertTrue(start(server, TEST_STORM, eyePos) == 1, "/apoc_raid disaster start failed");
            Storm storm = Disasters.current(server);
            h.assertTrue(storm != null && storm.eye().equals(eye), "the storm's eye is not over " + eye + ": " + storm);
            h.assertTrue(warningHooks(server) == hooks + 1, "the warning did not run the disaster's own hook once");
            h.assertTrue(phaseAt(level, eyePos).equals(Optional.of(DisasterEvent.Phase.WARNING)), "the eye is not warned: " + on(level, eyePos));
            h.assertTrue(on(level, eyePos).getFirst().intensity() == 0, "a warning already has strength");
            h.assertTrue(phaseAt(level, ringPos).equals(Optional.of(DisasterEvent.Phase.WARNING)), "the ring is not warned");
            h.assertTrue(on(level, outside).isEmpty(), "two rings out has it: " + on(level, outside));
            h.assertTrue(nether == null || on(nether, eyePos).isEmpty(), "the nether has it");

            command(server, "disaster next");
            h.assertTrue(phaseAt(level, eyePos).equals(Optional.of(DisasterEvent.Phase.ACTIVE)), "next did not bring it to the eye");
            h.assertTrue(on(level, eyePos).getFirst().intensity() > 0.9f, "no ramp, yet the eye is not at full strength");
            h.assertTrue(phaseAt(level, ringPos).equals(Optional.of(DisasterEvent.Phase.WARNING)), "the ring has it before its spread");
            Disasters.update(server);
            h.assertTrue(RegionQuery.get().at(level, eyePos).miasma() >= miasma + 4.9f, "reaching the eye added no miasma");
            float ringMiasma = RegionQuery.get().at(level, ringPos).miasma();
            Disasters.elapse(server, 2 * MIN);
            Disasters.update(server);
            h.assertTrue(phaseAt(level, ringPos).equals(Optional.of(DisasterEvent.Phase.ACTIVE)), "the ring was not reached a spread later");
            h.assertTrue(RegionQuery.get().at(level, ringPos).miasma() >= ringMiasma + 4.9f, "reaching the ring added no miasma");
            float once = RegionQuery.get().at(level, ringPos).miasma();
            Disasters.elapse(server, MIN);
            Disasters.update(server);
            h.assertTrue(RegionQuery.get().at(level, ringPos).miasma() <= once + 0.01f, "the ring took its miasma twice");

            command(server, "disaster next");
            h.assertTrue(phaseAt(level, eyePos).equals(Optional.of(DisasterEvent.Phase.EASING)), "next did not make the eye clear");
            h.assertTrue(phaseAt(level, ringPos).equals(Optional.of(DisasterEvent.Phase.EASING)), "next did not make the ring clear");
            command(server, "disaster next");
            h.assertTrue(Disasters.current(server) == null, "next from clearing did not end it");
            h.assertTrue(on(level, eyePos).isEmpty(), "the eye still has it");
            h.assertTrue(RegionQuery.get().at(level, eyePos).epoch() == eyeEpoch + 1, "the eye's epoch did not tick over");
            h.assertTrue(RegionQuery.get().at(level, ringPos).epoch() == ringEpoch, "the ring's epoch ticked over");

            List<DisasterEvent.PhaseChanged> heard = heardSince(from);
            List<DisasterEvent.Phase> phases = heard.stream().map(DisasterEvent.PhaseChanged::to).toList();
            h.assertTrue(phases.equals(List.of(DisasterEvent.Phase.WARNING, DisasterEvent.Phase.ACTIVE, DisasterEvent.Phase.EASING,
                    DisasterEvent.Phase.CALM)), "the phases posted were " + phases);
            h.assertTrue(heard.getFirst().from() == DisasterEvent.Phase.CALM, "it did not start from calm");
            h.assertTrue(heard.stream().allMatch(e -> e.disaster().equals(TEST_STORM) && e.index() == storm.index()),
                    "the events do not all carry the storm and its number");

            // Stopped mid-way: the rest of its phases in order, and no refresh.
            int again = heardSoFar();
            start(server, TEST_STORM, eyePos);
            command(server, "disaster next");
            h.assertTrue(command(server, "disaster stop") == 1, "/apoc_raid disaster stop failed");
            List<DisasterEvent.Phase> stopped = heardSince(again).stream().map(DisasterEvent.PhaseChanged::to).toList();
            h.assertTrue(stopped.equals(List.of(DisasterEvent.Phase.WARNING, DisasterEvent.Phase.ACTIVE, DisasterEvent.Phase.EASING,
                    DisasterEvent.Phase.CALM)), "a stop posted " + stopped);
            h.assertTrue(RegionQuery.get().at(level, eyePos).epoch() == eyeEpoch + 1, "a stop refreshed the eye");
        } finally {
            stop(server);
        }
        h.succeed();
    }

    /**
     * Each surge calm rolls once, and what it plans fits the calm: at least 15 minutes in and over 10 minutes before the
     * warning. Due, it gathers over a region within a ring of a player. A surge coming makes it clear at once; with the
     * surge off, the schedule cuts calms of its own.
     */
    @GameTest(template = EMPTY, batch = "disaster_schedule")
    public static void theScheduleKeepsClearOfTheSurge(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MinecraftServer server = level.getServer();
        double wasChance = RaidConfig.DISASTER_CHANCE.get();
        boolean wasSurge = RaidConfig.SURGE_ENABLED.get();
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        try {
            stop(server);
            RaidConfig.DISASTER_CHANCE.set(1.0);
            // A surge and back: a fresh calm, not rolled for yet.
            command(server, "surge start");
            command(server, "surge stop");
            Disasters.runSchedule(server);
            DisasterClock clock = Disasters.schedule(server);
            Surges.Calm calm = Surges.calm(server).orElseThrow();
            h.assertTrue(clock != null && clock.surgeCalmRolled() == calm.number(), "the calm was not rolled for");
            ResourceLocation plannedKind = clock.plannedKind();
            h.assertTrue(NATURAL.contains(plannedKind), "chance 1 planned " + plannedKind);
            DisasterKind planned = Disasters.kind(plannedKind).orElseThrow();
            long at = clock.plannedAt();
            h.assertTrue(at >= calm.start() + 15 * MIN, "planned " + (at - calm.start()) / MIN + " minutes into the calm");
            h.assertTrue(at + planned.longestTicks() <= calm.end() - 10 * MIN, "planned too near the next surge");
            Disasters.runSchedule(server);
            h.assertTrue(clock.plannedAt() == at, "the same calm was rolled for again");

            // The surge off: the schedule's own calm goes on with what is left of this one, already rolled for; on again,
            // the surge's calm is not rolled for a second (or third) time.
            RaidConfig.SURGE_ENABLED.set(false);
            Disasters.runSchedule(server);
            h.assertTrue(clock.onOwn() && clock.ownRolled(), "the surge off, the calm under way was rolled for again");
            h.assertTrue(clock.ownCalmEnd() == calm.end(), "the schedule's own calm does not go on with the surge's");
            h.assertTrue(clock.plannedAt() == at && plannedKind.equals(clock.plannedKind()), "the plan did not carry over");
            RaidConfig.SURGE_ENABLED.set(true);
            Disasters.runSchedule(server);
            h.assertTrue(!clock.onOwn() && clock.plannedAt() == at, "the surge on again, its calm was rolled for again");

            Disasters.planNow(server, Disasters.ASH_STORM);
            Disasters.runSchedule(server);
            Storm storm = Disasters.current(server);
            h.assertTrue(storm != null && storm.kind().equals(Disasters.ASH_STORM), "the plan came due and nothing started");
            // Within a ring of a player out there (other tests may have left theirs on the server too).
            h.assertTrue(level.players().stream().anyMatch(p -> !p.isSpectator() && storm.ring(RegionPos.of(p.blockPosition())) <= 1),
                    "the eye is not within a ring of any player");
            h.assertTrue(clock.plannedKind() == null, "the plan stayed after it came");

            command(server, "disaster next");
            Disasters.elapse(server, MIN); // it has been at the eye a while
            command(server, "surge start");
            Disasters.runSchedule(server);
            long now = Regions.now(server);
            h.assertTrue(storm.stage(now) == Storm.Stage.EASING, "the surge came and the storm is " + storm.stage(now));
            h.assertTrue(clock.plannedKind() == null, "a plan stands while a surge is on");

            command(server, "surge stop");
            RaidConfig.SURGE_ENABLED.set(false);
            Disasters.runSchedule(server);
            h.assertTrue(clock.onOwn() && clock.ownRolled() && clock.ownCalmEnd() > Regions.now(server),
                    "the surge off, the schedule made no calm of its own, or did not roll for it");
        } finally {
            RaidConfig.DISASTER_CHANCE.set(wasChance);
            RaidConfig.SURGE_ENABLED.set(wasSurge);
            stop(server);
            command(server, "surge stop");
            Disasters.runSchedule(server);
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /**
     * An admin's disaster is the calm's: starting one drops what was planned and the calm is not rolled for again;
     * {@code keep_plan} keeps the plan.
     */
    @GameTest(template = EMPTY, batch = "disaster_command")
    public static void anAdminsDisasterIsTheCalms(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MinecraftServer server = level.getServer();
        double wasChance = RaidConfig.DISASTER_CHANCE.get();
        BlockPos at = h.absolutePos(BlockPos.ZERO);
        try {
            stop(server);
            RaidConfig.DISASTER_CHANCE.set(1.0);
            command(server, "surge start");
            command(server, "surge stop");
            Disasters.runSchedule(server);
            DisasterClock clock = Disasters.schedule(server);
            h.assertTrue(clock != null && clock.plannedKind() != null, "chance 1 planned nothing");
            long planned = clock.plannedAt();

            h.assertTrue(command(server, "disaster start " + TEST_STORM + " " + at.getX() + " " + at.getY() + " " + at.getZ() + " keep_plan") == 1,
                    "/apoc_raid disaster start ... keep_plan failed");
            h.assertTrue(clock.plannedKind() != null && clock.plannedAt() == planned, "keep_plan dropped the plan");
            stop(server);

            h.assertTrue(start(server, TEST_STORM, at) == 1, "/apoc_raid disaster start failed");
            h.assertTrue(clock.plannedKind() == null, "an admin's disaster left the calm's plan standing");
            stop(server);
            Disasters.runSchedule(server);
            h.assertTrue(clock.plannedKind() == null, "the calm was rolled for again after an admin's disaster");
        } finally {
            RaidConfig.DISASTER_CHANCE.set(wasChance);
            stop(server);
            command(server, "surge stop");
            Disasters.runSchedule(server);
        }
        h.succeed();
    }

    /**
     * An admin's disaster is fitted to the calm before it starts: in a calm with too little left for it to reach its eye
     * and clear before the next surge, it is refused; with a little more, it starts and clears early, over in time; while
     * a surge is on, it is refused. With the surge off there is none to be clear of: it starts and runs its full time.
     * "start keep_plan" is the literal, not a kind named keep_plan.
     */
    @GameTest(template = EMPTY, batch = "disaster_command_fit")
    public static void anAdminsDisasterFitsTheCalm(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MinecraftServer server = level.getServer();
        double wasCalm = RaidConfig.SURGE_CALM.get();
        double wasJitter = RaidConfig.SURGE_CALM_JITTER.get();
        boolean wasSurge = RaidConfig.SURGE_ENABLED.get();
        int wasSeason = RaidConfig.SURGE_SEASON.get();
        BlockPos at = h.absolutePos(BlockPos.ZERO);
        try {
            stop(server);
            RaidConfig.SURGE_CALM_JITTER.set(0.0);
            // No seasons: every calm is as long as set, whichever surge the tests before have come to.
            RaidConfig.SURGE_SEASON.set(0);

            // 20 minutes of calm: over 10 before the surge leaves 10; the ash storm (3 of warning, 4 to clear) fits, cut short.
            RaidConfig.SURGE_CALM.set(20.0);
            command(server, "surge stop");
            h.assertTrue(start(server, Disasters.ASH_STORM, at) == 1, "an ash storm with 10 minutes to go was refused");
            Storm storm = Disasters.current(server);
            Surges.Calm calm = Surges.calm(server).orElseThrow();
            h.assertTrue(storm != null && storm.reaches(0), "the shortened storm does not reach its eye");
            h.assertTrue(storm.end() <= calm.end() - 10 * MIN, "the storm is not over 10 minutes before the surge");
            Disasters.runSchedule(server);
            h.assertTrue(Disasters.current(server) == storm && storm.reaches(0), "the schedule cut the admin's storm again");
            stop(server);

            // 12 minutes: 2 left, not enough to reach the eye and clear: refused, nothing under way.
            RaidConfig.SURGE_CALM.set(12.0);
            command(server, "surge stop");
            h.assertTrue(start(server, Disasters.ASH_STORM, at) == 0, "an ash storm with 2 minutes to go started");
            h.assertTrue(Disasters.current(server) == null, "a refused storm is under way");

            // The same 2 minutes with the surge off: there is no surge to be clear of.
            Disasters.runSchedule(server);
            RaidConfig.SURGE_ENABLED.set(false);
            h.assertTrue(start(server, Disasters.ASH_STORM, at) == 1, "with the surge off, an ash storm was refused");
            storm = Disasters.current(server);
            long end = storm == null ? 0 : storm.end();
            Disasters.runSchedule(server);
            h.assertTrue(storm != null && Disasters.schedule(server).onOwn() && Disasters.current(server) == storm && storm.end() == end,
                    "with the surge off, the schedule cut the storm short");
            stop(server);
            RaidConfig.SURGE_ENABLED.set(wasSurge);

            // A surge on: refused.
            RaidConfig.SURGE_CALM.set(wasCalm);
            command(server, "surge start");
            h.assertTrue(start(server, Disasters.ASH_STORM, at) == 0, "a storm started while a surge is on");
            command(server, "surge stop");

            // "start keep_plan": the literal, a kind by the weights (an ash storm, a cold wave or acid rain), here.
            h.assertTrue(command(server, "disaster start keep_plan") == 1, "start keep_plan failed");
            h.assertTrue(Disasters.current(server) != null && NATURAL.contains(Disasters.current(server).kind()),
                    "start keep_plan started " + (Disasters.current(server) == null ? null : Disasters.current(server).kind()));
        } finally {
            RaidConfig.SURGE_CALM.set(wasCalm);
            RaidConfig.SURGE_CALM_JITTER.set(wasJitter);
            RaidConfig.SURGE_ENABLED.set(wasSurge);
            RaidConfig.SURGE_SEASON.set(wasSeason);
            stop(server);
            command(server, "surge stop");
        }
        h.succeed();
    }

    /**
     * In an ash storm the director places spots nearer, sees no farther than the ash lets it, so it spawns in plain view
     * beyond that but never within it, and takes a bigger budget; its monsters' follow range shortens and comes back once
     * the storm is gone. Noise carries less, the lights over extraction points reach less far, a flare's wait grows, and
     * RegionQuery reports it. On open ground far from every test (their barrier walls hide everything beyond them), once
     * the chunks there are running.
     */
    @GameTest(template = EMPTY, batch = "disaster_director", timeoutTicks = TestWaits.TIMEOUT)
    public static void theDirectorInAnAshStorm(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MinecraftServer server = level.getServer();
        BlockPos column = RegionPos.of(h.absolutePos(BlockPos.ZERO)).offset(20, 0).center(0);
        level.getChunk(column);
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, column.getX(), column.getZ());
        BlockPos ground = new BlockPos(column.getX(), y, column.getZ());
        List<ChunkPos> forced = forceChunksAround(level, ground, 4);
        TestWaits.waitThen(h, () -> TestWaits.ticking(level, ground, 4), "the open ground's chunks are not running",
                () -> forced.forEach(c -> level.setChunkForced(c.x, c.z, false)), () -> {
            ServerPlayer player = RaidTestPlayers.at(h, 0.5, 1, 0.5);
            player.moveTo(column.getX() + 0.5, y, column.getZ() + 0.5, 0, 0); // facing south, +z
            Zombie zombie = null;
            try {
                stop(server);
                freshCalm(server);
                start(server, Disasters.ASH_STORM, player.blockPosition());
                command(server, "disaster next");
                Disasters.elapse(server, 4 * MIN); // the eye and the ring around it both up to full
                Disasters.update(server);
                float i = Disasters.here(level, player.getX(), player.getZ()).map(Disasters.Here::intensity).orElse(0f);
                h.assertTrue(i > 0, "no ash storm where the player stands");
                List<RegionQuery.ActiveDisaster> on = on(level, player.blockPosition());
                h.assertTrue(on.size() == 1 && on.getFirst().disaster().equals(Disasters.ASH_STORM)
                        && on.getFirst().phase() == DisasterEvent.Phase.ACTIVE, "RegionQuery reports " + on);

                DirectorSettings s = DirectorSettings.DEFAULT;
                Director.Weather w = Director.Weather.at(level, player.position(), s);
                h.assertTrue(near(w.minDistance(), DisasterEffect.lerp(i, 24, 16)), "nearest spot " + w.minDistance());
                h.assertTrue(near(w.maxDistance(), DisasterEffect.lerp(i, 64, 40)), "farthest spot " + w.maxDistance());
                h.assertTrue(near(w.budget(), DisasterEffect.lerp(i, 1, 1.3)), "budget x" + w.budget());
                h.assertTrue(near(w.behind(), DisasterEffect.lerp(i, 0, 0.5)), "from behind " + w.behind());
                h.assertTrue(near(w.noiseLean(), DisasterEffect.lerp(i, 0.6, 0.9)), "towards noise " + w.noiseLean());

                double sight = DisasterEffect.lerp(i, Math.min(128, server.getPlayerList().getViewDistance() * 16.0), 24);
                int inPlainView = 0;
                int found = 0;
                for (int n = 0; n < 200; n++) {
                    Optional<BlockPos> spot = Director.findSpawnPos(level, List.of(player), EntityType.ZOMBIE, s, level.getRandom(), null);
                    if (spot.isEmpty()) continue;
                    found++;
                    Vec3 feet = Vec3.atBottomCenterOf(spot.get());
                    double distance = Math.sqrt(player.distanceToSqr(feet));
                    h.assertTrue(distance >= w.minDistance() - 1e-6 && distance <= w.maxDistance() + 1e-6,
                            "a spot " + distance + " blocks off, outside " + w.minDistance() + "-" + w.maxDistance());
                    // Seen on a clear day: in front, nothing between. The ash lets such spots be used only past its sight.
                    if (Director.seenBy(player, feet, EntityType.ZOMBIE.getHeight())) {
                        double away = feet.add(0, EntityType.ZOMBIE.getHeight() / 2, 0).distanceTo(player.getEyePosition());
                        h.assertTrue(away > sight, "a spot in plain view within the ash's " + sight + " blocks: " + away);
                        inPlainView++;
                    }
                }
                h.assertTrue(found > 100, "only " + found + " of 200 looks found a spot");
                h.assertTrue(inPlainView > 0, "no spot in plain view beyond the ash's sight: the storm hides nothing");

                zombie = EntityType.ZOMBIE.create(level);
                zombie.moveTo(player.getX() + 2, player.getY(), player.getZ(), 0, 0);
                SpawnOrigin.mark(zombie, Director.ORIGIN);
                level.addFreshEntity(zombie);
                double base = zombie.getAttribute(Attributes.FOLLOW_RANGE).getBaseValue();
                Disasters.update(server);
                float atZombie = Disasters.here(level, zombie.getX(), zombie.getZ()).map(Disasters.Here::intensity).orElse(0f);
                double shortened = zombie.getAttributeValue(Attributes.FOLLOW_RANGE);
                h.assertTrue(Math.abs(shortened - base * DisasterEffect.lerp(atZombie, 1, 0.6)) < 0.05 * base,
                        "follow range " + shortened + " of " + base + " in the storm");

                Vec3 noiseAt = player.position().add(5, 0, -5);
                // Within merging distance, so a spot it joins counts before and after alike.
                double heatBefore = NoiseHeat.heatNear(level.dimension(), noiseAt, 8, server.getTickCount());
                NoiseEvent.post(level, noiseAt, 10, ApocRaid.id("gametest/noise"), null);
                double heat = NoiseHeat.heatNear(level.dimension(), noiseAt, 8, server.getTickCount()) - heatBefore;
                float atNoise = Disasters.here(level, noiseAt.x, noiseAt.z).map(Disasters.Here::intensity).orElse(0f);
                h.assertTrue(Math.abs(heat - 10 * DisasterEffect.lerp(atNoise, 1, 0.6)) < 0.05, "a noise of 10 made " + heat + " heat");

                h.assertTrue(near(Disasters.beamRange(level, player.getX(), player.getZ(), false, 160), DisasterEffect.lerp(i, 160, 32)),
                        "the lights over points");
                h.assertTrue(near(Disasters.beamRange(level, player.getX(), player.getZ(), true, 160), DisasterEffect.lerp(i, 160, 64)),
                        "the light over the camp");
                h.assertTrue(near(Disasters.signalFactor(level, player.getX(), player.getZ()), DisasterEffect.lerp(i, 1, 1.6)), "a flare's wait");

                stop(server);
                Disasters.update(server);
                h.assertTrue(on(level, player.blockPosition()).isEmpty(), "RegionQuery still reports it");
                h.assertTrue(zombie.getAttributeValue(Attributes.FOLLOW_RANGE) == base, "the follow range did not come back");
                h.assertTrue(Director.Weather.at(level, player.position(), s).equals(Director.Weather.clear(s)), "the director's weather stayed");
                h.assertTrue(Disasters.beamRange(level, player.getX(), player.getZ(), false, 160) == 160, "the lights stayed short");
            } finally {
                stop(server);
                if (zombie != null) zombie.discard();
                for (ChunkPos c : forced) level.setChunkForced(c.x, c.z, false);
                RaidTestPlayers.leave(player);
            }
        });
    }

    /** What one player is told to see and hear, in order, as {@code what source profile strength}. */
    private static final class Listener implements DisasterSky.Screen {
        private final UUID player;
        private final List<String> heard = new ArrayList<>();
        private float strength;
        private AtmosphereOptions options = AtmosphereOptions.NONE;
        private DisasterWind wind = DisasterWind.STILL;

        Listener(ServerPlayer player) {
            this.player = player.getUUID();
        }

        @Override
        public void set(ServerPlayer p, ResourceLocation source, ResourceLocation profile, float strength, int ticks, AtmosphereOptions options) {
            if (p.getUUID().equals(player)) note("set " + source.getPath() + " " + profile, strength, options);
        }

        @Override
        public void strength(ServerPlayer p, ResourceLocation source, float strength, int ticks, AtmosphereOptions options) {
            if (p.getUUID().equals(player)) note("strength " + source.getPath(), strength, options);
        }

        @Override
        public void clear(ServerPlayer p, ResourceLocation source, int ticks) {
            if (p.getUUID().equals(player)) note("clear " + source.getPath(), 0, AtmosphereOptions.NONE);
        }

        @Override
        public void wind(ServerPlayer p, DisasterWind wind) {
            if (p.getUUID().equals(player)) this.wind = wind;
        }

        private void note(String what, float strength, AtmosphereOptions options) {
            heard.add(what);
            this.strength = strength;
            this.options = options;
        }

        /** What was said since the last time asked. */
        List<String> since() {
            List<String> said = List.copyOf(heard);
            heard.clear();
            return said;
        }
    }

    /**
     * What a player sees of an ash storm: its signs while it gathers, the haze towards the eye unless they stand under it;
     * then the storm, as strong as it is there, with its wind's sound; nothing said while nothing changes; all of it again
     * after another dimension, where the client drops it; taken back from one who dies in it and respawns out of it, as the
     * client keeps it through that; and gone when the storm is.
     */
    @GameTest(template = EMPTY, batch = "disaster_sky")
    public static void whatPlayersSeeOfAnAshStorm(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MinecraftServer server = level.getServer();
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        Listener told = new Listener(player);
        ResourceLocation wind = Disasters.ASH_STORM_WIND.getId();
        try {
            stop(server);
            freshCalm(server);
            DisasterSky.setTestScreen(told);
            DisasterSky.look(server);
            h.assertTrue(told.since().isEmpty(), "a clear sky was told of");

            // Under the eye: the signs half way through the warning, from no side in particular.
            start(server, Disasters.ASH_STORM, player.blockPosition());
            Disasters.elapse(server, 3 * MIN / 2);
            DisasterSky.look(server);
            List<String> said = told.since();
            h.assertTrue(said.equals(List.of("set disaster_warning apoc_raid:ash_storm_warning")), "gathering, the player was told " + said);
            h.assertTrue(Math.abs(told.strength - 0.5f) < 0.02f, "half gathered, its signs show at " + told.strength);
            h.assertTrue(told.options.windDirection().isPresent() && told.options.towardX().isEmpty(),
                    "under the eye, the player was told " + told.options);
            h.assertTrue(told.wind.sound().equals(Optional.of(wind)) && told.wind.volume() > 0 && told.wind.volume() < 0.35f,
                    "gathering, the wind is " + told.wind);
            DisasterSky.look(server);
            h.assertTrue(told.since().isEmpty(), "nothing changed, and the player was told");

            // It arrives: the storm at its strength here, its signs gone where that is all of it.
            command(server, "disaster next");
            Disasters.elapse(server, 4 * MIN);
            float i = Disasters.here(level, player.getX(), player.getZ()).orElseThrow().intensity();
            DisasterSky.look(server);
            said = told.since();
            h.assertTrue(said.contains("set disaster apoc_raid:ash_storm"), "in the storm, the player was told " + said);
            h.assertTrue(i < 1 || said.contains("clear disaster_warning"), "in the storm, its signs still show: " + said);
            h.assertTrue(told.wind.sound().equals(Optional.of(wind)) && near(told.wind.volume(), i), "in the storm, the wind is " + told.wind);

            // The client drops it all with a change of dimension: nothing to take back there, and told again back here,
            // though nothing changed.
            player.setServerLevel(server.getLevel(Level.NETHER));
            try {
                DisasterSky.look(server);
            } finally {
                player.setServerLevel(level);
            }
            said = told.since();
            h.assertTrue(said.isEmpty(), "in another dimension, the player was told " + said);
            DisasterSky.look(server);
            h.assertTrue(told.since().contains("set disaster apoc_raid:ash_storm"), "back from another dimension, the player sees no storm");

            // Dead in it and respawned far out of it, in the same dimension: the client still shows it and plays its wind.
            Vec3 in = player.position();
            ServerPlayer dead = player;
            player = server.getPlayerList().respawn(dead, false, Entity.RemovalReason.KILLED);
            RaidTestPlayers.leave(dead);
            h.assertTrue(player.serverLevel() == level, "the player respawned in " + player.serverLevel().dimension().location());
            player.setPos(in.x + 8 * RegionPos.sizeBlocks(), in.y, in.z);
            DisasterSky.look(server);
            said = told.since();
            h.assertTrue(said.contains("clear disaster") && told.wind.equals(DisasterWind.STILL), "respawned out of the storm, the player was told "
                    + said + ", the wind " + told.wind);
            // Back in it.
            player.setPos(in);
            DisasterSky.look(server);
            h.assertTrue(told.since().contains("set disaster apoc_raid:ash_storm"), "back in the storm, the player sees none");

            stop(server);
            DisasterSky.look(server);
            said = told.since();
            h.assertTrue(said.contains("clear disaster") && told.wind.equals(DisasterWind.STILL), "the storm is gone, and the player was told " + said
                    + ", the wind " + told.wind);

            // Two regions from the eye, a region past its reach: never the storm, only its signs, towards the eye. On a
            // side where the storm's edge is neither so near that it blends in here nor so far that its signs are faint.
            RegionPos here = RegionPos.of(player.blockPosition());
            int size = RegionPos.sizeBlocks();
            for (Direction side : Direction.Plane.HORIZONTAL) {
                RegionPos eye = here.offset(2 * side.getStepX(), 2 * side.getStepZ());
                Vec3 from = player.position().subtract(here.minBlockX(), 0, here.minBlockZ());
                double along = side.getAxis() == Direction.Axis.X ? from.x : from.z;
                double away = side.getAxisDirection() == Direction.AxisDirection.POSITIVE ? size - along : along;
                if (away < Storm.EDGE_BLEND + 2 || away > 0.8 * size) continue;
                start(server, Disasters.ASH_STORM, eye.center(0));
                command(server, "disaster next");
                Disasters.elapse(server, 4 * MIN);
                told.since();
                DisasterSky.look(server);
                said = told.since();
                h.assertTrue(said.equals(List.of("set disaster_warning apoc_raid:ash_storm_warning")), away + " blocks outside it, the player was told " + said);
                h.assertTrue(told.options.towardX().equals(Optional.of(eye.center(0).getX() + 0.5)), "outside it, the haze lies towards " + told.options);
                break;
            }
        } finally {
            stop(server);
            DisasterSky.setTestScreen(null);
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** Out under the open sky in an ash storm a player tires faster; not with a mask on, nor under a roof. */
    @GameTest(template = EMPTY, batch = "disaster_exposure", skyAccess = true)
    public static void theOpenSkyCostsInAnAshStorm(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MinecraftServer server = level.getServer();
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        player.setGameMode(GameType.SURVIVAL);
        try {
            stop(server);
            freshCalm(server);
            start(server, Disasters.ASH_STORM, player.blockPosition());
            command(server, "disaster next");
            Disasters.elapse(server, 4 * MIN);
            float before = player.getFoodData().getExhaustionLevel();
            Disasters.update(server);
            float outside = player.getFoodData().getExhaustionLevel();
            h.assertTrue(outside > before, "out in the open, no exhaustion: " + before + " -> " + outside);

            player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.TURTLE_HELMET));
            Disasters.update(server);
            h.assertTrue(player.getFoodData().getExhaustionLevel() == outside, "a mask (#apoc_raid:ash_masks) did not spare the player");

            player.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
            h.setBlock(1, 4, 1, Blocks.STONE);
            Disasters.update(server);
            h.assertTrue(player.getFoodData().getExhaustionLevel() == outside, "under a roof, the open sky still cost");
        } finally {
            stop(server);
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /**
     * A cold wave makes it colder, for body temperature: a term named for it, by the strength there, less under a roof.
     * With nobody keeping a body temperature (no apoc-medical, as on this server) it freezes as vanilla's cold does, out in
     * the open only: a point every twenty seconds for each piece of warm clothing missing; none in all four.
     */
    @GameTest(template = EMPTY, batch = "disaster_cold", skyAccess = true)
    public static void aColdWave(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MinecraftServer server = level.getServer();
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        player.setGameMode(GameType.SURVIVAL);
        // A joining player cannot be hurt for three seconds.
        ObfuscationReflectionHelper.setPrivateValue(ServerPlayer.class, player, 0, "spawnInvulnerableTime");
        try {
            stop(server);
            freshCalm(server);
            start(server, Disasters.COLD_WAVE, player.blockPosition());
            command(server, "disaster next");
            Disasters.elapse(server, 4 * MIN);
            float strength = on(level, player.blockPosition()).getFirst().intensity();
            h.assertTrue(strength > 0, "no cold wave here");
            ClimateEvent open = NeoForge.EVENT_BUS.post(new ClimateEvent(player, player.blockPosition()));
            h.assertTrue(open.terms().equals(List.of(new ClimateEvent.Term(Disasters.COLD_WAVE, -25 * strength))), "felt " + open.terms());

            player.setHealth(20);
            for (int i = 0; i < 4; i++) aSecond(server, player);
            h.assertTrue(player.getHealth() == 20, "hurt within five seconds, with all four pieces missing: " + player.getHealth());
            aSecond(server, player);
            h.assertTrue(player.getHealth() == 19, "not hurt in five seconds, with all four pieces missing: " + player.getHealth());

            h.setBlock(1, 4, 1, Blocks.STONE);
            ClimateEvent roofed = NeoForge.EVENT_BUS.post(new ClimateEvent(player, player.blockPosition()));
            float under = -25 * strength * 0.4f;
            h.assertTrue(roofed.terms().size() == 1 && Math.abs(roofed.terms().getFirst().celsius() - under) < 1e-4, "felt under a roof " + roofed.terms());
            player.setHealth(20);
            for (int i = 0; i < 20; i++) aSecond(server, player);
            h.assertTrue(player.getHealth() == 20, "frozen under a roof at " + under + ": " + player.getHealth());
            h.setBlock(1, 4, 1, Blocks.AIR);

            player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
            player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.LEATHER_CHESTPLATE));
            player.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.LEATHER_LEGGINGS));
            player.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.LEATHER_BOOTS));
            player.setHealth(20);
            for (int i = 0; i < 20; i++) aSecond(server, player);
            h.assertTrue(player.getHealth() == 20, "hurt in all four pieces of warm clothing: " + player.getHealth());
        } finally {
            stop(server);
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /**
     * Acid rain, out under the open sky: what is worn and held wears every ten seconds at full strength (by the strength
     * there), bare skin burns every thirty with nothing on the head or the chest, and it is as cold as being wet. Under a
     * roof, none of it.
     */
    @GameTest(template = EMPTY, batch = "disaster_acid", skyAccess = true)
    public static void acidRain(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MinecraftServer server = level.getServer();
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        player.setGameMode(GameType.SURVIVAL);
        ObfuscationReflectionHelper.setPrivateValue(ServerPlayer.class, player, 0, "spawnInvulnerableTime");
        try {
            stop(server);
            freshCalm(server);
            start(server, Disasters.ACID_RAIN, player.blockPosition());
            command(server, "disaster next");
            Disasters.elapse(server, 4 * MIN);
            float strength = on(level, player.blockPosition()).getFirst().intensity();
            h.assertTrue(strength > 0, "no acid rain here");
            ClimateEvent open = NeoForge.EVENT_BUS.post(new ClimateEvent(player, player.blockPosition()));
            h.assertTrue(open.terms().equals(List.of(new ClimateEvent.Term(Disasters.ACID_RAIN, -6 * strength))), "felt " + open.terms());

            ItemStack sword = new ItemStack(Items.IRON_SWORD), tunic = new ItemStack(Items.LEATHER_CHESTPLATE);
            player.setItemSlot(EquipmentSlot.MAINHAND, sword);
            player.setItemSlot(EquipmentSlot.CHEST, tunic);
            player.setHealth(20);
            for (int i = 0; i < 30; i++) aSecond(server, player);
            int wears = (int) Math.floor(30 * strength / 10 + 1e-3), burns = (int) Math.floor(30 * strength / 30 + 1e-3);
            h.assertTrue(sword.getDamageValue() == wears && tunic.getDamageValue() == wears,
                    "worn " + sword.getDamageValue() + " and " + tunic.getDamageValue() + " in 30 s, expected " + wears);
            h.assertTrue(player.getHealth() == 20 - burns, "burnt to " + player.getHealth() + " bareheaded, expected " + (20 - burns));

            player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
            player.setHealth(20);
            for (int i = 0; i < 60; i++) aSecond(server, player);
            h.assertTrue(player.getHealth() == 20, "burnt with the head and chest covered: " + player.getHealth());

            h.setBlock(1, 4, 1, Blocks.STONE);
            int was = sword.getDamageValue();
            for (int i = 0; i < 30; i++) aSecond(server, player);
            h.assertTrue(sword.getDamageValue() == was, "worn under a roof: " + was + " -> " + sword.getDamageValue());
            ClimateEvent roofed = NeoForge.EVENT_BUS.post(new ClimateEvent(player, player.blockPosition()));
            h.assertTrue(roofed.terms().isEmpty(), "wet under a roof " + roofed.terms());
            h.setBlock(1, 4, 1, Blocks.AIR);

            // A moment under the roof only stops the count: nine seconds out, one in, one out is ten out (at full strength).
            if (strength >= 1) {
                was = sword.getDamageValue();
                for (int i = 0; i < 9; i++) aSecond(server, player);
                h.setBlock(1, 4, 1, Blocks.STONE);
                aSecond(server, player);
                h.setBlock(1, 4, 1, Blocks.AIR);
                h.assertTrue(sword.getDamageValue() == was, "worn within nine seconds out: " + was + " -> " + sword.getDamageValue());
                aSecond(server, player);
                h.assertTrue(sword.getDamageValue() == was + 1, "a moment under the roof started the count over: " + sword.getDamageValue());
            }
            JsonObject tooOften = JsonParser.parseString("{\"type\": \"apoc_raid:corrosion\", \"every\": 0.5}").getAsJsonObject();
            h.assertTrue(DisasterEffect.CODEC.parse(JsonOps.INSTANCE, tooOften).isError(), "corrosion every half second was let through");
        } finally {
            stop(server);
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /**
     * Without body temperature the cold freezes out in the open only: under a roof, however cold it still is there, nothing.
     * The GameTest data's {@code gametest/test_cold}: -30 degrees, half of it indoors, at full strength everywhere.
     */
    @GameTest(template = EMPTY, batch = "disaster_cold_roof", skyAccess = true)
    public static void underARoofTheColdDoesNotFreeze(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MinecraftServer server = level.getServer();
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        player.setGameMode(GameType.SURVIVAL);
        ObfuscationReflectionHelper.setPrivateValue(ServerPlayer.class, player, 0, "spawnInvulnerableTime");
        try {
            stop(server);
            freshCalm(server);
            start(server, TEST_COLD, player.blockPosition());
            command(server, "disaster next");
            Disasters.elapse(server, 4 * MIN);
            h.setBlock(1, 4, 1, Blocks.STONE);
            ClimateEvent roofed = NeoForge.EVENT_BUS.post(new ClimateEvent(player, player.blockPosition()));
            h.assertTrue(roofed.terms().equals(List.of(new ClimateEvent.Term(TEST_COLD, -15))), "felt under a roof " + roofed.terms());
            player.setHealth(20);
            for (int i = 0; i < 20; i++) aSecond(server, player);
            h.assertTrue(player.getHealth() == 20, "frozen under a roof at -15: " + player.getHealth());
            h.setBlock(1, 4, 1, Blocks.AIR);
            for (int i = 0; i < 5; i++) aSecond(server, player);
            h.assertTrue(player.getHealth() == 19, "not frozen out in the open: " + player.getHealth());
        } finally {
            h.setBlock(1, 4, 1, Blocks.AIR);
            stop(server);
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** A second of the disaster, as far as players go; past the half-second a hit leaves them safe from the next. */
    private static void aSecond(MinecraftServer server, ServerPlayer player) {
        player.invulnerableTime = 0;
        Disasters.update(server);
    }

    /**
     * A container opened in an ash storm at half strength or more holds ash crystals; out of it none. A director monster a
     * player kills in a disaster drops what the disaster says (the test storm: every time).
     */
    @GameTest(template = EMPTY, batch = "disaster_loot")
    public static void ashStormLoot(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MinecraftServer server = level.getServer();
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        BlockPos box = h.absolutePos(new BlockPos(3, 1, 3));
        try {
            stop(server);
            freshCalm(server);
            start(server, Disasters.ASH_STORM, player.blockPosition());
            command(server, "disaster next");
            Disasters.elapse(server, 4 * MIN);
            float i = Disasters.here(level, box.getX() + 0.5, box.getZ() + 0.5).map(Disasters.Here::intensity).orElse(0f);
            h.assertTrue(i >= 0.5f, "the storm is only " + i + " strong at the container");
            var junk = ContainerTypes.get(ContainerTypes.DEFAULT).orElseThrow();
            // Not depleted: depletion would leave stacks out at random.
            RegionQuery.Info r = RegionQuery.get().at(level, box);
            RegionQuery.Info fresh = new RegionQuery.Info(r.miasma(), 0, r.tier(), r.regionType(), r.surge(), r.safeZone(), r.epoch());
            List<ItemStack> stormy = LootContainerBlockEntity.roll(level, box, junk, 3, fresh, null);
            h.assertTrue(stormy.stream().anyMatch(s -> s.is(Disasters.ASH_CRYSTAL.get())), "no ash crystal in the storm: " + stormy);
            stop(server);
            List<ItemStack> clear = LootContainerBlockEntity.roll(level, box, junk, 3, fresh, null);
            h.assertFalse(clear.stream().anyMatch(s -> s.is(Disasters.ASH_CRYSTAL.get())), "an ash crystal out of the storm: " + clear);

            start(server, TEST_STORM, player.blockPosition());
            command(server, "disaster next");
            Zombie zombie = EntityType.ZOMBIE.create(level);
            zombie.moveTo(player.getX() + 2, player.getY(), player.getZ(), 0, 0);
            SpawnOrigin.mark(zombie, Director.ORIGIN);
            level.addFreshEntity(zombie);
            zombie.hurt(level.damageSources().playerAttack(player), 1000);
            h.assertTrue(zombie.isDeadOrDying(), "the zombie did not die");
            List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(zombie.blockPosition()).inflate(3),
                    e -> e.getItem().is(Disasters.ASH_CRYSTAL.get()));
            h.assertTrue(!drops.isEmpty(), "the killed director monster dropped no ash crystal");
            drops.forEach(ItemEntity::discard);
        } finally {
            stop(server);
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    private static boolean near(double a, double b) {
        return Math.abs(a - b) < 1e-3;
    }

    /** Force-loads the chunks within {@code radius} chunks of {@code at}; returns those this call forced. */
    private static List<ChunkPos> forceChunksAround(ServerLevel level, BlockPos at, int radius) {
        ChunkPos centre = new ChunkPos(at);
        List<ChunkPos> forced = new ArrayList<>();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                if (level.setChunkForced(centre.x + dx, centre.z + dz, true)) forced.add(new ChunkPos(centre.x + dx, centre.z + dz));
            }
        }
        return forced;
    }
}

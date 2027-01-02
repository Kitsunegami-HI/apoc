package dev.apoc.instance.gametest;

import dev.apoc.instance.ApocInstance;
import dev.apoc.instance.Instance;
import dev.apoc.instance.Instances;
import dev.apoc.instance.Visits;
import dev.apoc.instance.line.GreyStop;
import dev.apoc.instance.line.Stage;
import dev.apoc.instance.line.Station;
import dev.apoc.instance.line.Stops;
import dev.apoc.instance.line.TramStops;
import dev.apoc.instance.world.Setting;
import dev.apoc.instance.world.Shallows;
import dev.apoc.lib.service.BuildingQuery;
import dev.apoc.lib.service.Trams;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.event.entity.living.MobSpawnEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The last tram's line: the stop's night, a stage of the dream, on to the next, and home. The trams are stand-ins. */
@GameTestHolder(ApocInstance.MODID)
@PrefixGameTestTemplate(false)
public final class LineGameTests {
    private static final ResourceLocation GREY = ApocInstance.id("grey");

    private LineGameTests() {}

    private static StandInTrams.One with(ServerPlayer player) {
        return StandInTrams.ALL.stream().filter(one -> one.riders.contains(player)).findFirst().orElse(null);
    }

    private static boolean lit(ServerLevel level, BlockPos stop) {
        List<BlockPos> lamps = StreamSupport.stream(BlockPos.betweenClosed(stop.offset(-20, 0, -20), stop.offset(20, 8, 20)).spliterator(), false).map(BlockPos::immutable)
                .filter(pos -> level.getBlockState(pos).is(TramStops.LAMPS)).toList();
        if (lamps.size() != 5) throw new IllegalStateException(lamps.size() + " lamps");
        long on = lamps.stream().filter(pos -> level.getBlockState(pos).getValue(BlockStateProperties.LIT)).count();
        if (on != 0 && on != lamps.size()) throw new net.minecraft.gametest.framework.GameTestAssertException(on + " of its lamps are on");
        return on > 0;
    }

    /** Each drawn stop, as it is and mirrored, has one thing that knows the hour, with all of its track in the drawing, on a track that goes from one end to the other; the platform of the mirrored one is on the tram's left. */
    @GameTest(template = "gametest/ground")
    public static void everyDrawnStopKnowsTheHour(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        for (String name : Stops.NAMES) for (int n = 0; n < 2; n++) {
            String which = "stop/" + name + "/" + n;
            StructureTemplate drawn = level.getStructureManager().get(ApocInstance.id(which)).orElse(null);
            h.assertTrue(drawn != null, "there is no " + which);
            List<StructureTemplate.StructureBlockInfo> clocks = drawn.filterBlocks(BlockPos.ZERO, new StructurePlaceSettings(), TramStops.BLOCK.get());
            h.assertTrue(clocks.size() == 1, clocks.size() + " know the hour in " + which);
            StructureTemplate.StructureBlockInfo its = clocks.getFirst();
            TramStops.Clock clock = new TramStops.Clock(its.pos(), its.state());
            clock.loadWithComponents(its.nbt(), level.registryAccess());
            Trams.Track track = clock.track();
            h.assertTrue(track.doors() == (n == 0 ? Trams.Side.RIGHT : Trams.Side.LEFT) && track.way() == (n == 0 ? Direction.EAST : Direction.WEST), which + " has its tram go " + track.way() + ", its doors on the " + track.doors());
            int from = track.stop().relative(track.way(), -track.before()).getX(), to = track.stop().relative(track.way(), track.after()).getX();
            h.assertTrue(track.before() >= 40 && track.after() >= 40 && Math.min(from, to) >= 0 && Math.max(from, to) < drawn.getSize().getX(), which + " has track from " + from + " to " + to + " of " + drawn.getSize());
        }
        h.succeed();
    }

    /** What a spawner asks before it puts one there. */
    private static boolean mayCome(ServerLevel level, BlockPos at) {
        Mob mob = new Zombie(EntityType.ZOMBIE, level);
        mob.moveTo(at.getX(), at.getY(), at.getZ());
        MobSpawnEvent.PositionCheck check = new MobSpawnEvent.PositionCheck(mob, level, MobSpawnType.NATURAL, null);
        NeoForge.EVENT_BUS.post(check);
        return check.getResult() != MobSpawnEvent.PositionCheck.Result.FAIL;
    }

    /** Whoever comes back to find the station gone is where they got on, not aboard the ark. */
    @GameTest(template = "gametest/ground", batch = "apoc_instance.alone_line_gone", timeoutTicks = 4000)
    public static void fromAStationThatIsGone(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos platform = h.absolutePos(new BlockPos(4, 2, 4));
        Instance[] station = {InstanceGameTests.open(h, ApocInstance.id("line_dream_grey"))};
        ServerPlayer player = TestPlayers.join(level.getServer());
        h.startSequence().thenWaitUntil(InstanceGameTests.open(h, station))
                .thenExecute(() -> {
                    h.assertTrue(Visits.enter(player, station[0], "gate"), "they do not get in");
                    player.setData(Visits.GOT_ON, net.minecraft.core.GlobalPos.of(level.dimension(), platform));
                    InstanceGameTests.instances(h).close(station[0]);
                })
                .thenWaitUntil(InstanceGameTests.eachTick(() -> h.assertTrue(player.level() == level, "they are still there")))
                .thenExecute(() -> h.assertTrue(player.blockPosition().equals(platform) && !player.hasData(Visits.GOT_ON), "they are at " + player.blockPosition()))
                .thenWaitUntil(InstanceGameTests.gone(h, station))
                .thenExecute(() -> TestPlayers.leave(player)).thenSucceed();
    }

    private record Heard(long at, ServerLevel level, Vec3 from, String what) {}

    /** With somebody in either tram at once, and at the stop before: what the loudspeaker says it says to the end, and both trams wait for theirs. */
    @GameTest(template = "gametest/ground", batch = "apoc_instance.alone_line_voice", timeoutTicks = 16000)
    public static void itSaysOneThingAfterTheOther(GameTestHelper h) {
        if (!StandInTrams.here) {
            h.succeed();
            return;
        }
        int was = Stage.hurry;
        Stage.hurry = 10;
        StandInTrams.ALL.clear();
        List<Heard> heard = new ArrayList<>();
        Consumer<PlayLevelSoundEvent.AtPosition> ears = e -> {
            if (e.getLevel() instanceof ServerLevel in && e.getSound() != null && e.getSound().value().getLocation().getPath().startsWith("line.")) heard.add(new Heard(in.getGameTime(), in, e.getPosition(), e.getSound().value().getLocation().getPath()));
        };
        NeoForge.EVENT_BUS.addListener(PlayLevelSoundEvent.AtPosition.class, ears);
        ServerLevel level = h.getLevel();
        // Well over the stop of the other test, whose lamps are counted.
        BlockPos stop = GreyStop.build(level, h.absolutePos(new BlockPos(4, 60, 4)), Direction.EAST);
        ServerPlayer one = TestPlayers.join(level.getServer()), other = TestPlayers.join(level.getServer());
        Station.All.next(GREY);
        for (ServerPlayer player : List.of(one, other)) player.teleportTo(stop.getX() + 0.5, stop.getY() + 2, stop.getZ() + 4.5);
        TramStops.Clock clock = TramStops.nearest(level, stop, 16).orElseThrow();
        Instance[] station = new Instance[1];
        clock.begin();
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(clock.tram().isPresent(), "no tram comes"))
                .thenExecute(() -> StandInTrams.ALL.getFirst().riders.addAll(List.of(one, other)))
                .thenWaitUntil(InstanceGameTests.eachTick(() -> h.assertTrue(Setting.of(one.level()).isPresent() && Setting.of(other.level()).isPresent(), "they are still at the stop")))
                .thenExecute(() -> {
                    station[0] = Instances.around(one).orElseThrow();
                    with(one).riders.clear();
                })
                .thenWaitUntil(() -> h.assertTrue(station[0].stage().on().isPresent() && station[0].stage().back().isPresent(), "the two trams do not come"))
                .thenExecute(() -> {
                    ((StandInTrams.One) station[0].stage().on().get()).riders.add(one);
                    ((StandInTrams.One) station[0].stage().back().get()).riders.add(other);
                })
                .thenWaitUntil(InstanceGameTests.eachTick(() -> h.assertTrue(other.level() == level && Instances.around(one).filter(i -> i != station[0]).isPresent(), "one of them gets nowhere")))
                .thenExecute(() -> {
                    with(one).riders.clear();
                    with(other).riders.clear();
                    NeoForge.EVENT_BUS.unregister(ears);
                    Stage.hurry = was;
                    for (int i = 0; i < heard.size(); i++) for (int k = i + 1; k < heard.size(); k++) {
                        Heard first = heard.get(i), then = heard.get(k);
                        int lasts = (first.what.endsWith("coming") ? 481 : 313) / 10;
                        h.assertTrue(first.level != then.level || !first.from.closerThan(then.from, 200) || then.at - first.at >= lasts, then + " cuts into " + first);
                    }
                    List<String> there = heard.stream().filter(e -> e.level != level && station[0].holds(e.level, BlockPos.containing(e.from))).map(Heard::what).toList();
                    h.assertTrue(there.equals(List.of("line.coming", "line.coming", "line.leaving", "line.leaving")), "at the station they heard " + there);
                    h.assertTrue(heard.stream().filter(e -> e.level == level).map(Heard::what).toList().equals(List.of("line.coming", "line.leaving")), "at the stop they heard " + heard);
                    TestPlayers.leave(one);
                    TestPlayers.leave(other);
                })
                .thenWaitUntil(InstanceGameTests.eachTick(() -> h.assertTrue(InstanceGameTests.instances(h).all().stream().noneMatch(i -> i.stage() != null), "the stations still stand")))
                .thenWaitUntil(() -> h.assertTrue(!lit(level, stop) && mayCome(level, stop.above(2)), "its night is not over"))
                .thenSucceed();
    }

    /** From the stop into the dream, through two stages and home again to where they got on. */
    @GameTest(template = "gametest/ground", batch = "apoc_instance.alone_line", timeoutTicks = 16000)
    public static void thereAndBackAgain(GameTestHelper h) {
        if (!StandInTrams.here) {
            h.succeed();
            return;
        }
        int was = Stage.hurry;
        Stage.hurry = 20;
        StandInTrams.ALL.clear();
        ServerLevel level = h.getLevel();
        BlockPos ground = h.absolutePos(new BlockPos(4, 30, 4)), stop = GreyStop.build(level, ground, Direction.EAST);
        ServerPlayer player = TestPlayers.join(level.getServer());
        player.teleportTo(stop.getX() + 0.5, stop.getY() + 2, stop.getZ() + 4.5);
        TramStops.Clock clock = TramStops.nearest(level, stop, 16).orElseThrow();
        Instance[] stage = new Instance[2];
        h.assertTrue(clock.getBlockPos().equals(stop) && !lit(level, stop) && mayCome(level, stop.above(2)), "its night has begun");
        h.assertTrue(clock.begin() && !clock.begin(), "it does not begin, or twice");
        Station.All.next(GREY);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(lit(level, stop), "its lamps are off"))
                .thenExecute(() -> h.assertTrue(!mayCome(level, stop.offset(30, 1, 30)) && mayCome(level, stop.offset(90, 1, 0)), "it is not quiet about it, or too far about"))
                .thenWaitUntil(() -> h.assertTrue(clock.tram().isPresent(), "no tram comes"))
                .thenExecute(() -> {
                    Trams.Track track = clock.tram().get().track();
                    h.assertTrue(track.stop().equals(stop.above()) && track.way() == Direction.EAST && track.doors() == Trams.Side.RIGHT, "it comes on " + track);
                    StandInTrams.ALL.getFirst().riders.add(player);
                })
                .thenWaitUntil(InstanceGameTests.eachTick(() -> h.assertTrue(Setting.of(player.level()).filter(Setting.DREAM::equals).isPresent(), "they are still at the stop")))
                .thenExecute(() -> {
                    stage[0] = Instances.around(player).orElse(null);
                    h.assertTrue(stage[0] != null && stage[0].stage() != null && stage[0].stage().number() == 1, "they are in " + stage[0]);
                    ServerLevel dream = player.serverLevel();
                    h.assertTrue(dream.getBlockState(player.blockPosition().below(2)).is(Blocks.GRAVEL), "under them is " + dream.getBlockState(player.blockPosition().below(2)));
                    h.assertTrue(dream.getBlockState(new BlockPos(stage[0].corner().getMinBlockX() - 5, 64, 30)).is(Shallows.BLOCK.get()), "its water ends with the station");
                    with(player).riders.clear();
                })
                .thenWaitUntil(() -> h.assertTrue(stage[0].stage().on().isPresent() && stage[0].stage().back().isPresent(), "the two trams do not come"))
                .thenExecute(() -> {
                    Trams.Tram on = stage[0].stage().on().get(), back = stage[0].stage().back().get();
                    h.assertTrue(on.track().way() == Direction.EAST && back.track().way() == Direction.WEST, "they go " + on.track().way() + " and " + back.track().way());
                    // A restart in the middle of it forgets nothing.
                    Stage again = Stage.load(stage[0].stage().save());
                    h.assertTrue(again != null && again.number() == 1 && again.step() == stage[0].stage().step(), "what is kept of it is not it");
                    Station.All.next(GREY);
                    ((StandInTrams.One) on).riders.add(player);
                })
                .thenWaitUntil(InstanceGameTests.eachTick(() -> h.assertTrue(Instances.around(player).filter(i -> i != stage[0]).isPresent(), "they do not get on")))
                .thenExecute(() -> {
                    stage[1] = Instances.around(player).get();
                    h.assertTrue(stage[1].stage().number() == 2 && stage[1].tier() == 2, "the next is the " + stage[1].stage().number() + "th, of tier " + stage[1].tier());
                    h.assertTrue(BuildingQuery.get().tierAt(player.serverLevel(), player.blockPosition()).orElse(0) == 2, "what is found there goes by another");
                    with(player).riders.clear();
                })
                .thenWaitUntil(() -> h.assertTrue(stage[1].stage().back().isPresent(), "no tram comes to take them home"))
                .thenExecute(() -> ((StandInTrams.One) stage[1].stage().back().get()).riders.add(player))
                .thenWaitUntil(InstanceGameTests.eachTick(() -> h.assertTrue(player.level() == level, "they are not home")))
                .thenExecute(() -> {
                    h.assertTrue(player.blockPosition().distManhattan(stop.above(2)) <= 1 && player.getData(Visits.IN) == 0, "they are at " + player.blockPosition());
                    with(player).riders.clear();
                })
                .thenWaitUntil(InstanceGameTests.eachTick(() -> h.assertTrue(InstanceGameTests.instances(h).all().stream().noneMatch(i -> i == stage[0] || i == stage[1]), "the stations still stand")))
                .thenWaitUntil(() -> h.assertTrue(!lit(level, stop) && mayCome(level, stop.above(2)), "its night is not over"))
                .thenExecute(() -> {
                    Stage.hurry = was;
                    TestPlayers.leave(player);
                }).thenSucceed();
    }

    /** How far along what is to be done at {@code station} is, as they are told: the key of it, and its numbers. */
    private static String told(Instance station) {
        return station.stage().hint().map(hint -> hint.getContents() instanceof TranslatableContents it ? it.getKey().substring("apoc_instance.line.hint.".length()) + Arrays.toString(it.getArgs()) : hint.getString()).orElse("nothing");
    }

    /** From a stop of its own, {@code up} blocks over the test's ground, to {@code station}, with a tram that is a stand-in; then {@code there}. */
    private static void ride(GameTestHelper h, String station, int up, BiConsumer<GameTestSequence, Instance[]> there) {
        if (!StandInTrams.here) {
            h.succeed();
            return;
        }
        int was = Stage.hurry;
        Stage.hurry = 20;
        StandInTrams.ALL.clear();
        ServerLevel level = h.getLevel();
        BlockPos stop = GreyStop.build(level, h.absolutePos(new BlockPos(4, up, 4)), Direction.EAST);
        ServerPlayer player = TestPlayers.join(level.getServer());
        player.teleportTo(stop.getX() + 0.5, stop.getY() + 2, stop.getZ() + 4.5);
        Station.All.next(ApocInstance.id(station));
        TramStops.Clock clock = TramStops.nearest(level, stop, 16).orElseThrow();
        clock.begin();
        Instance[] at = new Instance[1];
        GameTestSequence goes = h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(clock.tram().isPresent(), "no tram comes"))
                .thenExecute(() -> StandInTrams.ALL.getFirst().riders.add(player))
                .thenWaitUntil(InstanceGameTests.eachTick(() -> h.assertTrue(Instances.around(player).isPresent(), "they do not get there")))
                .thenExecute(() -> {
                    at[0] = Instances.around(player).orElseThrow();
                    hold(at[0], true);
                });
        there.accept(goes, at);
        goes.thenExecute(() -> {
                    h.assertTrue(at[0].level().orElseThrow().getBlockState(at[0].place("lost").orElseThrow()).is(Blocks.CHEST), "nothing is left behind on the platform");
                    hold(at[0], false);
                    ((StandInTrams.One) at[0].stage().back().get()).riders.add(player);
                })
                .thenWaitUntil(InstanceGameTests.eachTick(() -> h.assertTrue(player.level() == level, "they are not home")))
                .thenExecute(() -> with(player).riders.clear())
                .thenWaitUntil(InstanceGameTests.eachTick(() -> h.assertTrue(InstanceGameTests.instances(h).all().stream().noneMatch(i -> i == at[0]), "the station still stands")))
                .thenWaitUntil(() -> h.assertTrue(!lit(level, stop) && mayCome(level, stop.above(2)), "its night is not over"))
                .thenExecute(() -> {
                    Stage.hurry = was;
                    TestPlayers.leave(player);
                }).thenSucceed();
    }

    /** All of it is there, and runs: a player who is none sees no further than a few chunks. */
    private static void hold(Instance station, boolean on) {
        ServerLevel level = station.level().orElseThrow();
        station.chunks().forEach(pos -> level.setChunkForced(pos.x, pos.z, on));
    }

    /** The server of the tests does not wait for the clock: many ticks go by while their chunk is got ready, and till then nobody finds them. */
    private static void there(GameTestHelper h, List<Mob> foes) {
        h.assertTrue(foes.stream().allMatch(foe -> ((ServerLevel) foe.level()).getEntity(foe.getUUID()) == foe), "they are not there yet");
    }

    private static void getOut() {
        Stage.hurry = 20;
        StandInTrams.ALL.forEach(tram -> tram.riders.clear());
    }

    private static void noTrams(GameTestHelper h, Instance station) {
        h.assertTrue(station.stage().on().isEmpty() && station.stage().back().isEmpty(), "the trams come before it is done: " + told(station));
    }

    private static void trams(GameTestHelper h, Instance station) {
        h.assertTrue(station.stage().on().isPresent() && station.stage().back().isPresent(), "the trams do not come: " + told(station));
    }

    /** Where everybody has to be dealt with the trams come once the last is, and not before; they are told how many there are. */
    @GameTest(template = "gametest/ground", batch = "apoc_instance.alone_line_clear", timeoutTicks = 8000)
    public static void noTramTillNobodyIsLeft(GameTestHelper h) {
        List<Mob> foes = new ArrayList<>();
        ride(h, "gametest/clear", 90, (goes, at) -> goes
                .thenExecute(() -> {
                    for (int i = 0; i < 6; i++) {
                        Zombie one = EntityType.HUSK.create(at[0].level().orElseThrow());
                        one.setNoAi(true);
                        one.setPersistenceRequired();
                        one.moveTo(at[0].place("gate").orElseThrow().offset(3 * i - 8, 0, 9).getBottomCenter());
                        at[0].level().orElseThrow().addFreshEntity(one);
                        foes.add(one);
                    }
                    Stage.hurry = 1;
                })
                .thenWaitUntil(() -> there(h, foes))
                .thenExecute(LineGameTests::getOut)
                .thenWaitUntil(() -> h.assertTrue(told(at[0]).equals("clear[6]"), "they are told " + told(at[0])))
                .thenExecute(() -> foes.subList(0, 2).forEach(Mob::kill))
                .thenWaitUntil(() -> h.assertTrue(told(at[0]).equals("clear[4]"), "they are told " + told(at[0])))
                // Longer than it waits for a few that are stuck: four are more than that.
                .thenExecuteFor(120, () -> noTrams(h, at[0]))
                .thenExecute(() -> foes.subList(2, 6).forEach(Mob::kill))
                .thenWaitUntil(() -> trams(h, at[0])));
    }

    /** With a few left that nobody finds the tram comes all the same, after a while. */
    @GameTest(template = "gametest/ground", batch = "apoc_instance.alone_line_stuck", timeoutTicks = 8000)
    public static void itDoesNotWaitForEverForTheLast(GameTestHelper h) {
        Mob[] last = new Mob[1];
        long[] since = new long[1];
        ride(h, "gametest/clear", 120, (goes, at) -> goes
                .thenExecute(() -> {
                    last[0] = EntityType.HUSK.create(at[0].level().orElseThrow());
                    last[0].setNoAi(true);
                    last[0].setPersistenceRequired();
                    last[0].moveTo(at[0].place("gate").orElseThrow().offset(0, 0, 9).getBottomCenter());
                    at[0].level().orElseThrow().addFreshEntity(last[0]);
                    Stage.hurry = 1;
                })
                .thenWaitUntil(() -> there(h, List.of(last)))
                .thenExecute(LineGameTests::getOut)
                .thenWaitUntil(() -> h.assertTrue(told(at[0]).equals("clear[1]"), "they are told " + told(at[0])))
                .thenExecute(() -> since[0] = h.getLevel().getGameTime())
                .thenWaitUntil(() -> trams(h, at[0]))
                .thenExecute(() -> h.assertTrue(last[0].isAlive() && h.getLevel().getGameTime() - since[0] >= 80, "it waited for " + (h.getLevel().getGameTime() - since[0]) + " ticks, and the last is alive: " + last[0].isAlive())));
    }

    /** With the power off each box that is put on lights the lamps that are nearest to it, however high they are, and no others; with the last the trams come. What is on is kept. */
    @GameTest(template = "gametest/ground", batch = "apoc_instance.alone_line_relight", timeoutTicks = 8000)
    public static void boxByBoxTheLightsComeBack(GameTestHelper h) {
        ride(h, "gametest/relight", 150, (goes, at) -> goes
                .thenExecute(() -> StandInTrams.ALL.forEach(tram -> tram.riders.clear()))
                .thenWaitUntil(() -> h.assertTrue(told(at[0]).equals("relight[0, 2]"), "they are told " + told(at[0])))
                .thenExecuteFor(40, () -> {
                    noTrams(h, at[0]);
                    h.assertTrue(burn(at[0], "box_1") == 0 && burn(at[0], "box_2") == 0, "lamps burn with the power off");
                })
                .thenExecute(() -> put(at[0], "box_2"))
                .thenWaitUntil(() -> h.assertTrue(burn(at[0], "box_2") == 4 && told(at[0]).equals("relight[1, 2]"), burn(at[0], "box_2") + " lamps burn, they are told " + told(at[0])))
                .thenExecuteFor(40, () -> {
                    noTrams(h, at[0]);
                    h.assertTrue(burn(at[0], "box_1") == 0, "lamps of the other box burn");
                })
                .thenExecute(() -> {
                    Stage again = Stage.load(at[0].stage().save());
                    h.assertTrue(again != null && again.step() == at[0].stage().step() && again.save().equals(at[0].stage().save()), "what is kept of it is not it");
                    put(at[0], "box_1");
                })
                .thenWaitUntil(() -> trams(h, at[0]))
                .thenExecute(() -> h.assertTrue(burn(at[0], "box_1") == 4 && burn(at[0], "box_2") == 4, "not all of them burn")));
    }

    private static void put(Instance station, String box) {
        BlockPos lever = station.place(box).orElseThrow().south();
        ServerLevel level = station.level().orElseThrow();
        level.setBlockAndUpdate(lever, level.getBlockState(lever).setValue(BlockStateProperties.POWERED, true));
    }

    /** How many of the lamps about a box burn. */
    private static long burn(Instance station, String box) {
        BlockPos at = station.place(box).orElseThrow();
        ServerLevel level = station.level().orElseThrow();
        return BlockPos.betweenClosedStream(at.offset(-4, 0, 0), at.offset(4, 20, 6)).filter(pos -> level.getBlockState(pos).is(Blocks.WAXED_COPPER_BULB) && level.getBlockState(pos).getValue(BlockStateProperties.LIT)).count();
    }

    /** With the mods they are made of: whoever sleeps in the houses of the drowned town is there by the time it is quiet no more. */
    @GameTest(template = "gametest/ground", batch = "apoc_instance.alone_line_sleepers", timeoutTicks = 4000)
    public static void theySleepInTheHouses(GameTestHelper h) {
        if (!Stream.of("apoc_raid", "apoc_mobs", "apoc_facility").allMatch(ModList.get()::isLoaded)) {
            h.succeed();
            return;
        }
        Instance[] station = {InstanceGameTests.open(h, ApocInstance.id("line_sunken"))};
        ServerPlayer player = TestPlayers.join(h.getLevel().getServer());
        h.startSequence().thenWaitUntil(InstanceGameTests.open(h, station))
                .thenExecute(() -> {
                    h.assertTrue(Visits.enter(player, station[0], "gate"), "they do not get in");
                    player.server.getCommands().performPrefixedCommand(player.server.createCommandSourceStack(), "apoc_raid sortie start " + player.getScoreboardName());
                    h.getLevel().getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(true, player.server);
                    hold(station[0], true);
                })
                .thenWaitUntil(() -> {
                    player.doTick();
                    long there = station[0].level().orElseThrow().getEntities(EntityTypeTest.forClass(Mob.class), e -> e instanceof Enemy && e.isAlive() && station[0].holds(player.serverLevel(), e.blockPosition())).size();
                    h.assertTrue(there >= 8, there + " are there");
                })
                .thenExecute(() -> {
                    h.getLevel().getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, player.server);
                    hold(station[0], false);
                    InstanceGameTests.instances(h).close(station[0]);
                    TestPlayers.leave(player);
                })
                .thenWaitUntil(InstanceGameTests.gone(h, station)).thenSucceed();
    }
}

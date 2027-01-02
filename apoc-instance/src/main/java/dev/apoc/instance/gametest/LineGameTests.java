package dev.apoc.instance.gametest;

import dev.apoc.instance.ApocInstance;
import dev.apoc.instance.Instance;
import dev.apoc.instance.Instances;
import dev.apoc.instance.Visits;
import dev.apoc.instance.line.GreyStop;
import dev.apoc.instance.line.Stage;
import dev.apoc.instance.line.Stops;
import dev.apoc.instance.line.TramStops;
import dev.apoc.instance.world.Setting;
import dev.apoc.instance.world.Shallows;
import dev.apoc.lib.service.BuildingQuery;
import dev.apoc.lib.service.Trams;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.StreamSupport;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.event.entity.living.MobSpawnEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The last tram's line: the stop's night, a stage of the dream, on to the next, and home. The trams are stand-ins. */
@GameTestHolder(ApocInstance.MODID)
@PrefixGameTestTemplate(false)
public final class LineGameTests {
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
}

package dev.apoc.facility.gametest;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityConfig;
import dev.apoc.facility.crossing.CrossingSignalBlock;
import dev.apoc.facility.crossing.CrossingSignalBlockEntity;
import dev.apoc.facility.crossing.Crossings;
import dev.apoc.facility.crossing.Ringing;
import dev.apoc.facility.town.TownBlocks;
import dev.apoc.lib.event.NoiseEvent;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Level crossings that ring by themselves. Each test has a batch of its own: whoever is about in another one would be about here. */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class CrossingGameTests {
    private static final String YARD = "gametest/empty_48";
    /** Where each has its post, and the cell with its lamps: two that face away from the track between them. */
    private static final BlockPos ONE = new BlockPos(20, 1, 27), OTHER = new BlockPos(26, 1, 21);
    private static final long NIGHT = 18000;

    private CrossingGameTests() {}

    private static CrossingSignalBlock block() {
        return TownBlocks.LEVEL_CROSSING_SIGNAL.get();
    }

    private static void signal(GameTestHelper h, BlockPos at, Direction facing) {
        for (int part = 0; part < block().cells(); part++) {
            BlockPos cell = block().cell(at, facing, part);
            h.setBlock(cell.below(cell.getY()), Blocks.STONE);
            h.setBlock(cell, block().defaultBlockState().setValue(CrossingSignalBlock.FACING, facing).setValue(block().part(), part));
        }
    }

    private static void crossing(GameTestHelper h) {
        signal(h, ONE, Direction.SOUTH);
        signal(h, OTHER, Direction.NORTH);
    }

    private static CrossingSignalBlockEntity entity(GameTestHelper h, BlockPos at) {
        return h.getLevel().getBlockEntity(h.absolutePos(at.above())) instanceof CrossingSignalBlockEntity signal ? signal : null;
    }

    private static int light(GameTestHelper h, BlockPos at) {
        return h.getBlockState(at.above()).getLightEmission();
    }

    private static boolean rings(GameTestHelper h, BlockPos at) {
        CrossingSignalBlockEntity signal = entity(h, at);
        h.assertTrue(signal != null && (signal.ringing() != null || light(h, at) == 0), "it is dark while it does not ring");
        return signal.ringing() != null;
    }

    private static ServerPlayer player(GameTestHelper h, double x, double z) {
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        Vec3 at = h.absoluteVec(new Vec3(x, 1, z));
        player.moveTo(at.x, at.y, at.z);
        return player;
    }

    /**
     * With nobody near it keeps still; somebody comes, and some seconds later both ring, the same ringing; it stops by itself, all
     * dark, and does not begin again though they stay.
     */
    @GameTest(template = YARD, batch = "crossing_near", timeoutTicks = 4000)
    public static void itRingsForWhoeverIsNear(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        long day = level.getDayTime();
        double chance = FacilityConfig.CROSSING_CHANCE.get();
        FacilityConfig.CROSSING_CHANCE.set(1.0);
        level.setDayTime(NIGHT);
        level.updateSkyBrightness();
        crossing(h);
        ServerPlayer[] player = {null};
        long[] at = {0, 0, 0};         // when they came, when it rang, when it stopped
        Consumer<String> no = why -> {
            FacilityConfig.CROSSING_CHANCE.set(chance);
            level.setDayTime(day);
            if (player[0] != null) level.getServer().getPlayerList().remove(player[0]);
            if (why != null) h.fail(why);
        };
        h.onEachTick(() -> {
            if (at[2] < 0) return;
            long now = level.getGameTime();
            boolean one = rings(h, ONE), other = rings(h, OTHER);
            if (one != other) no.accept("one rings and the other does not");
            if (at[0] == 0) {
                if (one) no.accept("it rings and nobody is near");
                if (h.getTick() < 400) return;
                player[0] = player(h, 23, 44);
                at[0] = now;
                return;
            }
            if (one && light(h, ONE) == 0) no.accept("it throws no light at night");
            if (at[1] == 0) {
                if (now - at[0] > 330) no.accept("it does not ring for whoever stays");
                // One in three rings only once they go.
                if (now - at[0] == 310) player[0].moveTo(player[0].getX(), player[0].getY(), player[0].getZ() + 12);
                if (!one) return;
                if (now - at[0] < 60) no.accept("it rings at once");
                Ringing ringing = entity(h, ONE).ringing();
                if (!ringing.equals(entity(h, OTHER).ringing()) || entity(h, ONE).voice() == entity(h, OTHER).voice()) no.accept("they do not ring together, one behind the other");
                if (entity(h, ONE).rests() < now + ringing.length() + 12000 || entity(h, ONE).rests() > now + ringing.length() + 24000) no.accept("it rests until " + (entity(h, ONE).rests() - now));
                at[1] = now;
                at[2] = now + ringing.length();
                return;
            }
            if (now > at[2] + 1 && one) no.accept("it rings on, or again");
            if (now < at[2] - 1 && !one) no.accept("it stopped after " + (now - at[1]));
            if (now < at[2] + 700) return;
            at[2] = -1;
            no.accept(null);
            h.succeed();
        });
    }

    /** One that is broken while they ring falls silent, and its light is gone; the other rings on to the end. None of it is a noise to anybody. */
    @GameTest(template = YARD, batch = "crossing_broken", timeoutTicks = 2000)
    public static void aBrokenSignalStopsItsOwn(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        crossing(h);
        AtomicInteger noises = new AtomicInteger();
        Consumer<NoiseEvent> hears = e -> noises.incrementAndGet();
        NeoForge.EVENT_BUS.addListener(NoiseEvent.class, hears);
        Ringing ringing = Ringing.of(level.getGameTime() + 2, Ringing.Kind.CUT, level.random);
        h.runAfterDelay(2, () -> {
            List<CrossingSignalBlockEntity> all = Crossings.of(level, entity(h, ONE));
            h.assertValueEqual(all.size(), 2, "signals of the crossing");
            Crossings.ring(level, all, ringing);
            h.assertTrue(rings(h, ONE) && rings(h, OTHER), "both ring");
        });
        h.runAfterDelay(60, () -> {
            level.destroyBlock(h.absolutePos(ONE), false);
            for (int part = 0; part < block().cells(); part++) h.assertBlockNotPresent(block(), block().cell(ONE, Direction.SOUTH, part));
            h.assertTrue(entity(h, ONE) == null, "nothing is left of it that could ring");
            h.assertTrue(rings(h, OTHER), "the other rings on");
        });
        h.runAfterDelay(ringing.length() - 5, () -> h.assertTrue(rings(h, OTHER), "to the end"));
        h.runAfterDelay(ringing.length() + 10, () -> {
            NeoForge.EVENT_BUS.unregister(hears);
            h.assertFalse(rings(h, OTHER), "then it is dark");
            h.assertValueEqual(noises.get(), 0, "noises that were made");
            h.succeed();
        });
    }

    /** By command the nearest rings, whether it rests or not, and only that; what stands further than sixteen blocks off is another crossing. */
    @GameTest(template = YARD, batch = "crossing_command", timeoutTicks = 200)
    public static void theNearestRingsByCommand(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        crossing(h);
        BlockPos far = new BlockPos(44, 1, 4);
        signal(h, far, Direction.EAST);
        BlockPos at = h.absolutePos(new BlockPos(23, 1, 24));
        var source = level.getServer().createCommandSourceStack().withLevel(level).withPosition(Vec3.atCenterOf(at)).withSuppressedOutput();
        var commands = level.getServer().getCommands();
        h.runAfterDelay(2, () -> {
            commands.performPrefixedCommand(source, "apoc_facility crossing ring nonsense");
            h.assertFalse(rings(h, ONE), "it rings in a way there is not");
            commands.performPrefixedCommand(source, "apoc_facility crossing ring bell");
            h.assertTrue(rings(h, ONE) && rings(h, OTHER) && !rings(h, far), "the nearest crossing rings, and it alone");
            h.assertValueEqual(entity(h, ONE).ringing().kind(), Ringing.Kind.BELL, "what was asked for");
            commands.performPrefixedCommand(source, "apoc_facility crossing ring whole");
            h.assertValueEqual(entity(h, OTHER).ringing().kind(), Ringing.Kind.WHOLE, "what is asked for though it rings");
        });
        // Kept and read again it is the same; one that comes back too late falls silent.
        h.runAfterDelay(6, () -> {
            CrossingSignalBlockEntity one = entity(h, ONE), read = new CrossingSignalBlockEntity(one.getBlockPos(), one.getBlockState());
            read.loadWithComponents(one.saveWithoutMetadata(level.registryAccess()), level.registryAccess());
            h.assertTrue(one.ringing().equals(read.ringing()) && one.rests() == read.rests() && one.voice() == read.voice(), "it is not itself when it is read again");
            Crossings.ring(level, List.of(one), new Ringing(level.getGameTime() - 5000, Ringing.Kind.BELL, 300, 0, 1));
        });
        h.runAfterDelay(9, () -> {
            h.assertFalse(rings(h, ONE), "it rings long after it should have stopped");
        });
        // By day its lamps blink and light nothing round them, as one would not see it; as it grows dark more and more.
        long day = level.getDayTime();
        long[] hours = {6000, 13000, NIGHT};
        int[] lit = new int[3];
        for (int i = 0; i < 3; i++) {
            int n = i;
            h.runAfterDelay(10 + 40 * n, () -> {
                level.setDayTime(hours[n]);
                if (n == 0) Crossings.ring(level, List.of(entity(h, ONE)), Ringing.of(level.getGameTime(), Ringing.Kind.BELL, level.random));
            });
            h.runAfterDelay(45 + 40 * n, () -> {
                h.assertTrue(rings(h, ONE), "it rings");
                lit[n] = light(h, ONE);
            });
        }
        h.runAfterDelay(130, () -> {
            level.setDayTime(day);
            h.assertTrue(lit[0] == 0 && lit[1] > 0 && lit[2] > lit[1], "by day, at dusk and at night it lights " + Arrays.toString(lit));
            h.succeed();
        });
    }

    /** A signal whose blocks were written right into the chunk, without what belongs to them, gets it some time. */
    @GameTest(template = YARD, batch = "crossing_bare")
    public static void aBareSignalComesToItself(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        signal(h, ONE, Direction.SOUTH);
        BlockPos lamps = h.absolutePos(ONE.above());
        level.removeBlockEntity(lamps);
        h.assertTrue(level.getChunkAt(lamps).getBlockEntities().get(lamps) == null, "it is bare");
        for (int part = 0; part < block().cells(); part++) {
            BlockState cell = h.getBlockState(block().cell(ONE, Direction.SOUTH, part));
            h.assertTrue(cell.isRandomlyTicking() == (part == CrossingSignalBlock.LAMPS), "only the cell with the lamps is looked at now and then");
        }
        level.getBlockState(lamps).randomTick(level, lamps, level.random);
        h.assertTrue(level.getChunkAt(lamps).getBlockEntities().get(lamps) instanceof CrossingSignalBlockEntity, "it has come to itself");
        h.succeed();
    }
}

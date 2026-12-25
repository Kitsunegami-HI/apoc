package dev.apoc.facility.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.broadcast.Broadcast;
import dev.apoc.facility.broadcast.Broadcasts;
import dev.apoc.facility.broadcast.OnAir;
import dev.apoc.facility.broadcast.Speakers;
import dev.apoc.facility.military.MilitaryBlocks;
import dev.apoc.facility.military.PowerState;
import dev.apoc.facility.town.TownBlocks;
import dev.apoc.lib.service.TownQuery;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The loudspeakers of the towns ({@link Broadcasts}, {@link Speakers}): when, what, to whom, out of which. */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class BroadcastGameTests {
    private static final String EMPTY = "gametest/empty", ROOM = "gametest/empty_48", BATCH = "broadcast";
    private static final int DAY = 24000, FIVE = 11000;

    private BroadcastGameTests() {}

    /** Runs {@code test} in a town round the test, with what the players are told. */
    private static void inTown(GameTestHelper h, Consumer<List<Told>> test) {
        List<Told> told = new ArrayList<>();
        Broadcasts.setTestWire((player, what) -> told.add(new Told(player, what)));
        ChunkPos centre = new ChunkPos(h.absolutePos(BlockPos.ZERO));
        TownQuery.Town town = new TownQuery.Town(centre, 64, Component.literal("the test's"));
        try {
            StandInTowns.withTown(h.getLevel().getChunkSource().getGenerator(), town, c -> c.getChessboardDistance(centre) <= 3, () -> test.accept(told));
        } finally {
            Broadcasts.setTestWire(null);
        }
    }

    private record Told(ServerPlayer player, OnAir what) {}

    private static ServerPlayer player(GameTestHelper h, double east) {
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        Vec3 at = h.absoluteVec(new Vec3(1, 2, 1));
        player.setPos(at.x + east, at.y, at.z);
        return player;
    }

    /** At five each day everybody in the town and near it hears the tune, the same one, once; who is far off does not. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void theTuneComesAtFive(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer in = player(h, 0), near = player(h, 160), far = player(h, 600);
        List<ServerPlayer> all = List.of(in, near, far);
        inTown(h, told -> {
            Set<Broadcast.Take> takes = new HashSet<>();
            for (long day = 40; day < 70; day++) {
                // Each day by itself: what was on the air is over.
                Broadcasts.setTestWire((player, what) -> told.add(new Told(player, what)));
                told.clear();
                for (long t = FIVE - 900; t <= FIVE + 900; t += 10) Broadcasts.look(level, day * DAY + t, all);
                h.assertValueEqual(told.stream().map(Told::player).toList(), List.of(in, near), "who hears the tune");
                h.assertValueEqual(told.get(0).what, told.get(1).what, "what each of them hears");
                Broadcasts.Choice due = Broadcasts.due(level.getSeed(), TownQuery.get().town(level, in.chunkPosition()).orElseThrow().id(), 2, day * DAY + FIVE - 1, day * DAY + FIVE).orElseThrow();
                h.assertValueEqual(due.kind(), ApocFacility.id("tune"), "what comes at five");
                h.assertValueEqual(told.getFirst().what.sound(), due.what().sound(), "the take");
                h.assertTrue(told.getFirst().what.age() < 0 && told.getFirst().what.ticks() == due.what().ticks() && told.getFirst().what.radius() == 64, "it was told " + told.getFirst().what);
                takes.add(due.what());
            }
            h.assertTrue(takes.size() >= 4, "in thirty days only " + takes);
        });
        h.succeed();
    }

    /** A clock that was put on, or a night slept through, has nothing made up for; and somebody who only watches starts nothing. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void nothingIsMadeUpFor(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer player = player(h, 0);
        inTown(h, told -> {
            Broadcasts.look(level, FIVE - 5000, List.of(player));
            Broadcasts.look(level, FIVE + 100, List.of(player));
            Broadcasts.look(level, FIVE - 5, List.of(player));
            Broadcasts.look(level, FIVE - 5, List.of(player));
            h.assertTrue(told.isEmpty(), "told " + told);
            // The test's own players say they are none, whatever mode they are in.
            ServerPlayer watcher = new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), "watcher"), ClientInformation.createDefault()) {
                @Override
                public boolean isSpectator() {
                    return true;
                }
            };
            watcher.setPos(player.position());
            Broadcasts.look(level, FIVE + 5, List.of(watcher));
            h.assertTrue(told.isEmpty(), "told a spectator " + told);
        });
        h.succeed();
    }

    /** With nobody there nothing is said, however long it is; with somebody, about once in two days besides the tune, and never within half a day of the last. */
    @GameTest(template = EMPTY, batch = BATCH, timeoutTicks = 1200)
    public static void whatComesUnaskedIsRare(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer away = player(h, 900);
        inTown(h, told -> {
            for (long t = 0; t < 20L * DAY; t += 100) Broadcasts.look(level, t, List.of());
            for (long t = 20L * DAY; t < 30L * DAY; t += 100) Broadcasts.look(level, t, List.of(away));
            h.assertTrue(told.isEmpty(), "told nobody " + told);
            String town = TownQuery.get().town(level, new ChunkPos(h.absolutePos(BlockPos.ZERO))).orElseThrow().id();
            List<Long> unasked = new ArrayList<>();
            Map<String, Integer> kinds = new TreeMap<>();
            int tunes = 0;
            for (long t = 0; t < 400L * DAY; t += 50) {
                Optional<Broadcasts.Choice> due = Broadcasts.due(level.getSeed(), town, 2, t, t + 50);
                if (due.isEmpty()) continue;
                if (t % DAY < FIVE && t % DAY + 50 >= FIVE) tunes++;
                else unasked.add(t);
            }
            // Of one town's two hundred the rarest kind is now and then not the rarest: it is counted in many.
            for (int n = 0; n < 40; n++) for (long t = 0; t < 400L * DAY; t += 2000) if (t % DAY >= FIVE || t % DAY + 2000 < FIVE)
                Broadcasts.due(level.getSeed(), town + n, 2, t, t + 2000).ifPresent(due -> kinds.merge(due.kind().getPath(), 1, Integer::sum));
            h.assertValueEqual(tunes, 400, "tunes in four hundred days");
            h.assertTrue(Math.abs(unasked.size() - 200) <= 1, unasked.size() + " unasked in four hundred days");
            for (int i = 1; i < unasked.size(); i++) h.assertTrue(unasked.get(i) - unasked.get(i - 1) >= DAY / 2 - 50, "two within " + (unasked.get(i) - unasked.get(i - 1)) + " ticks");
            h.assertTrue(kinds.keySet().equals(Set.of("announcement", "machine", "siren", "tune")) && kinds.entrySet().stream().allMatch(e -> e.getKey().equals("siren") || e.getValue() > kinds.get("siren")), "of each kind " + kinds);
        });
        h.succeed();
    }

    /** Who comes while it is said is told how far it is; and the command has the town say it at once, in place of what it says. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void theCommandPutsItOnTheAir(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer first = player(h, 0), later = player(h, 700);
        inTown(h, told -> {
            CommandSourceStack source = level.getServer().createCommandSourceStack().withLevel(level).withPosition(first.position()).withSuppressedOutput();
            try {
                h.assertValueEqual(level.getServer().getCommands().getDispatcher().execute("apoc_facility broadcast siren 2", source), 1, "the command's answer");
                Broadcasts.look(level, 100, List.of(first, later));
                h.assertTrue(told.size() == 1 && told.getFirst().player == first && told.getFirst().what.sound().equals(ApocFacility.id("loudspeaker.siren_2")), "told " + told);
                later.setPos(first.position());
                Broadcasts.look(level, 110, List.of(first, later));
                h.assertTrue(told.size() == 2 && told.getLast().player == later && told.getLast().what.equals(told.getFirst().what), "told " + told);
                h.assertValueEqual(level.getServer().getCommands().getDispatcher().execute("apoc_facility broadcast tune", source), 1, "the command's answer");
                Broadcasts.look(level, 120, List.of(first));
                h.assertTrue(told.size() == 3 && told.getLast().what.sound().getPath().startsWith("loudspeaker.tune_"), "told " + told);
                h.assertValueEqual(level.getServer().getCommands().getDispatcher().execute("apoc_facility broadcast tune 9", source), 0, "a take there is not");
            } catch (CommandSyntaxException e) {
                h.fail(e.getMessage());
            }
        });
        h.succeed();
    }

    /** What is sent arrives as it was. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void itGoesOverTheWire(GameTestHelper h) {
        ByteBuf wire = Unpooled.buffer();
        OnAir what = new OnAir(ApocFacility.id("loudspeaker.tune_1"), new ChunkPos(-3000, 41), 130, -30, 407);
        OnAir.STREAM_CODEC.encode(wire, what);
        h.assertValueEqual(OnAir.STREAM_CODEC.decode(wire), what, "what arrives");
        h.succeed();
    }

    /** The horns on a pole speak, and the small one on a wall if it is not broken; those whose pole is gone, or that are gone, do not. */
    @GameTest(template = ROOM, batch = BATCH)
    public static void aBrokenOneIsSilent(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos foot = new BlockPos(10, 2, 10), head = foot.above(4), wall = new BlockPos(20, 4, 20), other = new BlockPos(40, 2, 40);
        for (int i = 0; i < 4; i++) h.setBlock(foot.above(i), TownBlocks.UTILITY_POLE.get());
        BlockState horns = TownBlocks.VILLAGE_SPEAKER.get().defaultBlockState();
        for (int part = 0; part < 2; part++) h.setBlock(head.above(part), horns.setValue(TownBlocks.VILLAGE_SPEAKER.get().part(), part));
        h.setBlock(wall.relative(Direction.SOUTH), Blocks.STONE);
        h.setBlock(wall, MilitaryBlocks.BROADCAST_SPEAKER.get());
        h.setBlock(other.below(), Blocks.STONE);
        h.setBlock(other, TownBlocks.UTILITY_POLE_BASE.get());
        for (int part = 0; part < 2; part++) h.setBlock(other.above(1 + part), horns.setValue(TownBlocks.VILLAGE_SPEAKER.get().part(), part));
        Vec3 ear = h.absoluteVec(new Vec3(11, 2, 11));
        ChunkPos centre = new ChunkPos(h.absolutePos(foot));
        h.assertValueEqual(at(level, ear, centre, 64), List.of(h.absolutePos(head), h.absolutePos(other.above()), h.absolutePos(wall)), "those that speak, the loudest first");
        h.assertValueEqual(at(level, ear, new ChunkPos(centre.x + 60, centre.z), 64), List.of(), "those of a town a long way off");
        // Its pole shot away from under it, one hangs in the air and has no wire.
        h.destroyBlock(foot.above(3));
        h.setBlock(wall, MilitaryBlocks.BROADCAST_SPEAKER.get().defaultBlockState().setValue(PowerState.STATE, PowerState.BROKEN));
        h.assertValueEqual(at(level, ear, centre, 64), List.of(h.absolutePos(other.above())), "those that speak with one pole broken and the small one too");
        h.destroyBlock(other.above(2));
        h.assertValueEqual(at(level, ear, centre, 64), List.of(), "those that speak with all of them down");
        h.succeed();
    }

    private static List<BlockPos> at(ServerLevel level, Vec3 ear, ChunkPos centre, int radius) {
        return Speakers.round(level, ear, centre, radius).stream().map(Speakers.Speaker::at).toList();
    }

    /** One after another, within nine tenths of a second, and those further out later. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void theySpeakOneAfterAnother(GameTestHelper h) {
        ChunkPos centre = new ChunkPos(5, 5);
        Set<Integer> late = new HashSet<>();
        double in = 0, out = 0;
        for (int i = 0; i < 100; i++) {
            BlockPos near = centre.getMiddleBlockPosition(70).offset(i % 10, 0, i / 10), far = near.offset(118, 0, 0);
            for (BlockPos at : List.of(near, far)) {
                int ticks = Speakers.late(at, centre, 128);
                h.assertTrue(ticks >= 0 && ticks <= 18, ticks + " ticks late");
                late.add(ticks);
            }
            in += Speakers.late(near, centre, 128);
            out += Speakers.late(far, centre, 128);
        }
        h.assertTrue(late.size() > 10 && out > in + 900, "late by " + late + ", " + in / 100 + " in the middle and " + out / 100 + " at the edge");
        h.succeed();
    }
}

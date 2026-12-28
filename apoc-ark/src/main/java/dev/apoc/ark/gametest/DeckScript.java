package dev.apoc.ark.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.boat.BoatPose;
import dev.apoc.ark.boat.BoatShape;
import dev.apoc.ark.boat.Boats;
import dev.apoc.ark.boat.CabinBoat;
import dev.apoc.ark.boat.Carrying;
import dev.apoc.lib.service.WalkableBoats;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Consumer;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import org.slf4j.Logger;

/**
 * Standing and walking on a boat under way, measured: the server's half. It sails a boat to and fro in a basin, puts the
 * players on its deck, runs as fast or as badly as each {@link Part} has it, and tells the clients what to do meanwhile;
 * they measure what they see ({@code client.gametest.DeckScenes}, which says how to run it).
 */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class DeckScript {
    /** One measuring: at so many ticks a second, with a stall of so many seconds in the middle, each client's line late by so many milliseconds, give or take a third. */
    private record Part(String name, double perSecond, double stall, int late, boolean sails, String what) {}

    private static final List<Part> PARTS = List.of(
            new Part("stand at rest", 20, 0, 0, false, "stand"), new Part("walk at rest", 20, 0, 0, false, "walk"),
            new Part("stand", 20, 0, 0, true, "stand"), new Part("walk", 20, 0, 0, true, "walk"),
            new Part("stand late", 20, 0, 150, true, "stand"), new Part("walk late", 20, 0, 150, true, "walk"),
            new Part("stand at 15 ticks", 15, 0, 0, true, "stand"), new Part("walk at 15 ticks", 15, 0, 0, true, "walk"),
            new Part("stand through 0.5 s", 20, 0.5, 0, true, "stand"), new Part("stand through 1 s", 20, 1, 0, true, "stand"), new Part("walk through 1 s", 20, 1, 0, true, "walk"),
            new Part("jump", 20, 0, 0, true, "jump"), new Part("jump late", 20, 0, 150, true, "jump"),
            new Part("sit", 20, 0, 0, true, "sit"), new Part("sit late", 20, 0, 150, true, "sit"), new Part("doors", 20, 0, 0, true, "doors"), new Part("doors late", 20, 0, 150, true, "doors"),
            new Part("zombies", 20, 0, 0, true, "zombies"), new Part("zombies late", 20, 0, 150, true, "zombies"),
            new Part("held", 20, 0, 0, true, "held"), new Part("moored", 20, 0, 0, true, "moored"), new Part("moored late", 20, 0, 150, true, "moored"),
            new Part("stand through 2 s", 20, 2, 0, true, "stand"), new Part("overboard", 20, 0, 0, true, "overboard"), new Part("overboard late", 20, 0, 150, true, "overboard"));
    /** Which of them, by name, divided by commas; all without it. */
    public static final String PARTS_ONLY = "apoc.ark.deck.parts";
    /** Seconds each is measured for. */
    private static final int SECONDS = 20;
    /** Where the two stand, and walk to and fro from; and where one leaves by the stern. */
    public static final double[] LINES = {-1.1, 1.1};
    private static final Vec3 STERN = new Vec3(0, BoatShape.DECK, -4);

    private static final Logger LOG = LogUtils.getLogger();
    /** Half the basin, in blocks. */
    private static final int BASIN = 80;

    /** What a client is to do next. */
    public record Cue(String what) implements CustomPacketPayload {
        static final Type<Cue> TYPE = new Type<>(ApocArk.id("deck_cue"));
        static final StreamCodec<ByteBuf, Cue> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Cue::what, Cue::new);

        @Override
        public Type<Cue> type() {
            return TYPE;
        }
    }

    /** The last there was, on the client. */
    public static volatile String cue = "";

    @SubscribeEvent
    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").optional().playToClient(Cue.TYPE, Cue.CODEC, (p, ctx) -> cue = p.what());
    }

    // ---- The server's pace: slower than it could, and standing still at times, as one that is overloaded.

    private static volatile double perSecond, stall;
    private static long due;

    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        if (perSecond == 0) return;
        long now = System.nanoTime();
        due = Math.max(due, now - 2_000_000_000L) + (long) (1.0E9 / perSecond);
        double stands = stall;
        stall = 0;
        long until = stands > 0 ? now + (long) (stands * 1.0E9) : due;
        // On a server that keeps its own time, only what is to come on top of that.
        if (stands == 0 && perSecond >= 20 && !(event.getServer() instanceof net.minecraft.gametest.framework.GameTestServer)) return;
        while (System.nanoTime() < until) LockSupport.parkNanos(Math.min(1_000_000, until - System.nanoTime()));
    }

    /** What the boats cost a tick, and how many ticks that is of: whatever is done before a level ticks, nearly all of it theirs. */
    private static long began, cost;
    private static int counted;

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void before(LevelTickEvent.Pre event) {
        began = System.nanoTime();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void after(LevelTickEvent.Pre event) {
        if (event.getLevel().isClientSide() || event.getLevel().dimension() != Level.OVERWORLD) return;
        cost += System.nanoTime() - began;
        counted++;
    }

    // ---- The script, on a thread of its own.

    private final MinecraftServer server;
    private final ServerLevel level;
    private final Vec3 middle;
    private CabinBoat boat;
    private ServerPlayer helmsman;

    private DeckScript(MinecraftServer server, Vec3 middle) {
        this.server = server;
        this.level = server.overworld();
        this.middle = middle;
    }

    /** Starts it on {@code server}, for so many players, round {@code middle}; {@code only} the parts whose names have that. */
    public static void start(MinecraftServer server, Vec3 middle, int players, String only, Runnable then) {
        Thread thread = new Thread(() -> {
            DeckScript script = new DeckScript(server, middle);
            try {
                script.run(players, only);
            } catch (Throwable t) {
                LOG.error("deck: broken off", t);
            }
            perSecond = 0;
            then.run();
        }, "deck script");
        thread.setDaemon(true);
        thread.start();
    }

    private <T> T on(Function<MinecraftServer, T> f) {
        return server.submit(() -> f.apply(server)).join();
    }

    private void run(Consumer<MinecraftServer> f) {
        on(s -> {
            f.accept(s);
            return null;
        });
    }

    private static void pause(double seconds) {
        try {
            Thread.sleep((long) (seconds * 1000));
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    private List<ServerPlayer> players() {
        return server.getPlayerList().getPlayers().stream().filter(p -> p != helmsman).toList();
    }

    private static void say(String s, Object... a) {
        LOG.info("deck: {}", String.format(Locale.ROOT, s, a));
    }

    private void tell(ServerPlayer player, String what) {
        PacketDistributor.sendToPlayer(player, new Cue(what));
    }

    private void run(int players, String only) {
        perSecond = 20;
        due = System.nanoTime();
        run(s -> basin());
        while (on(s -> players().size()) < players) pause(0.5);
        run(s -> {
            for (ServerPlayer player : players()) ready(player);
        });
        pause(5);
        run(s -> {
            boat = Boats.launch(level, middle, 0).orElseThrow();
            boat.set(BoatShape.Fixture.ENGINE, true);
            helmsman = BoatTests.hears(TestPlayers.join(level, "Helmsman", p -> {}));
            ready(helmsman);
        });
        pause(1);
        run(s -> boat.seats().stream().filter(seat -> seat.place() == BoatShape.Place.HELM).forEach(seat -> seat.interact(helmsman, InteractionHand.MAIN_HAND)));
        for (Part part : PARTS) if (only.isEmpty() || List.of(only.split(",")).contains(part.name())) measure(part);
        run(s -> players().forEach(p -> tell(p, "over")));
        pause(3);
        run(s -> {
            TestPlayers.leave(helmsman);
            boat.discard();
        });
    }

    /** Whether it is under way, and since when: hard to starboard until it has come round, then to port. */
    private volatile boolean sails;
    private volatile long since;
    private static final double ROUND = 19;

    private void measure(Part part) {
        sails = false;
        perSecond = 20;
        run(s -> {
            helmsman.setPlayerInput(0, 0, false, false);
            boat.put(new BoatPose(middle.x, boat.pose().y(), middle.z, 0));
            zombies(part.what().equals("zombies"));
            slows = "";
            List<ServerPlayer> all = players();
            boolean leaves = part.what().equals("overboard");
            for (int i = 0; i < all.size(); i++) {
                boolean goes = leaves && i == all.size() - 1;
                tell(all.get(i), "line " + part.late());
                // Whoever works the door stands before it, and the other in the cabin looks on; those who sit share the bench.
                boolean doors = part.what().equals("doors");
                Vec3 at = goes ? STERN : doors ? new Vec3(i == 0 ? 0 : 0.8, BoatShape.DECK, i == 0 ? -1.1 : 0.4) : new Vec3(LINES[i], BoatShape.DECK, leaves ? 0.5 : 3.5);
                Carrying.put(all.get(i), boat, at, goes || doors ? 180 : LINES[i] < 0 ? -90 : 90);
                if (!part.what().equals("sit")) continue;
                BoatShape.Place place = i == 0 ? BoatShape.Place.BENCH_2 : BoatShape.Place.BENCH_4;
                ServerPlayer sits = all.get(i);
                boat.seats().stream().filter(seat -> seat.place() == place).forEach(seat -> seat.interact(sits, InteractionHand.MAIN_HAND));
            }
        });
        since = System.nanoTime();
        sails = part.sails();
        // Up to speed, and the line's lateness known.
        pause(5);
        perSecond = part.perSecond();
        due = System.nanoTime();
        pause(3);
        double seconds = part.what().equals("overboard") ? 6 : SECONDS;
        run(s -> {
            List<ServerPlayer> all = players();
            for (int i = 0; i < all.size(); i++) tell(all.get(i), "measure|" + part.name() + "|" + part.what() + "|" + i + "|" + seconds);
        });
        int from = on(s -> {
            cost = counted = 0;
            kept.clear();
            slows = part.what();
            return s.getTickCount();
        });
        long at = System.nanoTime();
        pause(seconds / 2);
        if (part.stall() > 0) stall = part.stall();
        pause(seconds / 2);
        say("%s: the server ticked %.1f times a second; the boat goes at %.1f blocks/s; it costs %.3f ms a tick", part.name(), (on(MinecraftServer::getTickCount) - from) / ((System.nanoTime() - at) / 1.0E9), boat.speed() * 20, on(s -> cost / 1.0E6 / counted));
        if (part.what().equals("zombies")) run(s -> write(part.name() + "_server", kept));
        pause(2);
    }

    // ---- Zombies: one walks to and fro between the after deck and the cabin, one hangs on her side.

    private final List<Husk> zombies = new ArrayList<>();
    /** Where they are on the boat, tick by tick, and when: for {@code deck_<part>_server.csv}, beside those the clients write. */
    private final List<String> kept = new ArrayList<>();

    private void zombies(boolean come) {
        zombies.forEach(Entity::discard);
        zombies.clear();
        boat.set(BoatShape.Fixture.DOOR_AFT, come);
        if (!come) return;
        Vec3[] ends = {new Vec3(1.1, BoatShape.DECK, 0.4), new Vec3(-1.3, BoatShape.DECK, -5.2)};
        int[] turns = {0};
        for (Vec3 at : new Vec3[] {ends[1], new Vec3(-3.1, -0.5, 3.4)}) {
            Husk husk = EntityType.HUSK.create(level);
            husk.goalSelector.removeAllGoals(g -> true);
            husk.targetSelector.removeAllGoals(g -> true);
            husk.setPersistenceRequired();
            Vec3 in = boat.pose().out(at);
            husk.moveTo(in.x, in.y, in.z, 0, 0);
            Boarder does = new Boarder(husk);
            does.slowed = 1;
            does.to = () -> {
                if (boat.pose().in(husk.position()).distanceTo(ends[turns[0] % 2]) < 0.35) turns[0]++;
                return boat.pose().out(ends[turns[0] % 2]);
            };
            level.addFreshEntity(husk);
            zombies.add(husk);
        }
    }

    /** Whether she is held back, or on a chain: three seconds in six the one, seven in ten the other, from where she is as that begins. */
    private volatile String slows = "";
    private int ticks;
    private Vec3 chain;

    private void slows() {
        ticks = slows.equals("held") || slows.equals("moored") ? ticks + 1 : 0;
        if (slows.equals("held") && ticks % 120 < 60) WalkableBoats.get().hold(boat, helmsman, 0.36f);
        int at = ticks % 200;
        if (!slows.equals("moored") || at == 0 || at > 140) return;
        if (at == 1) chain = boat.position();
        WalkableBoats.get().moor(boat, chain, 12);
    }

    /** For both halves: when something was where, in microseconds of the clock both have. */
    public static String when(int id, Vec3 at) {
        java.time.Instant now = java.time.Instant.now();
        return String.format(Locale.ROOT, "%d,%d,%.5f,%.5f,%.5f", now.getEpochSecond() * 1_000_000 + now.getNano() / 1000, id, at.x, at.y, at.z);
    }

    public static void write(String name, List<String> lines) {
        try {
            java.nio.file.Files.write(java.nio.file.Path.of("deck_" + name.replaceAll("[^A-Za-z0-9]+", "_") + ".csv"), lines);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    /** Whoever comes: not hurt by anything, and not hungry. */
    private void ready(ServerPlayer player) {
        player.setGameMode(GameType.SURVIVAL);
        for (var effect : List.of(MobEffects.DAMAGE_RESISTANCE, MobEffects.WATER_BREATHING, MobEffects.SATURATION)) player.addEffect(new MobEffectInstance(effect, -1, 4, false, false));
        player.teleportTo(level, middle.x, middle.y + 3, middle.z + 10, 0, 0);
    }

    /** Water to sail on, if there is none. */
    private void basin() {
        BlockPos at = BlockPos.containing(middle);
        // To hold the helm for the one who has no client.
        server.addTickable(() -> {
            for (Husk husk : zombies) kept.add(when(husk.getId(), boat.pose().in(husk.position())));
            if (boat != null) slows();
            if (helmsman != null) helmsman.setPlayerInput(!sails ? 0 : System.nanoTime() - since < ROUND * 1.0E9 ? -1 : 1, sails ? 1 : 0, false, false);
        });
        if (level.getFluidState(at).isSource()) return;
        for (int x = -BASIN >> 4; x <= BASIN >> 4; x++) for (int z = -BASIN >> 4; z <= BASIN >> 4; z++) level.setChunkForced((at.getX() >> 4) + x, (at.getZ() >> 4) + z, true);
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-BASIN, -2, -BASIN), at.offset(BASIN, 0, BASIN))) {
            boolean rim = Math.abs(p.getX() - at.getX()) == BASIN || Math.abs(p.getZ() - at.getZ()) == BASIN || p.getY() == at.getY() - 2;
            level.setBlock(p, (rim ? Blocks.STONE : Blocks.WATER).defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
    }

    /**
     * On a GameTest server, which is a server like those players use but for its clock: a test that is over once the script
     * is. In a namespace of its own, so that no run of the tests waits for two players ({@code -ParkDeckServer} asks for it).
     */
    @GameTestHolder("apoc_ark_deck")
    @PrefixGameTestTemplate(false)
    public static final class Alone {
        public static final int PORT = 25597;

        @GameTest(template = "gametest/empty", timeoutTicks = 100_000)
        public static void deck(GameTestHelper h) {
            MinecraftServer server = h.getLevel().getServer();
            boolean[] over = {false};
            try {
                server.setUsesAuthentication(false);
                // It is made for no player but its own.
                var most = PlayerList.class.getDeclaredField("maxPlayers");
                most.setAccessible(true);
                most.setInt(server.getPlayerList(), 8);
                server.getPlayerList().setViewDistance(8);
                server.getPlayerList().setSimulationDistance(8);
                server.getConnection().startTcpServerListener(java.net.InetAddress.getByName("127.0.0.1"), PORT);
            } catch (ReflectiveOperationException | java.io.IOException e) {
                throw new IllegalStateException(e);
            }
            start(server, Vec3.atCenterOf(h.absolutePos(new BlockPos(0, 60, 0))), Integer.getInteger("apoc.ark.deck.players", 2), System.getProperty(PARTS_ONLY, ""), () -> over[0] = true);
            h.succeedWhen(() -> h.assertTrue(over[0], "it is not over yet"));
        }
    }
}

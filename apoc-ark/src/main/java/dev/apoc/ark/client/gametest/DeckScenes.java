package dev.apoc.ark.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.boat.Aboard;
import dev.apoc.ark.boat.BoatAim;
import dev.apoc.ark.boat.BoatPose;
import dev.apoc.ark.boat.BoatSeat;
import dev.apoc.ark.boat.BoatShape;
import dev.apoc.ark.boat.Boats;
import dev.apoc.ark.boat.CabinBoat;
import dev.apoc.ark.boat.Carrying;
import dev.apoc.ark.gametest.Boarder;
import dev.apoc.ark.gametest.BoatTests;
import dev.apoc.ark.gametest.DeckScript;
import dev.apoc.ark.gametest.InfectedAboardTests;
import dev.apoc.ark.gametest.TestPlayers;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.service.HordeService;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPromise;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.LongAdder;
import java.util.function.BooleanSupplier;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.flat.FlatLevelGeneratorPresets;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import org.slf4j.Logger;

/**
 * Walking about on a boat that sails, measured as it is seen: the clients' half of {@link DeckScript}, which says what is
 * done when. All they find is in their logs after "deck:".
 *
 * <ul>
 *   <li>{@code -ParkScenes=deck}: one client and its own server.</li>
 *   <li>{@code :apoc-ark:runGameTestServer -ParkDeckServer}, then {@code :apoc-ark:runClient -ParkScenes=deck_join} and
 *   {@code :apoc-ark:runGuest -ParkScenes=deck_join}: two clients on a server of its own.</li>
 *   <li>{@code -ParkScenes=deck_look}: pictures of the boat, from outside, at the helm, in the cabin, on the afterdeck, and
 *   of rain about it.</li>
 *   <li>{@code -ParkScenes=deck_hull}: battered, holed, going down, and what comes up; and as one finds her at a pier.</li>
 *   <li>{@code -ParkScenes=deck_board}: pictures of zombies at it: at its side, half over that, in the cabin's door.</li>
 *   <li>{@code -ParkScenes=deck_infected -ParkWith=apoc-mobs}: pictures of the infected as they come by themselves: at its side,
 *   over that, from a quay, and at the shut door.</li>
 *   <li>{@code :apoc-companion:runClient -PcompanionWith=apoc-ark,apoc-map -ParkScenes=deck_companions}: companions who come aboard
 *   after their player, from the water, and sit down on the bench.</li>
 *   <li>{@code -ParkScenes=deck_horde -ParkWith=apoc-mobs}: a horde for somebody aboard, a picture every second.</li>
 * </ul>
 * {@code -ParkDeckParts=<names of parts>}, said to the server's run, does only those.
 */
@EventBusSubscriber(modid = ApocArk.MODID, value = Dist.CLIENT)
public final class DeckScenes {
    static final String MODE = "deck";
    private static final String SCENES = System.getProperty("apoc.ark.scenes", "");
    private static final boolean ON = SCENES.startsWith(MODE);
    private static final Logger LOG = LogUtils.getLogger();
    private static final Minecraft MC = Minecraft.getInstance();
    private static final Vec3 MIDDLE = new Vec3(2000.5, 0, 2000.5);

    private DeckScenes() {}

    private static void say(String s, Object... a) {
        LOG.info("deck: {}: {}", MC.getUser().getName(), String.format(Locale.ROOT, s, a));
    }

    // ---- Getting there.

    private static boolean started;

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ON || started) return;
        if (MC.screen instanceof AccessibilityOnboardingScreen) {
            MC.options.onboardAccessibility = false;
            MC.options.save();
            MC.setScreen(new TitleScreen());
        } else if (MC.screen instanceof TitleScreen) {
            started = true;
            Thread script = new Thread(() -> {
                try {
                    settings();
                    if (SCENES.equals("deck_join")) join();
                    else world();
                    if (SCENES.equals("deck_look")) look();
                    else if (SCENES.equals("deck_hull")) hull();
                    else if (SCENES.equals("deck_board")) board();
                    else if (SCENES.equals("deck_infected")) infected();
                    else if (SCENES.equals("deck_horde")) horde();
                    else if (SCENES.equals("deck_companions")) companions();
                    else follow();
                } catch (Throwable t) {
                    LOG.error("deck: broken off", t);
                }
                pause(1);
                MC.execute(MC::stop);
            }, "deck scenes");
            script.setDaemon(true);
            script.start();
        }
    }

    private static void pause(double seconds) {
        try {
            Thread.sleep((long) (seconds * 1000));
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void onClient(Runnable r) {
        MC.submit(r).join();
    }

    private static void until(String what, int seconds, BooleanSupplier on) {
        for (int i = 0; i < seconds * 5; i++) {
            if (MC.submit(on::getAsBoolean).join()) return;
            pause(0.2);
        }
        throw new IllegalStateException("waited in vain for " + what);
    }

    private static void settings() {
        onClient(() -> {
            MC.getWindow().setWindowed(1280, 720);
            MC.resizeDisplay();
            MC.options.pauseOnLostFocus = false;
            MC.options.getSoundSourceOptionInstance(SoundSource.MASTER).set(0.0);
            MC.options.renderDistance().set(SCENES.equals("deck_look") ? 16 : 8);
            MC.options.enableVsync().set(false);
            MC.options.framerateLimit().set(120);
            MC.getTutorial().setStep(TutorialSteps.NONE);
        });
    }

    private static void there() {
        until("the world", 240, () -> MC.player != null && MC.level != null && MC.screen == null);
        onClient(() -> MC.getConnection().getConnection().channel().pipeline().addBefore("packet_handler", "late", new Line()));
    }

    /** A world of nothing but sea. */
    private static void world() {
        onClient(() -> {
            GameRules rules = new GameRules();
            rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
            rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
            rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
            String name = "apoc-ark-deck-" + System.currentTimeMillis();
            MC.createWorldOpenFlows().createFreshLevel(name, new LevelSettings(name, GameType.SURVIVAL, false, Difficulty.EASY, true, rules, WorldDataConfiguration.DEFAULT), new WorldOptions(1, false, false), access -> {
                var preset = access.registryOrThrow(Registries.FLAT_LEVEL_GENERATOR_PRESET).getOrThrow(FlatLevelGeneratorPresets.WATER_WORLD);
                return WorldPresets.createNormalWorldDimensions(access).replaceOverworldGenerator(access, new FlatLevelSource(preset.settings()));
            }, new TitleScreen());
        });
        there();
        MinecraftServer server = MC.getSingleplayerServer();
        Vec3 sea = server.submit(() -> {
            server.overworld().setDayTime(3000);
            server.overworld().getChunkAt(net.minecraft.core.BlockPos.containing(MIDDLE));
            return new Vec3(MIDDLE.x, server.overworld().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, 2000, 2000) - 0.5, MIDDLE.z);
        }).join();
        if (SCENES.equals("deck_look") || SCENES.equals("deck_hull") || SCENES.equals("deck_board") || SCENES.equals("deck_infected") || SCENES.equals("deck_horde") || SCENES.equals("deck_companions")) at = sea;
        else DeckScript.start(server, sea, 1, System.getProperty(DeckScript.PARTS_ONLY, ""), () -> {});
    }

    private static void join() {
        for (int i = 0; ; i++) {
            try (java.net.Socket ignored = new java.net.Socket(java.net.InetAddress.getByName("127.0.0.1"), DeckScript.Alone.PORT)) {
                break;
            } catch (java.io.IOException e) {
                if (i > 300) throw new IllegalStateException("no server");
                pause(1);
            }
        }
        onClient(() -> {
            String at = "127.0.0.1:" + DeckScript.Alone.PORT;
            ConnectScreen.startConnecting(new TitleScreen(), MC, ServerAddress.parseString(at), new ServerData(MODE, at, ServerData.Type.OTHER), false, null);
        });
        there();
    }

    /** The line to the server: late if asked, each packet by more or less, their order kept; and a count of what came. */
    private static final class Line extends ChannelDuplexHandler {
        static volatile int late;
        static final Map<String, LongAdder> CAME = new ConcurrentHashMap<>();
        private record Sent(Object msg, ChannelPromise promise) {}

        private final Random random = new Random(1);
        private long lastIn, lastOut;
        /** What is on its way: whatever falls due first, the oldest goes first. */
        private final ArrayDeque<Object> in = new ArrayDeque<>();
        private final ArrayDeque<Sent> out = new ArrayDeque<>();

        private long due(long last) {
            return Math.max(last, System.nanoTime() + (late == 0 ? 0 : (long) (late * (1 + (random.nextDouble() * 2 - 1) / 3) * 1.0E6)));
        }

        static long came(String name) {
            return CAME.getOrDefault(name, new LongAdder()).sum();
        }

        @Override
        public void channelRead(ChannelHandlerContext ctx, Object msg) {
            CAME.computeIfAbsent(msg instanceof ClientboundCustomPayloadPacket(var payload) ? payload.type().id().getPath() : msg.getClass().getSimpleName(), k -> new LongAdder()).increment();
            lastIn = due(lastIn);
            long wait = lastIn - System.nanoTime();
            in.add(msg);
            if (wait <= 0 && in.size() == 1) ctx.fireChannelRead(in.poll());
            else ctx.executor().schedule(() -> ctx.fireChannelRead(in.poll()), wait, TimeUnit.NANOSECONDS);
        }

        @Override
        public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) {
            lastOut = due(lastOut);
            long wait = lastOut - System.nanoTime();
            out.add(new Sent(msg, promise));
            if (wait <= 0 && out.size() == 1) {
                out.poll();
                ctx.write(msg, promise);
            } else ctx.executor().schedule(() -> {
                Sent oldest = out.poll();
                ctx.writeAndFlush(oldest.msg(), oldest.promise());
            }, wait, TimeUnit.NANOSECONDS);
        }
    }

    // ---- What the player does: turned so far from the bow, going ahead or not.

    private record Does(float yaw, boolean goes, boolean jumps) {
        Does(float yaw, boolean goes) {
            this(yaw, goes, false);
        }
    }

    private interface Driver {
        Does next(Vec3 at);
    }

    private static volatile Driver driver;

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void before(EntityTickEvent.Pre event) {
        if (!ON || driver == null || event.getEntity() != MC.player || !(boat() instanceof CabinBoat boat)) return;
        Does now = driver.next(boat.pose().in(MC.player.position()));
        MC.player.setYRot((float) boat.pose().yaw() + now.yaw());
        MC.options.keyUp.setDown(now.goes());
        MC.options.keyJump.setDown(now.jumps());
    }

    private static CabinBoat boat() {
        if (MC.level == null) return null;
        for (Entity e : MC.level.entitiesForRendering()) if (e instanceof CabinBoat boat) return boat;
        return null;
    }

    /** To and fro on the foredeck, along the side it starts at. */
    private static Driver pacing() {
        boolean[] ahead = {true};
        return at -> {
            if (at.z > 4.3) ahead[0] = false;
            if (at.z < 3) ahead[0] = true;
            return new Does(ahead[0] ? 0 : 180, true);
        };
    }

    // ---- Measuring.

    /** Places on the boat as it is drawn, frame by frame, and when. */
    private static final class Track {
        final List<double[]> at = new ArrayList<>();

        void add(Vec3 v) {
            at.add(new double[] {System.nanoTime() / 1.0E9, v.x, v.y, v.z});
        }

        /** How far from their mean place one who stands is seen at most, and how far that shifts from frame to frame. */
        String still() {
            double[] mean = new double[4];
            for (double[] a : at) for (int i = 1; i < 4; i++) mean[i] += a[i] / at.size();
            double off = 0, step = 0;
            for (int i = 0; i < at.size(); i++) {
                off = Math.max(off, apart(at.get(i), mean));
                if (i > 0) step = Math.max(step, apart(at.get(i), at.get(i - 1)));
            }
            return String.format(Locale.ROOT, "off their mean place by at most %.5f, from frame to frame by %.5f blocks", off, step);
        }

        /** How far aside of their line one who walks along the boat is seen, and how evenly they go. */
        String line() {
            double x = at.stream().mapToDouble(a -> a[1]).average().orElse(0), aside = 0, up = 0, sum = 0, squares = 0;
            int n = 0;
            for (int i = 1; i < at.size(); i++) {
                double[] a = at.get(i), b = at.get(i - 1);
                aside = Math.max(aside, Math.abs(a[1] - x));
                up = Math.max(up, Math.abs(a[2] - at.getFirst()[2]));
                double dt = a[0] - b[0];
                // Where they turn round they slow down: of the pace only what lies between counts.
                if (dt < 0.002 || a[3] < 3.4 || a[3] > 3.9) continue;
                double pace = Math.abs(a[3] - b[3]) / dt;
                sum += pace;
                squares += pace * pace;
                n++;
            }
            double mean = n == 0 ? 0 : sum / n;
            return String.format(Locale.ROOT, "aside of their line by at most %.4f, up or down by %.4f; pace %.2f, give or take %.2f blocks/s", aside, up, mean, n == 0 ? 0 : Math.sqrt(Math.max(0, squares / n - mean * mean)));
        }

        /** How far aside of where they jump one who jumps on the spot is seen, and how high that takes them. */
        String jumps() {
            double x = at.stream().mapToDouble(a -> a[1]).average().orElse(0), z = at.stream().mapToDouble(a -> a[3]).average().orElse(0), aside = 0, low = 99, high = -99;
            for (double[] a : at) {
                aside = Math.max(aside, Math.hypot(a[1] - x, a[3] - z));
                low = Math.min(low, a[2]);
                high = Math.max(high, a[2]);
            }
            return String.format(Locale.ROOT, "aside of where they jump by at most %.4f, up by %.3f blocks", aside, high - low);
        }

        /** The furthest anybody is seen to go on the boat within a twentieth of a second, and how far on the whole. */
        String goes() {
            double most = 0, all = 0;
            for (int i = 1, from = 0; i < at.size(); i++) {
                while (at.get(i)[0] - at.get(from)[0] > 0.05) from++;
                most = Math.max(most, apart(at.get(i), at.get(from)));
                all += apart(at.get(i), at.get(i - 1));
            }
            return String.format(Locale.ROOT, "goes %.1f blocks on the boat, at most %.3f of them in a twentieth of a second", all, most);
        }

        private static double apart(double[] a, double[] b) {
            return Math.sqrt((a[1] - b[1]) * (a[1] - b[1]) + (a[2] - b[2]) * (a[2] - b[2]) + (a[3] - b[3]) * (a[3] - b[3]));
        }
    }

    private static volatile Track self, other;
    /** The zombies', by their ids; and all of it as {@link DeckScript#when} has it. */
    private static final Map<Integer, Track> ZOMBIES = new HashMap<>();
    private static final List<String> KEPT = new ArrayList<>();
    private static volatile List<BoatPose> sailed;
    /** Where whoever leaves the boat is, tick by tick: the other, or this player if it is them. */
    private static volatile List<Vec3> seen;
    private static volatile boolean leaving;
    private static int behind;
    private static double furthest;

    @SubscribeEvent
    static void frame(RenderLevelStageEvent event) {
        if (!ON || event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || self == null || !(boat() instanceof CabinBoat boat)) return;
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(true);
        BoatPose drawn = boat.drawn(partial);
        self.add(drawn.in(event.getCamera().getPosition()));
        if (mate() instanceof Entity e) other.add(drawn.in(seen(e, partial)));
        for (Entity e : MC.level.entitiesForRendering()) {
            if (!(e instanceof Husk)) continue;
            Vec3 on = drawn.in(seen(e, partial));
            ZOMBIES.computeIfAbsent(e.getId(), id -> new Track()).add(on);
            KEPT.add(DeckScript.when(e.getId(), on));
        }
    }

    private static Vec3 seen(Entity e, float partial) {
        return new Vec3(Mth.lerp(partial, e.xOld, e.getX()), Mth.lerp(partial, e.yOld, e.getY()), Mth.lerp(partial, e.zOld, e.getZ()));
    }

    private static Entity mate() {
        return MC.level.players().stream().filter(p -> p != MC.player && !p.getGameProfile().getName().equals("Helmsman")).findFirst().orElse(null);
    }

    @SubscribeEvent
    static void ticked(ClientTickEvent.Post event) {
        if (!ON || sailed == null || !(boat() instanceof CabinBoat boat)) return;
        sailed.add(boat.pose());
        if (boat.behind() < 0) behind++;
        furthest = Math.max(furthest, boat.behind());
        Entity e = leaving ? MC.player : mate();
        if (e != null) seen.add(e.position());
    }

    /** What the server's script says, until it is over. */
    private static void follow() {
        String last = "";
        while (true) {
            pause(0.02);
            String cue = DeckScript.cue;
            if (cue.equals(last)) {
                if (MC.level == null) throw new IllegalStateException("thrown out: " + MC.screen);
                continue;
            }
            last = cue;
            if (cue.equals("over")) return;
            if (cue.startsWith("line ")) {
                Line.late = Integer.parseInt(cue.substring(5));
                driver = null;
                onClient(() -> {
                    MC.options.keyUp.setDown(false);
                    MC.options.keyJump.setDown(false);
                });
                continue;
            }
            String[] c = cue.split("\\|");
            measure(c[1], c[2], Integer.parseInt(c[3]), Double.parseDouble(c[4]));
        }
    }

    private static void measure(String part, String what, int who, double seconds) {
        boolean walks = what.equals("walk"), leaves = what.equals("overboard");
        boolean goes = leaves && Line.CAME.containsKey("deck_cue") && (who == 1 || MC.hasSingleplayerServer());
        boolean jumps = what.equals("jump"), sits = what.equals("sit"), doors = what.equals("doors");
        driver = walks ? pacing() : sits || doors ? null : at -> goes ? new Does(180, at.z > -9 && at.z < 0) : new Does(who == 0 ? -90 : 90, false, jumps);
        pause(0.5);
        long fixes = Line.came("boat_fix"), set = Line.came("ClientboundPlayerPositionPacket");
        onClient(() -> {
            self = new Track();
            other = new Track();
            ZOMBIES.clear();
            KEPT.clear();
            sailed = new ArrayList<>();
            seen = new ArrayList<>();
            leaving = goes;
            behind = 0;
            furthest = 0;
        });
        if (doors) swings(who, seconds - 0.5);
        else pause(seconds - 0.5);
        Track mine = self, theirs = other;
        List<BoatPose> way = sailed;
        List<Vec3> mate = seen;
        onClient(() -> {
            self = other = null;
            sailed = null;
        });
        if (mine.at.isEmpty()) {
            say("%s: no boat to be seen", part);
            return;
        }
        double slowest = 99, fastest = 0, jolt = 0, was = -1;
        for (int i = 1; i < way.size(); i++) {
            double v = 20 * Math.hypot(way.get(i).x() - way.get(i - 1).x(), way.get(i).z() - way.get(i - 1).z());
            slowest = Math.min(slowest, v);
            fastest = Math.max(fastest, v);
            if (was >= 0) jolt = Math.max(jolt, Math.abs(v - was));
            was = v;
        }
        say("%s: the boat as drawn: %.2f to %.2f blocks/s, changing by at most %.2f from tick to tick; at most %.1f ticks behind its last word, %d of %d ticks past it", part, slowest, fastest, jolt, furthest, behind, way.size());
        if (!leaves) say("%s: own view: %s", part, walks ? mine.line() : jumps ? mine.jumps() : mine.still());
        if (!leaves && !theirs.at.isEmpty()) say("%s: the other: %s", part, walks ? theirs.line() : jumps ? theirs.jumps() : theirs.still());
        if (what.equals("zombies")) {
            ZOMBIES.forEach((id, track) -> say("%s: zombie %d: %s; %s", part, id, track.goes(), track.still()));
            DeckScript.write(part + "_" + MC.getUser().getName(), KEPT);
        }
        say("%s: set right by the server %d times aboard, %d in the world", part, Line.came("boat_fix") - fixes, Line.came("ClientboundPlayerPositionPacket") - set);
        if (goes) say("%s: went over the stern: now %s, %s", part, Aboard.boat(MC.player) == null ? "on no boat" : "still aboard", MC.player.isInWater() ? "in the water" : "dry");
        if (leaves) overboard(part, goes ? "they" : "the other", mate);
        shot(part);
    }

    /** The one works the aft door by the use key, the crosshair on it; both count what they see of it, and as whom the crosshair has it. */
    private static void swings(int who, double seconds) {
        int turns = 0, clicks = 0;
        boolean was = MC.submit(() -> boat().on(BoatShape.Fixture.DOOR_AFT)).join();
        StringBuilder missed = new StringBuilder();
        long until = System.nanoTime() + (long) (seconds * 1.0E9);
        for (int i = 0; System.nanoTime() < until; i++) {
            if (who == 0 && i % 15 == 5 && until - System.nanoTime() > 2.0E9) {
                boolean open = was;
                onClient(() -> {
                    // On the leaf while it is shut, on the frame beside it once it is open.
                    MC.player.setYRot((float) boat().pose().yaw() + (open ? 151 : 180));
                    MC.player.setXRot(20);
                });
                pause(0.15);
                String hits = MC.submit(() -> MC.hitResult instanceof EntityHitResult e && BoatAim.of(e) instanceof BoatShape.Aim aim ? aim.fixture().name() : String.valueOf(MC.hitResult.getType())).join();
                if (!hits.equals("DOOR_AFT")) missed.append(' ').append(open ? "open:" : "shut:").append(hits);
                onClient(() -> KeyMapping.click(MC.options.keyUse.getKey()));
                clicks++;
            }
            pause(0.1);
            boolean now = MC.submit(() -> boat().on(BoatShape.Fixture.DOOR_AFT)).join();
            if (now != was) turns++;
            was = now;
        }
        say("doors: used the aft door %d times%s; saw it go %d times, and it is %s", clicks, missed.isEmpty() ? "" : ", the crosshair was elsewhere:" + missed, turns, was ? "open" : "shut");
    }

    /** How {@code who} goes as they leave the boat and it sails off: the farthest in a tick, and the most their speed changed. */
    private static void overboard(String part, String who, List<Vec3> at) {
        double most = 0, jolt = 0;
        int when = 0;
        for (int i = 2; i < at.size(); i++) {
            most = Math.max(most, at.get(i).distanceTo(at.get(i - 1)));
            double by = at.get(i).subtract(at.get(i - 1)).subtract(at.get(i - 1).subtract(at.get(i - 2))).horizontalDistance();
            if (by > jolt) when = i;
            jolt = Math.max(jolt, by);
        }
        say("%s: %s go at most %.2f blocks in a tick; the speed changes by at most %.2f blocks a tick, at tick %d of %d", part, who, most, jolt, when, at.size());
        StringBuilder steps = new StringBuilder();
        for (int i = 1; i < at.size(); i++) steps.append(String.format(Locale.ROOT, " %.2f", at.get(i).subtract(at.get(i - 1)).horizontalDistance()));
        say("%s: from %s to %s, tick by tick:%s", part, at.getFirst(), at.getLast(), steps);
    }

    private static void shot(String name) {
        onClient(() -> Screenshot.grab(MC.gameDirectory, "deck_" + (SCENES.equals("deck_join") ? MC.getUser().getName() + "_" : "") + name.replaceAll("[^A-Za-z0-9]+", "_") + ".png", MC.getMainRenderTarget(), m -> {}));
    }

    // ---- Pictures.

    private static Vec3 at;

    private static void hull() {
        MinecraftServer server = MC.getSingleplayerServer();
        ServerLevel level = server.overworld();
        CabinBoat boat = server.submit(() -> {
            ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
            player.setGameMode(GameType.CREATIVE);
            player.teleportTo(level, at.x, at.y + 3, at.z + 10, 0, 0);
            return Boats.launch(level, at, 0).orElseThrow();
        }).join();
        until("the boat", 60, () -> boat() != null);
        pause(3);
        onClient(() -> MC.options.hideGui = true);
        server.submit(() -> {
            boat.locker(BoatShape.Fixture.LOCKER_TOOLS).setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_INGOT, 12));
            boat.hull(120);
        }).join();
        pause(1);
        outside(server, boat, "battered", new Vec3(8.5, 2.2, 5));
        server.submit(() -> boat.hull(50)).join();
        pause(3);
        outside(server, boat, "holed", new Vec3(9, 1.6, 7));
        server.submit(() -> boat.hull(0)).join();
        pause(1.5);
        outside(server, boat, "sinking", new Vec3(9, 3, 7));
        pause(2.5);
        outside(server, boat, "crate", new Vec3(5, 3.5, 5));
        until("her end", 60, () -> boat() == null);
        CabinBoat wreck = server.submit(() -> Boats.launch(level, at, 0, 10, 0, true).orElseThrow()).join();
        until("the wreck", 60, () -> boat() != null);
        pause(2);
        outside(server, wreck, "wreck", new Vec3(9, 2.2, 7));
        outside(server, wreck, "wreck_over", new Vec3(5, 8, -9));
        picture(server, wreck, "wreck_deck", new Vec3(-1.4, BoatShape.DECK, -5.4), -28, 24);
        picture(server, wreck, "wreck_cabin", new Vec3(-0.4, BoatShape.DECK, -1.7), -32, 12);
    }

    private static void look() {
        MinecraftServer server = MC.getSingleplayerServer();
        ServerLevel level = server.overworld();
        CabinBoat boat = server.submit(() -> {
            ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
            player.setGameMode(GameType.CREATIVE);
            player.teleportTo(level, at.x, at.y + 3, at.z + 10, 0, 0);
            shore(level);
            return Boats.launch(level, at, 0).orElseThrow();
        }).join();
        until("the boat", 60, () -> boat() != null);
        pause(3);
        onClient(() -> MC.options.hideGui = true);
        ServerPlayer mate = server.submit(() -> BoatTests.hears(TestPlayers.join(level, "Mate", p -> {}))).join();
        server.submit(() -> Carrying.put(mate, boat, new Vec3(1.1, BoatShape.DECK, 3.5), 150)).join();
        outside(server, boat, "shore", new Vec3(8.5, 1.5, 9.5));
        outside(server, boat, "side", new Vec3(-13, 2.6, 0.5));
        outside(server, boat, "stern", new Vec3(-6.5, 3.6, -9.5));
        outside(server, boat, "over", new Vec3(5, 10, -6));
        picture(server, boat, "foredeck", new Vec3(0.9, BoatShape.DECK, 3.1), 14, 24);
        picture(server, boat, "afterdeck_shut", new Vec3(-1.4, BoatShape.DECK, -5.4), -28, 14);
        works(boat, "aft door", new Vec3(0, BoatShape.DECK, -3.6), 0, 5, BoatShape.Fixture.DOOR_AFT);
        works(boat, "fore door", new Vec3(1.4, BoatShape.DECK, 1), 0, 5, BoatShape.Fixture.DOOR_FORE);
        picture(server, boat, "afterdeck", new Vec3(-1.4, BoatShape.DECK, -5.4), -28, 14);
        server.submit(() -> boat.seats().stream().filter(seat -> seat.place() == BoatShape.Place.BENCH_3).forEach(seat -> seat.interact(mate, InteractionHand.MAIN_HAND))).join();
        drives(server, boat);
        picture(server, boat, "cabin", new Vec3(-0.4, BoatShape.DECK, -1.7), -32, 12);
        picture(server, boat, "cabin_aft", new Vec3(1, BoatShape.DECK, 2.1), 160, 14);
        sails(server, boat);
        server.submit(() -> {
            level.setWeatherParameters(0, 100000, true, false);
            boat.set(BoatShape.Fixture.LAMP, true);
            boat.set(BoatShape.Fixture.LIGHTS, true);
        }).join();
        pause(8);
        picture(server, boat, "rain_deck", new Vec3(-1.4, BoatShape.DECK, -5.4), -28, 8);
        onClient(() -> say("rained on: in the cabin %s, on the deck %s", rains(boat(), 0), rains(boat(), -5)));
        server.submit(() -> {
            level.setWeatherParameters(100000, 0, false, false);
            level.setDayTime(13300);
        }).join();
        pause(8);
        outside(server, boat, "dusk", new Vec3(8.5, 2.4, 8));
        server.submit(() -> level.setDayTime(18000)).join();
        pause(2);
        outside(server, boat, "night", new Vec3(-7.5, 2.6, 8.5));
        picture(server, boat, "night_cabin", new Vec3(-0.4, BoatShape.DECK, -1.7), -32, 12);
        server.submit(() -> boat.set(BoatShape.Fixture.LAMP, false)).join();
        picture(server, boat, "night_cabin_dark", new Vec3(-0.4, BoatShape.DECK, -1.7), -32, 12);
        server.submit(() -> server.getPlayerList().remove(mate)).join();
    }

    /** Zombies at the boat, as {@link Boarder} steers them: at her side from outside, half over it, and from within as they come. */
    private static void board() {
        MinecraftServer server = MC.getSingleplayerServer();
        ServerLevel level = server.overworld();
        CabinBoat boat = server.submit(() -> {
            ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
            player.setGameMode(GameType.CREATIVE);
            player.teleportTo(level, at.x, at.y + 3, at.z + 10, 0, 0);
            return Boats.launch(level, at, 0).orElseThrow();
        }).join();
        until("the boat", 60, () -> boat() != null);
        pause(3);
        onClient(() -> MC.options.hideGui = true);
        server.submit(() -> {
            Boarder.puts(level, boat.pose().out(new Vec3(-3, -0.6, 3.6)), 0, null);
            Boarder.puts(level, boat.pose().out(new Vec3(-3, -0.6, 0.6)), 0, null);
            Boarder.puts(level, boat.pose().out(new Vec3(-3, -0.6, -4.6)), 17, null);
        }).join();
        pause(4);
        outside(server, boat, "side", new Vec3(-11, 0.8, -1.5));
        outside(server, boat, "bow", new Vec3(-7.5, 1.4, 9));
        outside(server, boat, "quarter", new Vec3(-6.5, 1.8, -9));
        picture(server, boat, "over", new Vec3(0.2, BoatShape.DECK, -3.1), 118, 14);
        server.submit(() -> {
            level.getEntitiesOfClass(Husk.class, boat.getBoundingBox().inflate(16)).forEach(Entity::discard);
            boat.set(BoatShape.Fixture.DOOR_AFT, true);
            boat.set(BoatShape.Fixture.LAMP, true);
            boat.set(BoatShape.Fixture.ENGINE, true);
        }).join();
        // Under way, turning: to whoever stands by the wheel.
        ServerPlayer helmsman = server.submit(() -> {
            ServerPlayer it = BoatTests.hears(TestPlayers.join(level, "Helmsman", p -> {}));
            Carrying.put(it, boat, new Vec3(-0.9, BoatShape.DECK, 0.5), 0);
            boat.seats().stream().filter(seat -> seat.place() == BoatShape.Place.HELM).forEach(seat -> seat.interact(it, InteractionHand.MAIN_HAND));
            Carrying.put(server.getPlayerList().getPlayers().getFirst(), boat, new Vec3(0.8, BoatShape.DECK, 1.7), 180);
            return it;
        }).join();
        for (int i = 0; i < 50; i++) {
            server.submit(() -> helmsman.setPlayerInput(-1, 1, false, false)).join();
            pause(0.1);
        }
        onClient(() -> {
            MC.player.setYRot((float) boat().pose().yaw() + 170);
            MC.player.setXRot(6);
        });
        server.submit(() -> {
            Vec3 middle = new Vec3(0.2, BoatShape.DECK, 0.9);
            Boarder.puts(level, boat.pose().out(new Vec3(3, -0.6, -2.8)), Boarder.CLIMBS, () -> boat.pose().out(middle));
            Boarder.puts(level, boat.pose().out(new Vec3(-3, -0.6, -4.6)), Boarder.CLIMBS, () -> boat.pose().out(middle));
        }).join();
        for (int i = 0; i < 16; i++) {
            pause(0.4);
            shot("comes_" + (char) ('a' + i));
        }
        say("under way: %.1f blocks/s", boat.speed() * 20);
        server.submit(() -> server.getPlayerList().remove(helmsman)).join();
    }

    /** The infected at the boat, each doing what it does by itself: somebody stands aboard, and there is a noise there. */
    private static void companions() {
        MinecraftServer server = MC.getSingleplayerServer();
        ServerLevel level = server.overworld();
        CabinBoat boat = server.submit(() -> {
            ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
            player.teleportTo(level, at.x, at.y + 3, at.z + 10, 0, 0);
            CabinBoat it = Boats.launch(level, at, 0).orElseThrow();
            it.set(BoatShape.Fixture.LAMP, true);
            return it;
        }).join();
        until("the boat", 60, () -> boat() != null);
        pause(2);
        server.submit(() -> {
            // They are only to be found on firm ground.
            ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
            BlockPos ground = BlockPos.containing(at).offset(-20, 0, 0);
            for (BlockPos p : BlockPos.betweenClosed(ground.offset(-6, 0, -6), ground.offset(6, 0, 6))) level.setBlockAndUpdate(p, Blocks.STONE.defaultBlockState());
            player.teleportTo(level, ground.getX() + 0.5, ground.getY() + 1, ground.getZ() + 0.5, 0, 0);
        }).join();
        pause(2);
        server.submit(() -> {
            ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
            AboardScenes.crew(player);
            // In the water abeam, one behind the other.
            double off = 4;
            for (var her : level.getEntities((Entity) null, new AABB(player.blockPosition()).inflate(12), e -> e.getType().builtInRegistryHolder().key().location().getNamespace().equals("apoc_companion"))) {
                Vec3 to = boat.pose().out(new Vec3(-off, -0.6, -3.4));
                her.teleportTo(to.x, to.y, to.z);
                off += 2.2;
            }
            Carrying.put(player, boat, new Vec3(0, BoatShape.DECK, -4.8), 105);
        }).join();
        onClient(() -> {
            MC.options.hideGui = true;
            MC.player.setYRot(105);
            MC.player.setXRot(18);
        });
        films("aboard", 30, 0.25);
        pause(12);
        onClient(() -> say("%s", MC.level.getEntitiesOfClass(Mob.class, MC.player.getBoundingBox().inflate(16)).stream().map(e -> e.getName().getString() + " in " + e.getVehicle()).toList()));
        picture(server, boat, "bench", new Vec3(-1.6, BoatShape.DECK, -1), -72, 12);
        picture(server, boat, "bench_aft", new Vec3(-0.6, BoatShape.DECK, 2), -140, 14);
    }

    private static void infected() {
        MinecraftServer server = MC.getSingleplayerServer();
        ServerLevel level = server.overworld();
        CabinBoat boat = server.submit(() -> {
            ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
            player.setGameMode(GameType.CREATIVE);
            player.teleportTo(level, at.x, at.y + 3, at.z + 10, 0, 0);
            CabinBoat it = Boats.launch(level, at, 0).orElseThrow();
            it.set(BoatShape.Fixture.LAMP, true);
            return it;
        }).join();
        until("the boat", 60, () -> boat() != null);
        pause(3);
        onClient(() -> MC.options.hideGui = true);
        ServerPlayer mate = server.submit(() -> {
            ServerPlayer it = BoatTests.hears(TestPlayers.join(level, "Mate", p -> {}));
            hardy(it);
            Carrying.put(it, boat, new Vec3(0, BoatShape.DECK, -3.2), 90);
            return it;
        }).join();
        // Two that hang there with the one arm they have, and one that climbs beside them.
        camera(server, boat, new Vec3(-6.4, 1.2, -8.6), new Vec3(-1.6, 0.6, -3), 48);
        server.submit(() -> {
            for (Vec3 to : List.of(new Vec3(-2.95, -0.6, -1.4), new Vec3(-2.9, -0.6, 0.6))) InfectedAboardTests.loses(InfectedAboardTests.puts(level, "sunken", boat.pose().out(to)), "LEFT_ARM");
            InfectedAboardTests.puts(level, "sunken", boat.pose().out(new Vec3(-2.8, -0.6, -4.4)));
        }).join();
        noise(server, boat);
        pause(1.5);
        shot("side");
        pause(1);
        films("climb", 22, 0.12);
        clear(server, boat);
        // A quay to port, and one that comes over from there.
        server.submit(() -> {
            BlockPos sea = BlockPos.containing(at);
            for (int x = 3; x < 9; x++) for (int z = -9; z < 6; z++) for (int y = -3; y <= 1; y++) level.setBlock(sea.offset(x, y, z), Blocks.STONE_BRICKS.defaultBlockState(), Block.UPDATE_CLIENTS);
        }).join();
        camera(server, boat, new Vec3(2.2, 1.6, -11), new Vec3(2.4, 1, -4), 48);
        server.submit(() -> {
            InfectedAboardTests.puts(level, "shambler", boat.pose().out(new Vec3(6, 1.2, -4)));
        }).join();
        films("quay", 60, 0.1);
        clear(server, boat);
        // At the shut door, from the cabin.
        server.submit(() -> {
            Carrying.put(mate, boat, new Vec3(1.2, BoatShape.DECK, 1.9), 180);
            Carrying.put(server.getPlayerList().getPlayers().getFirst(), boat, new Vec3(-0.5, BoatShape.DECK, 1.2), 180);
        }).join();
        pause(1);
        onClient(() -> {
            MC.options.fov().set(60);
            MC.player.setYRot((float) boat().pose().yaw() + 176);
            MC.player.setXRot(4);
        });
        server.submit(() -> {
            InfectedAboardTests.puts(level, "shambler", boat.pose().out(new Vec3(-0.6, BoatShape.DECK, -5)));
            InfectedAboardTests.puts(level, "sunken", boat.pose().out(new Vec3(0.8, BoatShape.DECK, -5)));
        }).join();
        noise(server, boat);
        pause(3);
        films("door", 12, 0.5);
        clear(server, boat);
        // A floater drifts up against her.
        camera(server, boat, new Vec3(-7.5, 1.6, 5.5), new Vec3(-2, 0.2, 0.6), 60);
        server.submit(() -> InfectedAboardTests.puts(level, "floater", boat.pose().out(new Vec3(-3.9, -0.4, 1)))).join();
        pause(0.4);
        shot("floater_before");
        server.submit(() -> level.getEntitiesOfClass(Mob.class, boat.getBoundingBox().inflate(24)).forEach(one -> one.moveTo(one.getX() + 0.9, one.getY(), one.getZ()))).join();
        films("floater", 14, 0.1);
        // Away from the quay, over a bed that is not too deep: a hauler before her, and she comes at full speed.
        ServerPlayer helmsman = server.submit(() -> {
            BlockPos sea = BlockPos.containing(at);
            for (int x = -60; x < -10; x++) for (int z = -20; z < 50; z++) level.setBlock(sea.offset(x, -6, z), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
            boat.put(new BoatPose(boat.getX() - 34, boat.getY(), boat.getZ() - 12, 0));
            boat.set(BoatShape.Fixture.ENGINE, true);
            ServerPlayer it = BoatTests.hears(TestPlayers.join(level, "Helmsman", p -> {}));
            hardy(it);
            Carrying.put(it, boat, new Vec3(-0.9, BoatShape.DECK, 0.5), 0);
            boat.seats().stream().filter(seat -> seat.place() == BoatShape.Place.HELM).forEach(seat -> seat.interact(it, InteractionHand.MAIN_HAND));
            return it;
        }).join();
        pause(2);
        Mob hauler = server.submit(() -> InfectedAboardTests.puts(level, "hauler", boat.pose().out(new Vec3(4, -5, 24)))).join();
        double[] far = {0};
        for (int i = 0; i < 130; i++) {
            server.submit(() -> {
                helmsman.setPlayerInput(0, 1, false, false);
                if (boat.labours()) far[0] = Math.max(far[0], boat.position().distanceTo(hauler.position().add(0, 1.55, 0)));
            }).join();
            pause(0.1);
        }
        say("on the hauler's chain: at most %.2f blocks from him, now at %.2f blocks/s", far[0], boat.speed() * 20);
        // From beside the chain, under water: he on the bed, she over him.
        onClient(() -> MC.player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, MobEffectInstance.INFINITE_DURATION, 0, false, false)));
        Vec3 he = boat.pose().in(hauler.position()), middle = he.scale(0.5), aside = new Vec3(-he.z, 0, he.x).normalize();
        camera(server, boat, new Vec3(middle.x, -3.2, middle.z).add(aside.scale(7.5)), new Vec3(middle.x, -1.8, middle.z), 80);
        films("chain", 6, 0.2);
        server.submit(() -> {
            level.getEntities((Entity) null, boat.getBoundingBox().inflate(16), e -> e.getType().toString().endsWith("anchor")).forEach(e -> java.util.Arrays.stream(e.getParts()).filter(Entity::isPickable).findFirst().ifPresent(part -> part.hurt(level.damageSources().generic(), 20)));
        }).join();
        for (int i = 0; i < 50; i++) {
            server.submit(() -> helmsman.setPlayerInput(0, 1, false, false)).join();
            pause(0.1);
        }
        say("with that struck through: %.2f blocks/s", boat.speed() * 20);
        server.submit(() -> {
            server.getPlayerList().remove(helmsman);
            server.getPlayerList().remove(mate);
        }).join();
    }

    /** Twelve for somebody aboard, she lying still in open water eight blocks deep. */
    private static void horde() {
        MinecraftServer server = MC.getSingleplayerServer();
        ServerLevel level = server.overworld();
        CabinBoat boat = server.submit(() -> {
            ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
            player.setGameMode(GameType.CREATIVE);
            player.teleportTo(level, at.x, at.y + 3, at.z + 10, 0, 0);
            BlockPos sea = BlockPos.containing(at);
            for (int x = -46; x <= 46; x++) for (int z = -46; z <= 46; z++) level.setBlock(sea.offset(x, -8, z), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
            return Boats.launch(level, at, 0).orElseThrow();
        }).join();
        until("the boat", 60, () -> boat() != null);
        onClient(() -> MC.options.hideGui = true);
        server.submit(() -> {
            ServerPlayer mate = BoatTests.hears(TestPlayers.join(level, "Mate", p -> {}));
            hardy(mate);
            Carrying.put(mate, boat, new Vec3(0.4, BoatShape.DECK, -4.4), 180);
        }).join();
        camera(server, boat, new Vec3(-6.5, 3.2, -9.5), new Vec3(-0.6, 0.2, -3), 60);
        server.submit(() -> {
            ServerPlayer mate = server.getPlayerList().getPlayers().getLast();
            GameRules.BooleanValue spawning = level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING);
            spawning.set(true, server);
            boolean comes = HordeService.get().request(level, new HordeService.Request(mate.blockPosition(), 12, 1, Optional.empty(), ApocArk.id("test")), List.of(mate.getUUID())).isPresent();
            spawning.set(false, server);
            say("a horde comes: %s", comes);
        }).join();
        for (int i = 0; i < 40; i++) {
            pause(0.9);
            shot("horde_" + (char) ('a' + i / 10) + i % 10);
        }
    }

    /** Nothing hurts them, and yet they are somebody to go for. */
    private static void hardy(ServerPlayer player) {
        player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, MobEffectInstance.INFINITE_DURATION, 4, false, false));
    }

    private static void noise(MinecraftServer server, CabinBoat boat) {
        pause(0.2);
        server.submit(() -> NoiseEvent.post(server.overworld(), boat.position(), 48, ApocArk.id("test"), null)).join();
    }

    /** The camera at {@code out} in the boat's space, looking at {@code to} there. */
    private static void camera(MinecraftServer server, CabinBoat boat, Vec3 out, Vec3 to, int wide) {
        server.submit(() -> {
            ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
            Vec3 from = boat.pose().out(out), way = boat.pose().out(to).subtract(from.add(0, 1.6, 0));
            player.teleportTo(server.overworld(), from.x, from.y, from.z, (float) (Mth.atan2(-way.x, way.z) * Mth.RAD_TO_DEG), (float) (-Mth.atan2(way.y, way.horizontalDistance()) * Mth.RAD_TO_DEG));
        }).join();
        onClient(() -> MC.options.fov().set(wide));
        pause(3);
    }

    private static void films(String name, int pictures, double every) {
        for (int i = 0; i < pictures; i++) {
            shot(name + "_" + (char) ('a' + i / 10) + i % 10);
            pause(every);
        }
    }

    private static void clear(MinecraftServer server, CabinBoat boat) {
        server.submit(() -> server.overworld().getEntitiesOfClass(Mob.class, boat.getBoundingBox().inflate(24)).forEach(Entity::discard)).join();
        pause(0.5);
    }

    /** A strip of sand and grass to port, to look from. */
    private static void shore(ServerLevel level) {
        BlockPos sea = BlockPos.containing(at);
        for (int x = 8; x < 40; x++) {
            for (int z = -40; z < 48; z++) {
                int up = Math.min(3, (x - 8 + (int) (2 * Math.sin(z * 0.35))) / 3);
                for (int y = -6; y <= up; y++) level.setBlock(sea.offset(x, y, z), (y == up && up > 1 ? Blocks.GRASS_BLOCK : up > 1 && y < up - 1 ? Blocks.STONE : Blocks.SAND).defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
    }

    /** What is to be seen of the boat from {@code out} in its space. */
    private static void outside(MinecraftServer server, CabinBoat boat, String name, Vec3 out) {
        server.submit(() -> {
            ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
            Vec3 from = boat.pose().out(out), to = boat.pose().out(new Vec3(0, 1.6, 0)).subtract(from.add(0, 1.6, 0));
            player.teleportTo(server.overworld(), from.x, from.y, from.z, (float) (Mth.atan2(-to.x, to.z) * Mth.RAD_TO_DEG), (float) (-Mth.atan2(to.y, to.horizontalDistance()) * Mth.RAD_TO_DEG));
        }).join();
        int wide = MC.options.fov().get();
        onClient(() -> MC.options.fov().set(48));
        pause(3);
        shot(name);
        onClient(() -> MC.options.fov().set(wide));
        pause(1);
    }

    /** Under way, from behind: as whoever stands at the stern is seen in the third person, but they are not to be seen. */
    private static void sails(MinecraftServer server, CabinBoat boat) {
        ServerPlayer helmsman = server.submit(() -> {
            ServerPlayer it = BoatTests.hears(TestPlayers.join(server.overworld(), "Helmsman", p -> {}));
            Carrying.put(it, boat, new Vec3(-0.9, BoatShape.DECK, 0.5), 0);
            boat.seats().stream().filter(seat -> seat.place() == BoatShape.Place.HELM).forEach(seat -> seat.interact(it, InteractionHand.MAIN_HAND));
            boat.set(BoatShape.Fixture.ENGINE, true);
            ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
            player.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, -1, 0, false, false));
            Carrying.put(player, boat, new Vec3(-0.9, BoatShape.DECK, -5.4), 0);
            return it;
        }).join();
        for (int i = 0; i < 60; i++) {
            server.submit(() -> helmsman.setPlayerInput(0, 1, false, false)).join();
            pause(0.1);
        }
        onClient(() -> {
            MC.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            MC.player.setYRot((float) boat().pose().yaw() - 8);
            MC.player.setXRot(14);
        });
        pause(0.5);
        shot("under_way");
        pause(1);
        onClient(() -> {
            say("under way: %.1f blocks/s", boat.speed() * 20);
            MC.options.setCameraType(CameraType.FIRST_PERSON);
        });
        server.submit(() -> {
            helmsman.setPlayerInput(0, 0, false, false);
            server.getPlayerList().getPlayers().getFirst().removeEffect(MobEffects.INVISIBILITY);
            boat.put(new BoatPose(at.x, boat.pose().y(), at.z, 0));
            server.getPlayerList().remove(helmsman);
        }).join();
        pause(3);
    }

    /** The player uses {@code fixture} by the use key, from {@code local}, and it goes. */
    private static void works(CabinBoat boat, String what, Vec3 local, float yaw, float pitch, BoatShape.Fixture fixture) {
        MinecraftServer server = MC.getSingleplayerServer();
        boolean was = server.submit(() -> {
            Carrying.put(server.getPlayerList().getPlayers().getFirst(), boat, local, yaw);
            return boat.on(fixture);
        }).join();
        pause(1);
        clicks(boat, what, yaw, pitch, fixture, was);
    }

    private static void clicks(CabinBoat boat, String what, float yaw, float pitch, BoatShape.Fixture fixture, boolean was) {
        onClient(() -> {
            MC.player.setYRot((float) boat().pose().yaw() + yaw);
            MC.player.setXRot(pitch);
        });
        pause(0.3);
        onClient(() -> {
            say("%s: the crosshair is on %s", what, MC.hitResult instanceof EntityHitResult e && BoatAim.of(e) instanceof BoatShape.Aim aim ? aim.fixture() : MC.hitResult.getType());
            KeyMapping.click(MC.options.keyUse.getKey());
        });
        pause(1);
        say("%s: it was %s, and is %s for the server, %s for the client", what, was, boat.on(fixture), MC.submit(() -> boat().on(fixture)).join());
    }

    private static boolean rains(CabinBoat boat, double z) {
        return MC.level.isRainingAt(net.minecraft.core.BlockPos.containing(boat.pose().out(new Vec3(0, BoatShape.DECK + 1, z))));
    }

    /** The player clicks the helm's seat, steers with the keys, and gets up again. */
    private static void drives(MinecraftServer server, CabinBoat boat) {
        server.submit(() -> Carrying.put(server.getPlayerList().getPlayers().getFirst(), boat, new Vec3(-0.9, BoatShape.DECK, 0.5), 0)).join();
        pause(1);
        onClient(() -> MC.player.setXRot(55));
        pause(0.5);
        onClient(() -> KeyMapping.click(MC.options.keyUse.getKey()));
        until("a seat at the helm", 10, () -> MC.player.getVehicle() instanceof BoatSeat);
        pause(0.5);
        clicks(boat, "engine", -27, 19, BoatShape.Fixture.ENGINE, false);
        clicks(boat, "lamp", -32, 36, BoatShape.Fixture.LAMP, false);
        clicks(boat, "lamp again", -32, 36, BoatShape.Fixture.LAMP, true);
        clicks(boat, "lights", 33, 35, BoatShape.Fixture.LIGHTS, false);
        clicks(boat, "lights again", 33, 35, BoatShape.Fixture.LIGHTS, true);
        shot("helm_down");
        onClient(() -> {
            MC.options.hideGui = false;
            MC.player.setYRot((float) boat().pose().yaw() - 27);
            MC.player.setXRot(19);
        });
        pause(1);
        shot("helm_hint");
        onClient(() -> {
            MC.options.hideGui = true;
            MC.player.setYRot((float) boat().pose().yaw());
            MC.player.setXRot(8);
        });
        pause(1);
        shot("helm");
        onClient(() -> {
            MC.options.keyUp.setDown(true);
            MC.options.keyRight.setDown(true);
        });
        pause(4);
        onClient(() -> say("at the helm: with ahead and starboard held for 4 s it goes at %.1f blocks/s, and has turned to %.0f degrees", boat.speed() * 20, boat.pose().yaw()));
        onClient(() -> {
            MC.options.keyUp.setDown(false);
            MC.options.keyRight.setDown(false);
            MC.options.keyShift.setDown(true);
        });
        until("getting up", 10, () -> MC.player.getVehicle() == null);
        onClient(() -> MC.options.keyShift.setDown(false));
        pause(8);
        onClient(() -> say("got up at %s, aboard %s; the boat goes at %.1f blocks/s", boat().pose().in(MC.player.position()), Aboard.boat(MC.player) != null, boat.speed() * 20));
    }

    /** What the player sees from {@code local}. */
    private static void picture(MinecraftServer server, CabinBoat boat, String name, Vec3 local, float yaw, float pitch) {
        server.submit(() -> Carrying.put(server.getPlayerList().getPlayers().getFirst(), boat, local, yaw)).join();
        pause(1);
        onClient(() -> {
            MC.player.setYRot((float) boat().pose().yaw() + yaw);
            MC.player.setXRot(pitch);
        });
        pause(3);
        shot(name);
        pause(1);
    }
}

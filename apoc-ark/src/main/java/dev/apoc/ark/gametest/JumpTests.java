package dev.apoc.ark.gametest;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.ArkMilestones;
import dev.apoc.ark.landing.Jumps;
import dev.apoc.ark.landing.LandingArea;
import dev.apoc.ark.landing.PodLaunches;
import dev.apoc.ark.protect.FreeBuildZone;
import dev.apoc.ark.ship.ArkDimension;
import dev.apoc.ark.ship.ArkHull;
import dev.apoc.ark.ship.ArkPlace;
import dev.apoc.ark.travel.Companions;
import dev.apoc.ark.voyage.ArkVoyage;
import dev.apoc.ark.voyage.VoyagePlan;
import dev.apoc.ark.voyage.Voyages;
import dev.apoc.lib.attach.TravelPermit;
import dev.apoc.lib.event.LandingEvent;
import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.map.ShardPos;
import dev.apoc.map.TerrainAccessEvent;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.ChannelAttributes;

/**
 * Jumping off the ark (decision 70), in two batches: moored ({@value #MOORED}) and under way ({@value #UNDER_WAY}, a
 * batch of its own: one voyage at a time). The nether stands in for the ark, with the placeholder hull on it; the
 * surface is the flat test overworld, the ark anchored by its east edge, so a jump off that side comes down past the
 * world border. {@code [ark] jumpDepth} is {@value #DEPTH}, not the default, so a line that ignores the config shows.
 * Each test puts players of its own below the hull (players made here do not move by themselves, so they stay where
 * they are put) and looks at where they come down.
 */
@GameTestHolder(ApocArk.MODID)
@PrefixGameTestTemplate(false)
public final class JumpTests {
    private static final String ROOM = "gametest/room";
    static final String MOORED = "apoc_ark.jump", UNDER_WAY = "apoc_ark.jump_under_way";
    private static final int DEPTH = 10, RADIUS = 32;
    /** The anchor: as far east as a landing area of {@link #RADIUS} goes, its east edge the world's. */
    private static final int ANCHOR_X = LandingArea.WORLD_EDGE - RADIUS, ANCHOR_Z = 1000;
    /** Voyages that set off at once, fast. */
    private static final ArkConfig.Voyage AT_ONCE = new ArkConfig.Voyage(0, 100, 600, 16);
    /** How long a voyage has been under way when someone jumps: far enough for the ark to seem to have moved. */
    private static final int UNDER_WAY_TICKS = 100;

    private JumpTests() {}

    // ---- Each batch: the nether is the ark, with its hull, by the world's edge; nothing kept from another voyage.

    private static void setUp(ServerLevel level, @Nullable ArkConfig.Voyage voyage) {
        MinecraftServer server = level.getServer();
        ArkConfig.override(new ArkConfig.Rules(Set.of(Level.NETHER), false, true, List.of(new FreeBuildZone(Level.NETHER, 0, 0, 20))));
        ArkConfig.overrideShip(ArkConfig.Ship.DEFAULT.inDimension(Level.NETHER).over(Level.OVERWORLD, ANCHOR_X, ANCHOR_Z, RADIUS));
        ArkConfig.overridePregen(ArkConfig.Pregen.OFF);
        ArkConfig.overrideVoyage(voyage);
        ArkConfig.overrideJumpDepth(DEPTH);
        ArkVoyage.get(server).forget();
        if (!ArkHull.place(server)) throw new IllegalStateException("could not place the hull in the stand-in ark");
    }

    private static void tearDown(ServerLevel level) {
        ArkVoyage.get(level.getServer()).forget();
        ArkConfig.overrideJumpDepth(null);
        ArkConfig.overrideVoyage(null);
        ArkConfig.overridePregen(null);
        ArkConfig.overrideShip(null);
        ArkConfig.override(null);
    }

    @BeforeBatch(batch = MOORED)
    public static void beforeMoored(ServerLevel level) {
        setUp(level, null);
    }

    @AfterBatch(batch = MOORED)
    public static void afterMoored(ServerLevel level) {
        tearDown(level);
    }

    @BeforeBatch(batch = UNDER_WAY)
    public static void beforeUnderWay(ServerLevel level) {
        setUp(level, AT_ONCE);
    }

    @AfterBatch(batch = UNDER_WAY)
    public static void afterUnderWay(ServerLevel level) {
        tearDown(level);
    }

    // ---- Helpers.

    private static ServerLevel ark(GameTestHelper h) {
        ServerLevel ark = ArkDimension.level(h.getLevel().getServer());
        if (ark == null) throw new IllegalStateException("no ark dimension");
        return ark;
    }

    private static ArkPlace place(GameTestHelper h) {
        return ArkPlace.current(h.getLevel().getServer()).orElseThrow(() -> new IllegalStateException("the ark is over nothing"));
    }

    /** The height feet must go below to be taken down: {@value #DEPTH} below the bottom of the hull. */
    private static int line(GameTestHelper h) {
        int line = ArkHull.box(h.getLevel().getServer()).orElseThrow().minY() - DEPTH;
        if (line < ark(h).getMinBuildHeight()) throw new IllegalStateException("the hull is too low for these tests");
        return line;
    }

    /** {@code dx, dz} from the hull's bottom middle, {@code y} up from the world's bottom, aboard. */
    private static Vec3 aboard(GameTestHelper h, double dx, double y, double dz) {
        BlockPos hull = place(h).hull();
        return new Vec3(hull.getX() + dx, y, hull.getZ() + dz);
    }

    /** Where someone aboard at {@code at} is seen to be over the surface, the hull's middle over {@code over}. */
    private static Vec3 seenAt(GameTestHelper h, Vec3 at, Vec3 over) {
        BlockPos hull = place(h).hull();
        return new Vec3(at.x - hull.getX() + over.x, at.y - hull.getY() + over.y, at.z - hull.getZ() + over.z);
    }

    /** Where someone aboard at {@code at} is seen to be over the surface, the ark moored. */
    private static Vec3 seenAt(GameTestHelper h, Vec3 at) {
        return seenAt(h, at, Vec3.atLowerCornerOf(place(h).over()));
    }

    /** A survival player of their own, put in the stand-in ark at {@code at}, facing {@code yaw} and {@code pitch}. */
    private static ServerPlayer putAboard(GameTestHelper h, Vec3 at, float yaw, float pitch) {
        ServerPlayer player = TestPlayers.join(h.getLevel(), p -> {});
        ServerLevel ark = ark(h);
        TravelPermit.grant(player, ark.dimension(), 20, ApocArk.id("gametest"));
        player.teleportTo(ark, at.x, at.y, at.z, Set.of(), yaw, pitch);
        if (player.level() != ark) throw new IllegalStateException("could not bring the player aboard");
        sent(player);
        return player;
    }

    private static ServerLevel surface(GameTestHelper h) {
        return h.getLevel().getServer().getLevel(ArkConfig.ship().surface());
    }

    /** What the server has sent {@code player} since the last look, in order. */
    private static List<Object> sent(ServerPlayer player) {
        EmbeddedChannel channel = (EmbeddedChannel) player.connection.getConnection().channel();
        List<Object> out = new ArrayList<>();
        for (Object message; (message = channel.readOutbound()) != null; ) out.add(message);
        return out;
    }

    /** {@code player}'s landings from now on, until {@link #stop}. */
    private static final class Landings {
        final List<LandingEvent> seen = new ArrayList<>();
        private final Consumer<LandingEvent> listener;

        Landings(ServerPlayer player, Consumer<LandingEvent> also) {
            listener = e -> {
                if (e.player() != player) return;
                seen.add(e);
                also.accept(e);
            };
            NeoForge.EVENT_BUS.addListener(listener);
        }

        Landings(ServerPlayer player) {
            this(player, e -> {});
        }

        void stop() {
            NeoForge.EVENT_BUS.unregister(listener);
        }
    }

    // ---- Moored.

    /**
     * Just below the line, falling: they come down in the surface exactly where they were seen, facing the same way,
     * still falling as fast (the client told so after it has been moved), the fall counted on; one landing of the
     * jump's kind, there; no milestone.
     */
    @GameTest(template = ROOM, batch = MOORED)
    public static void aJumperComesDownWhereTheyWereSeen(GameTestHelper h) {
        Vec3 at = aboard(h, 5.25, line(h) - 0.5, -7.75);
        ServerPlayer player = putAboard(h, at, 30, 40);
        Vec3 falling = new Vec3(0.125, -1.5, -0.0625);
        player.setKnownMovement(falling);
        player.fallDistance = 17;
        Vec3 expected = seenAt(h, at);
        ServerLevel surface = surface(h);
        Landings landings = new Landings(player);
        // A client of apoc-ark's own, which is told it jumped (to keep the ground below in sight).
        ChannelAttributes.getOrCreateAdHocChannels(player.connection.getConnection()).add(Jumps.JumpedPayload.TYPE.id());
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(player.level() == surface, "the player has not come down"))
                .thenExecute(() -> {
                    h.assertTrue(player.position().equals(expected), "came down at " + player.position() + ", not where they were seen, " + expected);
                    h.assertTrue(player.getYRot() == 30 && player.getXRot() == 40, "turned round on the way: " + player.getYRot() + " " + player.getXRot());
                    h.assertTrue(player.getDeltaMovement().equals(falling), "stopped falling: " + player.getDeltaMovement());
                    h.assertTrue(player.fallDistance == 17, "the fall was not counted on: " + player.fallDistance);
                    List<Object> sent = sent(player);
                    int moved = -1, told = -1, respawned = -1, jumped = -1;
                    for (int i = 0; i < sent.size(); i++) {
                        Object p = sent.get(i);
                        if (p instanceof ClientboundRespawnPacket) respawned = i;
                        if (p instanceof ClientboundCustomPayloadPacket c && c.payload() instanceof Jumps.JumpedPayload && jumped < 0) jumped = i;
                        if (p instanceof ClientboundPlayerPositionPacket) moved = i;
                        if (p instanceof ClientboundSetEntityMotionPacket m && m.getId() == player.getId()
                                && Math.abs(m.getXa() - falling.x) < 1e-3 && Math.abs(m.getYa() - falling.y) < 1e-3 && Math.abs(m.getZa() - falling.z) < 1e-3) {
                            told = i;
                        }
                    }
                    h.assertTrue(respawned >= 0 && moved > respawned, "the client was not moved to the surface");
                    h.assertTrue(told > moved, "the client was not told how fast it falls after it was moved (it would stand still)");
                    h.assertTrue(jumped >= 0 && jumped < respawned, "the client was not told it jumped before it was moved (the ground below would vanish a while)");
                    h.assertTrue(landings.seen.size() == 1, landings.seen.size() + " landings, not 1");
                    LandingEvent landing = landings.seen.getFirst();
                    h.assertTrue(landing.pod().equals(Jumps.JUMP), "the landing is a " + landing.pod() + ", not a jump");
                    h.assertTrue(landing.landing().equals(BlockPos.containing(expected)), "the landing is at " + landing.landing() + ", not where they came down");
                    for (ResourceLocation milestone : List.of(ArkMilestones.DROP_POD, ArkMilestones.FERRY, ArkMilestones.SAFEHOUSE)) {
                        h.assertFalse(TestPlayers.has(player, milestone), "jumping got the milestone " + milestone);
                    }
                })
                .thenExecuteAfter(5, () -> h.assertTrue(landings.seen.size() == 1, "it landed again: " + landings.seen.size() + " landings"))
                .thenExecute(() -> {
                    landings.stop();
                    TestPlayers.leave(player);
                })
                .thenSucceed();
    }

    /** Feet right on the line stay aboard; a quarter below it, they go. */
    @GameTest(template = ROOM, batch = MOORED)
    public static void onlyThoseBelowTheLineAreTaken(GameTestHelper h) {
        int line = line(h);
        Vec3 onIt = aboard(h, -12.5, line, 3.5), below = aboard(h, -14.5, line - 0.25, 3.5);
        ServerPlayer stays = putAboard(h, onIt, 0, 0), goes = putAboard(h, below, 0, 0);
        ServerLevel ark = ark(h), surface = surface(h);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(goes.level() == surface, "a player a quarter below the line has not come down"))
                .thenExecuteAfter(5, () -> {
                    h.assertTrue(goes.position().equals(seenAt(h, below)), "came down at " + goes.position() + ", not " + seenAt(h, below));
                    h.assertTrue(stays.level() == ark && stays.position().equals(onIt), "a player on the line was taken, or moved: " + stays.position());
                    TestPlayers.leave(stays);
                    TestPlayers.leave(goes);
                })
                .thenSucceed();
    }

    /** A spectator and a builder flying in creative stay aboard below the line; one in creative who is not flying goes. */
    @GameTest(template = ROOM, batch = MOORED)
    public static void spectatorsAndFlyersStay(GameTestHelper h) {
        int line = line(h);
        Vec3 spectating = aboard(h, 8.5, line - 3, 12.5), flying = aboard(h, 10.5, line - 3, 12.5), notFlying = aboard(h, 12.5, line - 3, 12.5);
        ServerPlayer spectator = putAboard(h, spectating, 0, 0), flyer = putAboard(h, flying, 0, 0), faller = putAboard(h, notFlying, 0, 0);
        spectator.setGameMode(GameType.SPECTATOR);
        // Spectators always fly in vanilla; one somehow not flying stays all the same.
        spectator.getAbilities().flying = false;
        flyer.setGameMode(GameType.CREATIVE);
        flyer.getAbilities().flying = true;
        flyer.onUpdateAbilities();
        faller.setGameMode(GameType.CREATIVE);
        ServerLevel ark = ark(h), surface = surface(h);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(faller.level() == surface, "a player in creative, not flying, has not come down"))
                .thenExecuteAfter(5, () -> {
                    h.assertTrue(spectator.level() == ark && spectator.position().equals(spectating), "a spectator was taken down");
                    h.assertTrue(flyer.level() == ark && flyer.position().equals(flying), "a builder flying under the hull was taken down");
                    for (ServerPlayer p : List.of(spectator, flyer, faller)) TestPlayers.leave(p);
                })
                .thenSucceed();
    }

    /** A jump asks nobody: a player every action is refused to (the downed are, by apoc-medical) still comes down. */
    @GameTest(template = ROOM, batch = MOORED)
    public static void refusalsDoNotStopAFall(GameTestHelper h) {
        Vec3 at = aboard(h, -3.5, line(h) - 2, -20.5);
        ServerPlayer player = putAboard(h, at, 0, 0);
        Consumer<PlayerActionEvent> veto = e -> {
            if (e.player() == player) e.deny(Component.literal("downed"));
        };
        NeoForge.EVENT_BUS.addListener(veto);
        h.assertTrue(PodLaunches.refusal(player) != null, "the veto does not refuse a pod");
        ServerLevel surface = surface(h);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(player.level() == surface, "a player everything is refused to has not come down"))
                .thenExecute(() -> {
                    NeoForge.EVENT_BUS.unregister(veto);
                    h.assertTrue(player.position().equals(seenAt(h, at)), "came down at " + player.position());
                    TestPlayers.leave(player);
                })
                .thenSucceed();
    }

    /**
     * Only the player goes: their wolf, following them (it hangs in the air beside them, and the test waits until it
     * counts as following, its chunk loaded), stays aboard.
     */
    @GameTest(template = ROOM, batch = MOORED, timeoutTicks = 400)
    public static void companionsStayAboard(GameTestHelper h) {
        int line = line(h);
        Vec3 above = aboard(h, 20.5, line + 2, -3.5), at = aboard(h, 20.5, line - 1, -3.5);
        ServerPlayer player = putAboard(h, above, 0, 0);
        ServerLevel ark = ark(h), surface = surface(h);
        Wolf wolf = EntityType.WOLF.create(ark);
        if (wolf == null) throw new IllegalStateException("no wolf");
        wolf.moveTo(above.x + 2, above.y, above.z, 0, 0);
        wolf.setNoGravity(true);
        wolf.tame(player);
        wolf.setOrderedToSit(false);
        ark.addFreshEntity(wolf);
        UUID wolfId = wolf.getUUID();
        // The wolf as the ark has it: its chunk may unload and load again before the player's own ticket holds it (it did
        // once, in a world kept from run to run), and the ark then has a new Wolf for it, the same wolf by its UUID.
        Wolf[] there = {wolf};
        h.startSequence()
                .thenWaitUntil(Waits.eachTick(() -> {
                    Entity follower = Companions.follower(player).orElse(null);
                    h.assertTrue(follower instanceof Wolf && follower.getUUID().equals(wolfId), "the wolf does not count as following the player yet");
                    there[0] = (Wolf) follower;
                }))
                .thenExecute(() -> player.teleportTo(ark, at.x, at.y, at.z, Set.of(), 0, 0))
                .thenWaitUntil(() -> h.assertTrue(player.level() == surface, "the player has not come down"))
                .thenExecute(() -> h.assertTrue(!there[0].isRemoved() && there[0].level() == ark, "the wolf went along"))
                // The arrival chunk loads for entities a few ticks after the player arrives.
                .thenExecuteAfter(20, () -> {
                    List<Wolf> down = surface.getEntitiesOfClass(Wolf.class, new AABB(player.blockPosition()).inflate(8), w -> player.getUUID().equals(w.getOwnerUUID()));
                    h.assertTrue(down.isEmpty(), "a wolf came down with the player");
                    there[0].discard();
                    TestPlayers.leave(player);
                })
                .thenSucceed();
    }

    /**
     * Another mod calls the change of dimension off: the jumper falls on aboard holding no permit to the surface (a
     * portal could use it), and is taken down once nothing calls it off.
     */
    @GameTest(template = ROOM, batch = MOORED)
    public static void aJumpCalledOffLeavesNoPermit(GameTestHelper h) {
        Vec3 at = aboard(h, -20.5, line(h) - 1.5, 6.5);
        ServerPlayer player = putAboard(h, at, 0, 0);
        AtomicBoolean refusing = new AtomicBoolean(true);
        Consumer<EntityTravelToDimensionEvent> refuse = e -> {
            if (e.getEntity() == player && refusing.get()) e.setCanceled(true);
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, refuse);
        ServerLevel ark = ark(h), surface = surface(h);
        h.startSequence()
                .thenExecuteAfter(5, () -> {
                    h.assertTrue(player.level() == ark, "a called-off jump went ahead");
                    h.assertFalse(TravelPermit.holds(player, surface.dimension()), "a called-off jump left its permit to the surface");
                    refusing.set(false);
                })
                .thenWaitUntil(() -> h.assertTrue(player.level() == surface, "the player was not taken down once nothing called it off"))
                .thenExecute(() -> {
                    NeoForge.EVENT_BUS.unregister(refuse);
                    TestPlayers.leave(player);
                })
                .thenSucceed();
    }

    /**
     * Two jump on the same tick, and the first one's landing sends the other back up above the line (a data pack's
     * landing function could): the other stays where they were put.
     */
    @GameTest(template = ROOM, batch = MOORED)
    public static void oneSentBackAboveTheLineStays(GameTestHelper h) {
        int line = line(h);
        Vec3 aAt = aboard(h, 25.5, line - 1, 20.5), bAt = aboard(h, 27.5, line - 1, 20.5);
        ServerPlayer a = putAboard(h, aAt, 0, 0), b = putAboard(h, bAt, 0, 0);
        ServerLevel ark = ark(h), surface = surface(h);
        AtomicReference<ServerPlayer> sentBack = new AtomicReference<>();
        Vec3 back = aboard(h, 26.5, line + 5, 20.5);
        Consumer<LandingEvent> sendBack = e -> {
            ServerPlayer other = e.player() == a ? b : e.player() == b ? a : null;
            if (other == null || sentBack.get() != null) return;
            sentBack.set(other);
            other.teleportTo(ark, back.x, back.y, back.z, Set.of(), 0, 0);
        };
        NeoForge.EVENT_BUS.addListener(sendBack);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(sentBack.get() != null, "nobody has come down"))
                .thenExecuteAfter(5, () -> {
                    NeoForge.EVENT_BUS.unregister(sendBack);
                    ServerPlayer stayed = sentBack.get(), went = stayed == a ? b : a;
                    h.assertTrue(went.level() == surface, "the first jumper is not on the surface");
                    h.assertTrue(stayed.level() == ark && stayed.position().equals(back),
                            "one sent back above the line was taken down all the same, from " + back + ": at " + stayed.position() + " in " + stayed.level().dimension().location());
                    TestPlayers.leave(a);
                    TestPlayers.leave(b);
                })
                .thenSucceed();
    }

    /**
     * The client of someone falling still draws the ground they saw from aboard, and may ask for more of it: a jumper on
     * the way down may download the terrain summary, as players aboard may. Down on the ground they may not, and that
     * is forgotten: off the ground again (a jump on the surface), still not.
     */
    @GameTest(template = ROOM, batch = MOORED)
    public static void aFallingJumperMayDownloadTerrain(GameTestHelper h) {
        Vec3 at = aboard(h, 15.5, line(h) - 2, 25.5);
        ServerPlayer player = putAboard(h, at, 0, 0);
        ServerLevel surface = surface(h);
        h.assertFalse(refusedTerrain(player, surface), "a player aboard was refused the terrain summary");
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(player.level() == surface, "the player has not come down"))
                .thenExecute(() -> {
                    h.assertTrue(Jumps.falling(player), "a jumper on the way down does not count as falling");
                    h.assertFalse(refusedTerrain(player, surface), "a jumper on the way down was refused the terrain their client draws");
                    player.setOnGround(true);
                    h.assertTrue(refusedTerrain(player, surface), "a jumper down on the ground still downloads terrain");
                })
                .thenExecuteAfter(1, () -> {
                    player.setOnGround(false);
                    h.assertTrue(refusedTerrain(player, surface), "a jumper who had landed downloads terrain again once off the ground");
                    TestPlayers.leave(player);
                })
                .thenSucceed();
    }

    /** Whether apoc-ark refuses {@code player} a piece of the surface's terrain summary. */
    private static boolean refusedTerrain(ServerPlayer player, ServerLevel surface) {
        TerrainAccessEvent ask = new TerrainAccessEvent(player, surface.dimension(), new ShardPos(0, 0), 0);
        NeoForge.EVENT_BUS.post(ask);
        return ask.isCanceled();
    }

    /** Off the east side, where the surface's world border is: they come down just inside it, x moved, nothing else. */
    @GameTest(template = ROOM, batch = MOORED)
    public static void pastTheBorderComesDownJustInside(GameTestHelper h) {
        ServerLevel surface = surface(h);
        double edge = surface.getWorldBorder().getMaxX();
        Vec3 over = Vec3.atLowerCornerOf(place(h).over());
        // Seen 6.25 blocks past the edge.
        Vec3 at = aboard(h, edge - over.x + 6.25, line(h) - 4, 9.5);
        Vec3 seen = seenAt(h, at);
        h.assertTrue(seen.x > edge, "the test is wrong: it would be seen inside the border");
        ServerPlayer player = putAboard(h, at, 0, 0);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(player.level() == surface, "the player has not come down"))
                .thenExecute(() -> {
                    Vec3 inside = new Vec3(edge - player.getBbWidth() / 2, seen.y, seen.z);
                    h.assertTrue(player.position().distanceTo(inside) < 1e-6, "came down at " + player.position() + ", not just inside the border at " + inside);
                    h.assertTrue(surface.getWorldBorder().isWithinBounds(player.getBoundingBox()), "the player is not inside the border");
                    TestPlayers.leave(player);
                })
                .thenSucceed();
    }

    // ---- Under way.

    /**
     * {@value #UNDER_WAY_TICKS} ticks after setting off (pods are refused by now), a jumper comes down under where the
     * ark seems to be that tick by the voyage's plan, as clients draw it: not under the anchor it set off from.
     */
    @GameTest(template = ROOM, batch = UNDER_WAY, timeoutTicks = 600)
    public static void underWayComesDownUnderWhereTheArkSeemsToBe(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        LandingArea here = LandingArea.current(server).orElseThrow();
        Voyages.Order order = Voyages.start(server, here.centerX() - 3000, here.centerZ() + 500);
        h.assertTrue(order.plan().isPresent(), "the voyage was not ordered: " + order.refusal());
        long departs = order.plan().get().departs();
        AtomicReference<ServerPlayer> jumper = new AtomicReference<>();
        AtomicReference<Vec3> from = new AtomicReference<>();
        AtomicReference<Vec3> expected = new AtomicReference<>();
        AtomicReference<Landings> landings = new AtomicReference<>();
        ServerLevel surface = surface(h);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(Voyages.now(server) >= departs + UNDER_WAY_TICKS, "not far enough on its way yet"))
                .thenExecute(() -> {
                    h.assertTrue(Voyages.underWay(server), "the ark is not under way");
                    Vec3 at = aboard(h, -6.5, line(h) - 1.5, 15.25);
                    ServerPlayer player = putAboard(h, at, 0, 0);
                    h.assertTrue(PodLaunches.refusal(player) != null, "pods go down under way");
                    jumper.set(player);
                    from.set(at);
                    // Where it seems to be the tick they jump, worked out as clients do.
                    landings.set(new Landings(player, e -> {
                        VoyagePlan plan = Voyages.plan(server).orElseThrow();
                        VoyagePlan.Point p = plan.at(Voyages.now(server));
                        expected.set(seenAt(h, at, new Vec3(p.x(), place(h).over().getY(), p.z())));
                    }));
                })
                .thenWaitUntil(() -> h.assertTrue(jumper.get().level() == surface, "the player has not come down"))
                .thenExecute(() -> {
                    ServerPlayer player = jumper.get();
                    landings.get().stop();
                    h.assertTrue(landings.get().seen.size() == 1, landings.get().seen.size() + " landings, not 1");
                    Vec3 moored = seenAt(h, from.get());
                    h.assertTrue(player.position().distanceTo(expected.get()) < 1e-6,
                            "came down at " + player.position() + ", not under where the ark seemed to be, " + expected.get());
                    h.assertTrue(player.position().distanceTo(moored) > 10, "the ark had not moved: the test shows nothing");
                    TestPlayers.leave(player);
                })
                .thenSucceed();
    }
}

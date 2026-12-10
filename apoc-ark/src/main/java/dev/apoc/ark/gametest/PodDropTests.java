package dev.apoc.ark.gametest;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.landing.PodLaunches;
import dev.apoc.ark.protect.FreeBuildZone;
import dev.apoc.ark.ship.ArkHull;
import dev.apoc.ark.ship.ArkPoint;
import dev.apoc.ark.ship.ArkState;
import dev.apoc.ark.ship.ArkTravel;
import dev.apoc.lib.event.PlayerActionEvent;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkLevel;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * A pod refused between finding its site and dropping, in batch {@value ArkDimensionTests#SHIP} (the nether is the ark,
 * the flat overworld the surface); one that finds no site, and one called off while it looks. Their batches,
 * {@value #NOWHERE} and {@value #CALLED_OFF}, make the nether both the ark and the surface, anchored far from the hull:
 * every nether column tops out at the bedrock roof, where nobody is set down, so no site exists.
 */
@GameTestHolder(ApocArk.MODID)
@PrefixGameTestTemplate(false)
public final class PodDropTests {
    private static final String ROOM = "gametest/room";
    static final String NOWHERE = "apoc_ark.pod_nowhere", CALLED_OFF = "apoc_ark.pod_called_off";

    private PodDropTests() {}

    @BeforeBatch(batch = NOWHERE)
    public static void nowhereToLand(ServerLevel level) {
        MinecraftServer server = level.getServer();
        ArkConfig.override(new ArkConfig.Rules(Set.of(Level.NETHER), false, true, List.of(new FreeBuildZone(Level.NETHER, 0, 0, 20))));
        ArkConfig.overrideShip(ArkConfig.Ship.DEFAULT.inDimension(Level.NETHER).over(Level.NETHER, 768, 768, 256));
        ArkConfig.overridePregen(ArkConfig.Pregen.OFF);
        if (!ArkHull.place(server)) throw new IllegalStateException("could not place the hull in the stand-in ark");
    }

    /**
     * The same again, for the other of the two tests there: every pod goes to the one camp, so run together, one would
     * hold the chunks the other looks to see let go.
     */
    @BeforeBatch(batch = CALLED_OFF)
    public static void nowhereToLandAgain(ServerLevel level) {
        nowhereToLand(level);
    }

    @AfterBatch(batch = CALLED_OFF)
    public static void afterCalledOff(ServerLevel level) {
        afterNowhere(level);
    }

    @AfterBatch(batch = NOWHERE)
    public static void afterNowhere(ServerLevel level) {
        ArkConfig.overridePregen(null);
        ArkConfig.overrideShip(null);
        ArkConfig.override(null);
    }

    private static ServerPlayer atThePodBay(GameTestHelper h) {
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        ArkState.Spot bay = ArkState.get(h.getLevel().getServer()).spot(ArkPoint.POD_BAY).orElseThrow(() -> new IllegalStateException("no pod bay"));
        if (!ArkTravel.bringAboard(player, bay, ApocArk.id("gametest"))) throw new IllegalStateException("could not bring the player aboard");
        return player;
    }

    /**
     * Whether something holds {@code chunk} loaded as a full chunk: its ticket level, the first line of vanilla's chunk
     * debug data, is at most a full chunk's. Far from players, as these areas are, only the ark's own tickets do that.
     */
    static boolean holdsTicket(ServerLevel level, ChunkPos chunk) {
        String data = level.getChunkSource().getChunkDebugData(chunk);
        if (data.equals("null")) return false;
        int ticketLevel = Integer.parseInt(data.lines().findFirst().orElse("").trim());
        return ticketLevel <= ChunkLevel.byStatus(FullChunkStatus.FULL);
    }

    /** The player is refused between sealing and the drop (downed, say): the launch is called off at the drop. */
    @GameTest(template = ROOM, batch = ArkDimensionTests.SHIP, timeoutTicks = 600)
    public static void refusedAtTheDropCallsTheLaunchOff(GameTestHelper h) {
        ServerPlayer player = atThePodBay(h);
        ServerLevel ark = (ServerLevel) player.level();
        h.assertTrue(PodLaunches.launchToCamp(player), "the pod did not launch");
        Consumer<PlayerActionEvent> veto = e -> {
            if (e.player() == player && e.action().equals(PodLaunches.LAUNCH_ACTION)) e.deny(Component.literal("downed"));
        };
        NeoForge.EVENT_BUS.addListener(veto);
        AtomicBoolean sawSite = new AtomicBoolean();
        h.succeedWhen(() -> {
            if (PodLaunches.site(player).isPresent()) sawSite.set(true);
            h.assertFalse(PodLaunches.launching(player), "the launch is still under way");
            NeoForge.EVENT_BUS.unregister(veto);
            h.assertTrue(sawSite.get(), "the launch ended before it found a site, not at the drop");
            h.assertTrue(player.level() == ark, "a refused player was dropped anyway");
        });
    }

    /**
     * No site at the camp: the launch is called off (once its chunks have loaded, or on the time limit: the GameTest server
     * runs ticks unthrottled, so the limit may come first), the player stays aboard and the chunks are let go.
     */
    @GameTest(template = ROOM, batch = NOWHERE, timeoutTicks = 900)
    public static void noSiteKeepsThePlayerAboard(GameTestHelper h) {
        ServerPlayer player = atThePodBay(h);
        BlockPos bay = player.blockPosition();
        ServerLevel nether = (ServerLevel) player.level();
        h.assertTrue(PodLaunches.launchToCamp(player), "the pod did not launch");
        Set<ChunkPos> tried = new HashSet<>();
        h.succeedWhen(() -> {
            tried.addAll(PodLaunches.ticketChunks(player));
            h.assertFalse(PodLaunches.launching(player), "the launch is still under way");
            h.assertTrue(player.level() == nether && player.blockPosition().equals(bay), "the player left the pod bay without a site");
            h.assertFalse(tried.isEmpty(), "the launch never asked for a chunk");
            for (ChunkPos chunk : tried) h.assertFalse(holdsTicket(nether, chunk), "chunk " + chunk + " is still held after the launch ended");
        });
    }

    /** Called off while chunks are still loading (the player left the ark): those chunks are let go too. */
    @GameTest(template = ROOM, batch = CALLED_OFF, timeoutTicks = 600)
    public static void callingOffMidSearchLetsTheChunksGo(GameTestHelper h) {
        ServerPlayer player = atThePodBay(h);
        ServerLevel nether = (ServerLevel) player.level();
        h.assertTrue(PodLaunches.launchToCamp(player), "the pod did not launch");
        Set<ChunkPos> held = new HashSet<>();
        AtomicBoolean left = new AtomicBoolean();
        h.succeedWhen(() -> {
            if (!left.get()) {
                held.addAll(PodLaunches.ticketChunks(player));
                h.assertFalse(held.isEmpty(), "no chunks asked for yet");
                BlockPos home = h.absolutePos(new BlockPos(3, 1, 3));
                player.teleportTo(h.getLevel(), home.getX() + 0.5, home.getY(), home.getZ() + 0.5, Set.of(), 0, 0);
                left.set(true);
            }
            h.assertFalse(PodLaunches.launching(player), "the launch went on after the player left");
            for (ChunkPos chunk : held) h.assertFalse(holdsTicket(nether, chunk), "chunk " + chunk + " is still held after the launch was called off");
        });
    }
}

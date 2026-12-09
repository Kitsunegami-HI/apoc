package dev.apoc.ark.gametest;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.landing.LandingSites;
import dev.apoc.ark.landing.PodLaunches;
import dev.apoc.ark.landing.PodPayloads;
import dev.apoc.ark.landing.PodScreens;
import dev.apoc.ark.ship.ArkPoint;
import dev.apoc.ark.ship.ArkState;
import dev.apoc.ark.ship.ArkTravel;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.map.ShardPos;
import dev.apoc.map.SurveyReport;
import dev.apoc.map.TerrainAccessEvent;
import dev.apoc.map.TerrainSummary;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * What a client may make the server do through the pod screen and the map, and which ground a standard pod may load:
 * a choice packet never loads a chunk, only players aboard download the map, the ark's region is surveyed once per
 * world, and a standard pod lands only on surveyed ground.
 */
@GameTestHolder(ApocArk.MODID)
@PrefixGameTestTemplate(false)
public final class PodGuardTests {
    private static final String ROOM = "gametest/room";
    /** Far beyond anything the test world generates. */
    private static final BlockPos NOWHERE = new BlockPos(1_600_000, 64, 1_600_000);

    private PodGuardTests() {}

    private static ServerPlayer atThePodBay(GameTestHelper h) {
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        ArkState.Spot bay = ArkState.get(h.getLevel().getServer()).spot(ArkPoint.POD_BAY).orElseThrow(() -> new IllegalStateException("no pod bay"));
        if (!ArkTravel.bringAboard(player, bay, ApocArk.id("gametest"))) throw new IllegalStateException("could not bring the player aboard");
        return player;
    }

    /**
     * A choice naming a far-off block, from a player on the surface or aboard: refused before any block is read, so the
     * chunk there is not loaded (a modified client could otherwise make the server generate chunk after chunk).
     */
    @GameTest(template = ROOM, batch = ArkDimensionTests.SHIP)
    public static void podChoiceNeverLoadsAChunk(GameTestHelper h) {
        PodPayloads.PodChoice far = new PodPayloads.PodChoice(NOWHERE, PodLaunches.EMERGENCY, 0, 0);
        int cx = NOWHERE.getX() >> 4, cz = NOWHERE.getZ() >> 4;
        ServerPlayer onTheSurface = h.makeMockServerPlayerInLevel();
        ServerLevel surface = (ServerLevel) onTheSurface.level();
        h.assertFalse(surface.hasChunk(cx, cz), "the far chunk is loaded before the test");
        h.assertFalse(PodScreens.choose(onTheSurface, far), "a choice from the surface launched a pod");
        h.assertFalse(surface.hasChunk(cx, cz), "a choice from the surface loaded the chunk it named");

        ServerPlayer aboard = atThePodBay(h);
        ServerLevel ark = (ServerLevel) aboard.level();
        h.assertFalse(PodScreens.choose(aboard, far), "a choice naming a far block launched a pod");
        h.assertFalse(ark.hasChunk(cx, cz), "a choice from aboard loaded the far chunk it named");
        h.assertFalse(PodLaunches.launching(aboard) || PodLaunches.launching(onTheSurface), "a refused choice is on its way");
        h.succeed();
    }

    /** Only players in an ark dimension download the terrain summary; the surface gets nothing. */
    @GameTest(template = ROOM, batch = ArkDimensionTests.SHIP)
    public static void onlyPlayersAboardGetTheMap(GameTestHelper h) {
        ShardPos shard = ShardPos.of(new ChunkPos(0, 0));
        ServerPlayer onTheSurface = h.makeMockServerPlayerInLevel();
        h.assertTrue(NeoForge.EVENT_BUS.post(new TerrainAccessEvent(onTheSurface, Level.OVERWORLD, shard, 0)).isCanceled(),
                "a player on the surface may download the map");
        ServerPlayer aboard = atThePodBay(h);
        h.assertFalse(NeoForge.EVENT_BUS.post(new TerrainAccessEvent(aboard, Level.OVERWORLD, shard, 0)).isCanceled(),
                "a player aboard may not download the map");
        h.succeed();
    }

    /** The server surveys the ark's region when it starts, once per world: it notes that, and does not queue it again. */
    @GameTest(template = ROOM, timeoutTicks = 400)
    public static void regionIsSurveyedOncePerWorld(GameTestHelper h) {
        ServerLevel surface = h.getLevel().getServer().getLevel(ArkConfig.ship().surface());
        RegionPos region = ArkConfig.ship().region();
        // Once the startup survey is noted, asking again must queue nothing: checked once, not retried (a retry would find
        // the chunks already queued by the first try and pass).
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(ArkState.get(h.getLevel().getServer()).regionSurveyed(surface.dimension(), region),
                        "the ark's region is not noted as surveyed"))
                .thenExecute(() -> {
                    int before = TerrainSummary.pending(surface);
                    PodScreens.surveyRegion(h.getLevel().getServer());
                    h.assertTrue(TerrainSummary.pending(surface) == before, "the ark's region was queued for a survey again");
                })
                .thenSucceed();
    }

    /**
     * Only the point's own chunk is surveyed, and nowhere in it can one stand (magma on every column). The chunks around
     * it would do, but they have not been surveyed: the pod neither loads them nor lands there, and is called off. Runs
     * over the far region of {@link StandardPodTests#UNSURVEYED}, fresh each run. Magma rather than water: water would
     * flow over the chunk's edge and load the neighbours.
     */
    @GameTest(template = ROOM, batch = StandardPodTests.UNSURVEYED, timeoutTicks = 600)
    public static void standardPodLandsOnlyOnSurveyedGround(GameTestHelper h) {
        ServerPlayer player = atThePodBay(h);
        BlockPos bay = player.blockPosition();
        RegionPos region = ArkConfig.ship().region();
        BlockPos pick = new BlockPos(region.minBlockX() + 104, 0, region.minBlockZ() + 104);
        ChunkPos chunk = new ChunkPos(pick);
        ServerLevel surface = h.getLevel().getServer().getLevel(ArkConfig.ship().surface());
        surface.getChunk(chunk.x, chunk.z);
        CompletableFuture<SurveyReport> surveyed = TerrainSummary.survey(surface, chunk, chunk);
        AtomicBoolean launched = new AtomicBoolean();
        Set<ChunkPos> held = new HashSet<>();
        h.succeedWhen(() -> {
            held.addAll(PodLaunches.ticketChunks(player));
            if (!launched.get()) {
                h.assertTrue(surveyed.isDone(), "the point's chunk is still being surveyed");
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        boolean centre = dx == 0 && dz == 0;
                        h.assertTrue(TerrainSummary.surveyed(surface, new ChunkPos(chunk.x + dx, chunk.z + dz)) == centre,
                                "chunk " + dx + ", " + dz + " from the point's is " + (centre ? "not " : "") + "surveyed");
                    }
                }
                LevelChunk ground = surface.getChunk(chunk.x, chunk.z);
                List<String> standable = new ArrayList<>();
                for (int lx = 0; lx < 16; lx++) {
                    for (int lz = 0; lz < 16; lz++) {
                        BlockPos top = new BlockPos(chunk.getBlockX(lx), ground.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, lx, lz), chunk.getBlockZ(lz));
                        surface.setBlock(top, Blocks.MAGMA_BLOCK.defaultBlockState(), 2);
                        if (LandingSites.standable(surface, top)) standable.add(top.toShortString());
                    }
                }
                h.assertTrue(standable.isEmpty(), "magma left somewhere to stand: " + standable);
                h.assertTrue(PodLaunches.launchStandard(player, pick.getX(), pick.getZ()), "the standard pod did not launch");
                launched.set(true);
            }
            h.assertFalse(PodLaunches.launching(player), "the launch is still under way");
            h.assertTrue(player.blockPosition().equals(bay), "the pod landed at " + player.blockPosition() + ", off surveyed ground");
            h.assertTrue(Set.of(chunk).containsAll(held), "the pod asked for unsurveyed chunks: " + held);
        });
    }
}

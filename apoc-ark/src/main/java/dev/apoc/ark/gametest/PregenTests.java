package dev.apoc.ark.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.landing.LandingArea;
import dev.apoc.ark.landing.LandingPregen;
import dev.apoc.map.TerrainSummary;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;

/**
 * Pre-generating the landing area (#130). Batch {@value #PREGEN} stands the nether in for the ark (no hull needed) and
 * anchors it over ground millions of blocks out, chosen afresh each run (the GameTest server keeps its world from run
 * to run), so none of the area exists when the batch starts. The flat test world generates fast; the log line
 * {@code GameTest: pre-generated ...} gives the time, for comparing budgets.
 */
@GameTestHolder(ApocArk.MODID)
@PrefixGameTestTemplate(false)
public final class PregenTests {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String ROOM = "gametest/room";
    static final String PREGEN = "apoc_ark.pregen";
    /** A landing area of 7 by 7 chunks or so. */
    private static final int RADIUS = 48;
    private static final ArkConfig.Pregen BUDGET = new ArkConfig.Pregen(8, 0);
    static BlockPos anchor = new BlockPos(4_000_000, 0, 4_000_000);

    private PregenTests() {}

    @BeforeBatch(batch = PREGEN)
    public static void overFreshGround(ServerLevel level) {
        RandomSource random = RandomSource.create();
        anchor = new BlockPos((random.nextBoolean() ? 1 : -1) * (2_500_000 + random.nextInt(20_000_000)), 0,
                (random.nextBoolean() ? 1 : -1) * (2_500_000 + random.nextInt(20_000_000)));
        ArkConfig.overrideShip(ArkConfig.Ship.DEFAULT.inDimension(Level.NETHER).over(Level.OVERWORLD, anchor.getX(), anchor.getZ(), RADIUS));
        ArkConfig.overridePregen(BUDGET);
    }

    @AfterBatch(batch = PREGEN)
    public static void afterPregen(ServerLevel level) {
        ArkConfig.overridePregen(null);
        ArkConfig.overrideShip(null);
    }

    private static List<ChunkPos> chunks(LandingArea area) {
        List<ChunkPos> all = new ArrayList<>();
        for (int x = area.fromChunk().x; x <= area.toChunk().x; x++) {
            for (int z = area.fromChunk().z; z <= area.toChunk().z; z++) all.add(new ChunkPos(x, z));
        }
        return all;
    }

    /**
     * The whole area is generated, surveyed (the map shows all of it) and noted as ready, and nothing is held loaded
     * afterwards. Then the ark moves to fresh ground and, mid-way through that, back: the half-done preparation lets go
     * of every chunk it held, and the ready area is not done again.
     */
    @GameTest(template = ROOM, batch = PREGEN, timeoutTicks = 2400)
    public static void theLandingAreaIsGeneratedOnceAndNothingStaysLoaded(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        LandingArea area = LandingArea.current(server).orElseThrow(() -> new IllegalStateException("no landing area"));
        ServerLevel surface = server.getLevel(area.surface());
        Set<ChunkPos> heldElsewhere = new HashSet<>();
        AtomicReference<LandingArea> elsewhere = new AtomicReference<>();
        h.startSequence()
                .thenWaitUntil(() -> {
                    LandingPregen.Progress p = LandingPregen.progress().orElseThrow(() -> new AssertionError("the landing area is not being prepared"));
                    h.assertTrue(p.area().equals(area) && p.phase() == LandingPregen.Phase.READY, "not ready yet: " + p);
                })
                .thenExecute(() -> {
                    LandingPregen.Progress p = LandingPregen.progress().orElseThrow();
                    LOG.info("GameTest: pre-generated the landing area, {} chunks at {} a tick on the flat test world, in {} ms", p.generated(),
                            BUDGET.chunksPerTick(), p.millis());
                    h.assertTrue(p.existing() == 0 && p.generated() == area.chunkCount(),
                            "of the fresh area's " + area.chunkCount() + " chunks, " + p.existing() + " were there and " + p.generated() + " generated");
                    h.assertTrue(LandingPregen.ready(server, area), "the ready area is not noted in the world's ark data");
                    float coverage = TerrainSummary.coverage(surface, area.fromChunk(), area.toChunk());
                    h.assertTrue(coverage == 1f, "only " + coverage + " of the area shows on the map");
                    h.assertTrue(LandingPregen.ticketChunks().isEmpty(), "the preparation still holds " + LandingPregen.ticketChunks());
                    List<ChunkPos> held = chunks(area).stream().filter(c -> PodDropTests.holdsTicket(surface, c)).toList();
                    h.assertTrue(held.isEmpty(), "chunks still held loaded after the preparation: " + held);

                    // The ark moves to fresh ground 4096 blocks east.
                    elsewhere.set(new LandingArea(area.surface(), area.centerX() + 4096, area.centerZ(), RADIUS));
                    ArkConfig.overrideShip(ArkConfig.Ship.DEFAULT.inDimension(Level.NETHER).over(Level.OVERWORLD, elsewhere.get().centerX(),
                            elsewhere.get().centerZ(), RADIUS));
                })
                .thenWaitUntil(() -> {
                    LandingPregen.Progress p = LandingPregen.progress().orElseThrow(() -> new AssertionError("the new area is not being prepared"));
                    h.assertTrue(p.area().equals(elsewhere.get()) && !LandingPregen.ticketChunks().isEmpty(), "the new area is not being generated yet: " + p);
                    heldElsewhere.addAll(LandingPregen.ticketChunks());
                })
                .thenExecute(() -> ArkConfig.overrideShip(ArkConfig.Ship.DEFAULT.inDimension(Level.NETHER).over(Level.OVERWORLD, area.centerX(),
                        area.centerZ(), RADIUS)))
                .thenWaitUntil(() -> {
                    h.assertTrue(LandingPregen.progress().isEmpty(), "the ready area is being prepared again: " + LandingPregen.progress());
                    h.assertTrue(LandingPregen.ticketChunks().isEmpty(), "the half-done preparation still holds " + LandingPregen.ticketChunks());
                    List<ChunkPos> held = heldElsewhere.stream().filter(c -> PodDropTests.holdsTicket(surface, c)).toList();
                    h.assertTrue(held.isEmpty(), "chunks the half-done preparation held are still loaded: " + held);
                })
                .thenSucceed();
    }
}

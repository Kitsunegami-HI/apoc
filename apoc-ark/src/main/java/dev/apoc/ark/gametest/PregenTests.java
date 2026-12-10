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
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.border.WorldBorder;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;

/**
 * Pre-generating the landing area (#130). One landing area is prepared at a time, so each test has a batch of its own
 * ({@value #PREGEN}, {@value #BUSY}, {@value #TURNED_OFF}, {@value #BORDER}, {@value #CLOSING}). Each stands the nether in for the ark (no
 * hull needed) and anchors it over ground millions of blocks out, chosen afresh each run (the GameTest server keeps its
 * world from run to run), so none of the area exists. The flat test world generates fast; the log line
 * {@code GameTest: pre-generated ...} gives the time, for comparing budgets.
 *
 * <p>The GameTest server does not wait between ticks, and chunks come in on other threads: on a busy machine a chunk
 * takes many ticks. So the tests, not their batches, bring the ark over the ground ({@link #overFreshGround}): a test
 * starts only once the chunks it stands in have loaded, long after its batch, and would miss what went on meanwhile.
 * And they wait a little each tick ({@link #eachTick}): their time limits are in ticks, and 2,400 have gone by in under
 * a second, too soon for a single chunk.
 */
@GameTestHolder(ApocArk.MODID)
@PrefixGameTestTemplate(false)
public final class PregenTests {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String ROOM = "gametest/room";
    static final String PREGEN = "apoc_ark.pregen", BUSY = "apoc_ark.pregen_busy", TURNED_OFF = "apoc_ark.pregen_turned_off",
            BORDER = "apoc_ark.pregen_border", CLOSING = "apoc_ark.pregen_closing";
    /** A landing area of 7 by 7 chunks or so. */
    private static final int RADIUS = 48;
    private static final ArkConfig.Pregen BUDGET = new ArkConfig.Pregen(8, 0);
    /** In ticks: a minute at least, with {@link #eachTick}. A test ends as soon as it can. */
    private static final int TIMEOUT = 12_000;

    private PregenTests() {}

    /**
     * Anchors the ark over ground on {@code surface} nobody has been to, with a landing area of {@code radius}: that
     * area, whose preparation starts at the end of this tick.
     */
    private static LandingArea overFreshGround(GameTestHelper h, ResourceKey<Level> surface, int radius) {
        RandomSource random = RandomSource.create();
        int x = (random.nextBoolean() ? 1 : -1) * (2_500_000 + random.nextInt(20_000_000));
        int z = (random.nextBoolean() ? 1 : -1) * (2_500_000 + random.nextInt(20_000_000));
        ArkConfig.overrideShip(ArkConfig.Ship.DEFAULT.inDimension(Level.NETHER).over(surface, x, z, radius));
        return LandingArea.current(h.getLevel().getServer()).orElseThrow(() -> new IllegalStateException("no landing area"));
    }

    @BeforeBatch(batch = PREGEN)
    public static void beforePregen(ServerLevel level) {
        ArkConfig.overridePregen(BUDGET);
    }

    @BeforeBatch(batch = BUSY)
    public static void beforeBusy(ServerLevel level) {
        ArkConfig.overridePregen(new ArkConfig.Pregen(8, 25));
        LandingPregen.busyForTests(true);
    }

    @BeforeBatch(batch = TURNED_OFF)
    public static void beforeTurnedOff(ServerLevel level) {
        ArkConfig.overridePregen(new ArkConfig.Pregen(1, 0));
    }

    @BeforeBatch(batch = BORDER)
    public static void beforeBorder(ServerLevel level) {
        ArkConfig.overridePregen(new ArkConfig.Pregen(1, 0));
    }

    @BeforeBatch(batch = CLOSING)
    public static void beforeClosing(ServerLevel level) {
        ArkConfig.overridePregen(BUDGET);
    }

    @AfterBatch(batch = CLOSING)
    public static void afterClosing(ServerLevel level) {
        afterPregen(level);
    }

    /** Puts the End's world border, which the test moved, back where the overworld's is. */
    @AfterBatch(batch = BORDER)
    public static void afterBorder(ServerLevel level) {
        MinecraftServer server = level.getServer();
        ServerLevel end = server.getLevel(Level.END);
        if (end != null) end.getWorldBorder().applySettings(server.overworld().getWorldBorder().createSettings());
        afterPregen(level);
    }

    @AfterBatch(batch = PREGEN)
    public static void afterPregen(ServerLevel level) {
        ArkConfig.overridePregen(null);
        ArkConfig.overrideShip(null);
    }

    @AfterBatch(batch = BUSY)
    public static void afterBusy(ServerLevel level) {
        LandingPregen.busyForTests(false);
        afterPregen(level);
    }

    @AfterBatch(batch = TURNED_OFF)
    public static void afterTurnedOff(ServerLevel level) {
        afterPregen(level);
    }

    /** {@code check}, to wait on, after a wait of 5 ms: so each tick spent waiting takes at least that long. */
    private static Runnable eachTick(Runnable check) {
        return () -> {
            LockSupport.parkNanos(5_000_000);
            check.run();
        };
    }

    /** How far the preparation of {@code area} has got; a failed assertion (waited out in a sequence) if it has not started. */
    private static LandingPregen.Progress progress(LandingArea area) {
        LandingPregen.Progress p = LandingPregen.progress().orElseThrow(() -> new GameTestAssertException("the landing area is not being prepared"));
        if (!p.area().equals(area)) throw new GameTestAssertException("another area is being prepared: " + p);
        return p;
    }

    /** Asserts nothing of {@code area} is held loaded by the preparation. */
    private static void assertNothingHeld(GameTestHelper h, ServerLevel surface, LandingArea area) {
        h.assertTrue(LandingPregen.ticketChunks().isEmpty(), "the preparation still holds " + LandingPregen.ticketChunks());
        List<ChunkPos> held = chunks(area).stream().filter(c -> PodDropTests.holdsTicket(surface, c)).toList();
        h.assertTrue(held.isEmpty(), "chunks still held loaded after the preparation: " + held);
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
    @GameTest(template = ROOM, batch = PREGEN, timeoutTicks = TIMEOUT)
    public static void theLandingAreaIsGeneratedOnceAndNothingStaysLoaded(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        LandingArea area = overFreshGround(h, Level.OVERWORLD, RADIUS);
        ServerLevel surface = server.getLevel(area.surface());
        Set<ChunkPos> heldElsewhere = new HashSet<>();
        AtomicReference<LandingArea> elsewhere = new AtomicReference<>();
        h.startSequence()
                .thenWaitUntil(eachTick(() -> h.assertTrue(progress(area).phase() == LandingPregen.Phase.READY, "not ready yet: " + progress(area))))
                .thenExecute(() -> {
                    LandingPregen.Progress p = LandingPregen.progress().orElseThrow();
                    LOG.info("GameTest: pre-generated the landing area, {} chunks at {} a tick on the flat test world, in {} ms", p.generated(),
                            BUDGET.chunksPerTick(), p.millis());
                    h.assertTrue(p.existing() == 0 && p.generated() == area.chunkCount(),
                            "of the fresh area's " + area.chunkCount() + " chunks, " + p.existing() + " were there and " + p.generated() + " generated");
                    h.assertTrue(LandingPregen.ready(server, area), "the ready area is not noted in the world's ark data");
                    float coverage = TerrainSummary.coverage(surface, area.fromChunk(), area.toChunk());
                    h.assertTrue(coverage == 1f, "only " + coverage + " of the area shows on the map");
                    assertNothingHeld(h, surface, area);

                    // The ark moves to fresh ground 4096 blocks east.
                    elsewhere.set(new LandingArea(area.surface(), area.centerX() + 4096, area.centerZ(), RADIUS));
                    ArkConfig.overrideShip(ArkConfig.Ship.DEFAULT.inDimension(Level.NETHER).over(Level.OVERWORLD, elsewhere.get().centerX(),
                            elsewhere.get().centerZ(), RADIUS));
                })
                .thenWaitUntil(eachTick(() -> {
                    LandingPregen.Progress p = progress(elsewhere.get());
                    h.assertTrue(!LandingPregen.ticketChunks().isEmpty(), "the new area is not being generated yet: " + p);
                    heldElsewhere.addAll(LandingPregen.ticketChunks());
                }))
                .thenExecute(() -> ArkConfig.overrideShip(ArkConfig.Ship.DEFAULT.inDimension(Level.NETHER).over(Level.OVERWORLD, area.centerX(),
                        area.centerZ(), RADIUS)))
                .thenWaitUntil(eachTick(() -> {
                    h.assertTrue(LandingPregen.progress().isEmpty(), "the ready area is being prepared again: " + LandingPregen.progress());
                    h.assertTrue(LandingPregen.ticketChunks().isEmpty(), "the half-done preparation still holds " + LandingPregen.ticketChunks());
                    List<ChunkPos> held = heldElsewhere.stream().filter(c -> PodDropTests.holdsTicket(surface, c)).toList();
                    h.assertTrue(held.isEmpty(), "chunks the half-done preparation held are still loaded: " + held);
                }))
                .thenSucceed();
    }

    /**
     * A server that is always busy (its average tick longer than pauseAboveMspt) still gets the area ready: generation
     * slows to a chunk every {@value LandingPregen#BUSY_EVERY} ticks, and no faster, but goes on.
     */
    @GameTest(template = ROOM, batch = BUSY, timeoutTicks = TIMEOUT)
    public static void aBusyServerStillGetsTheAreaReady(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        LandingArea area = overFreshGround(h, Level.OVERWORLD, 16);
        AtomicInteger asked = new AtomicInteger();
        AtomicLong lastAsked = new AtomicLong(-1);
        List<String> tooFast = new ArrayList<>();
        AtomicBoolean slowed = new AtomicBoolean();
        h.startSequence()
                .thenWaitUntil(eachTick(() -> {
                    LandingPregen.Progress p = progress(area);
                    // How often chunks are asked for, not how often they come in (several may at once on a busy machine).
                    // This runs every tick from before the first is asked for, so it sees each one the tick after.
                    long now = server.getTickCount(), since = now - lastAsked.get();
                    int more = p.generated() + p.waiting() - asked.get();
                    if (more > 0) {
                        if (more > 1) tooFast.add(more + " at once");
                        if (lastAsked.get() >= 0 && since < LandingPregen.BUSY_EVERY) tooFast.add("after " + since + " ticks");
                        asked.addAndGet(more);
                        lastAsked.set(now);
                    }
                    if (p.phase() == LandingPregen.Phase.GENERATING && p.paused()) slowed.set(true);
                    h.assertTrue(p.phase() == LandingPregen.Phase.READY, "not ready yet: " + p);
                }))
                .thenExecute(() -> {
                    LandingPregen.Progress p = progress(area);
                    LOG.info("GameTest: pre-generated {} chunks on a busy server in {} ms", p.generated(), p.millis());
                    h.assertTrue(slowed.get(), "generation was never shown as slowed by the busy server");
                    h.assertTrue(tooFast.isEmpty(), "on a busy server, chunks were asked for faster than one every " + LandingPregen.BUSY_EVERY
                            + " ticks: " + tooFast);
                    h.assertTrue(p.generated() == area.chunkCount() && LandingPregen.ready(server, area),
                            "the busy server did not get the whole area ready: " + p);
                    assertNothingHeld(h, h.getLevel().getServer().overworld(), area);
                })
                .thenSucceed();
    }

    /**
     * Generation turned off part-way ([pregen] chunksPerTick 0): the chunks asked for finish, what exists is surveyed,
     * and the preparation stops there, the area not noted as ready and the pod screen no longer showing it surveyed.
     * Turned on again (as a config reload does), it carries on by itself; turned off once more, and on again before it
     * has even stopped (surveying what it generated), it still carries on, and finishes, the chunks there already not
     * done twice.
     */
    @GameTest(template = ROOM, batch = TURNED_OFF, timeoutTicks = TIMEOUT)
    public static void generationTurnedOffPartWayStops(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        LandingArea area = overFreshGround(h, Level.OVERWORLD, RADIUS);
        ServerLevel surface = server.getLevel(area.surface());
        AtomicInteger generatedBefore = new AtomicInteger();
        h.startSequence()
                .thenWaitUntil(eachTick(() -> {
                    // Off as soon as the first chunk is asked for (one a tick): it applies from the next tick, with nearly
                    // all of the area still to do however fast the chunks come in.
                    LandingPregen.Progress p = progress(area);
                    h.assertTrue(p.phase() == LandingPregen.Phase.GENERATING && p.generated() + p.waiting() > 0, "not generating yet: " + p);
                }))
                .thenExecute(() -> ArkConfig.overridePregen(ArkConfig.Pregen.OFF))
                .thenWaitUntil(eachTick(() -> h.assertTrue(progress(area).phase() == LandingPregen.Phase.READY, "turned off, it has not stopped: " + progress(area))))
                .thenExecute(() -> {
                    LandingPregen.Progress p = progress(area);
                    h.assertTrue(p.generated() > 0 && p.generated() < area.chunkCount() && !p.generating() && p.percent() < 100,
                            "turned off part-way, the preparation says " + p);
                    h.assertFalse(LandingPregen.ready(server, area), "an area left part-done is noted as ready");
                    h.assertTrue(LandingPregen.surveyingPercent(area) == -1, "the pod screen still shows the area being surveyed");
                    assertNothingHeld(h, surface, area);
                    float coverage = TerrainSummary.coverage(surface, area.fromChunk(), area.toChunk());
                    h.assertTrue(coverage > 0 && coverage < 1, coverage + " of the area shows on the map: not the part generated");
                    generatedBefore.set(p.generated());

                    ArkConfig.overridePregen(new ArkConfig.Pregen(1, 0));
                })
                .thenWaitUntil(eachTick(() -> {
                    LandingPregen.Progress p = progress(area);
                    h.assertTrue(p.phase() == LandingPregen.Phase.GENERATING && p.generated() + p.waiting() > 0, "not carrying on yet: " + p);
                }))
                .thenExecute(() -> ArkConfig.overridePregen(ArkConfig.Pregen.OFF))
                .thenWaitUntil(eachTick(() -> h.assertTrue(progress(area).phase() == LandingPregen.Phase.RESURVEYING, "turned off, it is not stopping: " + progress(area))))
                .thenExecute(() -> ArkConfig.overridePregen(BUDGET))
                .thenWaitUntil(eachTick(() -> h.assertTrue(LandingPregen.ready(server, area), "not ready yet: " + progress(area))))
                .thenExecute(() -> {
                    LandingPregen.Progress p = progress(area);
                    h.assertTrue(p.existing() >= generatedBefore.get() && p.existing() + p.generated() == area.chunkCount(),
                            "finishing the area, " + p.existing() + " chunks were there (" + generatedBefore.get() + " generated before) and "
                                    + p.generated() + " generated, of " + area.chunkCount());
                    assertNothingHeld(h, surface, area);
                })
                .thenSucceed();
    }

    /**
     * The world border moved in while the area is being prepared (as {@code /worldborder} does), cutting off its east
     * edge: the chunks wholly past it are left out, not generated, and the area is not noted as ready (they are done on
     * a later start if the border has widened). The border is moved before the preparation gets to that edge: nearest
     * the anchor first, the 25 chunks within two of the anchor's come before any further out.
     *
     * <p>Over the End: its world border is its own while the server runs (it follows the overworld's only when that one
     * changes) and is not saved with the world, so the test can move it without it staying moved.
     */
    @GameTest(template = ROOM, batch = BORDER, timeoutTicks = TIMEOUT)
    public static void chunksPastTheWorldBorderAreLeftOut(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        LandingArea area = overFreshGround(h, Level.END, RADIUS);
        ServerLevel surface = server.getLevel(area.surface());
        // The border's east edge (that column outside) is the west edge of the chunks three east of the anchor's.
        int edge = (area.centerChunk().x + 3) * 16;
        List<ChunkPos> past = chunks(area).stream().filter(c -> c.getMinBlockX() >= edge).toList();
        h.startSequence()
                .thenWaitUntil(eachTick(() -> progress(area)))
                .thenExecute(() -> {
                    LandingPregen.Progress p = progress(area);
                    h.assertTrue(p.generated() + p.waiting() <= 20, "the preparation got too far before the border moved: " + p);
                    WorldBorder border = surface.getWorldBorder();
                    border.setCenter(edge - 1000, area.centerZ());
                    border.setSize(2000);
                })
                .thenWaitUntil(eachTick(() -> h.assertTrue(progress(area).phase() == LandingPregen.Phase.READY, "not ready yet: " + progress(area))))
                .thenExecute(() -> {
                    LandingPregen.Progress p = progress(area);
                    h.assertTrue(p.pastBorder() == past.size() && p.existing() + p.generated() + p.pastBorder() == area.chunkCount(),
                            "with " + past.size() + " of the area's " + area.chunkCount() + " chunks past the border, the preparation says " + p);
                    List<ChunkPos> generatedPast = past.stream().filter(c -> TerrainSummary.surveyed(surface, c)).toList();
                    h.assertTrue(generatedPast.isEmpty(), "chunks past the world border were generated: " + generatedPast);
                    h.assertFalse(LandingPregen.ready(server, area), "an area with chunks left out past the border is noted as ready");
                    assertNothingHeld(h, surface, area);
                })
                .thenSucceed();
    }

    /**
     * Closing the server part-way waits for the chunks asked for, so that none is half generated: vanilla can hang on
     * one (worlds closed during pre-generation did).
     */
    @GameTest(template = ROOM, batch = CLOSING, timeoutTicks = TIMEOUT)
    public static void chunksAskedForAreFinishedBeforeClosing(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        LandingArea area = overFreshGround(h, Level.OVERWORLD, RADIUS);
        ServerLevel surface = server.getLevel(area.surface());
        h.startSequence()
                .thenWaitUntil(eachTick(() -> h.assertTrue(!LandingPregen.ticketChunks().isEmpty(), "no chunks asked for yet")))
                .thenExecute(() -> {
                    LandingPregen.finishAsked(server);
                    List<ChunkPos> half = LandingPregen.ticketChunks().stream().filter(c -> surface.getChunkSource().getChunkNow(c.x, c.z) == null).toList();
                    h.assertTrue(half.isEmpty(), "chunks still not generated: " + half);
                })
                .thenSucceed();
    }
}

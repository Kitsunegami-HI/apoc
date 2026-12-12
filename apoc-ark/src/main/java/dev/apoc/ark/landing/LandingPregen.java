package dev.apoc.ark.landing;

import com.mojang.logging.LogUtils;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.ship.ArkState;
import dev.apoc.ark.voyage.ArkVoyage;
import dev.apoc.ark.voyage.Voyages;
import dev.apoc.map.SurveyReport;
import dev.apoc.map.TerrainSummary;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import javax.annotation.Nullable;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.border.WorldBorder;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

/**
 * Gets the landing area ready the first time the ark stops over it (#130): when the server starts, and whenever the
 * area moves (a new world spawn or anchor). A voyage's destination is made ready while the ark sails there, from the
 * moment it is ordered ({@link #target}); it moors only once that is done ({@code Voyages}). Three steps:
 *
 * <ol>
 *   <li><b>Survey</b>: apoc-map reads the chunks of the area that already exist, so ground generated before (perhaps
 *   before apoc-map was there) shows on the map. This never generates a chunk.</li>
 *   <li><b>Generate</b>: every chunk of the area not surveyed by then is asked for with a temporary ticket
 *   ({@code apoc_ark_pregen}), nearest the anchor first: up to {@code [pregen] chunksPerTick} each tick and
 *   {@value #MAX_WAITING} waiting at once ({@value #AHEAD_WAITING} for a voyage's destination). While the average
 *   tick is longer than {@code pauseAboveMspt} it slows to one chunk every {@value #BUSY_EVERY} ticks, so a server that
 *   is always that busy still gets there. A chunk wholly past
 *   the world border, as the border is when its turn comes, is left out. The chunk is generated off the main thread;
 *   once it is a full chunk its ticket goes, and it unloads (and is saved) as any chunk nobody holds. Nothing stays
 *   loaded.</li>
 *   <li><b>Survey again</b>, so the new ground shows on the map whether or not apoc-map surveys passively.</li>
 * </ol>
 *
 * Once ready, the world's ark data notes the area ({@code apoc_ark_ship.dat}): it is done once per world per area, and
 * {@code /apoc_ark landing prepare} does it again. With {@code chunksPerTick} 0 only the first step runs, on every start,
 * and nothing is noted. Turned to 0 part-way, generation lets the chunks it asked for finish, the new ground is
 * surveyed, and it stops there with a warning, the area not noted; turned back on (a config reload), it carries on by
 * itself. An area with chunks left out past the world border is not noted either, so they are done on a later start if
 * the border has widened. The world border is checked every tick: when it moves (as {@code /worldborder} does) and cuts
 * the area, a warning is logged once. The pod screen shows how far it has got; standard pods land only on surveyed
 * ground anyway.
 */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class LandingPregen {
    private static final Logger LOG = LogUtils.getLogger();
    /** The most chunks asked for and not yet generated at once. */
    static final int MAX_WAITING = 64;
    /**
     * The same, for a voyage's destination: the ark takes minutes to get there, and people play on meanwhile, so it goes
     * a few at a time.
     */
    public static final int AHEAD_WAITING = 8;
    /** While the server is busy, one chunk is asked for every this many ticks. */
    public static final int BUSY_EVERY = 20;
    private static final TicketType<ChunkPos> TICKET = TicketType.create("apoc_ark_pregen", Comparator.comparingLong(ChunkPos::toLong));

    /** Where the preparation of an area has got to. */
    public enum Phase {
        /** Reading the chunks that already exist. */
        SURVEYING,
        /** Generating the rest. */
        GENERATING,
        /** Reading the new chunks. */
        RESURVEYING,
        /** Done: generated and surveyed, or (with generation off, from the start or part-way) surveyed as far as it exists. */
        READY
    }

    /**
     * How far the preparation of {@code area} has got.
     *
     * @param total     the chunks the area reaches into
     * @param existing  how many of them had been generated (and surveyed) before
     * @param generated how many have been generated since
     * @param pastBorder how many were left out, wholly past the world border
     * @param waiting   how many are asked for and not generated yet
     * @param paused    whether the server is busy, so generation is down to a chunk every {@value #BUSY_EVERY} ticks
     * @param generating whether generation is on ({@code chunksPerTick} above 0); once ready, whether it was at the end
     * @param millis    how long it has taken so far, or took
     */
    public record Progress(LandingArea area, Phase phase, int total, int existing, int generated, int pastBorder, int waiting,
                           boolean paused, boolean generating, long millis) {
        /** 0–100: 100 when ready, and generated whole; with generation off, how much of it exists. */
        public int percent() {
            int done = (int) ((existing + generated + pastBorder) * 100L / Math.max(1, total));
            if (phase == Phase.READY) return generating ? 100 : Math.min(100, done);
            return Math.min(99, done);
        }
    }

    private static final class Job {
        final LandingArea area;
        /** Whether it is a voyage's destination, prepared ahead of the ark ({@link #AHEAD_WAITING}). */
        final boolean ahead;
        final long started = System.nanoTime();
        Phase phase = Phase.SURVEYING;
        @Nullable CompletableFuture<SurveyReport> survey;
        final ArrayDeque<ChunkPos> queue = new ArrayDeque<>();
        final List<ChunkPos> waiting = new ArrayList<>();
        int existing, generated, pastBorder;
        boolean paused, generating;
        /** Generation was turned off part-way: this many chunks were left. */
        int leftWhenStopped = -1;
        /** It ended early because generation was off, from the start or part-way: it starts again once that is on. */
        boolean cutShort;
        long lastAsked = Long.MIN_VALUE / 2;
        long generationStarted, generationNanos, finished;

        Job(LandingArea area, boolean ahead) {
            this.area = area;
            this.ahead = ahead;
        }

        Progress progress() {
            long end = phase == Phase.READY ? finished : System.nanoTime();
            return new Progress(area, phase, area.chunkCount(), existing, generated, pastBorder, waiting.size(), paused, generating,
                    (end - started) / 1_000_000);
        }
    }

    private static @Nullable Job job;
    /** The area looked at last tick, to notice when it moves. */
    private static @Nullable LandingArea seen;
    private static volatile boolean busyForTests;
    /** The world border over the area last tick, to notice when it moves. */
    private static @Nullable BorderLine borderSeen;

    private LandingPregen() {}

    /** How far the current landing area's preparation has got; empty if it was ready before this server started. */
    public static Optional<Progress> progress() {
        Job j = job;
        return j == null ? Optional.empty() : Optional.of(j.progress());
    }

    /** The pod screen's "surveying" figure for {@code area}: 0–99 while it is being prepared, -1 once ready. */
    public static int surveyingPercent(LandingArea area) {
        Job j = job;
        if (j == null || !j.area.equals(area) || j.phase == Phase.READY) return -1;
        return j.progress().percent();
    }

    /** The chunks the preparation holds loaded right now (ticket {@code apoc_ark_pregen}); for GameTests and debugging. */
    public static Set<ChunkPos> ticketChunks() {
        Job j = job;
        return j == null ? Set.of() : Set.copyOf(j.waiting);
    }

    /** For GameTests: take the server as busy (its ticks too long) until called again with false. */
    public static void busyForTests(boolean busy) {
        busyForTests = busy;
    }

    /** Whether {@code area} has been made ready in this world. */
    public static boolean ready(MinecraftServer server, LandingArea area) {
        return ArkState.get(server).landingAreaReady(area.key());
    }

    /** Whether {@code area}'s preparation is over: it is ready, or with generation off, surveyed as far as it exists. */
    public static boolean done(MinecraftServer server, LandingArea area) {
        Job j = job;
        return ready(server, area) || j != null && j.area.equals(area) && j.phase == Phase.READY;
    }

    /**
     * Prepares the current landing area again from the start, whether or not it was ready: for an admin who turned
     * generation on, or deleted ground. False without a landing area (no ark, or no surface).
     */
    public static boolean prepareAgain(MinecraftServer server) {
        Optional<LandingArea> area = target(server);
        if (area.isEmpty()) return false;
        ArkState.get(server).markLandingAreaReady(area.get().key(), false);
        stop(server);
        seen = area.get();
        job = new Job(area.get(), Voyages.destination(server).isPresent());
        return true;
    }

    /**
     * The landing area to prepare: where the ark is bound, while a voyage is planned or under way (from the moment it is
     * ordered); else where it is.
     */
    public static Optional<LandingArea> target(MinecraftServer server) {
        return Voyages.destination(server).or(() -> LandingArea.current(server));
    }

    @SubscribeEvent
    static void onTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        LandingArea area = target(server).orElse(null);
        if (!Objects.equals(area, seen)) {
            seen = area;
            borderSeen = null;
            stop(server);
            if (area != null) {
                if (Voyages.destination(server).isEmpty() && ArkVoyage.get(server).moored(ArkConfig.ship()).isEmpty()) warnIfMovedIn(area);
                if (!ready(server, area)) job = new Job(area, Voyages.destination(server).isPresent());
            }
        }
        if (area != null) checkBorder(server, area);
        Job j = job;
        if (j != null && j.phase == Phase.READY && j.cutShort && ArkConfig.pregen().chunksPerTick() > 0) {
            // Turned back on (a config reload) with the area left part-done: carry on, from what is there now.
            LOG.info("Generation is on again: carrying on with the landing area round {} {} on {}", j.area.centerX(), j.area.centerZ(),
                    j.area.surface().location());
            stop(server);
            j = job = new Job(j.area, j.ahead);
        }
        if (j != null && j.phase != Phase.READY) tick(server, j);
    }

    @SubscribeEvent
    static void onStopping(ServerStoppingEvent event) {
        finishAsked(event.getServer());
        stop(event.getServer());
        seen = null;
    }

    /**
     * Waits for the chunks asked for to be generated. A server closing with any half generated may never finish, its
     * worlds unsaved: vanilla goes round and round unloading a chunk that is still being generated
     * ({@code ChunkMap.scheduleUnload}), and the generating waits for the thread going round.
     */
    public static void finishAsked(MinecraftServer server) {
        Job j = job;
        ServerLevel surface = j == null ? null : server.getLevel(j.area.surface());
        if (surface == null) return;
        for (ChunkPos pos : j.waiting) surface.getChunk(pos.x, pos.z);
    }

    /** Drops the job, letting go of every chunk it holds. */
    private static void stop(MinecraftServer server) {
        Job j = job;
        job = null;
        if (j == null) return;
        ServerLevel surface = server.getLevel(j.area.surface());
        if (surface != null) {
            for (ChunkPos pos : j.waiting) surface.getChunkSource().removeRegionTicket(TICKET, pos, 0, pos);
        }
        j.waiting.clear();
        if (j.survey != null) j.survey.cancel(false);
    }

    private static void tick(MinecraftServer server, Job j) {
        ServerLevel surface = server.getLevel(j.area.surface());
        if (surface == null) return;
        ArkConfig.Pregen budget = ArkConfig.pregen();
        j.generating = budget.chunksPerTick() > 0;
        switch (j.phase) {
            case SURVEYING -> {
                if (j.survey == null) j.survey = TerrainSummary.survey(surface, j.area.fromChunk(), j.area.toChunk());
                if (!j.survey.isDone()) return;
                j.survey = null;
                queueUnsurveyed(surface, j);
                if (!j.generating || j.queue.isEmpty()) {
                    j.cutShort = !j.generating;
                    ready(server, j, j.generating);
                } else {
                    j.phase = Phase.GENERATING;
                    j.generationStarted = System.nanoTime();
                    LOG.info("Generating the landing area round {} {} on {}: {} of its {} chunks, at most {} a tick", j.area.centerX(),
                            j.area.centerZ(), j.area.surface().location(), j.queue.size(), j.area.chunkCount(), budget.chunksPerTick());
                }
            }
            case GENERATING -> {
                for (Iterator<ChunkPos> it = j.waiting.iterator(); it.hasNext(); ) {
                    ChunkPos pos = it.next();
                    if (surface.getChunkSource().getChunkNow(pos.x, pos.z) == null) continue;
                    surface.getChunkSource().removeRegionTicket(TICKET, pos, 0, pos);
                    it.remove();
                    j.generated++;
                }
                long now = server.getTickCount();
                j.paused = busy(server, budget);
                int allowed = !j.generating ? 0 : !j.paused ? budget.chunksPerTick() : now - j.lastAsked >= BUSY_EVERY ? 1 : 0;
                WorldBorder border = surface.getWorldBorder();
                int most = j.ahead ? AHEAD_WAITING : MAX_WAITING;
                for (int asked = 0; asked < allowed && j.waiting.size() < most && !j.queue.isEmpty(); ) {
                    ChunkPos pos = j.queue.poll();
                    if (!touches(border, pos)) {
                        j.pastBorder++;
                        continue;
                    }
                    surface.getChunkSource().addRegionTicket(TICKET, pos, 0, pos);
                    j.waiting.add(pos);
                    j.lastAsked = now;
                    asked++;
                }
                if (j.waiting.isEmpty() && (j.queue.isEmpty() || !j.generating)) {
                    // All generated, or generation turned off with nothing left waiting: survey what there is now.
                    j.generationNanos = System.nanoTime() - j.generationStarted;
                    if (!j.queue.isEmpty()) {
                        j.leftWhenStopped = j.queue.size();
                        j.cutShort = true;
                        j.queue.clear();
                    }
                    j.phase = Phase.RESURVEYING;
                }
            }
            case RESURVEYING -> {
                if (j.survey == null) j.survey = TerrainSummary.survey(surface, j.area.fromChunk(), j.area.toChunk());
                if (!j.survey.isDone()) return;
                j.survey = null;
                ready(server, j, j.leftWhenStopped < 0 && j.pastBorder == 0);
            }
            case READY -> {}
        }
    }

    /** Whether the server is busy: its average tick longer than {@code pauseAboveMspt} (0: never). */
    private static boolean busy(MinecraftServer server, ArkConfig.Pregen budget) {
        return busyForTests || budget.pauseAboveMspt() > 0 && server.getAverageTickTimeNanos() > budget.pauseAboveMspt() * 1_000_000L;
    }

    /** Warns, when the ark comes to {@code area}, if it is not where the config put it (moved in from the world's edge). */
    private static void warnIfMovedIn(LandingArea area) {
        ArkConfig.ship().anchor().filter(a -> a.x() != area.centerX() || a.z() != area.centerZ()).ifPresent(a -> LOG.warn(
                "[ark] anchor {} {} is too near the edge of the world for a landing area {} blocks each way: the ark anchors at {} {}",
                a.x(), a.z(), area.radius(), area.centerX(), area.centerZ()));
    }

    /**
     * A world border, taken where it is heading: one on the move ({@code /worldborder set <size> <seconds>}) counts as
     * where it will stop, so the move is one change.
     */
    private record BorderLine(double centerX, double centerZ, double size) {
        static BorderLine of(WorldBorder border) {
            return new BorderLine(border.getCenterX(), border.getCenterZ(), border.getLerpTarget());
        }
    }

    /** Warns once each time the world border moves (or the ark comes to {@code area}) if it cuts the area. */
    private static void checkBorder(MinecraftServer server, LandingArea area) {
        ServerLevel surface = server.getLevel(area.surface());
        if (surface == null) return;
        BorderLine line = BorderLine.of(surface.getWorldBorder());
        if (line.equals(borderSeen)) return;
        borderSeen = line;
        if (area.within(line.centerX(), line.centerZ(), line.size())) return;
        LOG.warn("The landing area round {} {} on {} ({} blocks each way) reaches past the world border (centre {} {}, size {}):"
                        + " pods land only inside the border, and pre-generation leaves out the chunks past it. Move [ark] anchor,"
                        + " shrink landingRadius or widen the border.", area.centerX(), area.centerZ(), area.surface().location(), area.radius(),
                (long) line.centerX(), (long) line.centerZ(), (long) line.size());
    }

    /** Whether any column of {@code chunk} is inside {@code border} as it is now. */
    private static boolean touches(WorldBorder border, ChunkPos chunk) {
        return chunk.getMaxBlockX() >= border.getMinX() && chunk.getMinBlockX() < border.getMaxX()
                && chunk.getMaxBlockZ() >= border.getMinZ() && chunk.getMinBlockZ() < border.getMaxZ();
    }

    /** Queues the area's chunks not surveyed yet, nearest the anchor first, and counts the others as there already. */
    private static void queueUnsurveyed(ServerLevel surface, Job j) {
        ChunkPos from = j.area.fromChunk(), to = j.area.toChunk(), centre = j.area.centerChunk();
        List<ChunkPos> missing = new ArrayList<>();
        j.existing = 0;
        for (int x = from.x; x <= to.x; x++) {
            for (int z = from.z; z <= to.z; z++) {
                ChunkPos pos = new ChunkPos(x, z);
                if (TerrainSummary.surveyed(surface, pos)) j.existing++;
                else missing.add(pos);
            }
        }
        missing.sort(Comparator.comparingLong(p -> (long) (p.x - centre.x) * (p.x - centre.x) + (long) (p.z - centre.z) * (p.z - centre.z)));
        j.queue.clear();
        j.queue.addAll(missing);
    }

    /** The area is ready; noted in the world's ark data only if it was generated ({@code note}). */
    private static void ready(MinecraftServer server, Job j, boolean note) {
        j.phase = Phase.READY;
        j.paused = false;
        j.finished = System.nanoTime();
        if (note) ArkState.get(server).markLandingAreaReady(j.area.key(), true);
        LandingArea a = j.area;
        String pastBorder = j.pastBorder == 0 ? "" : "; " + j.pastBorder + " past the world border left out";
        if (j.leftWhenStopped >= 0) {
            LOG.warn("Generation of the landing area round {} {} on {} was turned off part-way ([pregen] chunksPerTick is 0): {} chunks"
                            + " generated, {} not{}. Standard pods land only on ground that exists; it carries on by itself once generation"
                            + " is on again.", a.centerX(), a.centerZ(), a.surface().location(), j.generated, j.leftWhenStopped, pastBorder);
        } else if (j.generated > 0) {
            LOG.info("Landing area round {} {} on {} ready in {} s: {} chunks generated in {} s ({} a second), {} there already{}",
                    a.centerX(), a.centerZ(), a.surface().location(), String.format("%.1f", (j.finished - j.started) / 1e9), j.generated,
                    String.format("%.1f", j.generationNanos / 1e9), String.format("%.0f", j.generated / Math.max(1e-9, j.generationNanos / 1e9)),
                    j.existing, pastBorder);
        } else {
            LOG.info("Landing area round {} {} on {} surveyed in {} s: {} of its {} chunks there{}{}", a.centerX(), a.centerZ(),
                    a.surface().location(), String.format("%.1f", (j.finished - j.started) / 1e9), j.existing, a.chunkCount(), pastBorder,
                    j.generating ? "" : " (generation is off: [pregen] chunksPerTick is 0)");
        }
    }
}

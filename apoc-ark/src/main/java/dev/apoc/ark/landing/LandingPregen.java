package dev.apoc.ark.landing;

import com.mojang.logging.LogUtils;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.ship.ArkState;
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
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

/**
 * Gets the landing area ready the first time the ark stops over it (#130): when the server starts, and whenever the
 * area moves (a new world spawn or anchor; sailing, in M3a). Three steps:
 *
 * <ol>
 *   <li><b>Survey</b>: apoc-map reads the chunks of the area that already exist, so ground generated before (perhaps
 *   before apoc-map was there) shows on the map. This never generates a chunk.</li>
 *   <li><b>Generate</b>: every chunk of the area not surveyed by then is asked for with a temporary ticket
 *   ({@code apoc_ark_pregen}), nearest the anchor first: up to {@code [pregen] chunksPerTick} each tick and
 *   {@value #MAX_WAITING} waiting at once, and none while the average tick is longer than {@code pauseAboveMspt}. The
 *   chunk is generated off the main thread; once it is a full chunk its ticket goes, and it unloads (and is saved) as
 *   any chunk nobody holds. Nothing stays loaded.</li>
 *   <li><b>Survey again</b>, so the new ground shows on the map whether or not apoc-map surveys passively.</li>
 * </ol>
 *
 * Once ready, the world's ark data notes the area ({@code apoc_ark_ship.dat}): it is done once per world per area, and
 * {@code /apoc_ark landing prepare} does it again. With {@code chunksPerTick} 0 only the first step runs, on every start,
 * and nothing is noted. The pod screen shows how far it has got; standard pods land only on surveyed ground anyway.
 */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class LandingPregen {
    private static final Logger LOG = LogUtils.getLogger();
    /** The most chunks asked for and not yet generated at once. */
    static final int MAX_WAITING = 64;
    private static final TicketType<ChunkPos> TICKET = TicketType.create("apoc_ark_pregen", Comparator.comparingLong(ChunkPos::toLong));

    /** Where the preparation of an area has got to. */
    public enum Phase {
        /** Reading the chunks that already exist. */
        SURVEYING,
        /** Generating the rest. */
        GENERATING,
        /** Reading the new chunks. */
        RESURVEYING,
        /** Done: generated and surveyed, or (with generation off) surveyed as far as it exists. */
        READY
    }

    /**
     * How far the preparation of {@code area} has got.
     *
     * @param total     the chunks the area reaches into
     * @param existing  how many of them had been generated (and surveyed) before
     * @param generated how many have been generated since
     * @param waiting   how many are asked for and not generated yet
     * @param paused    whether it is waiting for the server's ticks to get shorter
     * @param generating whether generation is on ({@code chunksPerTick} above 0)
     * @param millis    how long it has taken so far, or took
     */
    public record Progress(LandingArea area, Phase phase, int total, int existing, int generated, int waiting, boolean paused,
                           boolean generating, long millis) {
        /** 0–100; 100 only when ready. */
        public int percent() {
            if (phase == Phase.READY) return 100;
            return Math.min(99, (int) ((existing + generated) * 100L / Math.max(1, total)));
        }
    }

    private static final class Job {
        final LandingArea area;
        final long started = System.nanoTime();
        Phase phase = Phase.SURVEYING;
        @Nullable CompletableFuture<SurveyReport> survey;
        final ArrayDeque<ChunkPos> queue = new ArrayDeque<>();
        final List<ChunkPos> waiting = new ArrayList<>();
        int existing, generated;
        boolean paused, generating;
        long generationStarted, generationNanos, finished;

        Job(LandingArea area) {
            this.area = area;
        }

        Progress progress() {
            long end = phase == Phase.READY ? finished : System.nanoTime();
            return new Progress(area, phase, area.chunkCount(), existing, generated, waiting.size(), paused, generating, (end - started) / 1_000_000);
        }
    }

    private static @Nullable Job job;
    /** The area looked at last tick, to notice when it moves. */
    private static @Nullable LandingArea seen;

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

    /** Whether {@code area} has been made ready in this world. */
    public static boolean ready(MinecraftServer server, LandingArea area) {
        return ArkState.get(server).landingAreaReady(area.key());
    }

    /**
     * Prepares the current landing area again from the start, whether or not it was ready: for an admin who turned
     * generation on, or deleted ground. False without a landing area (no ark, or no surface).
     */
    public static boolean prepareAgain(MinecraftServer server) {
        Optional<LandingArea> area = LandingArea.current(server);
        if (area.isEmpty()) return false;
        ArkState.get(server).markLandingAreaReady(area.get().key(), false);
        stop(server);
        seen = area.get();
        job = new Job(area.get());
        return true;
    }

    @SubscribeEvent
    static void onTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        LandingArea area = LandingArea.current(server).orElse(null);
        if (!Objects.equals(area, seen)) {
            seen = area;
            stop(server);
            if (area != null && !ready(server, area)) job = new Job(area);
        }
        Job j = job;
        if (j != null && j.phase != Phase.READY) tick(server, j);
    }

    @SubscribeEvent
    static void onStopping(ServerStoppingEvent event) {
        stop(event.getServer());
        seen = null;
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
                j.paused = budget.pauseAboveMspt() > 0 && server.getAverageTickTimeNanos() > budget.pauseAboveMspt() * 1_000_000L;
                if (!j.paused) {
                    for (int asked = 0; asked < budget.chunksPerTick() && j.waiting.size() < MAX_WAITING && !j.queue.isEmpty(); asked++) {
                        ChunkPos pos = j.queue.poll();
                        surface.getChunkSource().addRegionTicket(TICKET, pos, 0, pos);
                        j.waiting.add(pos);
                    }
                }
                if (j.queue.isEmpty() && j.waiting.isEmpty()) {
                    j.generationNanos = System.nanoTime() - j.generationStarted;
                    j.phase = Phase.RESURVEYING;
                }
            }
            case RESURVEYING -> {
                if (j.survey == null) j.survey = TerrainSummary.survey(surface, j.area.fromChunk(), j.area.toChunk());
                if (!j.survey.isDone()) return;
                j.survey = null;
                ready(server, j, true);
            }
            case READY -> {}
        }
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
        if (j.generated > 0) {
            LOG.info("Landing area round {} {} on {} ready in {} s: {} chunks generated in {} s ({} a second), {} there already",
                    a.centerX(), a.centerZ(), a.surface().location(), String.format("%.1f", (j.finished - j.started) / 1e9), j.generated,
                    String.format("%.1f", j.generationNanos / 1e9), String.format("%.0f", j.generated / Math.max(1e-9, j.generationNanos / 1e9)), j.existing);
        } else {
            LOG.info("Landing area round {} {} on {} surveyed in {} s: {} of its {} chunks there{}", a.centerX(), a.centerZ(),
                    a.surface().location(), String.format("%.1f", (j.finished - j.started) / 1e9), j.existing, a.chunkCount(),
                    note ? "" : " (generation is off: [pregen] chunksPerTick is 0)");
        }
    }
}

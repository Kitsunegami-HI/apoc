package dev.apoc.ark.camp;

import com.mojang.logging.LogUtils;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.landing.LandingArea;
import dev.apoc.ark.landing.LandingPregen;
import dev.apoc.ark.ship.ArkState;
import dev.apoc.lib.attach.SpawnOrigin;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.map.TerrainSummary;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Clearable;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

/**
 * The moving high-ground sniper nest in the ark's landing area (one in the world at a time):
 * {@code [ark] sniperNestTemplate} ({@code apoc_ark:camp/sniper_nest} by default), bringing Alpha Wolf and searchable
 * sniper-post containers via data markers. Relocates both when the ark anchors over a new landing area and when the
 * current landing area's region epoch advances ({@link RegionQuery#at}), or on {@code /apoc_ark sniper_nest place}.
 */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class SniperNests {
    private static final Logger LOG = LogUtils.getLogger();
    private static final TicketType<ChunkPos> TICKET = TicketType.create("apoc_ark_sniper_nest", Comparator.comparingLong(ChunkPos::toLong));
    /** Strict candidates loaded and checked, then eased candidates if no strict ridge worked. */
    static final int TRIES = 48;
    /** Unloaded candidates drawn and ranked by height/biome before chunk loading begins. */
    private static final int POOL = 160;
    private static final int MAX_DRAWS = POOL * 8;
    /** Radius around the old nest loaded to clear Alpha Wolf and any summoned companion hound now (those further go as they load). */
    public static final int OCCUPANT_REACH = 32;

    private static @Nullable Job job;
    private static final Set<ResourceLocation> MISSING = new HashSet<>();
    private static @Nullable LongSupplier testEpoch;

    private SniperNests() {}

    /** Test hook: overrides the region epoch read for the landing area anchor until reset with null. */
    public static void setTestEpoch(@Nullable LongSupplier epoch) {
        testEpoch = epoch;
    }

    @SubscribeEvent
    static void onTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (job == null) job = due(server);
        if (job != null && job.step()) job = null;
    }

    @SubscribeEvent
    static void onStopping(ServerStoppingEvent event) {
        if (job != null) job.letGo(true);
        job = null;
    }

    /**
     * Who a nest taken away had put in, and what they summoned, does not come back: its boss may have been out of the
     * chunks loaded round the nest as it went (Alpha Wolf's home reaches far wider), and would come in again as his chunk
     * loads.
     * Nothing here touches the world (this may come before the chunk is ready).
     */
    @SubscribeEvent
    static void onJoin(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        ArkState state = ArkState.get(level.getServer());
        if (!state.anySniperNestGone()) return;
        Entity entity = event.getEntity();
        if (state.sniperNestGone(entity.getUUID()) || summonedBy(entity, state::sniperNestGone)) event.setCanceled(true);
    }

    /** Whether {@code entity} came from (was summoned or turned by) one of {@code whom}. */
    private static boolean summonedBy(Entity entity, Predicate<UUID> whom) {
        return SpawnOrigin.marked(entity) && SpawnOrigin.get(entity).parent().filter(whom).isPresent();
    }

    /** Placement cycle key combining the landing area key and region epoch (epoch 0 omits the suffix). */
    public static String cycleKey(MinecraftServer server, LandingArea area) {
        long epoch = epoch(server, area);
        return epoch == 0 ? area.key() : area.key() + " @" + epoch;
    }

    private static long epoch(MinecraftServer server, LandingArea area) {
        if (testEpoch != null) return testEpoch.getAsLong();
        ServerLevel surface = server.getLevel(area.surface());
        if (surface == null) return 0;
        return RegionQuery.get().at(surface, new BlockPos(area.centerX(), 0, area.centerZ())).epoch();
    }

    /** The move, when one is due; with no template too, so the last nest goes (and none comes) once the cycle turns. */
    private static @Nullable Job due(MinecraftServer server) {
        // On the GameTest server the nest stands only where a test sets it: else every batch with a landing area would
        // build and move one, its work slowing the other batches' timed tests (a ferry late to land, say).
        if (server instanceof net.minecraft.gametest.framework.GameTestServer && !ArkConfig.sniperNestOverridden()) return null;
        LandingArea area = LandingArea.current(server).orElse(null);
        if (area == null || !LandingPregen.done(server, area)) return null;
        // Wait for the stall in this landing area to finish siting first so the nest keeps clear of it.
        if (Stalls.busy()) return null;
        ArkState state = ArkState.get(server);
        if (ArkConfig.stall().template().isPresent() && !state.stallArea().filter(area.key()::equals).isPresent()) return null;
        String cycle = cycleKey(server, area);
        if (state.sniperNestCycle().filter(cycle::equals).isPresent()) return null;
        return new Job(server, area, cycle, false, false);
    }

    /** Whether the sniper nest is currently moving: clearing the old one, siting, or building. */
    public static boolean busy() {
        return job != null;
    }

    /** Moves the sniper nest into the current landing area now (removing any previous one). */
    public static boolean place(MinecraftServer server) {
        LandingArea area = LandingArea.current(server).orElse(null);
        if (job != null || area == null) return false;
        job = new Job(server, area, cycleKey(server, area), true, false);
        return true;
    }

    /** Removes the sniper nest and records the current cycle as done so none returns until the next refresh. */
    public static boolean remove(MinecraftServer server) {
        LandingArea area = LandingArea.current(server).orElse(null);
        if (job != null || area == null || ArkState.get(server).sniperNest().isEmpty()) return false;
        job = new Job(server, area, cycleKey(server, area), true, true);
        return true;
    }

    private static void letGo(ServerLevel level, List<ChunkPos> chunks, boolean loadFirst) {
        if (loadFirst) chunks.forEach(c -> level.getChunk(c.x, c.z));
        chunks.forEach(c -> level.getChunkSource().removeRegionTicket(TICKET, c, 0, c));
    }

    private record Ranked(int x, int z, double score) {}

    /** Relocation job for one landing-area cycle. */
    private static final class Job {
        private final MinecraftServer server;
        private final LandingArea area;
        private final String cycle;
        private final boolean asked;
        private final boolean onlyRemove;
        private boolean removed;
        private @Nullable ServerLevel holding;
        private List<ChunkPos> held = List.of();
        private @Nullable RandomSource random;
        private @Nullable List<Ranked> strictPool;
        private @Nullable List<Ranked> easedPool;
        private int tried;
        private @Nullable StallSites.Site site;

        Job(MinecraftServer server, LandingArea area, String cycle, boolean asked, boolean onlyRemove) {
            this.server = server;
            this.area = area;
            this.cycle = cycle;
            this.asked = asked;
            this.onlyRemove = onlyRemove;
        }

        boolean step() {
            ArkState state = ArkState.get(server);
            if (!removed) {
                ArkState.SniperNest old = state.sniperNest().orElse(null);
                ServerLevel there = old == null ? null : server.getLevel(old.dimension());
                if (there != null) {
                    if (held.isEmpty()) {
                        hold(there, chunks(old.box().inflatedBy(OCCUPANT_REACH)));
                        return false;
                    }
                    if (!loaded()) return false;
                    take(there, old);
                    letGo(false);
                }
                state.forgetSniperNest();
                removed = true;
                if (onlyRemove) {
                    state.noteSniperNest(cycle, null);
                    return true;
                }
            }

            ResourceLocation id = ArkConfig.sniperNest().template().orElse(null);
            ServerLevel surface = server.getLevel(area.surface());
            StructureTemplate template = id == null || surface == null ? null : surface.getStructureManager().get(id).orElse(null);
            if (template == null) {
                if (id != null && MISSING.add(id)) LOG.info("No sniper nest template {}: no sniper nest", id);
                state.noteSniperNest(cycle, null);
                return true;
            }
            ArkState.Stall stall = state.stall().orElse(null);
            if (site == null) {
                site = next(surface, template, stall);
                if (site == null) {
                    LOG.warn("No high-ground site for sniper nest {} in {} after {} tries", id, cycle, tried);
                    state.noteSniperNest(cycle, null);
                    return true;
                }
                hold(surface, site.chunks());
                return false;
            }
            if (!loaded()) return false;

            boolean eased = tried > TRIES;
            SniperNestSites.Rules rules = new SniperNestSites.Rules(ArkConfig.sniperNest().distance(), eased);
            StallSites.Site chosen = null;
            Optional<String> lastReason = Optional.empty();
            for (Rotation rotation : SniperNestSites.rotationsDownhill(surface, site.centerX(), site.centerZ(), true, random)) {
                StallSites.Site oriented = StallSites.site(template, site.centerX(), 0, site.centerZ(), rotation);
                Optional<String> why = SniperNestSites.far(surface, area, stall, oriented, rules)
                        .or(() -> SniperNestSites.ground(surface, oriented, rules));
                if (why.isEmpty()) {
                    chosen = oriented;
                    break;
                }
                lastReason = why;
            }
            if (chosen == null) {
                LOG.debug("The sniper nest will not stand at {} {}: {}", site.centerX(), site.centerZ(), lastReason.orElse("rejected"));
                letGo(false);
                site = null;
                return false;
            }
            build(state, surface, id, template, chosen);
            letGo(false);
            return true;
        }

        private @Nullable StallSites.Site next(ServerLevel surface, StructureTemplate template, @Nullable ArkState.Stall stall) {
            if (random == null) random = RandomSource.create(surface.getSeed() ^ cycle.hashCode() * 0x9E3779B97F4A7C15L);
            if (tried < TRIES) {
                if (strictPool == null) strictPool = buildPool(surface, template, stall, false);
                if (!strictPool.isEmpty()) {
                    tried++;
                    Ranked top = strictPool.removeFirst();
                    return StallSites.site(template, top.x(), 0, top.z(), Rotation.NONE);
                }
                tried = TRIES;
            }
            if (tried < 2 * TRIES) {
                if (easedPool == null) easedPool = buildPool(surface, template, stall, true);
                if (!easedPool.isEmpty()) {
                    tried++;
                    Ranked top = easedPool.removeFirst();
                    return StallSites.site(template, top.x(), 0, top.z(), Rotation.NONE);
                }
            }
            return null;
        }

        private List<Ranked> buildPool(ServerLevel surface, StructureTemplate template, @Nullable ArkState.Stall stall, boolean eased) {
            SniperNestSites.Rules rules = new SniperNestSites.Rules(ArkConfig.sniperNest().distance(), eased);
            List<Ranked> pool = new ArrayList<>();
            int side = 2 * area.radius() + 1;
            for (int draw = 0; draw < MAX_DRAWS && pool.size() < POOL; draw++) {
                int x = area.minX() + random.nextInt(side);
                int z = area.minZ() + random.nextInt(side);
                StallSites.Site candidate = StallSites.site(template, x, 0, z, Rotation.NONE);
                if (SniperNestSites.far(surface, area, stall, candidate, rules).isEmpty()) {
                    pool.add(new Ranked(x, z, SniperNestSites.terrainScore(surface, x, z)));
                }
            }
            pool.sort(Comparator.comparingDouble(Ranked::score).reversed());
            return pool;
        }

        private void build(ArkState state, ServerLevel surface, ResourceLocation id, StructureTemplate template, StallSites.Site at) {
            BoundingBox pad = at.pad();
            int floor = CampGround.level(surface, pad.minX(), pad.minZ(), pad.getXSpan(), pad.getZSpan(), SniperNestSites.SLOPE);
            StallSites.Site placed = at.at(floor + 1);
            List<Entity> put = Camps.placeWithMarkers(surface, id, template, placed.origin(), placed.settings());
            List<UUID> occupants = put.stream().map(Entity::getUUID).toList();
            state.noteSniperNest(cycle, new ArkState.SniperNest(cycle, surface.dimension(), placed.origin(), placed.rotation(), placed.box(), occupants));
            List<ChunkPos> chunks = chunks(pad);
            TerrainSummary.survey(surface, chunks.getFirst(), chunks.getLast());
            LOG.info("Placed sniper nest {} in {} at {}, turned {}, {} put in by its markers{}",
                    id, surface.dimension().location(), placed.origin(), placed.rotation().getSerializedName(), occupants.size(),
                    asked ? " (asked for)" : "");
        }

        private void hold(ServerLevel level, List<ChunkPos> chunks) {
            chunks.forEach(c -> level.getChunkSource().addRegionTicket(TICKET, c, 0, c));
            holding = level;
            held = chunks;
        }

        private boolean loaded() {
            ServerLevel level = holding;
            return level != null && held.stream().allMatch(c -> level.getChunkSource().getChunkNow(c.x, c.z) != null && level.areEntitiesLoaded(c.toLong()));
        }

        void letGo(boolean loadFirst) {
            if (holding != null) SniperNests.letGo(holding, held, loadFirst);
            holding = null;
            held = List.of();
        }
    }

    private static List<ChunkPos> chunks(BoundingBox box) {
        return ChunkPos.rangeClosed(new ChunkPos(new BlockPos(box.minX(), 0, box.minZ())),
                new ChunkPos(new BlockPos(box.maxX(), 0, box.maxZ()))).toList();
    }

    /**
     * Clears {@code old}'s occupant (plus any summoned children) and its blocks, leaving the terrain underneath. Those
     * loaded go now, wherever they are; those not loaded go as they come back ({@link #onJoin}).
     */
    static void take(ServerLevel level, ArkState.SniperNest old) {
        Set<UUID> occupants = Set.copyOf(old.occupants());
        ArkState.get(level.getServer()).noteSniperNestGone(occupants);
        for (UUID id : occupants) {
            Entity occupant = level.getEntity(id);
            if (occupant != null) occupant.discard();
        }
        if (!occupants.isEmpty()) {
            List<Entity> summoned = new ArrayList<>();
            for (Entity e : level.getAllEntities()) {
                if (e != null && summonedBy(e, occupants::contains)) summoned.add(e);
            }
            summoned.forEach(Entity::discard);
        }
        BoundingBox box = old.box();
        for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
            if (level.getBlockState(p).isAir()) continue;
            Clearable.tryClear(level.getBlockEntity(p));
            level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        List<ChunkPos> boxChunks = chunks(box);
        TerrainSummary.survey(level, boxChunks.getFirst(), boxChunks.getLast());
        LOG.info("Took the sniper nest away from {} at {}", level.dimension().location(), old.origin());
    }
}

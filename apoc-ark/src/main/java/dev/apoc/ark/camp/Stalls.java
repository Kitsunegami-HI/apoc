package dev.apoc.ark.camp;

import com.mojang.logging.LogUtils;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.landing.LandingArea;
import dev.apoc.ark.landing.LandingPregen;
import dev.apoc.ark.ship.ArkState;
import dev.apoc.map.TerrainSummary;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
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
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

/**
 * The stall in the landing area (the lead, 2026-12-18): one in the world at a time, apoc-trade's 千両屋 by default
 * ({@code [ark] stallTemplate}), with its shopkeeper. Once the landing area the ark is over has been prepared
 * ({@link LandingPregen}), and it is not the one the stall was last put in, the stall moves: the old one goes, and a new
 * one comes in this area. Done once per area; {@code /apoc_ark stall place} does it again.
 *
 * <ol>
 *   <li><b>The old one goes.</b> The chunks round it are loaded (a ticket, as the camp's); then whoever its markers put in
 *   is discarded if she still keeps shop (bears {@link #KEEPS_SHOP}: a shopkeeper taken on by a player stays), and the
 *   blocks of its template's box become air. The ground under it stays as it was.</li>
 *   <li><b>A site.</b> From the world's seed and the area, so a world gets the same each time: a middle in the area and a
 *   way to face, at random, until one will do by where it is ({@link StallSites#far}); then the chunks round it are
 *   loaded and its ground looked at ({@link StallSites#ground}). {@value #TRIES} sites by the rules, as many again eased
 *   ({@link StallSites.Rules#eased}); then the area has none, and the log says so.</li>
 *   <li><b>Building.</b> The pad is levelled as the camp's ground is, sloped {@value StallSites#SLOPE} blocks out
 *   ({@link CampGround}); the template goes on it, its bottom layer one over the pad, and its markers are put in as the
 *   camp's are ({@link Camps}), turned with it.</li>
 * </ol>
 *
 * The world's ark data ({@link ArkState}) keeps the stall: its area, where, how turned, its box and who its markers put in.
 * If the server stops part-way, the chunks held are let go and it starts over next time: the old stall is forgotten only
 * once it has gone, an area noted only once its stall stands (or none could). Nothing brings a shopkeeper killed back
 * before the next move. Nothing protects the stall but its own blocks.
 */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class Stalls {
    private static final Logger LOG = LogUtils.getLogger();
    private static final TicketType<ChunkPos> TICKET = TicketType.create("apoc_ark_stall", Comparator.comparingLong(ChunkPos::toLong));
    /** Sites looked at by the rules, and as many again eased, before an area is given up on. */
    static final int TRIES = 48;
    /** Sites drawn for one try, until one will do by where it is. */
    private static final int DRAWS = 64;
    /** How far round its stall a shopkeeper is looked for when it goes, in blocks (she keeps within 6 of her shop). */
    static final int KEEPER_REACH = 16;
    /**
     * The scoreboard tag a shopkeeper bears while she keeps shop: apoc-companion's companion puts it on and takes it off
     * with her keeping shop. Only who bears it goes with the stall.
     */
    public static final String KEEPS_SHOP = "apoc.keeps_shop";

    private static @Nullable Job job;
    /** Templates already logged as missing. */
    private static final Set<ResourceLocation> MISSING = new HashSet<>();

    private Stalls() {}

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

    /** The stall's move, when one is due: the ark is over a prepared landing area that is not the stall's. */
    private static @Nullable Job due(MinecraftServer server) {
        LandingArea area = LandingArea.current(server).orElse(null);
        if (area == null || ArkState.get(server).stallArea().filter(area.key()::equals).isPresent()) return null;
        if (!LandingPregen.done(server, area)) return null;
        return new Job(server, area, false, false);
    }

    /** Whether the stall is on the move: going, being sited or built. */
    public static boolean busy() {
        return job != null;
    }

    /**
     * Moves the stall into the landing area now, as when the ark has moved: the old one goes (wherever it is), a new one
     * comes. False while it is already on the move, or with no landing area.
     */
    public static boolean place(MinecraftServer server) {
        LandingArea area = LandingArea.current(server).orElse(null);
        if (job != null || area == null) return false;
        job = new Job(server, area, true, false);
        return true;
    }

    /** Takes the stall away, and none comes in this landing area by itself. False while it is on the move, or with none. */
    public static boolean remove(MinecraftServer server) {
        LandingArea area = LandingArea.current(server).orElse(null);
        if (job != null || area == null || ArkState.get(server).stall().isEmpty()) return false;
        job = new Job(server, area, true, true);
        return true;
    }

    /** Lets go of {@code level}'s chunks, now if they have loaded. */
    private static void letGo(ServerLevel level, List<ChunkPos> chunks, boolean loadFirst) {
        // A chunk still being generated as the server closes may keep it from ever closing (LandingPregen#finishAsked).
        if (loadFirst) chunks.forEach(c -> level.getChunk(c.x, c.z));
        chunks.forEach(c -> level.getChunkSource().removeRegionTicket(TICKET, c, 0, c));
    }

    /** The stall's move into {@code area}. */
    private static final class Job {
        private final MinecraftServer server;
        private final LandingArea area;
        /** Asked for (a command): no stall is noted in the area otherwise, and it may be the one the stall is in. */
        private final boolean asked;
        /** Only the old one goes. */
        private final boolean onlyRemove;
        private boolean removed;
        private @Nullable ServerLevel holding;
        private List<ChunkPos> held = List.of();
        private @Nullable RandomSource random;
        private int tried;
        private @Nullable StallSites.Site site;

        Job(MinecraftServer server, LandingArea area, boolean asked, boolean onlyRemove) {
            this.server = server;
            this.area = area;
            this.asked = asked;
            this.onlyRemove = onlyRemove;
        }

        /** One tick of it: true once it is done. */
        boolean step() {
            ArkState state = ArkState.get(server);
            if (!removed) {
                ArkState.Stall old = state.stall().orElse(null);
                ServerLevel there = old == null ? null : server.getLevel(old.dimension());
                if (there != null) {
                    if (held.isEmpty()) {
                        hold(there, chunks(old.box().inflatedBy(KEEPER_REACH)));
                        return false;
                    }
                    if (!loaded()) return false;
                    take(there, old);
                    letGo(false);
                }
                state.forgetStall();
                removed = true;
                if (onlyRemove) {
                    state.noteStall(area.key(), null);
                    return true;
                }
            }
            ResourceLocation id = ArkConfig.stall().template().orElse(null);
            ServerLevel surface = server.getLevel(area.surface());
            StructureTemplate template = id == null || surface == null ? null : surface.getStructureManager().get(id).orElse(null);
            if (template == null) {
                if (id != null && MISSING.add(id)) LOG.info("No stall template {}: no stall", id);
                state.noteStall(area.key(), null);
                return true;
            }
            if (site == null) {
                site = next(surface, template);
                if (site == null) {
                    LOG.warn("No place for the stall {} in the landing area {} after {} tries", id, area.key(), tried);
                    state.noteStall(area.key(), null);
                    return true;
                }
                hold(surface, site.chunks());
                return false;
            }
            if (!loaded()) return false;
            Optional<String> why = StallSites.ground(surface, site, rules());
            if (why.isPresent()) {
                LOG.debug("The stall will not stand at {} {}: {}", site.centerX(), site.centerZ(), why.get());
                letGo(false);
                site = null;
                return false;
            }
            build(state, surface, id, template, site);
            letGo(false);
            return true;
        }

        private StallSites.Rules rules() {
            return new StallSites.Rules(ArkConfig.stall().distance(), tried > TRIES);
        }

        /** The next site that will do by where it is, or null once the tries are spent. */
        private @Nullable StallSites.Site next(ServerLevel surface, StructureTemplate template) {
            if (random == null) random = RandomSource.create(surface.getSeed() ^ area.key().hashCode() * 0x9E3779B97F4A7C15L);
            while (tried < 2 * TRIES) {
                tried++;
                for (int draw = 0; draw < DRAWS; draw++) {
                    Rotation rotation = Rotation.values()[random.nextInt(4)];
                    int x = area.minX() + random.nextInt(2 * area.radius() + 1), z = area.minZ() + random.nextInt(2 * area.radius() + 1);
                    StallSites.Site candidate = StallSites.site(template, x, 0, z, rotation);
                    if (StallSites.far(surface, area, candidate, rules()).isEmpty()) return candidate;
                }
            }
            return null;
        }

        private void build(ArkState state, ServerLevel surface, ResourceLocation id, StructureTemplate template, StallSites.Site at) {
            BoundingBox pad = at.pad();
            int floor = CampGround.level(surface, pad.minX(), pad.minZ(), pad.getXSpan(), pad.getZSpan(), StallSites.SLOPE);
            StallSites.Site placed = at.at(floor + 1);
            List<Entity> put = Camps.placeWithMarkers(surface, id, template, placed.origin(), placed.settings());
            List<UUID> keepers = put.stream().map(Entity::getUUID).toList();
            state.noteStall(area.key(), new ArkState.Stall(area.key(), surface.dimension(), placed.origin(), placed.rotation(), placed.box(), keepers));
            // apoc-map's map of it would show the ground as it was.
            List<ChunkPos> chunks = chunks(pad);
            TerrainSummary.survey(surface, chunks.getFirst(), chunks.getLast());
            LOG.info("Placed the stall {} in {} at {}, turned {}, {} put in by its markers{}", id, surface.dimension().location(), placed.origin(),
                    placed.rotation().getSerializedName(), keepers.size(), asked ? " (asked for)" : "");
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
            if (holding != null) Stalls.letGo(holding, held, loadFirst);
            holding = null;
            held = List.of();
        }
    }

    private static List<ChunkPos> chunks(BoundingBox box) {
        return ChunkPos.rangeClosed(new ChunkPos(new BlockPos(box.minX(), 0, box.minZ())), new ChunkPos(new BlockPos(box.maxX(), 0, box.maxZ()))).toList();
    }

    /** The stall {@code old} goes: its shopkeeper if she still keeps shop, then its blocks. Its chunks must be loaded. */
    static void take(ServerLevel level, ArkState.Stall old) {
        for (UUID id : old.keepers()) {
            Entity keeper = level.getEntity(id);
            if (keeper != null && keeper.getTags().contains(KEEPS_SHOP)) keeper.discard();
        }
        BoundingBox box = old.box();
        for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
            if (level.getBlockState(p).isAir()) continue;
            Clearable.tryClear(level.getBlockEntity(p));
            level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        LOG.info("Took the stall away from {} at {}", level.dimension().location(), old.origin());
    }
}

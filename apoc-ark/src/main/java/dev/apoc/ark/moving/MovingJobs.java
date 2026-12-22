package dev.apoc.ark.moving;

import com.mojang.logging.LogUtils;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.camp.CampGround;
import dev.apoc.ark.camp.Camps;
import dev.apoc.ark.landing.LandingArea;
import dev.apoc.ark.landing.LandingPregen;
import dev.apoc.ark.moving.MovingKind.Footing;
import dev.apoc.ark.moving.MovingKind.MovesWith;
import dev.apoc.ark.moving.MovingKinds.Named;
import dev.apoc.ark.moving.MovingState.Standing;
import dev.apoc.lib.attach.SpawnOrigin;
import dev.apoc.lib.event.MovingStructureEvent;
import dev.apoc.lib.service.BuildingQuery;
import dev.apoc.lib.service.MovingStructures;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.map.TerrainSummary;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.util.valueproviders.ConstantInt;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

/**
 * Moves the structures that change place ({@link MovingKind}: the shop, the sniper nest, whatever other mods bring by
 * data). Once the landing area the ark is over has been prepared ({@link LandingPregen}), each kind that was last done
 * for another area (or, for one that goes with the map, another epoch of the region) moves, one kind at a time:
 *
 * <ol>
 *   <li><b>The old ones go</b>, once nobody is near. The chunks round each are loaded (a ticket), whom it brought is
 *   discarded, and what was there before it is put back, {@value #BLOCKS} blocks a tick ({@link Before}). Whoever and
 *   whatever is left inside ground put back is set on top of it.</li>
 *   <li><b>A site for each new one.</b> From the world's seed, the kind and the cycle, so a world gets the same each time:
 *   {@value #TRIES} sites that will do by where they are are loaded and looked at, then as many again eased
 *   ({@link MovingSites}); then the area has none, and the log says so.</li>
 *   <li><b>Building.</b> What is there is noted, levelled ground levelled, and the template placed a chunk a tick; its
 *   data markers are put in last, as the camp's are ({@link Camps}).</li>
 * </ol>
 *
 * Of kinds only one of which comes at a time ({@link MovingKind#oneOf}) each waits for those tried before it, and none comes
 * once one of them stands.
 *
 * <p>If the server stops part-way, the chunks held are let go and the kind starts over next time, the half-built one going
 * first. Nothing protects one but its own blocks, and nothing brings back whoever was killed in it before the next move.
 */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class MovingJobs {
    private static final Logger LOG = LogUtils.getLogger();
    private static final TicketType<ChunkPos> TICKET = TicketType.create("apoc_ark_moving", Comparator.comparingLong(ChunkPos::toLong));
    /** Sites looked at by the rules, and as many again eased, before an area is given up on. */
    static final int TRIES = 48;
    /** Sites drawn for one look, until one will do by where it is; and drawn at most to rank for high ground, and kept. */
    private static final int DRAWS = 64, MAX_DRAWS = 1280, POOL = 160;
    /** Blocks put back in a tick at most. */
    static final int BLOCKS = 1000;
    /** How far round one the chunks are loaded as it goes, for whom it brought (those further go as they load). */
    public static final int OCCUPANT_REACH = 32;
    /** How often, in ticks, it is looked whether one is due. */
    private static final int EVERY = 10;

    private static @Nullable Job job;
    /** Templates already logged as missing. */
    private static final Set<ResourceLocation> MISSING = new HashSet<>();
    private static @Nullable LongSupplier testEpoch;
    /** While a template is placed: whom it brings with it, as they come into the world. */
    private static @Nullable Set<UUID> coming;

    private MovingJobs() {}

    /** For GameTests: the epoch of the landing area's region is this, until called again with null. */
    public static void setTestEpoch(@Nullable LongSupplier epoch) {
        testEpoch = epoch;
    }

    /** For GameTests: forgets every structure standing, where a test that failed left them, so that none is taken away in the next. */
    public static void forgetAll(MinecraftServer server) {
        interrupt();
        MovingState state = MovingState.get(server);
        state.standing().forEach(state::forget);
    }

    @SubscribeEvent
    static void onTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (job == null && server.getTickCount() % EVERY == 0) job = due(server);
        // What it puts up or takes away is no damage to a building there ({@link Before} keeps what was).
        if (job != null) BuildingQuery.lasting(() -> {
            if (job.step()) job = null;
        });
    }

    @SubscribeEvent
    static void onStopping(ServerStoppingEvent event) {
        interrupt();
    }

    /** Leaves off where it is, as when the server stops: what is half built or half gone goes when a move is next due. */
    public static void interrupt() {
        if (job != null) job.letGo(true);
        job = null;
    }

    /**
     * Whom a structure taken away had brought, and what they summoned, does not come back: a boss may have been out of the
     * chunks loaded round it as it went, and would come in again as his chunk loads. He is discarded besides being kept out,
     * so that what he rides lets him go and he knows he is not there, for he is told he was added all the same. Nothing here
     * touches the world (this may come before the chunk is ready).
     */
    @SubscribeEvent
    static void onJoin(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        if (coming != null && !(event.getEntity() instanceof Player) && !(event.getEntity() instanceof ItemEntity)) coming.add(event.getEntity().getUUID());
        MovingState state = MovingState.get(level.getServer());
        if (!state.anyGone()) return;
        Entity entity = event.getEntity();
        if (!state.isGone(entity.getUUID()) && !summonedBy(entity, state::isGone)) return;
        entity.discard();
        event.setCanceled(true);
    }

    /** Whether {@code entity} came from (was summoned or turned by) one of {@code whom}. */
    private static boolean summonedBy(Entity entity, Predicate<UUID> whom) {
        return SpawnOrigin.marked(entity) && SpawnOrigin.get(entity).parent().filter(whom).isPresent();
    }

    /** Those standing whole in {@code level}, for the other mods. */
    public static List<MovingStructures.Standing> standing(ServerLevel level) {
        return MovingState.get(level.getServer()).standing().stream().filter(s -> s.whole() && s.dimension().equals(level.dimension()))
                .map(MovingJobs::told).toList();
    }

    private static MovingStructures.Standing told(Standing s) {
        return new MovingStructures.Standing(s.kind(), s.box(), s.cycle());
    }

    /** What {@code kind} is done for once in {@code area}: the area, and for one that goes with the map its epoch, past the first. */
    public static String cycle(MinecraftServer server, LandingArea area, MovingKind kind) {
        long epoch = kind.movesWith() == MovesWith.MAP ? epoch(server, area) : 0;
        return epoch == 0 ? area.key() : area.key() + " @" + epoch;
    }

    private static long epoch(MinecraftServer server, LandingArea area) {
        if (testEpoch != null) return testEpoch.getAsLong();
        ServerLevel surface = server.getLevel(area.surface());
        return surface == null ? 0 : RegionQuery.get().at(surface, new BlockPos(area.centerX(), 0, area.centerZ())).epoch();
    }

    /** The next move due: that of the first kind not done for this cycle whose old ones nobody is near. */
    private static @Nullable Job due(MinecraftServer server) {
        if (!MovingKinds.running(server)) return null;
        LandingArea area = LandingArea.current(server).orElse(null);
        if (area == null || !LandingPregen.done(server, area)) return null;
        MovingState state = MovingState.get(server);
        List<Named> kinds = MovingKinds.all(server);
        for (Named n : kinds) {
            String cycle = cycle(server, area, n.kind());
            boolean done = state.done(n.id()).filter(cycle::equals).isPresent();
            List<Standing> standing = state.standing(n.id());
            // Done, with one half gone: it was being taken away as the server stopped, and that is seen through.
            if (done && standing.stream().allMatch(Standing::whole)) continue;
            List<Named> before = done ? List.of() : triedBefore(server, area, kinds, n, cycle);
            if (before.stream().anyMatch(b -> state.done(b.id()).filter(cycle::equals).isEmpty())) continue;
            boolean another = before.stream().anyMatch(b -> state.standing(b.id()).stream().anyMatch(s -> s.cycle().equals(cycle)));
            if (standing.stream().allMatch(s -> unwatched(server, s, n.kind().quiet()))) return new Job(server, area, n, cycle, false, done || another);
        }
        // Of a kind there is no more (its mod or data gone): what stands goes.
        for (Standing s : state.standing()) {
            if (kinds.stream().noneMatch(n -> n.id().equals(s.kind())) && unwatched(server, s, 128)) return new Job(server, area, new Named(s.kind(), NONE), "", false, true);
        }
        return null;
    }

    /** Those of {@link MovingKinds#tried} before {@code n}. */
    private static List<Named> triedBefore(MinecraftServer server, LandingArea area, List<Named> kinds, Named n, String cycle) {
        ServerLevel surface = server.getLevel(area.surface());
        return MovingKinds.tried(kinds, n, surface == null ? 0 : surface.getSeed(), cycle).stream().takeWhile(k -> !k.id().equals(n.id())).toList();
    }

    /** A kind none come of. */
    private static final MovingKind NONE = new MovingKind(List.of(), Footing.FLOATING, MovesWith.ARK, 0, 0, 0, 0, 0, 0, 0, 0,
            ConstantInt.of(0), Optional.empty(), Optional.empty(), Optional.empty(), false, Optional.empty());

    private static boolean unwatched(MinecraftServer server, Standing s, int quiet) {
        ServerLevel level = server.getLevel(s.dimension());
        return level == null || !MovingSites.watched(level, s.box(), quiet);
    }

    /** Whether one is on the move: going, being sited or built. */
    public static boolean busy() {
        return job != null;
    }

    /**
     * Moves {@code id} into the landing area now, as when it is due, whoever watches: those standing go (wherever they
     * are) and new ones come. False while any is on the move, with no landing area, or no such kind.
     */
    public static boolean place(MinecraftServer server, ResourceLocation id) {
        LandingArea area = LandingArea.current(server).orElse(null);
        Named kind = MovingKinds.byId(server, id).orElse(null);
        if (job != null || area == null || kind == null) return false;
        job = new Job(server, area, kind, cycle(server, area, kind.kind()), true, false);
        return true;
    }

    /** Takes {@code id} away, and none comes until the next cycle. False while any is on the move, or with none there. */
    public static boolean remove(MinecraftServer server, ResourceLocation id) {
        LandingArea area = LandingArea.current(server).orElse(null);
        if (job != null || area == null || MovingState.get(server).standing(id).isEmpty()) return false;
        Named kind = MovingKinds.byId(server, id).orElse(new Named(id, NONE));
        job = new Job(server, area, kind, cycle(server, area, kind.kind()), true, true);
        return true;
    }

    /** The move of one kind. */
    private static final class Job {
        private final MinecraftServer server;
        private final LandingArea area;
        private final ResourceLocation id;
        private final MovingKind kind;
        private final String cycle;
        /** Asked for by a command: whoever watches does not matter. */
        private final boolean asked;
        private final MovingState state;
        /** Those still to go; the first is going once {@link #restoring} is there. */
        private final Deque<Standing> old;
        private @Nullable Before.Restoring restoring;
        private int left;
        private @Nullable ServerLevel holding;
        private List<ChunkPos> held = List.of();
        private final RandomSource random;
        private final List<StructureTemplate> templates = new ArrayList<>();
        private final List<ResourceLocation> templateIds = new ArrayList<>();
        /** The template drawn for the next one, and how many sites were looked at for it. */
        private int drawn = -1, tried;
        /** What the sites tried for this one were turned down for, and how many. */
        private final Map<String, Integer> turnedDown = new TreeMap<>();
        /** Why the places drawn would not do by where they are, over all the draws of all the tries. */
        private final Map<String, Integer> whereTheyAre = new TreeMap<>();
        private @Nullable List<BlockPos> ranked;
        private @Nullable MovingSites.Site site;
        private @Nullable Building building;

        Job(MinecraftServer server, LandingArea area, Named named, String cycle, boolean asked, boolean onlyRemove) {
            this.server = server;
            this.area = area;
            this.id = named.id();
            this.kind = named.kind();
            this.cycle = cycle;
            this.asked = asked;
            this.state = MovingState.get(server);
            this.old = new ArrayDeque<>(state.standing(id));
            this.left = onlyRemove ? 0 : kind.count();
            // Asked for again in the cycle it was done for: if the server stops part-way, it is due.
            if (left > 0) state.forgetDone(id);
            ServerLevel surface = server.getLevel(area.surface());
            this.random = RandomSource.create((surface == null ? 0 : surface.getSeed()) ^ (cycle + " " + id).hashCode() * 0x9E3779B97F4A7C15L);
            if (left == 0 || surface == null) return;
            for (ResourceLocation t : kind.templates()) {
                StructureTemplate template = surface.getStructureManager().get(t).orElse(null);
                if (template == null) {
                    if (MISSING.add(t)) LOG.info("No template {}: no {} of it", t, id);
                } else if (Math.max(template.getSize().getY(), Math.max(template.getSize().getX(), template.getSize().getZ())) > MovingKind.MAX_SIZE) {
                    if (MISSING.add(t)) LOG.warn("Template {} is over {} blocks along one way: no {} of it", t, MovingKind.MAX_SIZE, id);
                } else {
                    templates.add(template);
                    templateIds.add(t);
                }
            }
        }

        /** One tick of it: true once it is done. */
        boolean step() {
            if (building != null) {
                if (!building.step()) return false;
                building = null;
                nextOne();
                return false;
            }
            if (!old.isEmpty()) {
                goes(old.getFirst());
                return false;
            }
            ServerLevel surface = server.getLevel(area.surface());
            if (left <= 0 || templates.isEmpty() || surface == null) {
                state.noteDone(id, cycle);
                return true;
            }
            if (drawn < 0) drawn = random.nextInt(templates.size());
            if (site == null) {
                site = next(surface);
                if (site == null) {
                    LOG.warn("No place for {} in the landing area {} after {} tries, turned down for {}; where they are: {}", id, cycle, tried, turnedDown, whereTheyAre);
                    nextOne();
                    return false;
                }
                hold(surface, site.chunks());
                return false;
            }
            if (!loaded()) return false;
            look(surface, site);
            return false;
        }

        private void nextOne() {
            letGo(false);
            left--;
            drawn = -1;
            tried = 0;
            turnedDown.clear();
            whereTheyAre.clear();
            ranked = null;
            site = null;
        }

        // ---- One goes.

        private void goes(Standing one) {
            ServerLevel level = server.getLevel(one.dimension());
            if (level == null) {
                state.forget(one);
                old.removeFirst();
                return;
            }
            if (held.isEmpty()) {
                BoundingBox reach = one.before().reach();
                reach.encapsulate(one.box().inflatedBy(OCCUPANT_REACH));
                hold(level, MovingSites.chunksOf(reach));
                return;
            }
            if (!loaded()) return;
            if (restoring == null) {
                if (one.whole()) {
                    NeoForge.EVENT_BUS.post(new MovingStructureEvent.Leaving(level, told(one)));
                    Standing going = one.going();
                    state.replace(one, going);
                    old.removeFirst();
                    old.addFirst(going);
                    one = going;
                }
                takeOccupants(level, one);
                restoring = one.before().new Restoring();
            }
            if (!restoring.step(level, BLOCKS)) return;
            restoring = null;
            setOnTop(level, one.before().reach());
            survey(level, one.before().reach());
            state.forget(one);
            old.removeFirst();
            letGo(false);
            LOG.info("Took {} away from {} at {}", id, level.dimension().location(), one.origin());
        }

        private void takeOccupants(ServerLevel level, Standing one) {
            Optional<String> only = one.staysWithout();
            if (only.isEmpty()) state.noteGone(one.occupants());
            for (UUID who : one.occupants()) {
                Entity occupant = level.getEntity(who);
                if (occupant != null && (only.isEmpty() || occupant.getTags().contains(only.get()))) occupant.discard();
            }
            if (only.isPresent() || one.occupants().isEmpty()) return;
            Set<UUID> brought = Set.copyOf(one.occupants());
            List<Entity> summoned = new ArrayList<>();
            for (Entity e : level.getAllEntities()) if (e != null && summonedBy(e, brought::contains)) summoned.add(e);
            summoned.forEach(Entity::discard);
        }

        /** What is stuck in ground put back (a corpse, things dropped, a monster) comes out on top of it. */
        private static void setOnTop(ServerLevel level, BoundingBox box) {
            for (Entity e : level.getEntities((Entity) null, AABB.of(box), e -> !e.isSpectator() && !e.isPassenger())) {
                if (level.noBlockCollision(e, e.getBoundingBox().deflate(1.0e-3))) continue;
                int x = Mth.floor(e.getX()), z = Mth.floor(e.getZ());
                e.teleportTo(e.getX(), level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), e.getZ());
            }
        }

        // ---- A site.

        private boolean eased() {
            return tried > TRIES;
        }

        private List<Standing> others(ServerLevel surface) {
            return state.standing().stream().filter(s -> s.dimension().equals(surface.dimension())).toList();
        }

        /** The next site that will do by where it is, or null once the tries are spent. */
        private @Nullable MovingSites.Site next(ServerLevel surface) {
            StructureTemplate template = templates.get(drawn);
            List<Standing> others = others(surface);
            int side = 2 * area.radius() + 1;
            while (tried < 2 * TRIES) {
                if (tried == TRIES) ranked = null;
                tried++;
                if (kind.highGround().isPresent()) {
                    if (ranked == null) ranked = rank(surface, template, others);
                    if (ranked.isEmpty()) {
                        tried = tried <= TRIES ? TRIES : 2 * TRIES;
                        continue;
                    }
                    BlockPos top = ranked.removeFirst();
                    return MovingSites.site(template, kind.footing(), top.getX(), 0, top.getZ(), Rotation.NONE);
                }
                for (int draw = 0; draw < DRAWS; draw++) {
                    Rotation rotation = Rotation.values()[random.nextInt(4)];
                    int x = area.minX() + random.nextInt(side), z = area.minZ() + random.nextInt(side);
                    MovingSites.Site candidate = MovingSites.site(template, kind.footing(), x, 0, z, rotation);
                    Optional<String> far = MovingSites.far(surface, area, kind, candidate, others, asked);
                    if (far.isEmpty()) return candidate;
                    whereTheyAre.merge(far.get(), 1, Integer::sum);
                }
                turnedDown.merge("where they are", 1, Integer::sum);
            }
            return null;
        }

        /** Places that will do by where they are, the best high ground first. */
        private List<BlockPos> rank(ServerLevel surface, StructureTemplate template, List<Standing> others) {
            record Place(BlockPos at, double height) {}
            List<Place> places = new ArrayList<>();
            int side = 2 * area.radius() + 1;
            for (int draw = 0; draw < MAX_DRAWS && places.size() < POOL; draw++) {
                int x = area.minX() + random.nextInt(side), z = area.minZ() + random.nextInt(side);
                if (MovingSites.far(surface, area, kind, MovingSites.site(template, kind.footing(), x, 0, z, Rotation.NONE), others, asked).isPresent()) continue;
                places.add(new Place(new BlockPos(x, 0, z), MovingSites.height(surface, kind.highGround().orElseThrow(), x, z)));
            }
            places.sort(Comparator.comparingDouble(Place::height).reversed());
            return new ArrayList<>(places.stream().map(Place::at).toList());
        }

        /** Looks at the ground of {@code at}, its chunks loaded: it is built there, or the search goes on. */
        private void look(ServerLevel surface, MovingSites.Site at) {
            StructureTemplate template = templates.get(drawn);
            String why = "";
            for (Rotation rotation : kind.highGround().isPresent() ? MovingSites.downhill(surface, at.centerX(), at.centerZ(), random) : List.of(at.rotation())) {
                MovingSites.Site turned = rotation == at.rotation() ? at : MovingSites.site(template, kind.footing(), at.centerX(), 0, at.centerZ(), rotation);
                // Turned, or while its chunks loaded, it may have come too near something, or someone too near it.
                Optional<String> far = MovingSites.far(surface, area, kind, turned, others(surface), asked);
                MovingSites.Look look = far.isPresent() ? new MovingSites.Look(far, 0) : MovingSites.ground(surface, kind, turned, eased());
                int bottom = look.floor() + 1 + (kind.footing() == Footing.FLOATING ? kind.height().sample(random) : -kind.depth());
                if (look.reason().isEmpty() && bottom + turned.box().getYSpan() <= surface.getMaxBuildHeight() && bottom > surface.getMinBuildHeight()) {
                    building = new Building(surface, turned.at(bottom), template, templateIds.get(drawn));
                    return;
                }
                why = look.reason().orElse("height");
            }
            LOG.debug("{} will not stand at {} {}: {}", id, at.centerX(), at.centerZ(), why);
            turnedDown.merge(why, 1, Integer::sum);
            letGo(false);
            site = null;
        }

        // ---- Building.

        /** One being built: its ground, then its template a chunk a tick, then its blocks joined up, then its markers. */
        private final class Building {
            private final ServerLevel level;
            private final MovingSites.Site at;
            private final StructureTemplate template;
            private final StructurePlaceSettings settings;
            private final List<StructureTemplate.StructureBlockInfo> markers;
            private final Deque<ChunkPos> chunks, unjoined;
            private Standing standing;
            private final Set<UUID> brought = new LinkedHashSet<>();

            Building(ServerLevel level, MovingSites.Site at, StructureTemplate template, ResourceLocation templateId) {
                this.level = level;
                this.at = at;
                this.template = template;
                // As saved while only some of it is there: a thing of many blocks would fall apart over the edge of a chunk.
                this.settings = at.settings().setKnownShape(true);
                kind.processors().flatMap(p -> level.registryAccess().registryOrThrow(Registries.PROCESSOR_LIST).getOptional(p))
                        .ifPresent(list -> list.list().forEach(settings::addProcessor));
                this.markers = Camps.markers(template, at.origin(), settings);
                this.chunks = new ArrayDeque<>(MovingSites.chunksOf(at.box()));
                this.unjoined = kind.asSaved() ? new ArrayDeque<>() : new ArrayDeque<>(chunks);
                Before before = new Before();
                if (kind.footing() != Footing.FLOATING) Trees.fell(level, at.pad(), before::set);
                if (kind.footing() == Footing.FLAT) {
                    BoundingBox pad = at.pad();
                    CampGround.level(level, pad.minX(), pad.minZ(), pad.getXSpan(), pad.getZSpan(), MovingSites.SLOPE, kind.depth() == 0, before::set);
                }
                before.take(level, at.box());
                // Noted before its first block: if the server stops now, it goes again.
                this.standing = new Standing(id, cycle, level.dimension(), templateId, at.origin(), at.rotation(), at.box(), List.of(), kind.staysWithout(), before, false);
                state.add(standing);
                state.keep(server);
            }

            boolean step() {
                if (!chunks.isEmpty()) {
                    ChunkPos c = chunks.removeFirst();
                    BoundingBox part = new BoundingBox(c.getMinBlockX(), level.getMinBuildHeight(), c.getMinBlockZ(), c.getMaxBlockX(), level.getMaxBuildHeight(), c.getMaxBlockZ());
                    coming = brought;
                    try {
                        template.placeInWorld(level, at.origin(), at.origin(), settings.setBoundingBox(part), level.getRandom(),
                                // What stands beside it is not told: it would change (a torch fall off, grass break) and not be put back.
                                Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                    } finally {
                        coming = null;
                    }
                    if (brought.size() > standing.occupants().size()) {
                        Standing with = standing.with(List.copyOf(brought));
                        state.replace(standing, with);
                        standing = with;
                    }
                    return false;
                }
                if (!unjoined.isEmpty()) {
                    join(unjoined.removeFirst());
                    return false;
                }
                Camps.put(level, standing.template(), markers, at.box(), at.rotation()).forEach(e -> brought.add(e.getUUID()));
                Standing whole = standing.whole(List.copyOf(brought));
                state.replace(standing, whole);
                state.keep(server);
                survey(level, whole.before().reach());
                NeoForge.EVENT_BUS.post(new MovingStructureEvent.Placed(level, told(whole)));
                LOG.info("Placed {} ({}) in {} at {}, turned {}, with {} it brought{}", id, whole.template(), level.dimension().location(), at.origin(),
                        at.rotation().getSerializedName(), brought.size(), asked ? " (asked for)" : "");
                return true;
            }

            /** Its blocks in {@code c} join up with those beside them, as a template's do that is placed whole. */
            private void join(ChunkPos c) {
                BoundingBox b = at.box();
                for (BlockPos p : BlockPos.betweenClosed(Math.max(b.minX(), c.getMinBlockX()), b.minY(), Math.max(b.minZ(), c.getMinBlockZ()),
                        Math.min(b.maxX(), c.getMaxBlockX()), b.maxY(), Math.min(b.maxZ(), c.getMaxBlockZ()))) {
                    BlockState state = level.getBlockState(p);
                    if (state.isAir()) continue;
                    BlockState joined = Block.updateFromNeighbourShapes(state, level, p);
                    if (joined != state) level.setBlock(p, joined, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                    level.blockUpdated(p, joined.getBlock());
                }
            }
        }

        /** Surveys the ground again: apoc-map's map of it would show it as it was. */
        private static void survey(ServerLevel level, BoundingBox changed) {
            List<ChunkPos> chunks = MovingSites.chunksOf(changed);
            TerrainSummary.survey(level, chunks.getFirst(), chunks.getLast());
        }

        // ---- The chunks it needs.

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
            if (holding != null) {
                ServerLevel level = holding;
                // A chunk still being generated as the server closes may keep it from ever closing (LandingPregen#finishAsked).
                if (loadFirst) held.forEach(c -> level.getChunk(c.x, c.z));
                held.forEach(c -> level.getChunkSource().removeRegionTicket(TICKET, c, 0, c));
            }
            holding = null;
            held = List.of();
        }
    }
}

package dev.apoc.raid.director;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.attach.SpawnOrigin;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.lib.service.BuildingQuery;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.region.Regions;
import dev.apoc.raid.sortie.Sorties;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.function.ToDoubleFunction;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import org.slf4j.Logger;

/**
 * Spawn markers ({@link SpawnMarkerBlock}), which say where in a building monsters are: once in each epoch it goes by
 * ({@link RegionQuery#epochAt}), as someone on a sortie comes within its reach ({@link #REACH} blocks, unless it says
 * otherwise), each brings a few out of a spawn pool, on floors round it that nobody sees or is near; one that says how
 * likely it is to, as likely as that, drawn once in the epoch; one of a side, only while its side holds the building ({@link Occupations}), and
 * while another does, it takes those it brought away as nobody sees them. It is a spawn zone of its own: no-spawn zones do not stop it, the director's
 * switches and what stops all spawning do. Where there are no regions (an instance) the director brings nothing of its own,
 * but markers work.
 *
 * <p>What it brings are the director's monsters and come as its own do (infected dormant, as any natural spawn), but
 * stay: they do not despawn and are not reclaimed, and they count to the server's cap alone, not to what the director
 * may have round a player or in a region. They are its epoch's: in the next, those it brought are taken away as it looks,
 * or as they load, and it brings all of them anew, whole and in their place; if a player sees one of them then, or is near
 * it, all of them that are there stay and count as the new.
 *
 * <p>Markers are looked at only while their chunks are loaded, a few numbers each; nothing scans for them.
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public final class SpawnMarkers {
    private static final Logger LOG = LogUtils.getLogger();
    /** How near someone on a sortie has to come, in blocks, unless the marker says. */
    public static final int REACH = 48;
    /** Markers are looked at this often (ticks). */
    private static final int EVERY = 20;
    /** Places tried for each monster in one look. */
    private static final int ATTEMPTS = 16;
    /** How far from the first of a squad, each way, those with it come. */
    static final int WITH = 4;
    /** How many spots one that comes with another tries, those it finds refused. */
    static final int MEMBER_TRIES = 4;

    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ApocRaid.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ApocRaid.MODID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ApocRaid.MODID);
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS = DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, ApocRaid.MODID);

    public static final DeferredBlock<SpawnMarkerBlock> BLOCK = BLOCKS.register("spawn_marker",
            () -> new SpawnMarkerBlock(BlockBehaviour.Properties.of().noCollission().replaceable().noOcclusion().strength(-1, 3_600_000).noLootTable()));
    public static final DeferredItem<BlockItem> ITEM = ITEMS.registerSimpleBlockItem(BLOCK);
    @SuppressWarnings("DataFlowIssue") // the block entity type's data fixer type is null, as for every modded one
    public static final Supplier<BlockEntityType<SpawnMarkerBlockEntity>> ENTITY = BLOCK_ENTITIES.register("spawn_marker",
            () -> BlockEntityType.Builder.of(SpawnMarkerBlockEntity::new, BLOCK.get()).build(null));

    /** Where the marker is that brought a monster, where the time of the building it is in is told, and in which epoch there it did. */
    public record From(BlockPos marker, BlockPos home, long epoch) {
        static final Codec<From> CODEC = RecordCodecBuilder.create(i -> i.group(
                BlockPos.CODEC.fieldOf("marker").forGetter(From::marker),
                BlockPos.CODEC.fieldOf("home").forGetter(From::home),
                Codec.LONG.fieldOf("epoch").forGetter(From::epoch)
        ).apply(i, From::new));
    }

    /** On a monster a marker brought. Saved with it. */
    public static final Supplier<AttachmentType<From>> FROM = ATTACHMENTS.register("spawn_marker",
            () -> AttachmentType.builder(() -> new From(BlockPos.ZERO, BlockPos.ZERO, 0)).serialize(From.CODEC).build());

    /** The markers in loaded chunks. */
    private static final Set<SpawnMarkerBlockEntity> LOADED = new LinkedHashSet<>();
    /** Pools markers have asked for in vain, each complained of once; and occupations. */
    private static final Set<ResourceLocation> MISSING = new HashSet<>();
    private static final Set<ResourceLocation> MISSING_OCCUPATIONS = new HashSet<>();

    private SpawnMarkers() {}

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        ATTACHMENTS.register(modBus);
        modBus.addListener((BuildCreativeModeTabContentsEvent event) -> {
            if (event.getTabKey() == CreativeModeTabs.OP_BLOCKS && event.hasPermissions()) event.accept(ITEM.get());
        });
    }

    static void loaded(SpawnMarkerBlockEntity marker) {
        LOADED.add(marker);
    }

    static void unloaded(SpawnMarkerBlockEntity marker) {
        LOADED.remove(marker);
    }

    @SubscribeEvent
    static void onServerTick(ServerTickEvent.Post event) {
        if (LOADED.isEmpty() || event.getServer().getTickCount() % EVERY != 0) return;
        DirectorSettings settings = RaidConfig.director();
        for (SpawnMarkerBlockEntity marker : List.copyOf(LOADED)) look(marker, settings);
    }

    /**
     * One brought in an epoch gone by does not come back with its chunk: it may have been out of the chunks loaded round the
     * marker as that looked. It is discarded besides being kept out, so that what it rides lets it go and it knows it is not
     * there, for it is told it was added all the same. Nothing here touches the world (this may come before the chunk is
     * ready).
     */
    @SubscribeEvent
    static void onJoin(EntityJoinLevelEvent event) {
        if (!event.loadedFromDisk() || !(event.getLevel() instanceof ServerLevel level) || !stale(level, event.getEntity())) return;
        event.getEntity().discard();
        event.setCanceled(true);
    }

    /** Whether a marker brought {@code entity} in an epoch gone by. */
    private static boolean stale(ServerLevel level, Entity entity) {
        if (!entity.hasData(FROM)) return false;
        From from = entity.getData(FROM);
        return from.epoch() != RegionQuery.get().at(level, from.home()).epoch();
    }

    /** One look at {@code marker}: what it brings now, if anything. */
    public static List<Mob> look(SpawnMarkerBlockEntity marker, DirectorSettings settings) {
        if (!(marker.getLevel() instanceof ServerLevel level) || marker.isRemoved() || !settings.enabled()) return List.of();
        BlockPos at = marker.getBlockPos();
        Vec3 centre = Vec3.atCenterOf(at);
        List<ServerPlayer> everyone = Director.activePlayers(level);
        List<ServerPlayer> near = everyone.stream().filter(p -> p.position().closerThan(centre, marker.reach()) && Sorties.current(p).active()).toList();
        if (near.isEmpty() || !Director.mobsSpawn(level) || !level.isPositionEntityTicking(at)) return List.of();
        RegionQuery.Info region = RegionQuery.get().at(level, at);
        BlockPos home = BuildingQuery.get().home(level, at);
        From now = new From(at, home, RegionQuery.get().at(level, home).epoch());
        if (marker.occupation().isPresent()) {
            ResourceLocation occupation = marker.occupation().get();
            Optional<String> holder = Occupations.holder(level, occupation, at);
            if (holder.isEmpty()) {
                if (MISSING_OCCUPATIONS.add(occupation)) LOG.warn("The spawn marker at {} names occupation {}, which there is not", at.toShortString(), occupation);
                return List.of();
            }
            if (!holder.get().equals(marker.side())) {
                // Another side holds the building now: what this one brought for its own goes, each as nobody sees it.
                takeAway(level, brought(level, at).stream().filter(unseen(level, everyone, settings)).toList());
                return List.of();
            }
        }
        if (marker.cameIn(now.epoch())) return List.of();
        // Those of the epoch before go, all of them; with one in somebody's sight all are this one's, so that no fight is had
        // twice over, nor half of those in it gone.
        List<Mob> before = brought(level, at).stream().filter(mob -> stale(level, mob)).toList();
        if (before.stream().allMatch(unseen(level, everyone, settings))) takeAway(level, before);
        else before.forEach(mob -> mob.setData(FROM, now));

        RandomSource random = level.getRandom();
        int wanted = Mth.randomBetweenInclusive(random, marker.least(), marker.most()) - brought(level, at).size();
        if (wanted <= 0) {
            marker.came(now.epoch());
            return List.of();
        }
        // Not there this time: not till the next epoch. Drawn once, for room to bring them may take a while.
        if (marker.chance() < 1 && !marker.drewIn(now.epoch())) {
            if (random.nextFloat() >= marker.chance()) {
                marker.came(now.epoch());
                return List.of();
            }
            marker.drew(now.epoch());
        }
        List<Mob> came = bring(level, marker, now, settings, region, near, everyone, wanted, random);
        if (!came.isEmpty()) marker.came(now.epoch());
        return came;
    }

    /** Those there that the marker at {@code at} brought. One that is dying is none of its any more. */
    private static List<Mob> brought(ServerLevel level, BlockPos at) {
        return DirectorIndex.in(level.dimension()).stream().filter(mob -> mob.isAlive() && mob.hasData(FROM) && mob.getData(FROM).marker().equals(at)).toList();
    }

    /** Takes {@code mobs} away, each with what it summoned. */
    private static void takeAway(ServerLevel level, List<Mob> mobs) {
        if (mobs.isEmpty()) return;
        Set<UUID> gone = new HashSet<>();
        for (Mob mob : mobs) {
            gone.add(mob.getUUID());
            mob.discard();
        }
        List<Entity> summoned = new ArrayList<>();
        for (Entity e : level.getAllEntities()) {
            if (e != null && SpawnOrigin.marked(e) && SpawnOrigin.get(e).parent().filter(gone::contains).isPresent()) summoned.add(e);
        }
        summoned.forEach(Entity::discard);
    }

    private static List<Mob> bring(ServerLevel level, SpawnMarkerBlockEntity marker, From now, DirectorSettings settings, RegionQuery.Info region,
                                   List<ServerPlayer> near, List<ServerPlayer> everyone, int wanted, RandomSource random) {
        BlockPos at = marker.getBlockPos();
        boolean night = level.isNight();
        boolean monsters = level.getServer().isSpawningMonsters();
        // As strong as the director's would be here, for those who come (#87).
        Pressure pressure = Pressure.of(level, near, at, region, settings);
        Pressure.Strength strength = Pressure.strengthAt(level, at, pressure.groupD(), RaidConfig.difficulty());
        List<SpawnPool.Entry> entries = pools(level, marker, region).stream().flatMap(pool -> pool.entries().stream())
                .filter(e -> e.matches(night, strength.region(), strength.miasma()) && e.type()
                        .filter(type -> works(monsters, settings, level, type.getCategory())).isPresent())
                .toList();
        DirectorRoles roles = RaidConfig.roles();
        ToDoubleFunction<Player> sight = Director.sightOf(level);
        List<Mob> came = new ArrayList<>();
        for (int tries = 0; tries < 2 * wanted && came.size() < wanted && DirectorIndex.total() < settings.capServer(); tries++) {
            List<SpawnPool.Entry> open = entries.stream().filter(e -> !full(level, e, at, roles)).toList();
            if (open.isEmpty()) break;
            // A pool it names is drawn from by weight alone; out of the region's, as the director draws.
            Optional<SpawnPool.Entry> drawn = marker.pool().isPresent() ? Optional.of(Director.pickEntry(open, random))
                    : roles.pick(open, region.surge(), strength.eliteScale(), random);
            if (drawn.isEmpty()) break;
            SpawnPool.Entry entry = drawn.get();
            EntityType<?> type = entry.type().orElseThrow();
            BlockPos spot = spot(level, type, at, marker.radius(), random, place -> level.getWorldBorder().isWithinBounds(place)
                    && entry.indoor().allows(Director.indoors(level, place)) && hidden(place, type, everyone, settings, sight));
            if (spot == null) break; // no room now
            // A jockey comes as several, and only where so many are wanted.
            int room = Math.min(wanted - came.size(), settings.capServer() - DirectorIndex.total());
            List<Mob> stack = new ArrayList<>(Director.spawn(level, type, entry.nbt(), spot, random, room, MobSpawnType.NATURAL));
            for (Mob mob : stack) DirectorIndex.setRole(mob, mob.getType() == type ? entry.role() : SpawnPool.Role.MAIN);
            // Those that come with it (a squad), about where it did, of its role. A spot refused (another stands in it, say),
            // it tries another, a few times; one that finds no room stays away.
            if (!stack.isEmpty()) {
                for (SpawnPool.Entry.Member member : entry.with()) {
                    EntityType<?> kind = member.type().orElse(null);
                    if (kind == null) continue;
                    for (int again = 0; again < MEMBER_TRIES; again++) {
                        BlockPos beside = spot(level, kind, spot, WITH, random, place -> level.getWorldBorder().isWithinBounds(place)
                                && hidden(place, kind, everyone, settings, sight));
                        if (beside == null) break;
                        List<Mob> one = Director.spawn(level, kind, member.nbt(), beside, random, 1, MobSpawnType.NATURAL);
                        for (Mob mob : one) {
                            DirectorIndex.setRole(mob, entry.role());
                            stack.add(mob);
                        }
                        if (!one.isEmpty()) break;
                    }
                }
            }
            for (Mob mob : stack) {
                mob.setData(FROM, now);
                mob.setPersistenceRequired();
            }
            came.addAll(stack);
        }
        return came;
    }

    /** Whether the switches let anything of {@code category} come ({@link Director#switches}); the director's dimensions count only among those cut into regions. */
    private static boolean works(boolean monsters, DirectorSettings settings, ServerLevel level, MobCategory category) {
        Director.Veto off = Director.switches(monsters, settings, level, category);
        return off == Director.Veto.NONE || off == Director.Veto.DIMENSION_OFF && !Regions.tracks(level);
    }

    /** The pools it draws from: the one it names, or those that apply in its region. */
    private static List<SpawnPool> pools(ServerLevel level, SpawnMarkerBlockEntity marker, RegionQuery.Info region) {
        ResourceLocation id = marker.pool().orElse(null);
        if (id == null) return SpawnPools.all().stream().filter(pool -> pool.appliesIn(level.dimension(), region)).toList();
        SpawnPool pool = SpawnPools.LOADER.entries().get(id);
        if (pool == null && MISSING.add(id)) LOG.warn("The spawn marker at {} names spawn pool {}, which there is not", marker.getBlockPos().toShortString(), id);
        return pool == null ? List.of() : List.of(pool);
    }

    /**
     * Whether {@code entry} is of a role its region has as many of as it may. Not bosses: a marker of one draws its own
     * chance, and if every boss's marker in a region draws well, all of them are there (lead, 2026-12-17).
     */
    private static boolean full(ServerLevel level, SpawnPool.Entry entry, BlockPos at, DirectorRoles roles) {
        RegionPos region = RegionPos.of(at);
        for (SpawnPool.Role role : Director.caps(entry)) {
            if (role == SpawnPool.Role.BOSS) continue;
            long there = DirectorIndex.in(level.dimension()).stream().filter(m -> DirectorIndex.is(m, role) && RegionPos.of(m.blockPosition()).equals(region)).count();
            if (there >= roles.capPerRegion(role)) return true;
        }
        return false;
    }

    /** Somewhere within {@code radius} blocks of {@code at} (each way) that {@code place} takes, its height first; null if none was found. */
    static @Nullable BlockPos spot(ServerLevel level, EntityType<?> type, BlockPos at, int radius, RandomSource random, Predicate<BlockPos> place) {
        for (int attempt = 0; attempt < ATTEMPTS; attempt++) {
            BlockPos column = at.offset(Mth.randomBetweenInclusive(random, -radius, radius), 0, Mth.randomBetweenInclusive(random, -radius, radius));
            if (!level.isPositionEntityTicking(column)) continue;
            for (int i = 0; i <= 2 * radius; i++) {
                BlockPos spot = column.above(i % 2 == 0 ? i / 2 : -(i + 1) / 2); // 0, -1, 1, -2, 2...
                if (Director.canStand(level, type, spot) && place.test(spot)) return spot;
            }
        }
        return null;
    }

    /** Whether nobody would see a {@code type} come at {@code place}, or is as near it as the director keeps off players. */
    private static boolean hidden(BlockPos place, EntityType<?> type, List<ServerPlayer> everyone, DirectorSettings settings, ToDoubleFunction<Player> sight) {
        Vec3 feet = Vec3.atBottomCenterOf(place);
        for (ServerPlayer p : everyone) {
            if (p.position().closerThan(feet, settings.minDistance()) || Director.seenBy(p, feet, type.getHeight(), sight.applyAsDouble(p))) return false;
        }
        return true;
    }

    /** {@link #hidden}, of a monster that is there, where it is. */
    private static Predicate<Mob> unseen(ServerLevel level, List<ServerPlayer> everyone, DirectorSettings settings) {
        ToDoubleFunction<Player> sight = Director.sightOf(level);
        return mob -> hidden(mob.blockPosition(), mob.getType(), everyone, settings, sight);
    }

    @SubscribeEvent
    static void onServerStopped(ServerStoppedEvent event) {
        LOADED.clear();
        MISSING.clear();
        MISSING_OCCUPATIONS.clear();
    }
}

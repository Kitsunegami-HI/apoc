package dev.apoc.raid.nest;

import com.mojang.logging.LogUtils;
import dev.apoc.fx.DissolveShape;
import dev.apoc.fx.Dissolving;
import dev.apoc.lib.attach.SpawnOrigin;
import dev.apoc.lib.event.FireEvent;
import dev.apoc.lib.event.MovingStructureEvent;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.event.RegionImpactEvent;
import dev.apoc.lib.event.ReinforcementEvent;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.lib.service.BuildingQuery;
import dev.apoc.lib.service.DoorJams;
import dev.apoc.lib.service.MovingStructures;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.lib.tag.ApocTags;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.director.Director;
import dev.apoc.raid.director.Occupations;
import dev.apoc.raid.loot.LootByValue;
import dev.apoc.raid.loot.MedicalLoot;
import dev.apoc.raid.noise.PlayerSide;
import dev.apoc.raid.region.Regions;
import dev.apoc.raid.sortie.Sorties;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongComparator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDestroyBlockEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.slf4j.Logger;

/**
 * The nests of a level, kept with it (design doc: infected buildings and nests). A nest marker of an infected building
 * ({@link NestMarkerBlockEntity}) brings one, once in each of its region's epochs, as someone on a sortie comes near and
 * nobody sees: a core ({@link NestCore}), and out from it over the walls its veins ({@link Growth}, {@link VeinBlock}),
 * which jam the doors they come to ({@link DoorJams}).
 *
 * <p>What it does to those who come in:
 * <ul>
 * <li>whoever stands on veins is heard, again and again, and what else they do is heard further;
 * <li>veins torn (broken, or a door pulled free of them) make a great noise, and unless someone has the core in sight a
 *     wave comes: the director's monsters, by its budget and caps ({@link ReinforcementEvent}), and no oftener than
 *     {@link NestSettings#waveCooldown};
 * <li>all this rouses it, and quiet calms it; fully roused it calls a wave of itself;
 * <li>its core hurt calls as torn veins do, and screams at two thirds and at a third of its health: a wave each time.
 * </ul>
 * With its core dead the veins fall away, outward from there, the doors are free, and the glands of a wild nest go out. Fire burns veins off without a sound.
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public final class Nests extends SavedData {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String NAME = "apoc_raid_nests";
    private static final SavedData.Factory<Nests> FACTORY = new SavedData.Factory<>(Nests::new, Nests::load);

    /** What jams the doors; the waves, and what a nest's end does; and the noises. */
    public static final ResourceLocation VEINS = ApocRaid.id("nest_veins"), NEST = ApocRaid.id("nest"), STEP = ApocRaid.id("nest_step"),
            TEAR = ApocRaid.id("nest_tear"), SCREAM = ApocRaid.id("nest_scream");

    /** Markers, and who stands on veins, are looked at this often (ticks). */
    private static final int EVERY = 20;
    /** How near someone on a sortie has to come for a marker to bring its nest; and how far all must be for one whose time is over to go. */
    public static final double NOTICE = 72, LEFT = 64;
    /** Cells searched and veins put down in a tick, for each nest that grows. */
    private static final int SEARCHED = 1500, PUT = 150;
    /** How loud its core's scream is. */
    private static final float SCREAM_LOUDNESS = 64;
    /** What rouses it, of a hundred: a second on its veins, veins torn, a loud noise near (once a second), its core hurt. */
    private static final float BY_STEP = 4, BY_TEAR = 20, BY_NOISE = 6, BY_HURT = 10;
    /** How loud a noise is to rouse it, and how near; how long it stays as roused as it is; and how much it calms in a second after. */
    private static final double LOUD = 32, HEARS = 48;
    private static final int CALMS_AFTER = 100;
    private static final float CALMS = 2;
    /** How roused it is after a wave it called of itself. */
    private static final float AFTER_WAVE = 50;
    /** Its veins fall away this long after its core's end (ticks), this fast (blocks a tick), each over so many ticks. */
    private static final int FADE_DELAY = 12, FADE_TICKS = 24, FADE_EVERY = 4;
    private static final double FADE_SPEED = 0.25;
    private static final int FADE_COLOR = 0x7A78FF;
    /** The part of the veins in a fire that burns off each time it is told of. */
    private static final float BURNS = 0.35f;
    /** Nothing round it is told, and light stays: hundreds are put in or taken away at once. */
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    /** The nest markers in loaded chunks, of every level. */
    private static final Set<NestMarkerBlockEntity> LOADED = new LinkedHashSet<>();
    /** Kinds and occupations markers have asked for in vain, and markers without room, each complained of once. */
    private static final Set<Object> MISSING = new HashSet<>();
    /** Set while a nest changes its own veins: that is no tearing. */
    private static boolean own;
    /** What was done to blocks last, by whom, if anyone, and how far about: a vein torn there in the same tick is their doing. */
    private static @Nullable Deed deed;

    private record Deed(ServerLevel level, BlockPos at, double reach, long tick, @Nullable Entity by) {}

    private final List<Nest> nests = new ArrayList<>();

    private Nests() {}

    public static Nests get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    public List<Nest> all() {
        return List.copyOf(nests);
    }

    /** The nest whose core {@code core} is. */
    public static Optional<Nest> of(NestCore core) {
        return core.level() instanceof ServerLevel level ? get(level).nests.stream().filter(n -> n.core.equals(core.getUUID())).findFirst() : Optional.empty();
    }

    /** The nest the vein at {@code pos} is of. */
    public Optional<Nest> at(BlockPos pos) {
        return nests.stream().filter(n -> n.has(pos)).findFirst();
    }

    static void loaded(NestMarkerBlockEntity marker) {
        LOADED.add(marker);
    }

    static void unloaded(NestMarkerBlockEntity marker) {
        LOADED.remove(marker);
    }

    @SubscribeEvent
    static void onStopped(ServerStoppedEvent event) {
        LOADED.clear();
        MISSING.clear();
        deed = null;
    }

    @SubscribeEvent
    static void onTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        Nests all = get(level);
        NestSettings settings = RaidConfig.nests();
        boolean look = level.getGameTime() % EVERY == 0;
        if (look && settings.enabled()) for (NestMarkerBlockEntity marker : List.copyOf(LOADED)) if (marker.getLevel() == level) all.look(level, marker);
        if (!all.nests.isEmpty()) all.tick(level, settings, look);
    }

    private void tick(ServerLevel level, NestSettings settings, boolean look) {
        List<ServerPlayer> everyone = Director.activePlayers(level);
        if (look) for (ServerPlayer p : everyone) stands(level, p, settings);
        for (Nest nest : List.copyOf(nests)) {
            // Where there are no regions, another epoch means its building is gone, ground and all, or another stands there by
            // now (an instance): so is what there was of the nest.
            if (!Regions.tracks(level) && nest.epoch != Nest.MOVES && RegionQuery.get().at(level, nest.home).epoch() != nest.epoch) {
                gone(level, nest);
                nests.remove(nest);
                continue;
            }
            if (nest.torn != null) answer(level, nest, settings, everyone);
            switch (nest.state) {
                case ALIVE -> {
                    if (!nest.grown()) grow(level, nest, everyone);
                    if (look) keep(level, nest, settings, everyone);
                }
                case FADING -> fade(level, nest);
                case GONE -> clear(level, nest);
            }
            if (nest.state == Nest.State.GONE && nest.veins.isEmpty() && nest.doors.isEmpty()) {
                nests.remove(nest);
                setDirty();
            }
        }
    }

    // ---- One comes.

    /** {@code marker} brings its nest, if it is time and nobody sees; public for the GameTests, as markers are looked at by themselves. */
    public void look(ServerLevel level, NestMarkerBlockEntity marker) {
        if (marker.isRemoved() || !Director.mobsSpawn(level)) return;
        BlockPos at = marker.getBlockPos();
        Vec3 feet = Vec3.atBottomCenterOf(at);
        List<ServerPlayer> everyone = Director.activePlayers(level);
        if (everyone.stream().noneMatch(p -> p.position().closerThan(feet, NOTICE) && Sorties.current(p).active())) return;
        long epoch = epoch(level, at, BuildingQuery.get().home(level, at));
        if (marker.doneIn(epoch)) return;
        for (Map.Entry<ResourceLocation, String> e : marker.when().entrySet()) {
            Optional<String> holder = Occupations.holder(level, e.getKey(), at);
            if (holder.isEmpty()) {
                if (MISSING.add(e.getKey())) LOG.warn("The nest marker at {} names occupation {}, which there is not", at.toShortString(), e.getKey());
                return;
            }
            if (!holder.get().equals(e.getValue())) {
                marker.done(epoch);
                return;
            }
        }
        NestKind kind = NestKind.LOADER.get(marker.kind()).orElse(null);
        if (kind == null) {
            if (MISSING.add(marker.kind())) LOG.warn("The nest marker at {} names nest {}, which there is not", at.toShortString(), marker.kind());
            return;
        }
        // One of before is still going, or another's veins are where these would grow.
        if (nests.stream().anyMatch(n -> flat(n.at, at) < Mth.square(n.kind().reach() + kind.reach()))) return;
        if (!loaded(level, at, kind.reach()) || !level.isPositionEntityTicking(at)) return;
        double off = RaidConfig.director().minDistance();
        for (ServerPlayer p : everyone) if (p.position().closerThan(feet, off) || Director.seenBy(p, feet, kind.size())) return;
        if (come(level, marker.kind(), at).isEmpty() && MISSING.add(at)) LOG.warn("No room for a nest's core at {}", at.toShortString());
        marker.done(epoch);
    }

    /** The time it is for what is {@code at}, told at {@code home}. */
    private static long epoch(ServerLevel level, BlockPos at, BlockPos home) {
        return MovingStructures.get().at(level, at).isPresent() ? Nest.MOVES : RegionQuery.get().at(level, home).epoch();
    }

    private static long flat(BlockPos a, BlockPos b) {
        long dx = a.getX() - b.getX(), dz = a.getZ() - b.getZ();
        return dx * dx + dz * dz;
    }

    private static boolean loaded(ServerLevel level, BlockPos at, int reach) {
        for (int x = at.getX() - reach - 1 >> 4; x <= at.getX() + reach + 1 >> 4; x++) {
            for (int z = at.getZ() - reach - 1 >> 4; z <= at.getZ() + reach + 1 >> 4; z++) if (!level.hasChunk(x, z)) return false;
        }
        return true;
    }

    /**
     * A nest of {@code kind} comes with its core at {@code at}, for as long as the building's epoch, and grows from now on;
     * empty if its core has no room there.
     */
    public Optional<Nest> come(ServerLevel level, ResourceLocation kind, BlockPos at) {
        NestCore core = Nesting.CORE.get().create(level);
        if (core == null) return Optional.empty();
        BlockPos home = BuildingQuery.get().home(level, at);
        Nest nest = new Nest(core.getUUID(), at, kind, home, epoch(level, at, home));
        core.be(nest.kind());
        core.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, facing(level, at), 0);
        core.setYBodyRot(core.getYRot());
        core.setYHeadRot(core.getYRot());
        if (!level.noBlockCollision(core, core.getBoundingBox().deflate(0.1))) return Optional.empty();
        SpawnOrigin.mark(core, SpawnOrigin.of(SpawnOrigin.Kind.STRUCTURE, NEST));
        nest.seeking = true;
        nests.add(nest); // before its core comes in, which looks for it
        setDirty();
        if (!level.addFreshEntity(core)) {
            nests.remove(nest);
            return Optional.empty();
        }
        LOG.debug("A nest ({}) at {} in {}", kind, at.toShortString(), level.dimension().location());
        return Optional.of(nest);
    }

    /** The way its eye looks: where the room is widest. */
    private static float facing(ServerLevel level, BlockPos at) {
        Direction best = Direction.NORTH;
        int widest = -1;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            int wide = 0;
            for (BlockPos.MutableBlockPos p = at.above().mutable().move(d); wide < 16 && level.getBlockState(p).getCollisionShape(level, p).isEmpty(); p.move(d)) wide++;
            if (wide > widest) {
                widest = wide;
                best = d;
            }
        }
        return best.toYRot();
    }

    /** Searches, or puts down some of its veins where nobody sees; those someone sees wait till nobody does. */
    private void grow(ServerLevel level, Nest nest, List<ServerPlayer> everyone) {
        if (nest.seeking) {
            if (!loaded(level, nest.at, nest.kind().reach())) return; // it goes on once they are back
            if (nest.growth == null) {
                nest.growth = new Growth(new Ground(level), nest.at, nest.kind().reach(), level.getRandom().nextLong());
            }
            if (!nest.growth.search(SEARCHED)) return;
            Growth.Plan plan = nest.growth.lay(nest.kind().shape());
            nest.growth = null;
            nest.seeking = false;
            setDirty();
            nest.growing.addAll(plan.veins());
            nest.reaching.addAll(plan.doors());
            return;
        }
        double sees = 2 * nest.kind().reach() + Director.SIGHT_RANGE;
        List<ServerPlayer> near = everyone.stream().filter(p -> p.position().closerThan(Vec3.atCenterOf(nest.at), sees)).toList();
        if (!near.isEmpty() && level.getGameTime() % 5 != 0) return;
        for (int i = Math.min(PUT, nest.growing.size()); i > 0; i--) {
            Growth.Vein vein = nest.growing.poll();
            BlockPos pos = BlockPos.of(vein.pos());
            if (!level.isLoaded(pos) || seen(near, pos)) {
                nest.growing.add(vein);
            } else if (level.getBlockState(pos).isAir()) {
                int faces = held(level, pos, vein.faces());
                if (faces == 0) continue;
                level.setBlock(pos, Nesting.VEINS.get().on(faces), FLAGS);
                nest.add(vein.pos());
            }
        }
        for (int i = Math.min(4, nest.reaching.size()); i > 0; i--) {
            Growth.Door door = nest.reaching.poll();
            BlockPos pos = BlockPos.of(door.pos());
            if (!level.isLoaded(pos) || seen(near, pos)) nest.reaching.add(door);
            else if (DoorJams.get().jam(level, pos, VEINS, 0)) nest.doors.add(door.pos());
        }
        setDirty();
    }

    /** Those of {@code faces} there is still something behind to hold a vein at {@code pos}. */
    private static int held(ServerLevel level, BlockPos pos, int faces) {
        for (Direction d : Direction.values()) {
            BlockPos on = pos.relative(d);
            if ((faces >> d.ordinal() & 1) != 0 && !MultifaceBlock.canAttachTo(level, d, on, level.getBlockState(on))) faces &= ~(1 << d.ordinal());
        }
        return faces;
    }

    private static boolean seen(List<ServerPlayer> near, BlockPos pos) {
        Vec3 at = Vec3.atBottomCenterOf(pos);
        for (ServerPlayer p : near) if (p.position().closerThan(at, 6) || Director.seenBy(p, at, 1)) return true;
        return false;
    }

    // ---- It lives.

    private @Nullable NestCore core(ServerLevel level, Nest nest) {
        return level.getEntity(nest.core) instanceof NestCore core && core.isAlive() ? core : null;
    }

    private void keep(ServerLevel level, Nest nest, NestSettings settings, List<ServerPlayer> everyone) {
        if (nest.epoch != Nest.MOVES && RegionQuery.get().at(level, nest.home).epoch() != nest.epoch) {
            Vec3 at = Vec3.atCenterOf(nest.at);
            if (everyone.stream().noneMatch(p -> p.position().closerThan(at, LEFT))) gone(level, nest);
            return;
        }
        NestCore core = core(level, nest);
        if (core == null) {
            // Taken away by something other than its death (a command): what hangs on it goes.
            if (level.isPositionEntityTicking(nest.at) && level.areEntitiesLoaded(ChunkPos.asLong(nest.at))) fades(nest);
            return;
        }
        if (level.getGameTime() - nest.roused > CALMS_AFTER) nest.alert = Math.max(0, nest.alert - CALMS);
        core.alert(nest.alert);
        if (nest.alert < 100) return;
        ServerPlayer nearest = null;
        for (ServerPlayer p : everyone) if (!p.isCreative() && (nearest == null || p.distanceToSqr(core) < nearest.distanceToSqr(core))) nearest = p;
        if (wave(level, nest, core, nearest, settings, false)) nest.alert = AFTER_WAVE;
    }

    private static void rouse(ServerLevel level, Nest nest, float by) {
        nest.alert = Math.min(100, nest.alert + by);
        nest.roused = level.getGameTime();
    }

    /**
     * Calls a wave, unless its last was too short a while ago: whether any came. What does come is the director's to say; it
     * calls again a second later when none did.
     *
     * @param always whatever the time since the last
     */
    private boolean wave(ServerLevel level, Nest nest, NestCore core, @Nullable LivingEntity target, NestSettings settings, boolean always) {
        long now = level.getGameTime(), rest = settings.waveCooldown() * 20L;
        if (!always && now - nest.called < rest) return false;
        ReinforcementEvent call = NeoForge.EVENT_BUS.post(new ReinforcementEvent(level, core.blockPosition(), nest.kind().wave().draw(level.getRandom()), core, target, NEST));
        nest.called = call.granted() > 0 ? now : Math.max(nest.called, now - rest + 20);
        setDirty();
        return call.granted() > 0;
    }

    /** The same, if nobody has its core in sight. */
    private void unseenWave(ServerLevel level, Nest nest, @Nullable LivingEntity target, NestSettings settings, List<ServerPlayer> everyone) {
        NestCore core = core(level, nest);
        if (core == null) return;
        for (ServerPlayer p : everyone) if (Director.seenBy(p, core.position(), core.getBbHeight())) return;
        wave(level, nest, core, target, settings, false);
    }

    /** Whether {@code entity} stands on veins. */
    public static boolean onVeins(Entity entity) {
        if (!entity.onGround()) return false;
        BlockState state = entity.level().getBlockState(entity.blockPosition());
        return state.is(Nesting.VEINS.get()) && MultifaceBlock.hasFace(state, Direction.DOWN);
    }

    private void stands(ServerLevel level, ServerPlayer player, NestSettings settings) {
        if (player.isCreative() || !onVeins(player)) return;
        if (settings.step() > 0) NoiseEvent.post(level, player.position(), (float) settings.step(), STEP, player);
        at(player.blockPosition()).filter(n -> n.state == Nest.State.ALIVE).ifPresent(n -> rouse(level, n, BY_STEP));
    }

    /** Whatever one who stands on veins does is heard further; but for the noises of the veins themselves. */
    @SubscribeEvent
    static void onMaking(NoiseEvent.Making event) {
        if (event.source() == null || event.kind().equals(STEP) || event.kind().equals(TEAR) || !onVeins(event.source())) return;
        event.scale((float) RaidConfig.nests().amplify());
    }

    @SubscribeEvent
    static void onNoise(NoiseEvent event) {
        if (event.loudness() < LOUD || event.kind().equals(TEAR) || event.kind().equals(SCREAM) || !PlayerSide.is(event.source())) return;
        long now = event.level().getGameTime();
        for (Nest nest : get(event.level()).nests) {
            if (nest.state != Nest.State.ALIVE || now - nest.heard < EVERY || !event.pos().closerThan(Vec3.atCenterOf(nest.at), HEARS)) continue;
            nest.heard = now;
            rouse(event.level(), nest, BY_NOISE);
        }
    }

    // ---- Its veins are torn.

    private static void done(LevelAccessor level, BlockPos at, double reach, @Nullable Entity by) {
        if (level instanceof ServerLevel server) deed = new Deed(server, at.immutable(), reach, server.getGameTime(), by);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onBreak(BlockEvent.BreakEvent event) {
        done(event.getLevel(), event.getPos(), 1.5, event.getPlayer());
    }

    /** Something may be put where a vein is. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onUse(PlayerInteractEvent.RightClickBlock event) {
        done(event.getLevel(), event.getPos(), 3, event.getEntity());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onMonsterBreaks(LivingDestroyBlockEvent event) {
        done(event.getEntity().level(), event.getPos(), 1.5, event.getEntity());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onExplosion(ExplosionEvent.Detonate event) {
        BlockPos at = BlockPos.containing(event.getExplosion().center());
        double reach = 0;
        for (BlockPos p : event.getAffectedBlocks()) reach = Math.max(reach, Math.sqrt(p.distSqr(at)));
        done(event.getLevel(), at, reach + 1.5, event.getExplosion().getIndirectSourceEntity());
    }

    /**
     * The vein at {@code pos} is no more: broken, washed away, built over, or what it was on is gone. Whoever did that tore
     * it; if that is nobody, nobody did, and it is heard all the same. The infected are at home in it, and a building put
     * back over it ({@link BuildingQuery#lasting()}) is not heard either.
     */
    static void torn(ServerLevel level, BlockPos pos) {
        if (own) return;
        Entity by = tearer(level, pos);
        Nests all = get(level);
        Nest nest = all.at(pos).orElse(null);
        if (nest == null) return;
        nest.drop(pos.asLong());
        all.setDirty();
        if (nest.state != Nest.State.ALIVE || BuildingQuery.lasting() || unheard(by)) return;
        all.told(nest, pos, by);
        for (BlockPos p : BlockPos.withinManhattan(pos, 1, 1, 1)) DoorJams.get().door(level, p).filter(d -> nest.doors.contains(d.asLong())).ifPresent(d -> all.free(level, nest, d));
    }

    /** The skin over a way through a nest, at {@code pos}, is no more: the nearest it can be of answers as for its veins. */
    static void skinTorn(ServerLevel level, BlockPos pos) {
        Entity by = tearer(level, pos);
        if (unheard(by)) return;
        Nests all = get(level);
        all.nests.stream().filter(n -> n.state == Nest.State.ALIVE && n.at.closerThan(pos, n.kind().reach())).min(Comparator.comparingDouble(n -> n.at.distSqr(pos)))
                .ifPresent(n -> all.told(n, pos, by));
    }

    /** Whose doing it is that what was at {@code pos} is gone, just now. */
    private static @Nullable Entity tearer(ServerLevel level, BlockPos pos) {
        return deed != null && deed.level == level && deed.tick == level.getGameTime() && deed.at.closerThan(pos, deed.reach) ? deed.by : null;
    }

    private static boolean unheard(@Nullable Entity by) {
        return by instanceof Player player && player.isCreative() || by != null && by.getType().is(ApocTags.Entities.INFECTED);
    }

    private void told(Nest nest, BlockPos pos, @Nullable Entity by) {
        nest.torn = pos.immutable();
        nest.tornBy = by == null ? null : by.getUUID();
    }

    private void free(ServerLevel level, Nest nest, BlockPos door) {
        if (nest.doors.remove(door.asLong())) DoorJams.get().free(level, door, VEINS);
        setDirty();
    }

    /** What was torn of it this tick is heard, and answered. */
    private void answer(ServerLevel level, Nest nest, NestSettings settings, List<ServerPlayer> everyone) {
        BlockPos pos = nest.torn;
        Entity by = nest.tornBy == null ? null : level.getEntity(nest.tornBy);
        nest.torn = null;
        nest.tornBy = null;
        if (pos == null || nest.state != Nest.State.ALIVE) return;
        Vec3 at = Vec3.atCenterOf(pos);
        level.playSound(null, pos, Nesting.TEAR.get(), SoundSource.BLOCKS, 1.5f, 0.9f + 0.2f * level.getRandom().nextFloat());
        if (settings.tear() > 0) NoiseEvent.post(level, at, (float) settings.tear(), TEAR, by);
        rouse(level, nest, BY_TEAR);
        unseenWave(level, nest, by instanceof LivingEntity living ? living : null, settings, everyone);
    }

    /** A door its veins hold is pulled free of them at a blow, by hand or with whatever is in it. */
    @SubscribeEvent
    static void onHitDoor(PlayerInteractEvent.LeftClickBlock event) {
        if (!(event.getLevel() instanceof ServerLevel level) || event.getAction() != PlayerInteractEvent.LeftClickBlock.Action.START) return;
        if (DoorJams.get().by(level, event.getPos()).filter(VEINS::equals).isEmpty()) return;
        BlockPos door = DoorJams.get().door(level, event.getPos()).orElseThrow();
        Nests all = get(level);
        Nest nest = all.nests.stream().filter(n -> n.doors.contains(door.asLong())).findFirst().orElse(null);
        if (nest == null) {
            DoorJams.get().free(level, door, VEINS); // of a nest there is no more
            return;
        }
        all.free(level, nest, door);
        // With it goes what lies about it.
        List<BlockPos> about = new ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(door.offset(-1, 0, -1), door.offset(1, 2, 1))) if (nest.has(p)) about.add(p.immutable());
        all.take(level, nest, about);
        if (!event.getEntity().isCreative()) all.told(nest, event.getPos(), event.getEntity());
    }

    /** Takes these of its veins away itself: nobody tears them. */
    private void take(ServerLevel level, Nest nest, Iterable<BlockPos> veins) {
        own = true;
        try {
            for (BlockPos pos : veins) {
                nest.drop(pos.asLong());
                if (level.getBlockState(pos).is(Nesting.VEINS.get())) level.setBlock(pos, Blocks.AIR.defaultBlockState(), FLAGS);
            }
        } finally {
            own = false;
        }
        setDirty();
    }

    /** Veins in a fire burn off, a part at a time, and nothing is heard of it. */
    @SubscribeEvent
    static void onFire(FireEvent event) {
        ServerLevel level = event.level();
        Nests all = get(level);
        if (all.nests.isEmpty()) return;
        List<BlockPos> burnt = new ArrayList<>();
        event.blocks().forEach(p -> {
            if (level.getRandom().nextFloat() < BURNS && level.getBlockState(p).is(Nesting.VEINS.get())) burnt.add(p.immutable());
        });
        for (BlockPos p : burnt) {
            Nest nest = all.at(p).orElse(null);
            if (nest == null) continue;
            all.take(level, nest, List.of(p));
            for (BlockPos beside : BlockPos.withinManhattan(p, 1, 1, 1)) {
                DoorJams.get().door(level, beside).filter(d -> nest.doors.contains(d.asLong())).ifPresent(d -> all.free(level, nest, d));
            }
        }
    }

    // ---- Its core is hurt, and dies.

    static void hurt(ServerLevel level, NestCore core, float before, @Nullable LivingEntity by) {
        Nest nest = of(core).orElse(null);
        if (nest == null || nest.state != Nest.State.ALIVE) return;
        Nests all = get(level);
        NestSettings settings = RaidConfig.nests();
        rouse(level, nest, BY_HURT);
        core.alert(nest.alert);
        float whole = core.getMaxHealth(), now = core.getHealth();
        if (before > whole * 2 / 3 && now <= whole * 2 / 3 || before > whole / 3 && now <= whole / 3) {
            level.playSound(null, core, Nesting.SCREAM.get(), SoundSource.HOSTILE, 4, 1);
            NoiseEvent.post(level, core.position(), SCREAM_LOUDNESS, SCREAM, null);
            all.wave(level, nest, core, by, settings, true);
        } else {
            all.unseenWave(level, nest, by, settings, Director.activePlayers(level));
        }
    }

    /** A living sample was drawn from it: it is as roused as can be, and calls a wave there and then. */
    static void sampled(ServerLevel level, NestCore core, Nest nest, ServerPlayer by) {
        nest.sampled = true;
        rouse(level, nest, 100);
        core.alert(nest.alert);
        level.playSound(null, core, Nesting.SCREAM.get(), SoundSource.HOSTILE, 4, 1);
        NoiseEvent.post(level, core.position(), SCREAM_LOUDNESS, SCREAM, null);
        Nests all = get(level);
        if (all.wave(level, nest, core, by, RaidConfig.nests(), true)) nest.alert = AFTER_WAVE;
        all.setDirty();
    }

    static void died(ServerLevel level, NestCore core) {
        Nest nest = of(core).orElse(null);
        if (nest == null || nest.state != Nest.State.ALIVE) return;
        NestKind kind = nest.kind();
        if (level.getGameRules().getBoolean(GameRules.RULE_DOMOBLOOT)) {
            for (ItemStack stack : LootByValue.roll(level, nest.at, kind.loot(), List.of(MedicalLoot.BIOLOGICAL_SORT), level.getRandom())) core.spawnAtLocation(stack, core.getBbHeight() / 2);
        }
        if (kind.miasma() != 0) RegionImpactEvent.post(level, RegionPos.of(nest.at), 0, kind.miasma(), NEST);
        get(level).fades(nest);
    }

    private void fades(Nest nest) {
        nest.state = Nest.State.FADING;
        still(nest);
        nest.faded = 0;
        nest.order = null;
        setDirty();
    }

    private static void still(Nest nest) {
        nest.growth = null;
        nest.seeking = false;
        nest.growing.clear();
        nest.reaching.clear();
        nest.torn = null;
        nest.alert = 0;
    }

    private void fade(ServerLevel level, Nest nest) {
        if (nest.order == null) {
            nest.order = nest.all();
            nest.order.sort(nearestLast(nest));
        }
        // Loaded again as it was fading, it may be there before all that is about it.
        if (nest.alight == null && level.hasChunksAt(nest.at.offset(-nest.kind().reach(), 0, -nest.kind().reach()), nest.at.offset(nest.kind().reach(), 0, nest.kind().reach()))) nest.alight = alight(level, nest);
        if (++nest.faded < FADE_DELAY || nest.faded % FADE_EVERY != 0) return;
        double out = Mth.square((nest.faded - FADE_DELAY) * FADE_SPEED);
        List<BlockPos> now = new ArrayList<>();
        LongArrayList order = nest.order;
        while (!order.isEmpty() && now.size() < Dissolving.MAX_BLOCKS) {
            BlockPos pos = BlockPos.of(order.getLong(order.size() - 1));
            if (nest.at.distSqr(pos) > out) break;
            order.removeLong(order.size() - 1);
            if (nest.has(pos) && level.isLoaded(pos)) now.add(pos);
        }
        List<BlockPos> veins = now.stream().filter(p -> level.getBlockState(p).is(Nesting.VEINS.get())).toList();
        own = true;
        try {
            if (!veins.isEmpty()) Dissolving.blocks(level, veins, DissolveShape.noise(), FADE_TICKS, FADE_COLOR);
        } finally {
            own = false;
        }
        for (BlockPos p : now) nest.drop(p.asLong());
        for (long door : nest.doors.toLongArray()) if (nest.at.distSqr(BlockPos.of(door)) <= out) free(level, nest, BlockPos.of(door));
        if (nest.alight != null) {
            nest.alight.removeIf(gland -> {
                BlockPos pos = BlockPos.of(gland);
                if (nest.at.distSqr(pos) > out || !level.isLoaded(pos)) return false;
                BlockState state = level.getBlockState(pos);
                if (state.is(Nesting.GLAND.get())) level.setBlock(pos, state.setValue(GlandBlock.LIT, false), Block.UPDATE_CLIENTS);
                return true;
            });
        }
        setDirty();
        // All that is in loaded chunks has gone: the rest goes as they are loaded.
        if (order.isEmpty() && nest.alight != null && nest.alight.isEmpty()) gone(level, nest);
    }

    private static LongComparator nearestLast(Nest nest) {
        return (a, b) -> Double.compare(nest.at.distSqr(BlockPos.of(b)), nest.at.distSqr(BlockPos.of(a)));
    }

    /** The glands alight in its reach, in loaded chunks. */
    private static LongArrayList alight(ServerLevel level, Nest nest) {
        LongArrayList all = new LongArrayList();
        int reach = nest.kind().reach();
        BoundingBox in = new BoundingBox(nest.at).inflatedBy(reach);
        for (int cx = in.minX() >> 4; cx <= in.maxX() >> 4; cx++) {
            for (int cz = in.minZ() >> 4; cz <= in.maxZ() >> 4; cz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (int cy = Math.max(level.getMinSection(), in.minY() >> 4); cy <= Math.min(level.getMaxSection() - 1, in.maxY() >> 4); cy++) {
                    if (!chunk.getSection(level.getSectionIndexFromSectionY(cy)).maybeHas(Nests::alight)) continue;
                    BlockPos from = SectionPos.of(cx, cy, cz).origin();
                    for (BlockPos p : BlockPos.betweenClosed(from, from.offset(15, 15, 15))) if (alight(chunk.getBlockState(p))) all.add(p.asLong());
                }
            }
        }
        return all;
    }

    private static boolean alight(BlockState state) {
        return state.is(Nesting.GLAND.get()) && state.getValue(GlandBlock.LIT);
    }

    // ---- Its time is over.

    /** What is left of it goes, a part at a time and without a sign. */
    void gone(ServerLevel level, Nest nest) {
        nest.state = Nest.State.GONE;
        still(nest);
        NestCore core = core(level, nest);
        if (core != null) core.discard();
        for (long door : nest.doors.toLongArray()) free(level, nest, BlockPos.of(door));
        setDirty();
    }

    /** {@link #gone} for the nest there is, now, wherever it is: for commands and tests. */
    public void remove(ServerLevel level, Nest nest) {
        gone(level, nest);
    }

    private void clear(ServerLevel level, Nest nest) {
        List<BlockPos> now = new ArrayList<>();
        for (Map.Entry<Long, LongOpenHashSet> in : nest.veins.long2ObjectEntrySet()) {
            if (now.size() >= 2 * PUT) break;
            if (!level.hasChunk(ChunkPos.getX(in.getKey()), ChunkPos.getZ(in.getKey()))) continue;
            for (long vein : in.getValue()) {
                now.add(BlockPos.of(vein));
                if (now.size() >= 2 * PUT) break;
            }
        }
        if (!now.isEmpty()) take(level, nest, now);
    }

    /** A structure that changes place goes: the nest in it does, with what of it has grown out of there. */
    @SubscribeEvent
    static void onLeaving(MovingStructureEvent.Leaving event) {
        Nests all = get(event.level());
        for (Nest nest : all.all()) if (nest.state != Nest.State.GONE && event.structure().box().isInside(nest.at)) all.gone(event.level(), nest);
    }

    // ---- Kept.

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (Nest nest : nests) list.add(nest.save());
        tag.put("nests", list);
        return tag;
    }

    static Nests load(CompoundTag tag, HolderLookup.Provider registries) {
        Nests all = new Nests();
        for (Tag each : tag.getList("nests", Tag.TAG_COMPOUND)) {
            Nest nest = Nest.load((CompoundTag) each);
            if (nest != null) all.nests.add(nest);
        }
        return all;
    }
}

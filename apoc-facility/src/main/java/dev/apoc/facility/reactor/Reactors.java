package dev.apoc.facility.reactor;

import com.mojang.logging.LogUtils;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityConfig;
import dev.apoc.facility.radiation.RadiationSourceBlock;
import dev.apoc.facility.radiation.RadiationSourceBlockEntity;
import dev.apoc.facility.radiation.RadiationSources;
import dev.apoc.fx.SmokeColumns;
import dev.apoc.lib.event.AreaStrikeEvent;
import dev.apoc.lib.event.BuildingRenewedEvent;
import dev.apoc.lib.service.BuildingQuery;
import dev.apoc.lib.service.RegionQuery;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.slf4j.Logger;

/**
 * Reactors that blow up: radiation sources whose data says how ({@link ReactorData}), so far the icebreaker's.
 *
 * <p>By itself: in the time between two refreshes of the map ({@link RegionQuery#cycle}) there are three stretches ({@link Course#stretch}). In
 * each, the first time a player on the ground is within {@link #NEAR} blocks of the pit, one draw is made, as at a level crossing;
 * drawn, the omen begins some minutes later, and it blows up {@link Course#OMEN} after that. By hand: the bundle that is stuck half out can
 * be pushed in ({@link #push}): it flares, then stays bright, then the horns sound, and nothing stops it any more. And at once if anything
 * explodes in the pit.
 *
 * <p>Then what stood there is swapped for what is left ({@link Wreck}), everybody about is hit ({@link Blast}), and until the refresh its
 * dose is steady and reaches far ({@link Reactor#dose}). Its state is kept here, with the level, by the epoch of its building: in the next
 * it is as new, while the blocks are put back by whoever renews buildings (apoc-raid), once nobody is near. Until they are, it stays quiet.
 */
@EventBusSubscriber(modid = ApocFacility.MODID)
public final class Reactors extends SavedData {
    private static final Logger LOG = LogUtils.getLogger();
    public static final String ID = "apoc_facility_reactors";
    /** So near somebody has to come, in blocks from the pit. */
    static final double NEAR = 120;
    /** The omen begins so long after the draw, in ticks, at least and at most. */
    static final int SOONEST = 1200, LATEST = 3600;
    /** Whoever is within so many blocks is told of it: as far as its smoke is seen, and a little more. */
    static final double TOLD = 800;
    /** The lid flies so long. */
    public static final int FLIGHT = 110;
    /** Due longer ago than this, it was not loaded then: it has happened, and there is nothing of it to be seen or felt. */
    private static final int MISSED = 40;
    private static final int LOOK = 20;
    private static final float SMOKE_HIGH = 160, SMOKE_WIDE = 16;
    private static final int SMOKE = 0x17171B;

    private static @Nullable RegionQuery forTests;

    private final Map<BlockPos, Reactor> all = new HashMap<>();
    /** What is going up, by its source. */
    private final Map<BlockPos, Wreck> wrecks = new HashMap<>();
    /** What is going out from them. */
    private final Map<BlockPos, Blast> blasts = new HashMap<>();

    private Reactors() {}

    private static SavedData.Factory<Reactors> factory() {
        return new SavedData.Factory<>(Reactors::new, Reactors::load, null);
    }

    static Reactors of(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(factory(), ID);
    }

    static Reactors load(CompoundTag tag, HolderLookup.Provider registries) {
        Reactors reactors = new Reactors();
        for (Tag one : tag.getList("reactors", Tag.TAG_COMPOUND)) {
            Reactor r = Reactor.load((CompoundTag) one);
            reactors.all.put(r.source, r);
        }
        return reactors;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        all.values().forEach(r -> list.add(r.save()));
        tag.put("reactors", list);
        return tag;
    }

    /** For the GameTests: regions as apoc-raid would tell of them; null for the lib's service. */
    public static void setRegionsForTests(@Nullable RegionQuery query) {
        forTests = query;
    }

    /** For the GameTests: all that is kept of the one at {@code source}, as it is saved; empty if it is as built. */
    public static Optional<CompoundTag> savedForTests(ServerLevel level, BlockPos source) {
        return Optional.ofNullable(at(level, source)).map(Reactor::save);
    }

    /** For the GameTests: the one at {@code source} is as {@code saved} has it, empty for as built. */
    public static void loadForTests(ServerLevel level, BlockPos source, Optional<CompoundTag> saved) {
        Reactors reactors = of(level);
        Reactor was = reactors.all.remove(source);
        if (was != null) SmokeColumns.putOut(was.smoke);
        reactors.wrecks.remove(source);
        reactors.blasts.remove(source);
        saved.ifPresent(tag -> reactors.all.put(source, Reactor.load(tag)));
    }

    /** For the GameTests: what is left of the one at {@code core}, its lid with it, block by block. */
    public static Map<BlockPos, BlockState> wreckForTests(ServerLevel level, RadiationSourceBlockEntity core, boolean lid) {
        Map<BlockPos, BlockState> cells = new HashMap<>();
        for (ResourceLocation template : lid ? List.of(core.reactor().torn(), core.reactor().lid()) : List.of(core.reactor().torn())) {
            Wreck.drawn(level, template, core.reactor(), core.getBlockPos(), core.getBlockState().getValue(RadiationSourceBlock.FACING)).forEach(c -> cells.put(c.at(), c.state()));
        }
        return cells;
    }

    private static RegionQuery regions() {
        return forTests == null ? RegionQuery.get() : forTests;
    }

    /** What there is to know of the reactor whose source is at {@code source}; null if it is as built. */
    static @Nullable Reactor at(ServerLevel level, BlockPos source) {
        return of(level).all.get(source);
    }

    /** What has become of the source at {@code source}, for its dose; null for nothing. */
    public static @Nullable Dose dose(ServerLevel level, BlockPos source) {
        Reactor r = at(level, source);
        return r == null ? null : r.course.gone() ? r::dose : null;
    }

    /** The dose at a place, of a source of that strength. */
    public interface Dose {
        double at(Vec3 pos, double strong);
    }

    /** What has been done to the source at {@code source}, for how bright it is. */
    public static Course course(ServerLevel level, BlockPos source) {
        Reactor r = at(level, source);
        return r == null ? Course.QUIET : r.course;
    }

    /** The one the source belongs to, made if there is none. */
    private Reactor make(ServerLevel level, RadiationSourceBlockEntity core) {
        return all.computeIfAbsent(core.getBlockPos(), source -> {
            BlockPos home = BuildingQuery.get().home(level, source);
            return new Reactor(source, Sight.of(core.reactor(), core.placedGlow(), source, core.getBlockState().getValue(RadiationSourceBlock.FACING)), home, regions().at(level, home).epoch());
        });
    }

    // ---- What happens.

    @SubscribeEvent
    static void tick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        List<RadiationSourceBlockEntity> cores = RadiationSources.reactors(level);
        Reactors reactors = cores.isEmpty() ? level.getDataStorage().get(factory(), ID) : of(level);
        if (reactors != null) reactors.tick(level, cores);
    }

    private void tick(ServerLevel level, List<RadiationSourceBlockEntity> cores) {
        long now = level.getGameTime();
        boolean look = now % LOOK == 0;
        if (look) for (Reactor r : List.copyOf(all.values())) {
            long epoch = regions().at(level, r.home).epoch();
            if (epoch != r.epoch) renew(level, r, epoch);
            if (r.blank()) all.remove(r.source);
        }
        for (RadiationSourceBlockEntity core : cores) {
            if (look) look(level, core, now);
            Reactor r = all.get(core.getBlockPos());
            if (r != null) goOn(level, core, r, now);
        }
        if (look) for (Reactor r : all.values()) show(level, r, now);
    }

    /** Whether it is to blow up by itself, if somebody is near and it has not been drawn for this stretch. */
    private void look(ServerLevel level, RadiationSourceBlockEntity core, long now) {
        if (!FacilityConfig.reactorBlowsUp() || level.players().stream().noneMatch(p -> onTheGround(p) && p.position().closerThan(core.placedGlow().pit(), NEAR))) return;
        Reactor known = all.get(core.getBlockPos());
        Optional<RegionQuery.Cycle> cycle = regions().cycle(level, known == null ? BuildingQuery.get().home(level, core.getBlockPos()) : known.home);
        int stretch = cycle.map(Course::stretch).orElse(0);
        if (stretch == 0 || known != null && (known.torn || known.course.omen() != Course.NEVER || (known.drawn & 1 << stretch) != 0)) return;
        draw(level, make(level, core), stretch, now, level.random.nextDouble() < FacilityConfig.reactorChance());
    }

    /** Not who flies over it, in the ark or on a ferry. */
    private static boolean onTheGround(ServerPlayer p) {
        return p.isAlive() && !p.isSpectator() && (p.onGround() || p.isInWater() || p.onClimbable());
    }

    private void draw(ServerLevel level, Reactor r, int stretch, long now, boolean blows) {
        r.drawn |= 1 << stretch;
        if (blows) {
            long omen = now + Mth.nextInt(level.random, SOONEST, LATEST);
            r.course = new Course(r.course.flares(), r.course.stays(), omen, omen + Course.OMEN, Course.NEVER);
        }
        LOG.debug("{}: drawn in stretch {}: {}", r, stretch, blows ? "it blows up" : "nothing");
        setDirty();
    }

    /** It is going to blow up {@code after} ticks from now at the latest, and all can tell. */
    private void omen(Reactor r, long now, int after) {
        if (r.course.gone()) return;
        long due = r.course.omen(now) ? Math.min(r.course.due(), now + after) : now + after;
        r.course = new Course(r.course.flares(), r.course.stays(), r.course.omen(now) ? r.course.omen() : now, due, Course.NEVER);
        setDirty();
    }

    private void goOn(ServerLevel level, RadiationSourceBlockEntity core, Reactor r, long now) {
        if (now == r.course.omen()) show(level, r, now);
        if (r.course.omen() != Course.NEVER && now >= r.course.omen() && !r.course.gone() && !wrecks.containsKey(r.source)) {
            // In a tick of its own: read for the first time it takes as long as the blast itself.
            wrecks.put(r.source, wreck(level, core, core.reactor().torn()));
            return;
        }
        if (r.course.due() != Course.NEVER && !r.course.gone() && now >= r.course.due()) blow(level, core, r, now);
        Blast blast = blasts.get(r.source);
        if (blast != null) {
            // Nothing is taken away before it has gone through, and all of that is not done in one tick.
            int age = (int) (now - r.course.blown());
            if (age < Blast.TICKS) blast.goOn(level, age);
            else {
                blasts.remove(r.source);
                blast.tell(level);
            }
            return;
        }
        if (!r.left.isEmpty()) {
            Wreck wreck = wrecks.computeIfAbsent(r.source, s -> wreck(level, core, core.reactor().torn()));
            int chunks = r.left.size();
            if (wreck.goOn(level, r) > 0 || r.left.size() < chunks) setDirty();
            if (r.left.isEmpty()) wrecks.remove(r.source);
        }
        long lands = r.course.blown() + FLIGHT;
        if (r.lid && now >= lands && (now - lands) % LOOK == 0) {
            // Over what is left there, so after that; the rest of her need not be loaded.
            Wreck lid = wreck(level, core, core.reactor().lid());
            if (!Collections.disjoint(r.left, lid.chunks()) || !lid.allAtOnce(level)) return;
            r.lid = false;
            setDirty();
            if (now > lands + MISSED) return;
            Vec3 at = r.sight.lidTo();
            Blast.crush(level, at, r.sight.lidRound());
            level.playSound(null, at.x, at.y, at.z, ReactorSounds.LID.get(), SoundSource.BLOCKS, 8, 1);
            level.sendParticles(ParticleTypes.CLOUD, at.x, at.y + 0.5, at.z, 90, 3, 0.6, 3, 0.25);
            level.sendParticles(ParticleTypes.SPLASH, at.x, at.y + 0.5, at.z, 160, 4, 0.4, 4, 0.4);
        }
    }

    private static Wreck wreck(ServerLevel level, RadiationSourceBlockEntity core, ResourceLocation template) {
        return Wreck.of(level, template, core.reactor(), core.getBlockPos(), core.getBlockState().getValue(RadiationSourceBlock.FACING));
    }

    private void blow(ServerLevel level, RadiationSourceBlockEntity core, Reactor r, long now) {
        boolean missed = now - r.course.due() > MISSED;
        r.course = new Course(Course.NEVER, Course.NEVER, r.course.omen(), r.course.due(), missed ? r.course.due() : now);
        r.torn = r.lid = true;
        show(level, r, now);
        Wreck wreck = wrecks.get(r.source);
        r.left.addAll(wreck.chunks());
        r.lumps = wreck.lumps(r.pit());
        setDirty();
        LOG.info("{} has blown up{}", r, missed ? " while nobody was there" : "");
        if (missed) return;
        blasts.put(r.source, new Blast(r.pit(), ReactorData.placed(core.reactor().seen(), r.source, core.getBlockState().getValue(RadiationSourceBlock.FACING))));
    }

    private void renew(ServerLevel level, Reactor r, long epoch) {
        ReactorPayloads.gone(level, r);
        SmokeColumns.putOut(r.smoke);
        r.smoke = 0;
        r.renew(epoch);
        wrecks.remove(r.source);
        blasts.remove(r.source);
        setDirty();
    }

    /** Whoever has come near enough is told how it stands; and its smoke is there, also when the server has been started anew. */
    private void show(ServerLevel level, Reactor r, long now) {
        if (r.course.gone() && !SmokeColumns.burning(r.smoke)) {
            // Beside the light, on the other side from where the lid went.
            Vec3 beside = r.pit().subtract(r.sight.lidTo()).multiply(1, 0, 1).normalize().scale(6);
            r.smoke = SmokeColumns.light(level, r.pit().add(beside.x, 6, beside.z), SMOKE_HIGH, SMOKE_WIDE, SMOKE, r.course.blown(), SmokeColumns.NEVER);
        }
        Course shown = r.shown(now);
        if (!shown.equals(r.lastTold)) r.told.clear();
        r.lastTold = shown;
        if (shown.equals(Course.QUIET)) return;
        for (ServerPlayer player : level.players()) {
            if (player.position().closerThan(r.pit(), TOLD) && r.told.add(player.getUUID())) ReactorPayloads.tell(player, r, shown);
        }
    }

    // ---- What people do.

    /**
     * Somebody pushes the block at {@code pos}: whether that is of a bundle that is stuck half out, and moved. Each time it goes in a block
     * further. Nothing says beforehand that it can.
     */
    public static boolean push(ServerLevel level, BlockPos pos) {
        for (RadiationSourceBlockEntity core : RadiationSources.reactors(level)) {
            List<BlockPos> stuck = core.reactor().stuck(core.getBlockPos(), core.getBlockState().getValue(RadiationSourceBlock.FACING));
            if (!stuck.contains(pos)) continue;
            Reactors reactors = of(level);
            Reactor r = reactors.make(level, core);
            if (r.torn) return false;
            BlockState fuel = level.getBlockState(pos);
            for (BlockPos head : stuck) {
                if (!level.getBlockState(head).is(fuel.getBlock())) continue;
                // Over the water nothing may stand but the game's unseen block, or it steams there.
                BlockState empty = head.getY() < r.pit().y ? Blocks.WATER.defaultBlockState() : Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, 0);
                level.setBlock(head, empty, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                break;
            }
            level.playSound(null, pos, ReactorSounds.CLUNK.get(), SoundSource.BLOCKS, 1.6f, 1.06f - 0.06f * r.pushes);
            reactors.pushed(r, level.getGameTime());
            reactors.show(level, r, level.getGameTime());
            return true;
        }
        return false;
    }

    private void pushed(Reactor r, long now) {
        r.pushes++;
        Course c = r.course;
        if (r.pushes == 1) r.course = new Course(now, c.stays(), c.omen(), c.due(), c.blown());
        else if (r.pushes == 2) r.course = new Course(c.flares(), now, c.omen(), c.due(), c.blown());
        else omen(r, now, Course.HORN);
        setDirty();
    }

    @SubscribeEvent
    static void exploded(ExplosionEvent.Detonate event) {
        if (event.getLevel() instanceof ServerLevel level && event.getExplosion().getBlockInteraction() != Explosion.BlockInteraction.TRIGGER_BLOCK) struck(level, event.getExplosion().center());
    }

    @SubscribeEvent
    static void struck(AreaStrikeEvent event) {
        struck(event.level(), event.center());
    }

    /** Something has exploded at {@code at}: in the pit, and it blows up, later in this tick. */
    public static void struck(ServerLevel level, Vec3 at) {
        for (RadiationSourceBlockEntity core : RadiationSources.reactors(level)) {
            Vec3 off = at.subtract(core.placedGlow().pit());
            if (off.horizontalDistance() > core.placedGlow().wide() + 0.9 || off.y > 2.5 || off.y < -7.5) continue;
            Reactors reactors = of(level);
            Reactor r = reactors.make(level, core);
            if (!r.torn) reactors.omen(r, level.getGameTime(), 0);
        }
    }

    /** Some of its building has been put back, all in one chunk: is that the pit's, the reactor stands there again. */
    @SubscribeEvent
    static void putBack(BuildingRenewedEvent event) {
        if (event.places().isEmpty()) return;
        long chunk = new ChunkPos(event.places().getFirst()).toLong();
        Reactors reactors = event.level().getDataStorage().get(factory(), ID);
        if (reactors == null) return;
        for (Reactor r : reactors.all.values()) {
            if (new ChunkPos(r.source).toLong() != chunk) continue;
            long epoch = regions().at(event.level(), r.home).epoch();
            if (epoch != r.epoch) reactors.renew(event.level(), r, epoch);
            if (r.course.gone()) continue;
            r.torn = false;
            reactors.setDirty();
        }
    }

    // ---- For the command.

    /** The source of the reactor nearest to {@code at} that is loaded. */
    public static Optional<RadiationSourceBlockEntity> nearest(ServerLevel level, Vec3 at) {
        return RadiationSources.reactors(level).stream().min(Comparator.comparingDouble(core -> core.getBlockPos().distToCenterSqr(at)));
    }

    /** How the one at {@code core} stands, for who runs the server. */
    public static String status(ServerLevel level, RadiationSourceBlockEntity core) {
        long now = level.getGameTime();
        Reactor r = at(level, core.getBlockPos());
        BlockPos home = r == null ? BuildingQuery.get().home(level, core.getBlockPos()) : r.home;
        Optional<RegionQuery.Cycle> cycle = regions().cycle(level, home);
        Course c = r == null ? Course.QUIET : r.course;
        List<String> says = new ArrayList<>();
        says.add("epoch " + regions().at(level, home).epoch());
        says.add(cycle.map(t -> "refreshed " + t.since() / 1200 + " min ago, again in " + t.until() / 1200 + " min, stretch " + Course.stretch(t)).orElse("no clock"));
        says.add("drawn in " + (r == null ? "none" : IntStream.rangeClosed(1, 3).filter(s -> (r.drawn & 1 << s) != 0).boxed().toList()));
        says.add("pushed " + (r == null ? 0 : r.pushes) + "x");
        if (c.gone()) says.add("blew up " + (now - c.blown()) / 20 + " s ago, chunks left " + r.left.size());
        else if (c.omen(now)) says.add("omen, " + (c.due() - now) / 20 + " s left");
        else if (c.omen() != Course.NEVER) says.add("omen in " + (c.omen() - now) / 20 + " s");
        if (r != null && r.torn && !c.gone()) says.add("not put back yet");
        return String.join("; ", says);
    }

    /** Draws now, as if somebody had come in this stretch for the first time; whether it is going to blow up. Empty if it has had its turn. */
    public static Optional<Boolean> roll(ServerLevel level, RadiationSourceBlockEntity core) {
        Reactors reactors = of(level);
        Reactor r = reactors.make(level, core);
        if (r.torn || r.course.omen() != Course.NEVER) return Optional.empty();
        boolean blows = level.random.nextDouble() < FacilityConfig.reactorChance();
        reactors.draw(level, r, regions().cycle(level, r.home).map(Course::stretch).orElse(0), level.getGameTime(), blows);
        return Optional.of(blows);
    }

    /** The omen begins now, or it blows up now ({@code after} 0); whether it can. */
    public static boolean set(ServerLevel level, RadiationSourceBlockEntity core, int after) {
        Reactors reactors = of(level);
        Reactor r = reactors.make(level, core);
        if (r.torn) return false;
        reactors.omen(r, level.getGameTime(), after);
        reactors.show(level, r, level.getGameTime());
        return true;
    }

    // ---- Who has to be told again.

    private static void forget(Player player) {
        if (player.getServer() == null) return;
        UUID id = player.getUUID();
        for (ServerLevel level : player.getServer().getAllLevels()) {
            Reactors reactors = level.getDataStorage().get(factory(), ID);
            if (reactors != null) reactors.all.values().forEach(r -> r.told.remove(id));
        }
    }

    @SubscribeEvent
    static void changedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        forget(event.getEntity());
    }

    @SubscribeEvent
    static void loggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        forget(event.getEntity());
    }

    @SubscribeEvent
    static void onServerStopped(ServerStoppedEvent event) {
        forTests = null;
    }
}

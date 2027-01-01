package dev.apoc.instance;

import com.mojang.logging.LogUtils;
import dev.apoc.instance.Instance.Phase;
import dev.apoc.instance.blueprint.Blueprint;
import dev.apoc.instance.blueprint.Drawing;
import dev.apoc.instance.story.Telling;
import dev.apoc.instance.world.Plot;
import dev.apoc.instance.world.PlotGenerator;
import dev.apoc.instance.world.SavedChunks;
import dev.apoc.instance.world.Setting;
import dev.apoc.lib.service.CompanionQuery;
import dev.apoc.lib.service.MedicalApi;
import dev.apoc.lib.service.SquadView;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.Clearable;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiRecord;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

/**
 * The instances of the running server, each going through its {@link Phase phases}:
 *
 * <ol>
 *   <li>{@link #open}: it takes ground that is free, and that ground is struck out of the save first, whatever was there;
 *   then its chunks are asked for, and {@link PlotGenerator} makes them with the building in them.</li>
 *   <li>Open: its chunks are held in memory, but nothing in them moves while nobody is near. With nobody alive in it for
 *   {@link InstanceKind#emptyMinutes}, or once {@link #close} is called, it is over.</li>
 *   <li>Closing: whoever is in it is sent out ({@link Visits}), and to other mods it is no building any more ({@link Buildings}),
 *   by which a companion waiting there to be rescued counts as not saved; every block with a block entity or on the level's list of
 *   points of interest is taken away as if broken, so that whoever keeps a list of such blocks strikes it off, and
 *   everything that is not a player goes.</li>
 *   <li>Striking: its chunks are let go of, and once they are out of memory taken out of the save with those round them,
 *   which vanilla saves half made. Then its ground is free again.</li>
 * </ol>
 *
 * It is all kept with the world ({@link InstanceState}): after a restart those who were in one are in it still, and one
 * that was going goes on going. On the server's thread, but for reading the buildings.
 */
@EventBusSubscriber(modid = ApocInstance.MODID)
public final class Instances {
    private static final Logger LOG = LogUtils.getLogger();
    /** Holds a chunk made and lit, but not running. Not saved: put back as the server starts. */
    private static final TicketType<ChunkPos> TICKET = TicketType.create(ApocInstance.MODID, Comparator.comparingLong(ChunkPos::toLong));
    /** What taking blocks off the lists may take of a tick, in nanoseconds. */
    private static final long CLOSING_NANOS = 5_000_000;
    /** How long it waits at most for the companions lying in it to be fetched, in ticks. */
    private static final int LAID_OUT = 60;
    /** How many chunks are struck out in a tick. */
    private static final int STRUCK_A_TICK = 512;
    /** How far beyond the chunks someone sees vanilla makes others by halves. */
    private static final int HALF_MADE = 12;

    /** How long the half-made chunks round a building are waited for till they are out of memory, in nanoseconds. */
    private static final long ROUND_NANOS = 10_000_000_000L;

    private static @Nullable Instances running;

    private final MinecraftServer server;
    private final InstanceState state;
    /** The buildings read so far, or being read, by all that makes one what it is. */
    private final Map<Drawn, CompletableFuture<Blueprint>> blueprints = new HashMap<>();

    private record Drawn(ResourceKey<StructureTemplatePool> building, Setting setting, List<String> deployPoints, List<String> extracts) {
        static Drawn of(InstanceKind kind) {
            return new Drawn(kind.building(), kind.setting(), kind.deployPoints().stream().map(InstanceKind.DeployPoint::at).toList(), kind.extracts());
        }
    }

    private Instances(MinecraftServer server, InstanceState state) {
        this.server = server;
        this.state = state;
    }

    /** The running server's. */
    public static Instances of(MinecraftServer server) {
        if (running == null || running.server != server) throw new IllegalStateException("the server has not started, or has stopped");
        return running;
    }

    /** Whether {@code server} is up, and so has them. */
    static boolean running(MinecraftServer server) {
        return running != null && running.server == server;
    }

    // ---- What there is.

    public Collection<Instance> all() {
        return state.all();
    }

    public Optional<Instance> get(int id) {
        return state.all().stream().filter(i -> i.id() == id).findFirst();
    }

    /** The one whose ground {@code pos} of {@code level} is on. */
    public Optional<Instance> at(ServerLevel level, BlockPos pos) {
        return state.all().stream().filter(i -> i.holds(level, pos)).findFirst();
    }

    /** The open one that {@code player} went into and is in, wherever the server is in its life. */
    public static Optional<Instance> around(ServerPlayer player) {
        return Setting.of(player.level()).isEmpty() || !running(player.server) ? Optional.empty()
                : of(player.server).at(player.serverLevel(), player.blockPosition()).filter(i -> i.id() == player.getData(Visits.IN) && i.phase() == Phase.OPEN);
    }

    /** The one of {@code kind} that is {@code player}'s squad's; of several the last. */
    public Optional<Instance> of(ServerPlayer player, ResourceLocation kind) {
        return state.all().stream().filter(i -> i.kindId().equals(kind) && !i.over() && i.admits(player)).max(Comparator.comparingInt(Instance::id));
    }

    /** Tells whoever {@code instance} is for, wherever they are, and whoever is in it. */
    void tell(Instance instance, Component what) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (instance.admits(player) || instance.holds(player.serverLevel(), player.blockPosition())) player.sendSystemMessage(what);
        }
    }

    /** Who is alive in {@code instance}; those who only watch do not count. */
    public List<ServerPlayer> inside(Instance instance) {
        return there(instance).stream().filter(p -> !p.isSpectator()).toList();
    }

    private List<ServerPlayer> there(Instance instance) {
        ServerLevel level = instance.setting().level(server);
        if (level == null) return List.of();
        return level.players().stream().filter(p -> p.isAlive() && instance.holds(level, p.blockPosition())).toList();
    }

    // ---- Opening and closing.

    /** How {@link #open} went: the instance, or why there is none. */
    public record Opened(@Nullable Instance instance, Component why) {
        private static Opened no(String why, Object... args) {
            return new Opened(null, Component.translatable("apoc_instance.open." + why, args));
        }
    }

    /**
     * Begins to put one up: it is {@link Phase#OPEN} some ticks later. The building is read first if it has not been, which
     * holds the server up some tenths of a second for a big one; all of them are read in the background as the server starts.
     *
     * @param opener for whose squad it is; null for nobody's, which only a command goes into
     */
    public Opened open(ResourceLocation id, @Nullable ServerPlayer opener) {
        InstanceKind kind = InstanceKinds.of(id).orElse(null);
        if (kind == null) return Opened.no("unknown", id.toString());
        for (InstanceKind.Need need : kind.requires()) if (opener != null && !need.condition().test(opener)) return new Opened(null, need.otherwise());
        if (state.all().stream().filter(i -> !i.over()).count() >= InstanceConfig.mostOpen()) return Opened.no("full", InstanceConfig.mostOpen());
        ServerLevel level = kind.setting().level(server);
        if (level == null) return Opened.no("no_dimension", kind.setting().dimension().location().toString());
        CompletableFuture<Blueprint> reading = blueprint(kind);
        Blueprint blueprint;
        try {
            blueprint = reading.join();
        } catch (CompletionException e) {
            return Opened.no("unfit", id.toString(), String.valueOf(e.getCause().getMessage()));
        }
        int wide = blueprint.chunksWide(), deep = blueprint.chunksDeep();
        SavedChunks saved = new SavedChunks(level);
        // Nor where somebody hangs about in the emptiness: the ground cannot be struck out under them.
        Plot plot = Plot.free(wide, deep, wanted -> state.all().stream().anyMatch(i -> i.setting() == kind.setting() && i.plot().overlaps(wanted))
                || Instance.chunks(wanted.corner(wide, deep), wide, deep, 0).anyMatch(saved::held));
        Instance instance = new Instance(state.next(), id, kind.setting(), plot, wide, deep, Phase.BUILDING, 0, opener == null ? null : opener.getUUID());
        instance.blueprint = reading;
        // Asked once now, it knows them from here on.
        if (opener != null) SquadView.get().onlineSquad(opener).forEach(instance::admits);
        state.add(instance);
        go(instance, Phase.BUILDING);
        return new Opened(instance, Component.translatable("apoc_instance.open.begun", instance.id(), kind.name()));
    }

    /** Ends {@code instance}: with it goes all that is in it. False if it was over already. */
    public boolean close(Instance instance) {
        if (instance.over()) return false;
        go(instance, Phase.CLOSING);
        return true;
    }

    /** Runs {@code then} once {@code instance} stands; now, if it does. Not if it is over before that. */
    public void whenOpen(Instance instance, Runnable then) {
        if (instance.phase == Phase.OPEN) then.run();
        else if (instance.phase == Phase.BUILDING) instance.whenOpen.add(then);
    }

    /** {@code kind}'s building, read in the background if it has not been. */
    public CompletableFuture<Blueprint> blueprint(InstanceKind kind) {
        return blueprints.computeIfAbsent(Drawn.of(kind), drawn -> {
            ServerLevel level = kind.setting().level(server);
            if (level == null) return CompletableFuture.failedFuture(new IllegalStateException("no dimension " + kind.setting().dimension().location()));
            return CompletableFuture.supplyAsync(() -> {
                long began = System.nanoTime();
                Blueprint made = Blueprint.of(Drawing.of(level, kind));
                LOG.info("Read {}: {} by {} by {} blocks, {} of them not air, {} chunks, in {} ms", kind.building().location(), made.wide(), made.high(), made.deep(),
                        made.blocks(), made.chunksWide() * made.chunksDeep(), (System.nanoTime() - began) / 1_000_000);
                return made;
            }, Util.backgroundExecutor());
        });
    }

    private void readAll() {
        blueprints.clear();
        for (ResourceLocation id : InstanceKinds.ids()) InstanceKinds.of(id).ifPresent(kind -> blueprint(kind).whenComplete((made, failed) -> {
            if (failed != null) LOG.error("The building of the instance {} cannot be put up", id, failed);
        }));
    }

    // ---- Going through the phases.

    /** {@code instance} goes on to {@code phase}, and the save knows it. */
    private void go(Instance instance, Phase phase) {
        instance.phase = phase;
        ServerLevel level = instance.setting().level(server);
        instance.work = level == null ? () -> true : switch (phase) {
            case BUILDING -> new Building(level, instance);
            case OPEN -> new Open(level, instance);
            case CLOSING -> new Closing(level, instance);
            case STRIKING -> new Striking(level, instance);
        };
        state.saveNow(server);
    }

    private void tick() {
        for (Instance instance : List.copyOf(state.all())) {
            if (!instance.work.done()) continue;
            switch (instance.phase) {
                case BUILDING -> {
                    go(instance, Phase.OPEN);
                    LOG.info("Instance {} stands after {} ms, on plot {} of {}", instance, (System.nanoTime() - instance.began) / 1_000_000, instance.plot(), instance.setting().getSerializedName());
                    instance.whenOpen.forEach(Runnable::run);
                    instance.whenOpen.clear();
                }
                case OPEN -> go(instance, Phase.CLOSING);
                case CLOSING -> go(instance, Phase.STRIKING);
                case STRIKING -> {
                    ServerLevel level = instance.setting().level(server);
                    if (level != null) Telling.forget(level, instance);
                    state.remove(instance);
                    state.saveNow(server);
                    LOG.info("Instance {} is gone, and plot {} of {} free", instance, instance.plot(), instance.setting().getSerializedName());
                }
            }
        }
    }

    /** Has the chunks of {@code instance} made, with its building in them, and holds them. Twice does no harm. */
    private static void hold(ServerLevel level, Instance instance) {
        generator(level).stand(new PlotGenerator.Standing(level, instance.plot(), instance.corner(), instance.blueprint));
        instance.chunks().forEach(pos -> level.getChunkSource().addRegionTicket(TICKET, pos, 0, pos));
    }

    private static PlotGenerator generator(ServerLevel level) {
        return (PlotGenerator) level.getChunkSource().getGenerator();
    }

    /** Strikes chunks out of the save, some in each tick, as soon as each is out of memory. */
    private static final class Strike {
        private final SavedChunks saved;
        private final Set<ChunkPos> left;
        private final List<CompletableFuture<Void>> writing = new ArrayList<>();

        Strike(ServerLevel level, List<ChunkPos> chunks) {
            saved = new SavedChunks(level);
            left = new LinkedHashSet<>(chunks);
        }

        /** @param wait whether to wait for one that is still held, or leave it as it is */
        boolean done(boolean wait) {
            int most = STRUCK_A_TICK;
            for (Iterator<ChunkPos> i = left.iterator(); i.hasNext() && most > 0; ) {
                ChunkPos pos = i.next();
                boolean held = saved.held(pos);
                if (held && wait) continue;
                i.remove();
                if (held) continue;
                writing.add(saved.strike(pos));
                most--;
            }
            return left.isEmpty() && writing.stream().allMatch(CompletableFuture::isDone);
        }
    }

    private static final class Building implements Instance.Work {
        private final ServerLevel level;
        private final Instance instance;
        /** An empty chunk someone flew past would be there for good, and the building would have a hole. */
        private final Strike before;
        private boolean asked;

        Building(ServerLevel level, Instance instance) {
            this.level = level;
            this.instance = instance;
            before = new Strike(level, instance.chunks().toList());
        }

        @Override
        public boolean done() {
            if (!asked) {
                if (!before.done(true)) return false;
                hold(level, instance);
                asked = true;
            }
            return instance.chunks().allMatch(pos -> level.getChunkSource().getChunkNow(pos.x, pos.z) != null);
        }
    }

    private final class Open implements Instance.Work {
        private final ServerLevel level;
        private final Instance instance;
        /**
         * Whether who is in there is known. In the tick it opens in, and for some after a restart, it is not: neither those
         * who are read in nor those who are added can be found.
         */
        private boolean peopled;

        Open(ServerLevel level, Instance instance) {
            this.level = level;
            this.instance = instance;
            hold(level, instance);
        }

        @Override
        public boolean done() {
            InstanceKind kind = instance.kind().orElse(null);
            // What a data pack has taken away or changed since cannot be gone on with.
            if (kind == null || instance.blueprint.isCompletedExceptionally() || instance.blueprint().filter(b -> !instance.fits(b)).isPresent()) return true;
            if (!inside(instance).isEmpty()) instance.empty = 0;
            else if (++instance.empty >= kind.emptyMinutes() * 60 * server.tickRateManager().tickrate()) return true;
            state.setDirty();
            if (!peopled) peopled = instance.blueprint().isPresent() && instance.chunks().allMatch(pos -> level.areEntitiesLoaded(pos.toLong()));
            if (peopled) Telling.tick(level, instance);
            if (instance.stage() != null && instance.stage().tick(level, instance)) return true;
            return false;
        }
    }

    private final class Closing implements Instance.Work {
        private final ServerLevel level;
        private final Instance instance;
        private final List<ChunkPos> left;
        private int waited;

        Closing(ServerLevel level, Instance instance) {
            this.level = level;
            this.instance = instance;
            left = new ArrayList<>(instance.chunks().toList());
            hold(level, instance);
        }

        @Override
        public boolean done() {
            there(instance).forEach(player -> {
                Visits.sendOut(player);
                player.displayClientMessage(Component.translatable("apoc_instance.over.out"), true);
            });
            // A companion lying there waiting to be rescued is not any more, now the place is none: who has her sees to that.
            if (waited++ < LAID_OUT && companions(level, instance).anyMatch(e -> e instanceof LivingEntity her && MedicalApi.get().isHeld(her))) return false;
            long until = System.nanoTime() + CLOSING_NANOS;
            for (Iterator<ChunkPos> i = left.iterator(); i.hasNext() && System.nanoTime() < until; ) {
                ChunkPos pos = i.next();
                LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x, pos.z);
                if (chunk == null || !level.areEntitiesLoaded(pos.toLong())) continue;
                unlist(level, chunk);
                i.remove();
            }
            if (!left.isEmpty()) return false;
            clear(level, instance);
            instance.chunks().forEach(pos -> level.getChunkSource().removeRegionTicket(TICKET, pos, 0, pos));
            return true;
        }
    }

    private final class Striking implements Instance.Work {
        private final ServerLevel level;
        private final Instance instance;
        private final Strike building, round;
        private boolean out;
        private long outSince;

        Striking(ServerLevel level, Instance instance) {
            this.level = level;
            this.instance = instance;
            List<ChunkPos> chunks = instance.chunks().toList();
            building = new Strike(level, chunks);
            Set<ChunkPos> own = Set.copyOf(chunks);
            int seen = Math.min(32, server.getPlayerList().getViewDistance());
            round = new Strike(level, instance.around(seen + HALF_MADE).filter(pos -> !own.contains(pos)).toList());
        }

        @Override
        public boolean done() {
            there(instance).forEach(Visits::sendOut);
            if (!out) {
                // Not worth writing any more.
                instance.chunks().forEach(pos -> {
                    LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x, pos.z);
                    if (chunk != null) chunk.setUnsaved(false);
                });
                if (!building.done(true)) return false;
                generator(level).clear(instance.plot());
                out = true;
                outSince = System.nanoTime();
            }
            // One that stays held is in sight of somebody in the next instance, which takes it away in turn.
            if (System.nanoTime() - outSince < ROUND_NANOS) return round.done(true);
            return round.done(false);
        }
    }

    /**
     * Takes away the blocks of {@code chunk} that somebody keeps a list of: those with a block entity, and points of
     * interest. Nothing drops, and the blocks beside them do not notice.
     */
    private static void unlist(ServerLevel level, LevelChunk chunk) {
        Set<BlockPos> listed = new LinkedHashSet<>(chunk.getBlockEntitiesPos());
        level.getPoiManager().getInChunk(type -> true, chunk.getPos(), PoiManager.Occupancy.ANY).map(PoiRecord::getPos).forEach(listed::add);
        for (BlockPos pos : listed) {
            Clearable.tryClear(chunk.getBlockEntity(pos));
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
        }
    }

    /** The companions somebody has taken on that are on {@code instance}'s ground. */
    private static Stream<Entity> companions(ServerLevel level, Instance instance) {
        return StreamSupport.stream(level.getAllEntities().spliterator(), false).filter(e -> CompanionQuery.get().ownerOf(e) != null && instance.holds(level, e.blockPosition()));
    }

    /** Everything on {@code instance}'s ground that is not a player goes; a companion somebody has taken on is sent out. */
    private static void clear(ServerLevel level, Instance instance) {
        List<Entity> there = new ArrayList<>();
        level.getAllEntities().forEach(e -> {
            if (!(e instanceof ServerPlayer) && instance.holds(level, e.blockPosition())) there.add(e);
        });
        for (Entity e : there) {
            if (CompanionQuery.get().ownerOf(e) == null || !Visits.sendOut(e)) e.discard();
        }
    }

    // ---- With the server.

    /** After whoever else makes levels as the server starts (the GameTests do). */
    @SubscribeEvent(priority = EventPriority.LOW)
    static void onStarted(ServerStartedEvent event) {
        running = new Instances(event.getServer(), InstanceState.get(event.getServer()));
        running.begin();
    }

    private void begin() {
        readAll();
        List.copyOf(state.all()).forEach(this::resume);
    }

    /** For the GameTests: as if the server had stopped at this moment and started again. */
    public static void restart(MinecraftServer server) {
        Instances was = of(server);
        for (Instance instance : was.state.all()) {
            ServerLevel level = instance.setting().level(server);
            if (level == null) continue;
            generator(level).clear(instance.plot());
            instance.chunks().forEach(pos -> level.getChunkSource().removeRegionTicket(TICKET, pos, 0, pos));
        }
        for (Setting setting : Setting.values()) if (setting.level(server) instanceof ServerLevel level) Telling.reload(level);
        running = new Instances(server, was.state.reloaded(server));
        running.begin();
    }

    /** Takes {@code instance} up where the server left it: its chunks as they were saved, those that were not made anew. */
    private void resume(Instance instance) {
        LOG.info("Instance {} was left {}", instance, instance.phase.getSerializedName());
        instance.blueprint = instance.kind().map(this::blueprint).orElseGet(() -> CompletableFuture.failedFuture(new IllegalStateException("no such kind")));
        go(instance, instance.phase);
    }

    @SubscribeEvent
    static void onStopped(ServerStoppedEvent event) {
        running = null;
    }

    /** After {@code /reload}: the templates may be others. What stands goes on standing as it was read. */
    @SubscribeEvent
    static void onReloaded(OnDatapackSyncEvent event) {
        if (event.getPlayer() == null && running != null) running.readAll();
    }

    @SubscribeEvent
    static void onTick(ServerTickEvent.Post event) {
        if (running != null) running.tick();
    }
}

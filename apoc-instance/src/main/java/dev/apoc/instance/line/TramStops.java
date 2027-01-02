package dev.apoc.instance.line;

import com.mojang.serialization.MapCodec;
import dev.apoc.instance.ApocInstance;
import dev.apoc.instance.Instance;
import dev.apoc.lib.event.RepelEvent;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.lib.service.Trams;
import dev.apoc.lib.service.Trams.Onward;
import dev.apoc.lib.service.Trams.Side;
import dev.apoc.lib.service.Trams.Track;
import dev.apoc.lib.service.Trams.Tram;
import dev.apoc.lib.service.Trams.Trip;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.MobSpawnEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * The stops of the last tram in the world. Under the track in the middle of each lies a {@link Block block} that knows the
 * hour: shortly before midnight nothing comes up round about any more, and the infected that are there turn away; its lamps
 * ({@link #LAMPS}) go on one after the other and its loudspeaker says something nobody can make out; at midnight the tram
 * comes, stands for a minute, rings twice and takes whoever is in it into the dream ({@link Stage}).
 */
@EventBusSubscriber(modid = ApocInstance.MODID)
public final class TramStops {
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, ApocInstance.MODID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ApocInstance.MODID);
    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, ApocInstance.MODID);
    public static final Supplier<Block> BLOCK = BLOCKS.register("tram_stop", () -> new Stop(BlockBehaviour.Properties.of().mapColor(MapColor.STONE).strength(-1, 3_600_000).sound(SoundType.GRAVEL).noLootTable()));
    public static final Supplier<BlockEntityType<Clock>> CLOCK = BLOCK_ENTITIES.register("tram_stop", () -> BlockEntityType.Builder.of(Clock::new, BLOCK.get()).build(null));
    /** What its loudspeaker says before the tram comes, and before it leaves; and, at a station of the dream, the power as it comes back. */
    public static final Supplier<SoundEvent> COMING = sound("coming"), LEAVING = sound("leaving"), POWER = sound("power");
    /** What of it is lit at midnight: any block that can be. */
    public static final TagKey<Block> LAMPS = TagKey.create(Registries.BLOCK, ApocInstance.id("tram_stop_lamps"));

    /** When it begins, in the day's ticks: a quarter past eleven. And from then on: when its lamps go on, when it says so, when the tram is sent for. */
    private static final int BEGINS = 17250, LIT = 250, SAYS = 330, COMES = 640;
    /** How long the tram stands, and how long before it leaves that is said. */
    private static final int STANDS = 1200, LEAVES = 330;
    /** After it is gone: when the lamps begin to go out. Between two of them. */
    private static final int LINGERS = 160, APART = 9;
    /** How far about it nothing comes up, and the infected turn away; how far off its lamps may be; how near somebody has to be for it to begin. In blocks. */
    private static final int QUIET = 64, AWAY = 48, FAR = 40, NEAR = 128;
    private static final TicketType<ChunkPos> TICKET = TicketType.create("apoc_instance_tram_stop", Comparator.comparingLong(ChunkPos::toLong), 400);

    /** The stops where it is quiet now. */
    private static final Set<GlobalPos> HUSHED = new HashSet<>();

    private TramStops() {}

    private static Supplier<SoundEvent> sound(String name) {
        return SOUNDS.register("line." + name, () -> SoundEvent.createVariableRangeEvent(ApocInstance.id("line." + name)));
    }

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        SOUNDS.register(modBus);
    }

    private static List<ChunkPos> chunks(Track track) {
        BlockPos from = track.stop().relative(track.way(), -track.before()), to = track.stop().relative(track.way(), track.after());
        return ChunkPos.rangeClosed(new ChunkPos(from), new ChunkPos(to)).toList();
    }

    /** Has the chunks along {@code track} loaded, for a while. */
    static void load(ServerLevel level, Track track) {
        chunks(track).forEach(pos -> level.getChunkSource().addRegionTicket(TICKET, pos, 2, pos));
    }

    static boolean loaded(ServerLevel level, Track track) {
        boolean all = chunks(track).stream().allMatch(pos -> level.getChunkSource().getChunkNow(pos.x, pos.z) != null);
        if (!all) load(level, track);
        return all;
    }

    @SubscribeEvent
    static void onSpawn(MobSpawnEvent.PositionCheck event) {
        if (HUSHED.isEmpty() || event.getEntity().getType().getCategory() != MobCategory.MONSTER) return;
        for (GlobalPos stop : HUSHED) {
            if (stop.dimension() != event.getLevel().getLevel().dimension() || stop.pos().distToCenterSqr(event.getX(), event.getY(), event.getZ()) > QUIET * QUIET) continue;
            event.setResult(MobSpawnEvent.PositionCheck.Result.FAIL);
            return;
        }
    }

    @SubscribeEvent
    static void onStopped(ServerStoppedEvent event) {
        HUSHED.clear();
    }

    /** The stop nearest to {@code at} in the loaded chunks within {@code within} blocks. */
    public static Optional<Clock> nearest(ServerLevel level, BlockPos at, int within) {
        List<Clock> all = new ArrayList<>();
        ChunkPos.rangeClosed(new ChunkPos(at), within / 16 + 1).forEach(pos -> {
            if (level.getChunkSource().getChunkNow(pos.x, pos.z) instanceof net.minecraft.world.level.chunk.LevelChunk chunk) {
                for (BlockEntity be : chunk.getBlockEntities().values()) if (be instanceof Clock clock) all.add(clock);
            }
        });
        return all.stream().min(Comparator.comparingDouble(clock -> clock.getBlockPos().distSqr(at)));
    }

    /** The block: looks like the gravel it lies in, and nothing breaks it. */
    static final class Stop extends BaseEntityBlock {
        private static final MapCodec<Stop> CODEC = simpleCodec(Stop::new);
        /** The way the tram goes. */
        static final DirectionProperty WAY = BlockStateProperties.HORIZONTAL_FACING;
        /** Which side of that the platform is on. */
        static final EnumProperty<DoorHingeSide> PLATFORM = EnumProperty.create("platform", DoorHingeSide.class);

        Stop(Properties properties) {
            super(properties);
            registerDefaultState(defaultBlockState().setValue(WAY, Direction.EAST).setValue(PLATFORM, DoorHingeSide.RIGHT));
        }

        @Override
        protected MapCodec<Stop> codec() {
            return CODEC;
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(WAY, PLATFORM);
        }

        @Override
        protected BlockState rotate(BlockState state, net.minecraft.world.level.block.Rotation rotation) {
            return state.setValue(WAY, rotation.rotate(state.getValue(WAY)));
        }

        @Override
        protected BlockState mirror(BlockState state, net.minecraft.world.level.block.Mirror mirror) {
            if (mirror == net.minecraft.world.level.block.Mirror.NONE) return state;
            return state.setValue(WAY, mirror.mirror(state.getValue(WAY))).setValue(PLATFORM, state.getValue(PLATFORM) == DoorHingeSide.LEFT ? DoorHingeSide.RIGHT : DoorHingeSide.LEFT);
        }

        @Override
        protected RenderShape getRenderShape(BlockState state) {
            return RenderShape.MODEL;
        }

        @Override
        public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return new Clock(pos, state);
        }

        @Override
        public @Nullable <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
            return level.isClientSide() ? null : createTickerHelper(type, CLOCK.get(), (l, pos, s, clock) -> clock.tick((ServerLevel) l));
        }
    }

    /** What knows the hour. */
    public static final class Clock extends BlockEntity {
        /** How much track there is before and after the stop. */
        private int before = 40, after = 40;
        /** How far under the track it lies: deeper where that lies over water. */
        private int up = 1;
        /** How many ticks into it, or -1; the last night it began in; once the tram is gone, how long since. */
        private int into = -1, gone = -1;
        private long night = -1;
        private boolean lit;
        /** Its lamps, in the order they go on in, once they have been looked for; each night anew. One may be several blocks large. */
        private @Nullable List<List<BlockPos>> lamps;
        private final Voice voice = new Voice();
        private @Nullable Tram tram;
        private @Nullable Instance first;

        public Clock(BlockPos pos, BlockState state) {
            super(CLOCK.get(), pos, state);
        }

        public Track track() {
            return new Track(getBlockPos().above(up), getBlockState().getValue(Stop.WAY), getBlockState().getValue(Stop.PLATFORM) == DoorHingeSide.LEFT ? Side.LEFT : Side.RIGHT, before, after);
        }

        public void track(int before, int after) {
            this.before = before;
            this.after = after;
            setChanged();
        }

        /** How far under the track one lies that is kept as {@code tag}. */
        static int under(@Nullable CompoundTag tag) {
            return tag != null && tag.contains("up") ? tag.getInt("up") : 1;
        }

        /** Has it begin now, whatever the hour; false if it has already. */
        public boolean begin() {
            if (into >= 0) return false;
            into = 0;
            return true;
        }

        public Optional<Tram> tram() {
            return Optional.ofNullable(tram);
        }

        private void tick(ServerLevel level) {
            if (into < 0) {
                long time = level.getDayTime();
                int hour = (int) Math.floorMod(time, 24000L);
                if (lit) lamps(level, 0, false);
                if (hour < BEGINS || hour >= BEGINS + COMES || night == time / 24000 || level.getGameTime() % 20 != 0 || !level.hasNearbyAlivePlayer(getBlockPos().getX(), getBlockPos().getY(), getBlockPos().getZ(), NEAR)) return;
                night = time / 24000;
                // Whoever comes late finds it as far on as it would be.
                into = hour - BEGINS;
                setChanged();
            }
            into++;
            GlobalPos here = GlobalPos.of(level.dimension(), getBlockPos());
            HUSHED.add(here);
            if (into % 20 == 0 && gone < 0) RepelEvent.post(level, getBlockPos().above().getCenter(), AWAY, 40);
            if (into >= LIT && gone < 0 && (into - LIT) % APART == 0) lamps(level, (into - LIT) / APART + 1, true);
            if (into == SAYS) voice.says(level, getBlockPos(), Voice.Line.COMING);
            if (into == COMES) tram = Trams.get().send(level, track(), new Out(level)).orElse(null);
            if (into > COMES && tram == null && gone < 0) gone = 0;
            if (gone < 0) return;
            gone++;
            if (gone < LINGERS) return;
            if (lit) {
                lamps(level, (gone - LINGERS) / APART + 1, false);
                return;
            }
            into = gone = -1;
            first = null;
            HUSHED.remove(here);
        }

        /** So many of its lamps, from the near end of the track on, are on, or off; all of them, and it is done. 0 for all at once. */
        private void lamps(ServerLevel level, int many, boolean on) {
            if (lamps == null) lamps = lamps(level);
            int until = many == 0 ? lamps.size() : Math.min(many, lamps.size());
            for (List<BlockPos> lamp : lamps.subList(0, until)) for (BlockPos pos : lamp) {
                BlockState state = level.getBlockState(pos);
                if (isLamp(state) && state.getValue(BlockStateProperties.LIT) != on) level.setBlock(pos, state.setValue(BlockStateProperties.LIT, on), Block.UPDATE_ALL);
            }
            // Some of them on is enough to have them put out, should it be cut short.
            if (on) lit = true;
            else if (until == lamps.size()) {
                lit = false;
                lamps = null;
            }
        }

        private static boolean isLamp(BlockState state) {
            return state.is(LAMPS) && state.hasProperty(BlockStateProperties.LIT);
        }

        private List<List<BlockPos>> lamps(ServerLevel level) {
            List<List<BlockPos>> found = new ArrayList<>();
            BlockPos at = getBlockPos();
            for (BlockPos pos : BlockPos.betweenClosed(at.offset(-FAR, 0, -FAR), at.offset(FAR, 12, FAR))) {
                BlockState state = level.isLoaded(pos) ? level.getBlockState(pos) : null;
                if (state == null || !isLamp(state)) continue;
                // A thing of several blocks is one lamp.
                List<BlockPos> whole = state.getProperties().stream().noneMatch(p -> p.getName().equals("part")) ? null
                        : found.stream().filter(lamp -> level.getBlockState(lamp.getFirst()).is(state.getBlock()) && lamp.stream().anyMatch(p -> p.distManhattan(pos) <= 3)).findFirst().orElse(null);
                if (whole != null) whole.add(pos.immutable());
                else found.add(new ArrayList<>(List.of(pos.immutable())));
            }
            Direction way = getBlockState().getValue(Stop.WAY);
            found.sort(Comparator.comparingInt(lamp -> lamp.getFirst().getX() * way.getStepX() + lamp.getFirst().getZ() * way.getStepZ()));
            return found;
        }

        @Override
        public void setRemoved() {
            super.setRemoved();
            if (level instanceof ServerLevel here) HUSHED.remove(GlobalPos.of(here.dimension(), getBlockPos()));
        }

        @Override
        protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            tag.putInt("before", before);
            tag.putInt("after", after);
            tag.putInt("up", up);
            tag.putLong("night", night);
            tag.putBoolean("lit", lit);
        }

        @Override
        protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            if (tag.contains("before")) before = tag.getInt("before");
            if (tag.contains("after")) after = tag.getInt("after");
            up = under(tag);
            night = tag.contains("night") ? tag.getLong("night") : -1;
            lit = tag.getBoolean("lit");
        }

        /** The last tram of the night. */
        private final class Out implements Trip {
            private final ServerLevel level;
            /** For how long it had stood when it was said that it leaves, or -1. */
            private int said = -1;

            Out(ServerLevel level) {
                this.level = level;
            }

            @Override
            public Component board() {
                return Component.translatable("apoc_instance.line.board.last");
            }

            @Override
            public boolean goes(Tram tram) {
                if (said < 0 && tram.stood() >= (STANDS - LEAVES) / Stage.hurry && voice.says(level, getBlockPos(), Voice.Line.LEAVING)) said = tram.stood();
                if (said < 0 || tram.stood() < said + LEAVES / Stage.hurry) return false;
                if (!tram.riders().isEmpty()) first = Stage.first(level, track(), RegionQuery.get().at(level, getBlockPos()).tier());
                return true;
            }

            @Override
            public Optional<Onward> onward(Tram tram) {
                // Somebody jumped in as the doors shut.
                if (first == null) first = Stage.first(level, track(), RegionQuery.get().at(level, getBlockPos()).tier());
                return Stage.onward(first);
            }

            @Override
            public void over(Tram gone) {
                tram = null;
                Clock.this.gone = 0;
            }
        }
    }
}

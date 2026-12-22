package dev.apoc.facility.jam;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.military.BulkheadDoorBlock;
import dev.apoc.facility.security.OpenGates;
import dev.apoc.facility.security.SecurityGate;
import dev.apoc.lib.service.DoorJams;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.ChunkWatchEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Jammed doors ({@link DoorJams}): vanilla's doors, trapdoors and fence gates and any made as those are, the locked rooms'
 * doors and shutters, and the bulkheads. What a jammed one refuses is its own change from open to shut or back
 * ({@code LevelMixin}), whoever asks for it; those who would make a noise over it, or take a key's use for it, ask first
 * ({@link SecurityGate}, {@code DoorBlockMixin}). A player who tries it is told what jams it; a mob that would open it
 * finds another way round, unless it is one that breaks doors ({@link #BREAKS_DOORS}).
 */
@EventBusSubscriber(modid = ApocFacility.MODID)
public final class Jams implements DoorJams {
    public static final Jams INSTANCE = new Jams();
    /** What jams a door by {@code /apoc_facility door ... jam}. */
    public static final ResourceLocation COMMAND = ApocFacility.id("command");
    /** Those who break a door in their way: a jammed one does not turn them away. */
    public static final TagKey<EntityType<?>> BREAKS_DOORS = TagKey.create(Registries.ENTITY_TYPE, ApocFacility.id("breaks_doors"));
    /** How often it is looked whether one's time is up, or its door gone, in ticks. */
    private static final int EVERY = 10;
    /** No door reaches further than this from the block it goes by. */
    private static final int WIDEST = 4;

    private Jams() {}

    @Override
    public Optional<BlockPos> door(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (!state.hasProperty(BlockStateProperties.OPEN)) return Optional.empty();
        Block block = state.getBlock();
        if (block instanceof DoorBlock) {
            BlockPos lower = state.getValue(DoorBlock.HALF) == DoubleBlockHalf.UPPER ? pos.below() : pos;
            return level.getBlockState(lower).is(block) ? Optional.of(lower.immutable()) : Optional.empty();
        }
        if (block instanceof TrapDoorBlock || block instanceof FenceGateBlock) return Optional.of(pos.immutable());
        if (block instanceof BulkheadDoorBlock bulkhead) {
            return bulkhead.isWhole(level, pos, state) ? Optional.of(bulkhead.origin(pos, state).immutable()) : Optional.empty();
        }
        return SecurityGate.housing(level, pos);
    }

    /** Every block of the door that goes by {@code door}; none if it is gone. Either side. */
    public static List<BlockPos> cells(Level level, BlockPos door) {
        BlockState state = level.getBlockState(door);
        if (INSTANCE.door(level, door).filter(door::equals).isEmpty()) return List.of();
        if (state.getBlock() instanceof DoorBlock) return level.getBlockState(door.above()).is(state.getBlock()) ? List.of(door, door.above()) : List.of(door);
        if (state.getBlock() instanceof BulkheadDoorBlock bulkhead) return bulkhead.cells(door, state);
        return SecurityGate.housing(level, door).isPresent() ? SecurityGate.shutter(level, door) : List.of(door);
    }

    @Override
    public Optional<ResourceLocation> by(Level level, BlockPos pos) {
        if (!(level instanceof ServerLevel server)) return JamPayloads.any() ? door(level, pos).flatMap(JamPayloads::by) : Optional.empty();
        JamData data = JamData.get(server);
        return data.isEmpty() ? Optional.empty() : door(level, pos).flatMap(data::by);
    }

    @Override
    public boolean jam(ServerLevel level, BlockPos pos, ResourceLocation cause, int ticks) {
        Optional<BlockPos> door = door(level, pos);
        door.ifPresent(d -> {
            JamData.get(level).jam(d, cause, ticks == 0 ? 0 : level.getGameTime() + ticks);
            tell(level, new ChunkPos(d));
        });
        return door.isPresent();
    }

    @Override
    public boolean free(ServerLevel level, BlockPos pos, ResourceLocation cause) {
        JamData data = JamData.get(level);
        // Its chunk not loaded, its time is up: it lets go once that is, and the door does as redstone has it by then.
        if (!loaded(level, pos)) return data.expire(pos, cause);
        // The door may be gone, or this block part of another by now: what is held by this very block comes first.
        BlockPos door = data.holds(pos, cause) ? pos.immutable() : door(level, pos).orElse(pos);
        if (!data.free(door, cause)) return false;
        tell(level, new ChunkPos(door));
        if (data.by(door).isEmpty()) moves(level, door);
        return true;
    }

    /** Whether all of a door that goes by {@code door} is loaded, so that asking about it loads nothing. */
    private static boolean loaded(ServerLevel level, BlockPos door) {
        return level.hasChunksAt(door.offset(-WIDEST, 0, -WIDEST), door.offset(WIDEST, 0, WIDEST));
    }

    /** The door at {@code door} moves again: as redstone has it by now, or shut, for a gate that was to close meanwhile. */
    private static void moves(ServerLevel level, BlockPos door) {
        BlockState state = level.getBlockState(door);
        if (state.isAir()) return;
        level.neighborChanged(state, door, Blocks.AIR, door, false);
        OpenGates.get(level.getServer()).loaded(level, door);
    }

    /** Sends those who see {@code chunk} which doors in it are jammed now. */
    private static void tell(ServerLevel level, ChunkPos chunk) {
        JamPayloads.InChunk told = new JamPayloads.InChunk(chunk, JamData.get(level).in(chunk));
        for (ServerPlayer p : level.getChunkSource().chunkMap.getPlayers(chunk, false)) {
            if (p.connection.hasChannel(JamPayloads.InChunk.TYPE)) PacketDistributor.sendToPlayer(p, told);
        }
    }

    @SubscribeEvent
    static void onChunkSent(ChunkWatchEvent.Sent event) {
        Map<BlockPos, ResourceLocation> jammed = JamData.get(event.getLevel()).in(event.getPos());
        if (!jammed.isEmpty() && event.getPlayer().connection.hasChannel(JamPayloads.InChunk.TYPE)) {
            PacketDistributor.sendToPlayer(event.getPlayer(), new JamPayloads.InChunk(event.getPos(), jammed));
        }
    }

    @SubscribeEvent
    static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.getGameTime() % EVERY != 0) return;
        JamData data = JamData.get(level);
        if (data.isEmpty()) return;
        // What held a door that is gone holds nothing: the next door there is not jammed.
        for (BlockPos door : data.doors()) {
            if (!loaded(level, door) || INSTANCE.door(level, door).filter(door::equals).isPresent()) continue;
            data.forget(door);
            tell(level, new ChunkPos(door));
        }
        for (JamData.Held h : data.over(level.getGameTime())) if (loaded(level, h.door())) INSTANCE.free(level, h.door(), h.cause());
    }

    /** The door is not worked: what is in the hand still is (a charge stuck on it). Both sides. */
    @SubscribeEvent
    static void onUse(PlayerInteractEvent.RightClickBlock event) {
        Level level = event.getLevel();
        Optional<ResourceLocation> by = INSTANCE.by(level, event.getPos());
        if (by.isEmpty()) return;
        event.setUseBlock(TriState.FALSE);
        Player player = event.getEntity();
        // With something in hand and sneaking he means that, not the door.
        boolean tries = event.getHand() == InteractionHand.MAIN_HAND && !(player.isSecondaryUseActive() && !event.getItemStack().isEmpty());
        if (tries && level instanceof ServerLevel server && !player.isSpectator()) tried(server, event.getPos(), player, by.get());
    }

    /** {@code player} tried the door at {@code pos}: it rattles, and they are told what jams it. */
    public static void tried(ServerLevel level, BlockPos pos, Player player, ResourceLocation by) {
        player.displayClientMessage(Component.translatable("apoc_facility.door_jam", Component.translatable("door_jam." + by.toLanguageKey())), true);
        level.playSound(null, pos, SoundEvents.CHEST_LOCKED, SoundSource.BLOCKS, 0.8f, 0.8f);
    }

    /** Whether {@code state} put at {@code pos} would be a jammed door opening or shutting. */
    public static boolean refuses(ServerLevel level, BlockPos pos, BlockState state) {
        if (!state.hasProperty(BlockStateProperties.OPEN) || JamData.get(level).isEmpty()) return false;
        BlockState was = level.getBlockState(pos);
        return was.is(state.getBlock()) && was.getValue(BlockStateProperties.OPEN) != state.getValue(BlockStateProperties.OPEN)
                && INSTANCE.by(level, pos).isPresent();
    }
}

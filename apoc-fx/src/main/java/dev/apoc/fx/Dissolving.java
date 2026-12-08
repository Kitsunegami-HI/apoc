package dev.apoc.fx;

import dev.apoc.fx.net.FxPayloads;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Server side: makes things dissolve, their edges glowing and throwing sparks, and takes them away when it is over.
 * The server sends who sees what and when it starts; every client works out the picture on its own, frame by frame.
 * Only players whose client has apoc-fx are sent anything; the rest see the thing vanish when it is taken away.
 */
@EventBusSubscriber(modid = ApocFx.MODID)
public final class Dissolving {
    /** Red-orange embers. */
    public static final int EMBER = 0xFF5A28;
    /** The longest a dissolve may take, in ticks. */
    public static final int MAX_TICKS = 20 * 60;
    /**
     * On a non-player entity that is dissolving. If its chunk unloads before it is taken away, it is dropped when the
     * chunk loads again instead of coming back frozen.
     */
    public static final String TAG = "apoc_fx.dissolving";

    private record Due(long tick, Entity entity) {}

    private static final List<Due> DUE = new ArrayList<>();

    private Dissolving() {}

    /**
     * Dissolves an entity together with what it wears and holds, over {@code ticks}, then takes it away. A mob stops
     * where it is (no AI) and a dropped item can no longer be picked up. A player is not taken away: they are only
     * hidden until shortly after the end. An entity that dies meanwhile keeps dissolving on the clients, frozen as it
     * fell, until the end. False if the entity is already gone.
     *
     * @param color the colour of the glowing edge and the sparks, 0xRRGGBB
     */
    public static boolean entity(Entity entity, DissolveShape shape, int ticks, int color) {
        if (entity.isRemoved() || !(entity.level() instanceof ServerLevel level)) return false;
        int duration = Math.clamp(ticks, 1, MAX_TICKS);
        sendNear(level, entity.chunkPosition(), new FxPayloads.DissolveEntity(entity.getId(), shape, duration, color & 0xFFFFFF));
        if (entity instanceof Player) return true;
        if (entity instanceof Mob mob) {
            mob.setNoAi(true);
            mob.setDeltaMovement(Vec3.ZERO);
        }
        if (entity instanceof ItemEntity item) item.setNeverPickUp();
        entity.addTag(TAG);
        DUE.add(new Due(level.getServer().getTickCount() + duration, entity));
        return true;
    }

    /** Most blocks one payload carries; a larger call goes out in parts that share the group's extent. */
    public static final int BLOCKS_PER_PAYLOAD = 4096;

    /**
     * Dissolves these blocks as one target: a sphere or sweep crosses the whole group and the noise runs on from block
     * to block. The blocks leave the world at once (as {@code setBlock} to air: a chest's contents are not dropped);
     * what dissolves is a ghost left on the clients. Air is skipped. Returns how many blocks went.
     */
    public static int blocks(ServerLevel level, Collection<BlockPos> positions, DissolveShape shape, int ticks, int color) {
        return dissolve(level, new ArrayList<>(positions), null, shape, ticks, color);
    }

    /**
     * Turns these blocks into {@code replacements} (same order and length): the new blocks are put in at once, and the
     * ghost of the old ones dissolves just outside them, like a skin peeling off. Air, and a block that would not
     * change, are skipped. Returns how many blocks changed.
     */
    public static int replace(ServerLevel level, List<BlockPos> positions, List<BlockState> replacements, DissolveShape shape, int ticks, int color) {
        if (positions.size() != replacements.size()) {
            throw new IllegalArgumentException(positions.size() + " positions but " + replacements.size() + " replacements");
        }
        return dissolve(level, positions, replacements, shape, ticks, color);
    }

    private static int dissolve(ServerLevel level, List<BlockPos> positions, @Nullable List<BlockState> next, DissolveShape shape, int ticks, int color) {
        List<BlockPos> kept = new ArrayList<>();
        List<Integer> states = new ArrayList<>();
        List<BlockState> after = new ArrayList<>();
        for (int i = 0; i < positions.size(); i++) {
            BlockPos pos = positions.get(i);
            BlockState state = level.getBlockState(pos);
            BlockState to = next == null ? Blocks.AIR.defaultBlockState() : next.get(i);
            if (state.isAir() || state == to) continue;
            kept.add(pos.immutable());
            states.add(Block.getId(state));
            after.add(to);
        }
        if (kept.isEmpty()) return 0;
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        Set<ChunkPos> chunks = new LinkedHashSet<>();
        for (BlockPos p : kept) {
            minX = Math.min(minX, p.getX()); minY = Math.min(minY, p.getY()); minZ = Math.min(minZ, p.getZ());
            maxX = Math.max(maxX, p.getX()); maxY = Math.max(maxY, p.getY()); maxZ = Math.max(maxZ, p.getZ());
            chunks.add(new ChunkPos(p));
        }
        BlockPos min = new BlockPos(minX, minY, minZ), max = new BlockPos(maxX, maxY, maxZ);
        int duration = Math.clamp(ticks, 1, MAX_TICKS);
        // The ghosts go first, or the blocks would vanish for a moment before they start dissolving.
        Set<ServerPlayer> players = new LinkedHashSet<>();
        for (ChunkPos c : chunks) players.addAll(level.getChunkSource().chunkMap.getPlayers(c, false));
        for (int from = 0; from < kept.size(); from += BLOCKS_PER_PAYLOAD) {
            int to = Math.min(kept.size(), from + BLOCKS_PER_PAYLOAD);
            FxPayloads.DissolveBlocks payload = new FxPayloads.DissolveBlocks(min, max, List.copyOf(kept.subList(from, to)),
                    List.copyOf(states.subList(from, to)), shape, duration, color & 0xFFFFFF, next != null);
            for (ServerPlayer player : players) {
                if (player.connection.hasChannel(payload)) PacketDistributor.sendToPlayer(player, payload);
            }
        }
        for (int i = 0; i < kept.size(); i++) level.setBlock(kept.get(i), after.get(i), Block.UPDATE_ALL);
        return kept.size();
    }

    /**
     * To the players who can see chunk {@code at} and whose client has apoc-fx. A connection without the channel
     * (vanilla, or a test's mock player) must not be sent the payload at all.
     */
    static void sendNear(ServerLevel level, ChunkPos at, CustomPacketPayload payload) {
        for (ServerPlayer player : level.getChunkSource().chunkMap.getPlayers(at, false)) {
            if (player.connection.hasChannel(payload)) PacketDistributor.sendToPlayer(player, payload);
        }
    }

    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        if (DUE.isEmpty()) return;
        long now = event.getServer().getTickCount();
        DUE.removeIf(due -> {
            if (due.tick() > now) return false;
            // A mob killed during the dissolve has been removed by vanilla already (a big slime split then); removing it
            // again would split it once more.
            if (!due.entity().isRemoved()) due.entity().discard();
            return true;
        });
    }

    /**
     * An entity that was dissolving is not brought back: not when its chunk loads again, nor as the copy that
     * changing dimension makes (the original is gone then, so it is not taken away at the end).
     */
    @SubscribeEvent
    static void join(EntityJoinLevelEvent event) {
        if (!event.getLevel().isClientSide() && event.getEntity().getTags().contains(TAG)) event.setCanceled(true);
    }

    @SubscribeEvent
    static void stopped(ServerStoppedEvent event) {
        DUE.clear();
    }
}

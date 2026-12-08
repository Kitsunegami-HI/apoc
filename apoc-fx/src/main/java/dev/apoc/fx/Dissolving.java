package dev.apoc.fx;

import dev.apoc.fx.net.FxPayloads;
import java.util.ArrayList;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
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
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Server side: makes things dissolve, their edges glowing and throwing sparks, and takes them away when it is over.
 * The server sends who sees what and when it started; every client works out the picture on its own, frame by frame.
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

    /** An entity dissolving: what was sent, from when, and whether it is taken away at the end. */
    private record Active(Entity entity, DissolveShape shape, int ticks, int color, long start, boolean takeAway) {}

    private static final Map<Entity, Active> ACTIVE = new IdentityHashMap<>();

    private Dissolving() {}

    /**
     * Dissolves an entity together with what it wears and holds, over {@code ticks}, then takes it away. False if the
     * entity is already gone.
     * <ul>
     *     <li>A non-player entity is frozen where it is (it no longer ticks: no AI, no movement, no death animation
     *     on the server) by a mark kept only in memory, so nothing it turns into or splits into is frozen too. It is
     *     taken away at the end; a big slime killed meanwhile splits then, once.</li>
     *     <li>A dropped item is taken away at once, so neither a player nor a hopper can pick it up; the clients
     *     dissolve what was left of it.</li>
     *     <li>A player is not frozen or taken away: the clients only hide them shortly after the end.</li>
     * </ul>
     * Players who start tracking the entity later are sent it too, with the ticks already gone by.
     *
     * @param color the colour of the glowing edge and the sparks, 0xRRGGBB
     */
    public static boolean entity(Entity entity, DissolveShape shape, int ticks, int color) {
        if (entity.isRemoved() || !(entity.level() instanceof ServerLevel level)) return false;
        int duration = Math.clamp(ticks, 1, MAX_TICKS);
        boolean player = entity instanceof Player;
        Active active = new Active(entity, shape, duration, color & 0xFFFFFF, level.getServer().getTickCount(), !player);
        FxPayloads.sendTo(viewers(entity), payload(active, 0));
        if (entity instanceof ItemEntity) {
            // Hoppers ignore the pick-up delay: the item goes now and the clients keep drawing it until the end.
            entity.discard();
            return true;
        }
        if (!player) {
            entity.addTag(TAG);
            entity.stopRiding();
            entity.setDeltaMovement(Vec3.ZERO);
        }
        ACTIVE.put(entity, active);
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
            FxPayloads.sendTo(players, payload);
        }
        for (int i = 0; i < kept.size(); i++) level.setBlock(kept.get(i), after.get(i), Block.UPDATE_ALL);
        return kept.size();
    }

    /** Whether the entity is dissolving on the server now. */
    public static boolean dissolving(Entity entity) {
        return ACTIVE.containsKey(entity);
    }

    private static FxPayloads.DissolveEntity payload(Active a, int elapsed) {
        return new FxPayloads.DissolveEntity(a.entity().getId(), a.shape(), a.ticks(), a.color(), elapsed, a.takeAway());
    }

    /** The players tracking the entity, and the entity itself if it is a player. */
    private static List<ServerPlayer> viewers(Entity entity) {
        List<ServerPlayer> out = new ArrayList<>(((ServerLevel) entity.level()).getChunkSource().chunkMap.getPlayersWatching(entity));
        if (entity instanceof ServerPlayer self && !out.contains(self)) out.add(self);
        return out;
    }

    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        if (ACTIVE.isEmpty()) return;
        long now = event.getServer().getTickCount();
        List<Entity> over = new ArrayList<>();
        ACTIVE.values().removeIf(a -> {
            // Gone some other way (unloaded, changed dimension, killed by a command): nothing left to do.
            if (a.entity().isRemoved()) return true;
            if (now < a.start() + a.ticks()) return false;
            if (a.takeAway()) over.add(a.entity());
            return true;
        });
        // Taken away outside the loop: removing a slime splits it, which adds entities and fires events.
        for (Entity e : over) e.discard();
    }

    /** A dissolving entity stands still: it does not tick at all on the server until it is taken away. */
    @SubscribeEvent
    static void freeze(EntityTickEvent.Pre event) {
        if (ACTIVE.isEmpty() || event.getEntity().level().isClientSide()) return;
        Active a = ACTIVE.get(event.getEntity());
        if (a != null && a.takeAway()) event.setCanceled(true);
    }

    /** A player who comes into range of a dissolving entity is told, with the ticks already gone by. */
    @SubscribeEvent
    static void startTracking(PlayerEvent.StartTracking event) {
        if (ACTIVE.isEmpty() || !(event.getEntity() instanceof ServerPlayer player)) return;
        Active a = ACTIVE.get(event.getTarget());
        if (a == null) return;
        int elapsed = (int) Math.min(a.ticks(), player.getServer().getTickCount() - a.start());
        FxPayloads.sendTo(List.of(player), payload(a, elapsed));
    }

    /**
     * An entity that was dissolving is not brought back: not when its chunk loads again, nor as the copy that
     * changing dimension makes (the original is gone then, so it is not taken away at the end). What rode it, or what
     * it rode, is let go first, so nothing is left attached to it.
     */
    @SubscribeEvent
    static void join(EntityJoinLevelEvent event) {
        Entity entity = event.getEntity();
        if (event.getLevel().isClientSide() || !entity.getTags().contains(TAG)) return;
        entity.ejectPassengers();
        entity.stopRiding();
        event.setCanceled(true);
    }

    @SubscribeEvent
    static void stopped(ServerStoppedEvent event) {
        ACTIVE.clear();
    }
}

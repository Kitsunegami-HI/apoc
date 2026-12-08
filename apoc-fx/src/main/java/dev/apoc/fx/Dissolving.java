package dev.apoc.fx;

import dev.apoc.fx.net.FxPayloads;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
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

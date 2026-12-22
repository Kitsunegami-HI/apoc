package dev.apoc.city.town;

import dev.apoc.city.ApocCity;
import dev.apoc.lib.service.TownQuery;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/** Which town one has walked into, told over the hotbar as one does, the way buildings are. */
@EventBusSubscriber(modid = ApocCity.MODID)
public final class TownSigns {
    private static final int EVERY = 20;
    /** The town each is in, or was in and has not left behind. */
    private static final Map<UUID, TownQuery.Town> IN = new HashMap<>();

    private TownSigns() {}

    @SubscribeEvent
    static void onTick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && player.tickCount % EVERY == 0) look(player).ifPresent(name -> player.displayClientMessage(name, true));
    }

    /**
     * What to tell {@code player}: the town they are in, if they had not been told of it. It is told of again to one who comes
     * back from further off than it reaches; its gaps (the camp in its middle, a pond) are not out of it.
     */
    public static Optional<Component> look(ServerPlayer player) {
        ChunkPos at = player.chunkPosition();
        TownQuery.Town known = IN.get(player.getUUID());
        Optional<TownQuery.Town> town = TownQuery.get().town(player.serverLevel(), at);
        if (town.isEmpty()) {
            if (known != null && Math.hypot(at.x - known.centre().x, at.z - known.centre().z) * 16 > known.radius()) IN.remove(player.getUUID());
            return Optional.empty();
        }
        IN.put(player.getUUID(), town.get());
        return known != null && known.id().equals(town.get().id()) ? Optional.empty() : Optional.of(Component.translatable("apoc_city.town.entered", town.get().name()));
    }

    @SubscribeEvent
    static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        IN.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    static void onStopped(ServerStoppedEvent event) {
        IN.clear();
    }
}

package dev.apoc.companion.rescue;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.hub.Whereabouts;
import dev.apoc.companion.recruit.Hires;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * A hired companion carried on a player's shoulder (apoc-medical's carrying) is kept in his player data too, a second at a
 * time: vanilla saves no rider of a player with the chunk she is in, so a server that stops without putting her down (a
 * crash) would lose her, and with her hire waiting for a rescue no 千两 could be taken on again. Put down, the copy goes.
 * When he logs in with a copy and she is nowhere to be found, she is made again from it, beside him. A normal stop or a
 * logout puts her down first (apoc-medical), so she is saved where she lies; the copy goes then too ({@link #loggedOut}),
 * before his data is saved, or at his next login, her chunk's entities not in yet, she would be made again and be two.
 */
@EventBusSubscriber(modid = ApocCompanion.MODID)
public final class CarriedSnapshot {
    /** Where in his player data: her UUID and her saved self. */
    public static final String KEY = "apoc_companion:carried";
    /** How often the copy is taken (ticks). */
    static final int EVERY = 20;

    private CarriedSnapshot() {}

    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % EVERY != 0) return;
        for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) write(player);
    }

    /** Takes {@code player}'s copy of the hired companion he carries, or drops it if he carries none. */
    public static void write(ServerPlayer player) {
        CompanionEntity her = carried(player);
        CompoundTag data = player.getPersistentData();
        CompoundTag self = new CompoundTag();
        if (her == null || !her.saveAsPassenger(self)) {
            data.remove(KEY);
            return;
        }
        CompoundTag copy = new CompoundTag();
        copy.putUUID("companion", her.getUUID());
        copy.put("entity", self);
        data.put(KEY, copy);
    }

    private static @Nullable CompanionEntity carried(ServerPlayer player) {
        for (Entity e : player.getPassengers()) {
            if (e instanceof CompanionEntity her && Hires.of(player.server).of(her.getUUID()).isPresent()) return her;
        }
        return null;
    }

    /**
     * Logging out (a server stopping logs everyone out too), after apoc-medical has put down whom he carried (at the normal
     * priority) and before his data is saved: the copy goes now, not up to a second later.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void loggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) write(player);
    }

    @SubscribeEvent
    static void loggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) restore(player);
    }

    /**
     * If {@code player}'s data holds a copy of one he carried, she is still hired and she is nowhere to be found, she is
     * made again from it beside him. The copy goes either way. Herself, made again; null if nothing was made.
     */
    public static @Nullable CompanionEntity restore(ServerPlayer player) {
        CompoundTag data = player.getPersistentData();
        if (!data.contains(KEY)) return null;
        CompoundTag copy = data.getCompound(KEY);
        data.remove(KEY);
        if (!copy.hasUUID("companion")) return null;
        UUID id = copy.getUUID("companion");
        Hires hires = Hires.of(player.server);
        Hires.Hire hire = hires.of(id).orElse(null);
        if (hire == null || hires.parked(id) || Whereabouts.find(player.server, id) != null) return null;
        ServerLevel level = player.serverLevel();
        Entity made = EntityType.loadEntityRecursive(copy.getCompound("entity"), level, e -> {
            e.moveTo(player.getX(), player.getY(), player.getZ(), player.getYRot(), 0);
            return e;
        });
        if (!(made instanceof CompanionEntity her) || !id.equals(her.getUUID()) || !hire.owner().equals(her.getOwnerUUID())
                || !level.addFreshEntity(her)) return null;
        return her;
    }
}

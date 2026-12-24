package dev.apoc.companion.hub;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.recruit.Hires;
import dev.apoc.companion.recruit.Roster;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Where each companion someone has taken on was last seen, kept in the world's {@link Hires}: once a second for those
 * loaded, and as one leaves a level (unloaded with her chunk, or off to another dimension). So the integrated screen can
 * say where she is when she is nowhere loaded.
 */
@EventBusSubscriber(modid = ApocCompanion.MODID)
public final class Whereabouts {
    /** Ticks between two looks. */
    static final int EVERY = 20;

    private Whereabouts() {}

    /** {@code companion}, alive in some loaded level; null if she is in none ({@linkplain Roster#leftover a body left over} is not her). */
    public static @Nullable CompanionEntity find(MinecraftServer server, UUID companion) {
        for (ServerLevel level : server.getAllLevels()) {
            Entity e = level.getEntity(companion);
            if (e instanceof CompanionEntity her && her.isAlive() && !Roster.leftover(her)) return her;
        }
        return null;
    }

    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (server.getTickCount() % EVERY != 0) return;
        Hires hires = Hires.of(server);
        for (Hires.Hire hire : hires.all()) {
            boolean parked = hires.parked(hire.companion());
            if (parked && (!hire.onDuty() || server.getPlayerList().getPlayer(hire.owner()) == null)) continue;
            CompanionEntity her = parked ? null : find(server, hire.companion());
            Roster.tick(server, hires, hire, her);
            if (her != null) hires.seen(her.getUUID(), GlobalPos.of(her.level().dimension(), her.blockPosition()));
        }
    }

    @SubscribeEvent
    static void left(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof CompanionEntity her) || her.getOwnerUUID() == null) return;
        MinecraftServer server = event.getLevel().getServer();
        if (server != null) Hires.of(server).seen(her.getUUID(), GlobalPos.of(her.level().dimension(), her.blockPosition()));
    }
}

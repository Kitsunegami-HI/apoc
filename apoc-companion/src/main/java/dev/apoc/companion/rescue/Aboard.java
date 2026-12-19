package dev.apoc.companion.rescue;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.hub.Whereabouts;
import dev.apoc.companion.recruit.Hires;
import dev.apoc.lib.event.SortieEvent;
import dev.apoc.lib.service.ArkQuery;
import dev.apoc.lib.service.MedicalApi;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/**
 * Carried aboard (design doc: companions, 倒下、待救和复活, 背人; the lead, 2026-12-19): a hired companion down or waiting to
 * be rescued (待救), carried on the shoulder of a player who extracts (lib {@link SortieEvent.Extract}) and goes home with
 * it to another world (the ark) that same tick, is taken to the ark's infirmary ({@link ArkQuery.Return#CASUALTY}; the
 * arrivals hall if it is out of action; without an ark, the world's spawn) and brought round there as one who extracted
 * (lib 1.31.0 {@code MedicalApi#extracted}: up, heavily hurt, no lethal wound, no bleeding). Waiting to be rescued, she
 * is saved by it ({@link Rescues}): well, no revival fee, no rest, everything she carries on her, back on duty if his squad
 * has room. One of his own carried up (2026-12-19: a companion who cannot walk, say) comes home with him instead, beside
 * him where he arrives, and has extracted too. Walking out of the risk zone (no trip home) takes nobody anywhere: she
 * stays on his shoulder.
 */
@EventBusSubscriber(modid = ApocCompanion.MODID)
public final class Aboard {
    /** Who each player carried as he extracted, and the server tick he did. */
    private static final Map<UUID, Out> OUT = new HashMap<>();

    private record Out(int tick, List<UUID> carried) {}

    private Aboard() {}

    @SubscribeEvent
    static void extracted(SortieEvent.Extract event) {
        ServerPlayer player = event.player();
        MinecraftServer server = player.server;
        List<UUID> carried = player.getPassengers().stream()
                .filter(e -> e instanceof CompanionEntity her && Hires.of(server).of(her.getUUID()).isPresent()
                        && (MedicalApi.get().isDowned(her) || player.getUUID().equals(her.getOwnerUUID())))
                .map(e -> e.getUUID()).toList();
        if (carried.isEmpty()) OUT.remove(player.getUUID());
        else OUT.put(player.getUUID(), new Out(server.getTickCount(), carried));
    }

    /** He has arrived home, the tick he extracted: whom he carried down is taken to the infirmary; up, she arrives beside him. */
    @SubscribeEvent
    static void arrived(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        Out out = OUT.remove(player.getUUID());
        if (out == null || out.tick() != player.server.getTickCount()) return;
        for (UUID id : out.carried()) {
            CompanionEntity her = Whereabouts.find(player.server, id);
            if (her == null) continue;
            if (MedicalApi.get().isDowned(her)) {
                aboard(her);
                continue;
            }
            if (her.isPassenger()) her.stopRiding();
            CompanionEntity there = Travel.to(her, net.minecraft.core.GlobalPos.of(player.level().dimension(), player.blockPosition()));
            if (there != null) MedicalApi.get().extracted(there);
        }
    }

    @SubscribeEvent
    static void left(PlayerEvent.PlayerLoggedOutEvent event) {
        OUT.remove(event.getEntity().getUUID());
    }

    /** {@code her}, carried out: to the infirmary, and brought round there. Herself there; null if the trip failed. */
    public static @Nullable CompanionEntity aboard(CompanionEntity her) {
        MinecraftServer server = her.getServer();
        if (server == null) return null;
        if (her.isPassenger()) her.stopRiding();
        CompanionEntity there = Travel.to(her, Travel.point(server, ArkQuery.Return.CASUALTY));
        if (there != null) MedicalApi.get().extracted(there);
        return there;
    }
}

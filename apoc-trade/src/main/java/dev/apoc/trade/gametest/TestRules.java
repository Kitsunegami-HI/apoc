package dev.apoc.trade.gametest;

import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.trade.ApocTrade;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.network.chat.Component;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/** A rule for the GameTests, standing in for another mod's (a downed player, a safe zone): it refuses trade actions. */
@EventBusSubscriber(modid = ApocTrade.MODID)
public final class TestRules {
    private static final Set<UUID> REFUSED = ConcurrentHashMap.newKeySet();

    private TestRules() {}

    /** From now on every apoc-trade action of this player is refused, until they log out. */
    static void refuse(UUID player) {
        REFUSED.add(player);
    }

    @SubscribeEvent
    static void onAction(PlayerActionEvent event) {
        if (event.action().getNamespace().equals(ApocTrade.MODID) && REFUSED.contains(event.player().getUUID())) {
            event.deny(Component.literal("refused by the GameTest rule"));
        }
    }

    @SubscribeEvent
    static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        REFUSED.remove(event.getEntity().getUUID());
    }
}

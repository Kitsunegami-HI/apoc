package dev.apoc.lib.service;

import dev.apoc.lib.ApocLib;
import net.minecraft.server.level.ServerPlayer;

/**
 * The craft that comes down to a pad for a pickup ({@link PickupQuery}, {@link dev.apoc.lib.event.PickupEvent}): who is
 * in it. Provided by apoc-ark, whose ferry it is; apoc-raid extracts those and no others. Without a provider
 * ({@link ApocServices#present}) no craft comes, and the pickup takes whoever stands on the pad. Lib 1.7.0.
 */
public interface PickupCraft {
    /**
     * Whether {@code player} is in the craft on {@code pad}, or that is flying off from there, in their own dimension.
     * Asked on the server thread.
     */
    boolean aboard(PickupQuery.Pad pad, ServerPlayer player);

    PickupCraft ABSENT = (pad, player) -> false;
    ServiceKey<PickupCraft> KEY = new ServiceKey<>(ApocLib.id("pickup_craft"), PickupCraft.class, ABSENT);

    static PickupCraft get() {
        return ApocServices.get(KEY);
    }
}

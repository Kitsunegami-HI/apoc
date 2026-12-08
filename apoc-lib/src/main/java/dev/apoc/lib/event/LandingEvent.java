package dev.apoc.lib.event;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.Event;

/**
 * A player has come down by landing pod and stands on the surface. apoc-ark posts it once per landing, after the
 * player is on the ground; apoc-raid starts the sortie here and opens extraction points by the landing's bearing.
 * Server side, on the game bus; not cancellable, as the landing has already happened. Without apoc-ark there are no
 * pods and this is never posted.
 */
public class LandingEvent extends Event {
    private final ServerPlayer player;
    private final BlockPos landing;
    private final ResourceLocation pod;

    /**
     * @param landing where the player stands (the block above the ground), in the surface dimension
     * @param pod     the kind of pod, such as {@code apoc_ark:emergency} or {@code apoc_ark:standard}
     */
    public LandingEvent(ServerPlayer player, BlockPos landing, ResourceLocation pod) {
        this.player = player;
        this.landing = landing.immutable();
        this.pod = pod;
    }

    public ServerPlayer player() {
        return player;
    }

    public BlockPos landing() {
        return landing;
    }

    public ResourceLocation pod() {
        return pod;
    }
}

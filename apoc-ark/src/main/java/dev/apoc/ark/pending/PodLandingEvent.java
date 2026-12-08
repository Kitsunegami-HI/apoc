package dev.apoc.ark.pending;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.Event;

/**
 * Stand-in for the lib's landing event, asked for in contract request #53: a player came down on the surface by landing
 * pod and stands on the ground. apoc-raid is to start their sortie here. Other mods cannot hear this class (they do not
 * import apoc-ark); once the lib has the event, apoc-ark posts that instead and this class goes. Server side, on the
 * game bus, after the landing.
 */
public class PodLandingEvent extends Event {
    private final ServerPlayer player;
    private final BlockPos landing;
    private final ResourceLocation pod;

    public PodLandingEvent(ServerPlayer player, BlockPos landing, ResourceLocation pod) {
        this.player = player;
        this.landing = landing;
        this.pod = pod;
    }

    public ServerPlayer player() {
        return player;
    }

    /** Where the player stands, in the surface dimension. */
    public BlockPos landing() {
        return landing;
    }

    /** Which pod: {@code apoc_ark:emergency}, later {@code apoc_ark:standard}. */
    public ResourceLocation pod() {
        return pod;
    }
}

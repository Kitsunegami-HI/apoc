package dev.apoc.fx.mixin;

import dev.apoc.fx.client.FxClientEvents;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin {
    /**
     * Whether this new player object is a change of dimension (the server keeps all the player's data) or a respawn
     * (after a death, or leaving the End: entity data is not kept). Told before the Clone event it leads to. The old
     * player's health cannot tell: after a death with immediate respawn the client often respawns before its health
     * reaches 0.
     */
    @Inject(method = "handleRespawn", at = @At("HEAD"))
    private void apoc_fx$respawnKind(ClientboundRespawnPacket packet, CallbackInfo ci) {
        FxClientEvents.respawning(!packet.shouldKeep(ClientboundRespawnPacket.KEEP_ENTITY_DATA));
    }
}

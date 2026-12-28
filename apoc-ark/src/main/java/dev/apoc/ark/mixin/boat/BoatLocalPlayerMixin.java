package dev.apoc.ark.mixin.boat;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.apoc.ark.boat.BoatPayloads;
import dev.apoc.ark.boat.Shown;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.neoforged.neoforge.network.PacketDistributor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The player's own on a boat: what they see turns with it between ticks too, and the server is told where on it they are. */
@Mixin(LocalPlayer.class)
abstract class BoatLocalPlayerMixin {
    /** For the camera, the crosshair and the hand. */
    @ModifyReturnValue(method = "getViewYRot", at = @At("RETURN"))
    private float apoc_ark$turned(float yaw, float partialTick) {
        return Shown.view((LocalPlayer) (Object) this, yaw, partialTick);
    }

    @WrapOperation(method = "sendPosition", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientPacketListener;send(Lnet/minecraft/network/protocol/Packet;)V"))
    private void apoc_ark$walk(ClientPacketListener connection, Packet<?> packet, Operation<Void> original) {
        BoatPayloads.Walk walk = packet instanceof ServerboundMovePlayerPacket ? Shown.walk((LocalPlayer) (Object) this) : null;
        if (walk == null) original.call(connection, packet);
        else PacketDistributor.sendToServer(walk);
    }
}

package dev.apoc.ark.mixin.boat;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.apoc.ark.boat.BoatShots;
import dev.apoc.ark.boat.Carrying;
import dev.apoc.ark.boat.WalkCheck;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A player's connection, for one who is aboard a boat ({@link WalkCheck}). For anybody else vanilla's own checks stay as they are. */
@Mixin(ServerGamePacketListenerImpl.class)
abstract class BoatConnectionMixin implements WalkCheck.Connection {
    @Shadow public ServerPlayer player;
    @Shadow private boolean clientIsFloating;
    @Shadow @Nullable private Vec3 awaitingPositionFromClient;

    @Shadow
    private boolean updateAwaitingTeleport() {
        throw new AssertionError();
    }

    @Shadow
    private boolean noBlocksAround(Entity entity) {
        throw new AssertionError();
    }

    @Override
    public boolean apoc_ark$awaiting() {
        return updateAwaitingTeleport();
    }

    @Override
    public void apoc_ark$floats(boolean floats) {
        clientIsFloating = floats;
    }

    @Override
    public boolean apoc_ark$inTheAir() {
        return noBlocksAround(player);
    }

    /** A place in the world: the player has left the boat. What was said before their client knew it had been put on one is not heard. */
    @Inject(method = "handleMovePlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/network/ServerGamePacketListenerImpl;updateAwaitingTeleport()Z"), cancellable = true)
    private void apoc_ark$ashore(ServerboundMovePlayerPacket packet, CallbackInfo ci) {
        if (awaitingPositionFromClient == null && packet.hasPosition() && !WalkCheck.ashore(player)) ci.cancel();
    }

    @Inject(method = "teleport(DDDFFLjava/util/Set;)V", at = @At("HEAD"), cancellable = true)
    private void apoc_ark$aboard(double x, double y, double z, float yaw, float pitch, Set<RelativeMovement> relative, CallbackInfo ci) {
        if (Carrying.teleported(player, new Vec3(x, y, z), yaw, pitch)) ci.cancel();
    }

    /** As one uses something, the client says which way they look, in the world as it has that. */
    @WrapOperation(method = "handleUseItem", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;absRotateTo(FF)V"))
    private void apoc_ark$looks(ServerPlayer player, float yaw, float pitch, Operation<Void> original) {
        original.call(player, BoatShots.view(player, yaw), pitch);
    }
}

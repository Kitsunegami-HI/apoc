package dev.apoc.ark.mixin;

import dev.apoc.ark.travel.TravelGate;
import java.util.Set;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.RelativeMovement;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A player's {@code /tp} to another dimension reaches the travel event only after it has loaded chunks at the far end,
 * taken the player off their mount and woken them. The gate asks first, so a refused teleport does none of that.
 */
@Mixin(ServerPlayer.class)
abstract class ServerPlayerMixin {
    @Inject(method = "teleportTo(Lnet/minecraft/server/level/ServerLevel;DDDLjava/util/Set;FF)Z", at = @At("HEAD"), cancellable = true)
    private void apoc_ark$gate(ServerLevel level, double x, double y, double z, Set<RelativeMovement> relative, float yRot, float xRot,
                               CallbackInfoReturnable<Boolean> cir) {
        ServerPlayer self = (ServerPlayer) (Object) this;
        if (level != self.level() && TravelGate.wouldRefuse(self, level.dimension())) cir.setReturnValue(false);
    }
}

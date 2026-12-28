package dev.apoc.ark.mixin.boat;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.apoc.ark.boat.BoatPayloads;
import java.util.function.Consumer;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket;
import net.minecraft.network.protocol.game.ClientboundRotateHeadPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Whoever is aboard a boat, clients are told where on it they are, not where in the world: they have the boat a little further back. */
@Mixin(ServerEntity.class)
abstract class BoatServerEntityMixin {
    @Shadow @Final private Entity entity;
    @Shadow private int tickCount;
    @Unique private boolean apoc_ark$aboard;
    @Unique private int apoc_ark$told = -1;

    @WrapOperation(method = "sendChanges", at = @At(value = "INVOKE", target = "Ljava/util/function/Consumer;accept(Ljava/lang/Object;)V"))
    private void apoc_ark$onBoat(Consumer<Object> to, Object packet, Operation<Void> original) {
        boolean moves = packet instanceof ClientboundMoveEntityPacket || packet instanceof ClientboundTeleportEntityPacket;
        if (moves || packet instanceof ClientboundRotateHeadPacket) {
            Packet<?> seen = BoatPayloads.seen(entity);
            if (seen != null) {
                // Once a tick: it says it all.
                if (apoc_ark$told != tickCount) original.call(to, seen);
                apoc_ark$told = tickCount;
                apoc_ark$aboard = true;
                return;
            }
            if (apoc_ark$aboard) {
                apoc_ark$aboard = false;
                original.call(to, BoatPayloads.unseen(entity));
                if (!entity.isPassenger()) original.call(to, new ClientboundTeleportEntityPacket(entity));
                if (moves) return;
            }
        }
        original.call(to, packet);
    }

    @Inject(method = "addPairing", at = @At("TAIL"))
    private void apoc_ark$newcomer(ServerPlayer player, CallbackInfo ci) {
        BoatPayloads.toNewcomer(player, entity);
    }
}

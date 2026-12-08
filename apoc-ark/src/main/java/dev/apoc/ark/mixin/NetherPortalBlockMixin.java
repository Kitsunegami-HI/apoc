package dev.apoc.ark.mixin;

import dev.apoc.ark.travel.TravelGate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.NetherPortalBlock;
import net.minecraft.world.level.portal.DimensionTransition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A nether portal finds or builds its far end (loading and generating chunks there) before it asks to change dimension.
 * The gate turns a traveller without a permit away first, so a refused trip leaves the other side untouched.
 */
@Mixin(NetherPortalBlock.class)
abstract class NetherPortalBlockMixin {
    @Inject(method = "getPortalDestination", at = @At("HEAD"), cancellable = true)
    private void apoc_ark$gate(ServerLevel level, Entity entity, BlockPos pos, CallbackInfoReturnable<DimensionTransition> cir) {
        // Where vanilla sends it, worked out the same way.
        if (TravelGate.wouldRefuse(entity, level.dimension() == Level.NETHER ? Level.OVERWORLD : Level.NETHER)) cir.setReturnValue(null);
    }
}

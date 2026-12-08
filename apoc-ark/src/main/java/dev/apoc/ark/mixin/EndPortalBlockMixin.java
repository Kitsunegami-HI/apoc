package dev.apoc.ark.mixin;

import dev.apoc.ark.travel.TravelGate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EndPortalBlock;
import net.minecraft.world.level.portal.DimensionTransition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** As {@link NetherPortalBlockMixin}: an end portal builds the obsidian platform in the end before it asks to go. */
@Mixin(EndPortalBlock.class)
abstract class EndPortalBlockMixin {
    @Inject(method = "getPortalDestination", at = @At("HEAD"), cancellable = true)
    private void apoc_ark$gate(ServerLevel level, Entity entity, BlockPos pos, CallbackInfoReturnable<DimensionTransition> cir) {
        if (TravelGate.wouldRefuse(entity, level.dimension() == Level.END ? Level.OVERWORLD : Level.END)) cir.setReturnValue(null);
    }
}

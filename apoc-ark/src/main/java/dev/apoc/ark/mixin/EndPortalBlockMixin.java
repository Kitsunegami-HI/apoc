package dev.apoc.ark.mixin;

import dev.apoc.ark.travel.TravelGate;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EndPortalBlock;
import net.minecraft.world.level.portal.DimensionTransition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * As {@link NetherPortalBlockMixin}: an end portal builds the obsidian platform in the end before it asks to go, and on
 * the way out it sends a player to their respawn point, spending a respawn anchor's charge, before it asks.
 */
@Mixin(EndPortalBlock.class)
abstract class EndPortalBlockMixin {
    @Inject(method = "getPortalDestination", at = @At("HEAD"), cancellable = true)
    private void apoc_ark$gate(ServerLevel level, Entity entity, BlockPos pos, CallbackInfoReturnable<DimensionTransition> cir) {
        if (TravelGate.wouldRefuse(entity, apoc_ark$destination(level, entity))) cir.setReturnValue(null);
    }

    /**
     * Where vanilla sends it, as far as can be known without spending anything: into the end; out of it, a player to
     * their respawn dimension (vanilla falls back to the overworld when the bed or anchor there is gone, and the travel
     * event then checks that), anything else to the overworld.
     */
    private static ResourceKey<Level> apoc_ark$destination(ServerLevel level, Entity entity) {
        if (level.dimension() != Level.END) return Level.END;
        return entity instanceof ServerPlayer player ? player.getRespawnDimension() : Level.OVERWORLD;
    }
}

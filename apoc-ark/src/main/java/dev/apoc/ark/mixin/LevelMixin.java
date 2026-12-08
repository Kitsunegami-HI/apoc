package dev.apoc.ark.mixin;

import dev.apoc.ark.protect.BlockProtection;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A block broken with an entity named as the breaker: withers, ravagers, rabbits, villagers harvesting, projectiles,
 * and Logos's non-player casters (a maid's break-block and decay), which fire no event. On the ark only a builder's
 * breaking goes ahead. A block that breaks by itself (no breaker: a cactus, a support gone) is left alone.
 */
@Mixin(Level.class)
abstract class LevelMixin {
    @Inject(method = "destroyBlock(Lnet/minecraft/core/BlockPos;ZLnet/minecraft/world/entity/Entity;I)Z", at = @At("HEAD"), cancellable = true)
    private void apoc_ark$protect(BlockPos pos, boolean drop, @Nullable Entity breaker, int recursionLeft, CallbackInfoReturnable<Boolean> cir) {
        Level level = (Level) (Object) this;
        if (breaker != null && BlockProtection.refusesDestroy(level, level.getBlockState(pos), breaker)) cir.setReturnValue(false);
    }
}

package dev.apoc.ark.mixin.boat;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.apoc.ark.boat.Carrying;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** It does not rain under a boat's roof, for anybody who asks. */
@Mixin(Level.class)
abstract class BoatLevelMixin {
    @ModifyReturnValue(method = "isRainingAt", at = @At("RETURN"))
    private boolean apoc_ark$roof(boolean rains, BlockPos pos) {
        return rains && Carrying.roof((Level) (Object) this, pos.getX(), pos.getZ()) <= pos.getY();
    }
}

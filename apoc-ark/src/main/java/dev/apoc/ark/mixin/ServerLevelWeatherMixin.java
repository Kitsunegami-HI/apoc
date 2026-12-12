package dev.apoc.ark.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.apoc.ark.ship.ArkDimension;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.WritableLevelData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * It rains on the ark but never thunders (decision 33). A dimension other than the overworld follows the overworld's
 * weather; each level then moves its own thunder level towards "thundering" or away from it, and that level is what
 * darkens the sky, lets lightning strike and brings the skeleton horsemen. On an ark dimension it always moves away,
 * so thunder never builds there. The overworld's own weather timers (the first call in the method) are left alone.
 */
@Mixin(ServerLevel.class)
abstract class ServerLevelWeatherMixin {
    @WrapOperation(method = "advanceWeatherCycle", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/storage/WritableLevelData;isThundering()Z", ordinal = 1))
    private boolean apoc_ark$noThunder(WritableLevelData data, Operation<Boolean> original) {
        return !ArkDimension.isArk((ServerLevel) (Object) this) && original.call(data);
    }

    /**
     * No weather shows in the cabins (decision 73; a cabin's own weather comes later, decision 24): its rain level never
     * rises, so its sky never greys and no rain falls on its skylights.
     */
    @WrapOperation(method = "advanceWeatherCycle", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/storage/WritableLevelData;isRaining()Z", ordinal = 1))
    private boolean apoc_ark$noRainInCabins(WritableLevelData data, Operation<Boolean> original) {
        return !ArkDimension.isCabins(((ServerLevel) (Object) this).dimension()) && original.call(data);
    }
}

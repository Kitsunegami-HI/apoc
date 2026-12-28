package dev.apoc.instance.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.apoc.instance.world.Setting;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.WritableLevelData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * No weather in the instances: the hour stands still there, and the sky with it. A dimension other than the overworld
 * follows the overworld's weather; there each level's own rain and thunder only ever ease off.
 */
@Mixin(ServerLevel.class)
abstract class ServerLevelWeatherMixin {
    @WrapOperation(method = "advanceWeatherCycle", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/storage/WritableLevelData;isThundering()Z", ordinal = 1))
    private boolean apoc_instance$noThunder(WritableLevelData data, Operation<Boolean> original) {
        return Setting.of((ServerLevel) (Object) this).isEmpty() && original.call(data);
    }

    @WrapOperation(method = "advanceWeatherCycle", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/storage/WritableLevelData;isRaining()Z", ordinal = 1))
    private boolean apoc_instance$noRain(WritableLevelData data, Operation<Boolean> original) {
        return Setting.of((ServerLevel) (Object) this).isEmpty() && original.call(data);
    }
}

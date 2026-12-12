package dev.apoc.ark.mixin;

import dev.apoc.ark.ship.ArkDimension;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * No weather shows in the cabins ({@code ServerLevelWeatherMixin}), from the first tick too: a level starts at full rain
 * when the overworld is raining as the server starts, and only then eases off. The cabins' level starts dry.
 */
@Mixin(Level.class)
abstract class LevelWeatherMixin {
    @Inject(method = "prepareWeather", at = @At("TAIL"))
    private void apoc_ark$dryCabins(CallbackInfo ci) {
        Level self = (Level) (Object) this;
        if (self instanceof ServerLevel && ArkDimension.isCabins(self.dimension())) {
            self.setRainLevel(0);
            self.setThunderLevel(0);
        }
    }
}

package dev.apoc.instance.mixin;

import dev.apoc.instance.world.Setting;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A level starts at full rain if it rains in the overworld as the server starts: the instances' start dry. */
@Mixin(Level.class)
abstract class LevelWeatherMixin {
    @Inject(method = "prepareWeather", at = @At("TAIL"))
    private void apoc_instance$dry(CallbackInfo ci) {
        Level self = (Level) (Object) this;
        if (self instanceof ServerLevel && Setting.of(self).isPresent()) {
            self.setRainLevel(0);
            self.setThunderLevel(0);
        }
    }
}

package dev.apoc.fx.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.apoc.fx.client.atmosphere.AtmosphereRenderer;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Options;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Options.class)
public abstract class OptionsMixin {
    /** Where an atmosphere has its own clouds the game draws none before them. What the player chose stays as it is in the menu. */
    @ModifyReturnValue(method = "getCloudsType", at = @At("RETURN"))
    private CloudStatus apoc_fx$oneSky(CloudStatus chosen) {
        return AtmosphereRenderer.needsSky() ? CloudStatus.OFF : chosen;
    }
}

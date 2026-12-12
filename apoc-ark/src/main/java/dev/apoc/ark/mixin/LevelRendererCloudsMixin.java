package dev.apoc.ark.mixin;

import dev.apoc.ark.client.voyage.VoyageClouds;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Aboard, vanilla's clouds (just under the deck) stream past as the ark sails, with its own cloud layers
 * ({@link VoyageClouds#vanillaShiftX}): the camera they are drawn round is moved along with how far the ark seems to
 * have come. Elsewhere, and moored, nothing changes. Optional ({@code require = 0}): if another mod has changed the
 * method, vanilla's clouds just do not stream.
 */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererCloudsMixin {
    @ModifyVariable(method = "renderClouds", at = @At("HEAD"), ordinal = 0, argsOnly = true, require = 0)
    private double apoc_ark$cloudsX(double camX) {
        return camX + VoyageClouds.vanillaShiftX();
    }

    @ModifyVariable(method = "renderClouds", at = @At("HEAD"), ordinal = 2, argsOnly = true, require = 0)
    private double apoc_ark$cloudsZ(double camZ) {
        return camZ + VoyageClouds.vanillaShiftZ();
    }
}

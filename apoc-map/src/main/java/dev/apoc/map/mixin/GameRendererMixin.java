package dev.apoc.map.mixin;

import dev.apoc.map.client.FarTerrain;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    /**
     * Right after the level is drawn: the world, the hand and (with Iris) a shader pack's final image are in the picture,
     * vanilla's post effect, apoc-fx's screen passes, the HUD and screens are still to come. The far view is composited
     * here when a shader pack is on (a pack redraws sky pixels, so anything put there earlier is lost). No NeoForge event
     * sits here.
     *
     * <p>Optional ({@code require = 0}): apoc-map is embedded in other mods, and a mod that changed this call must not stop
     * the game from starting over a visual. If it does not land, {@code FarTerrain} notices the hook never runs, logs it
     * once and shows no far view while a shader pack is on.
     */
    @Inject(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GameRenderer;renderLevel(Lnet/minecraft/client/DeltaTracker;)V", shift = At.Shift.AFTER), require = 0)
    private void apoc_map$afterLevel(DeltaTracker delta, boolean renderLevel, CallbackInfo ci) {
        FarTerrain.afterLevel();
    }
}

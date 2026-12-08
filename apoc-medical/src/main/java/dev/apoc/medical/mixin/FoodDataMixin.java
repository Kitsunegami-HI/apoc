package dev.apoc.medical.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.apoc.medical.body.Bodies;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Vanilla's natural regeneration does nothing for a player with a body: apoc-medical's own recovery
 * ({@code dev.apoc.medical.injury.Conditions}) takes its place, on the same clock and food cost but by the body's rules
 * (design doc, medical: three stages of injury). The only game rule {@code FoodData#tick} reads is
 * {@code naturalRegeneration}; reading it as off leaves starvation as it is.
 */
@Mixin(FoodData.class)
public abstract class FoodDataMixin {
    @ModifyExpressionValue(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/GameRules;getBoolean(Lnet/minecraft/world/level/GameRules$Key;)Z"))
    private boolean apoc_medical$bodyRecoversItself(boolean naturalRegeneration, @Local(argsOnly = true) Player player) {
        return naturalRegeneration && Bodies.peek(player) == null;
    }
}

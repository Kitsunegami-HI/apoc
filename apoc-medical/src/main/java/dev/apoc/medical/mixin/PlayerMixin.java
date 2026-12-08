package dev.apoc.medical.mixin;

import dev.apoc.medical.injury.Conditions;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** A hurt abdomen makes every bit of food exhaustion count for more ({@link Conditions#hungerFactor}). */
@Mixin(Player.class)
public abstract class PlayerMixin {
    @ModifyVariable(method = "causeFoodExhaustion", at = @At("HEAD"), argsOnly = true)
    private float apoc_medical$hunger(float exhaustion) {
        return exhaustion * Conditions.hungerFactor((Player) (Object) this);
    }
}

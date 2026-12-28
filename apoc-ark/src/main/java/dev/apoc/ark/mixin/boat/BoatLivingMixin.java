package dev.apoc.ark.mixin.boat;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.apoc.ark.boat.Carrying;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The ladder at a boat's stern. */
@Mixin(LivingEntity.class)
abstract class BoatLivingMixin {
    @ModifyReturnValue(method = "onClimbable", at = @At("RETURN"))
    private boolean apoc_ark$ladder(boolean climbs) {
        LivingEntity self = (LivingEntity) (Object) this;
        return climbs || !self.isSpectator() && Carrying.climbs(self);
    }
}

package dev.apoc.medical.mixin;

import dev.apoc.medical.damage.HealthWrites;
import dev.apoc.medical.downed.Downed;
import dev.apoc.medical.drug.SurgeryBedSeat;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Shows every health write to {@link HealthWrites} before it lands; it refuses the ones that would kill a player whose
 * body is alive, or that are not a number, and in development keeps the call stack of unexpected ones. And which way
 * round a player lies on a surgery bed or flat on the ground when unconscious.
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {
    @Inject(method = "setHealth", at = @At("HEAD"), cancellable = true)
    private void apoc_medical$guardHealthWrite(float health, CallbackInfo ci) {
        if (HealthWrites.refuse((LivingEntity) (Object) this, health)) ci.cancel();
    }

    /** A player on a surgery bed lies along it; one lying flat unconscious lies along their facing. */
    @Inject(method = "getBedOrientation", at = @At("HEAD"), cancellable = true)
    private void apoc_medical$alongTheBed(CallbackInfoReturnable<Direction> cir) {
        if (!((Object) this instanceof Player player)) return;
        if (SurgeryBedSeat.of(player) instanceof SurgeryBedSeat seat) cir.setReturnValue(seat.facing());
        else if (Downed.liesFlat(player)) cir.setReturnValue(Direction.fromYRot(player.getYRot()));
    }
}

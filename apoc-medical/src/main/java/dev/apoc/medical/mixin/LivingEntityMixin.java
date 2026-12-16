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
 * Shows every health write to {@link HealthWrites} before it lands; it refuses the ones that would kill a player (or a
 * non-player with a body) whose body is alive, or that are not a number, and in development keeps the call stack of
 * unexpected ones. Which way round a player lies on a surgery bed or flat on the ground when unconscious. And a
 * non-player with a body that is down, out cold or fainted is immobile, as vanilla has the dying be: its AI does not
 * run and it does not steer ({@link Downed#holdsStill}).
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {
    @Inject(method = "setHealth", at = @At("HEAD"), cancellable = true)
    private void apoc_medical$guardHealthWrite(float health, CallbackInfo ci) {
        if (HealthWrites.refuse((LivingEntity) (Object) this, health)) ci.cancel();
    }

    /** A non-player with a body holds still while down, out cold or fainted. Players keep vanilla's (they crawl). */
    @Inject(method = "isImmobile", at = @At("HEAD"), cancellable = true)
    private void apoc_medical$stillWhileDown(CallbackInfoReturnable<Boolean> cir) {
        if (Downed.holdsStill((LivingEntity) (Object) this)) cir.setReturnValue(true);
    }

    /** A player on a surgery bed lies along it; one lying flat unconscious lies along their facing. */
    @Inject(method = "getBedOrientation", at = @At("HEAD"), cancellable = true)
    private void apoc_medical$alongTheBed(CallbackInfoReturnable<Direction> cir) {
        if (!((Object) this instanceof Player player)) return;
        if (SurgeryBedSeat.of(player) instanceof SurgeryBedSeat seat) cir.setReturnValue(seat.facing());
        else if (Downed.liesFlat(player)) cir.setReturnValue(Direction.fromYRot(player.getYRot()));
    }
}

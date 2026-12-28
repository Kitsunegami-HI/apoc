package dev.apoc.ark.mixin.boat;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.apoc.ark.boat.Carrying;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Crouching on a boat: vanilla asks blocks alone for an edge, and would let nobody who crouches move at all. */
@Mixin(Player.class)
abstract class BoatPlayerMixin {
    @ModifyReturnValue(method = "canFallAtLeast", at = @At("RETURN"))
    private boolean apoc_ark$deck(boolean falls, double dx, double dz, float down) {
        return falls && !Carrying.under((Player) (Object) this, dx, dz, down);
    }
}

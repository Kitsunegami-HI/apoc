package dev.apoc.ark.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.apoc.ark.ferry.FerryHull;
import dev.apoc.ark.travel.TravelGate;
import java.util.Set;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.RelativeMovement;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * {@code /tp} (and {@code /execute in ... run tp}) moves anything but a player to another dimension by copying it there,
 * without {@code changeDimension}, so the travel event never fires. The gate decides here instead. Players override this
 * method and go through {@code changeDimension}. And what a ferry is solid to.
 */
@Mixin(Entity.class)
abstract class EntityMixin {
    @Inject(method = "teleportTo(Lnet/minecraft/server/level/ServerLevel;DDDLjava/util/Set;FF)Z", at = @At("HEAD"), cancellable = true)
    private void apoc_ark$gate(ServerLevel level, double x, double y, double z, Set<RelativeMovement> relative, float yRot, float xRot,
                               CallbackInfoReturnable<Boolean> cir) {
        Entity self = (Entity) (Object) this;
        if (level != self.level() && !TravelGate.letThrough(self, level.dimension())) cir.setReturnValue(false);
    }

    /** A ferry is solid to what the server moves itself, though not to anything else there ({@link FerryHull#holds}). */
    @ModifyReturnValue(method = "canCollideWith", at = @At("RETURN"))
    private boolean apoc_ark$heldByFerry(boolean collides, Entity other) {
        return collides || other instanceof FerryHull hull && hull.holds((Entity) (Object) this);
    }
}

package dev.apoc.ark.mixin.boat;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.apoc.ark.boat.BoatAim;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** What one aims at aboard a boat: its doors, switches and lockers ({@link BoatAim}). */
@Mixin(GameRenderer.class)
abstract class BoatPickMixin {
    @ModifyReturnValue(method = "pick(Lnet/minecraft/world/entity/Entity;DDF)Lnet/minecraft/world/phys/HitResult;", at = @At("RETURN"))
    private HitResult apoc_ark$aboard(HitResult hit, Entity entity, double blocks, double entities, float partialTick) {
        return BoatAim.pick(hit, entity, blocks, partialTick);
    }
}

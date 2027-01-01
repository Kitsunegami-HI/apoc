package dev.apoc.ark.mixin.boat;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.apoc.ark.client.boat.BoatClient;
import dev.apoc.ark.client.tram.TramClient;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Whoever and whatever is in a boat's cabin is lit by its lamp, the player's own hand too. */
@Mixin(EntityRenderer.class)
abstract class BoatLampMixin {
    @ModifyReturnValue(method = "getPackedLightCoords", at = @At("RETURN"))
    private int apoc_ark$lamp(int light, Entity entity, float partialTick) {
        return TramClient.lit(BoatClient.lit(light, entity), entity);
    }
}

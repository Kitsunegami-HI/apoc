package dev.apoc.facility.mixin;

import dev.apoc.facility.worldgen.SeaStructure;
import net.minecraft.world.level.levelgen.feature.BlueIceFeature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.IcebergFeature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** No small iceberg grows into a ship: both put ice in the place of air, and those of the chunks beside hers come after her. */
@Mixin({IcebergFeature.class, BlueIceFeature.class})
abstract class IcebergFeatureMixin {
    @Inject(method = "place(Lnet/minecraft/world/level/levelgen/feature/FeaturePlaceContext;)Z", at = @At("HEAD"), cancellable = true)
    private void apoc_facility$notByAShip(FeaturePlaceContext<?> context, CallbackInfoReturnable<Boolean> done) {
        if (context.level().getChunk(context.origin()).getAllReferences().entrySet().stream()
                .anyMatch(e -> e.getKey() instanceof SeaStructure structure && structure.keepsIcebergsOff() && !e.getValue().isEmpty())) done.setReturnValue(false);
    }
}

package dev.apoc.city.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.apoc.city.lost.Hook;
import dev.apoc.city.lost.Origin;
import mcjty.lostcities.worldgen.LostCityFeature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** The chunk built, and the chunks held while it is, are those the feature is placed in. */
@Mixin(value = LostCityFeature.class, remap = false)
abstract class LostCityFeatureMixin {
    @WrapMethod(method = "place")
    private boolean apoc_city$place(FeaturePlaceContext<NoneFeatureConfiguration> context, Operation<Boolean> original) {
        return Hook.ORIGIN.on() && Origin.elsewhere(context) ? Origin.place((LostCityFeature) (Object) this, context) : original.call(context);
    }

    @ModifyVariable(method = "runWithChunkNeighborhoodLocks", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private int apoc_city$holdX(int x) {
        return Origin.x(x);
    }

    @ModifyVariable(method = "runWithChunkNeighborhoodLocks", at = @At("HEAD"), argsOnly = true, ordinal = 1)
    private int apoc_city$holdZ(int z) {
        return Origin.z(z);
    }
}

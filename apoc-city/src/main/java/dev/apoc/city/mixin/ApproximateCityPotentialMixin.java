package dev.apoc.city.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.apoc.city.lost.Hook;
import dev.apoc.city.lost.Seeds;
import mcjty.lostcities.config.LostCityProfile;
import mcjty.lostcities.worldgen.highway.ApproximateCityPotential;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The highways' planner throws the same dice for the towns again: with the world's seed in them too. */
@Mixin(value = ApproximateCityPotential.class, remap = false)
abstract class ApproximateCityPotentialMixin {
    @Shadow @Final private double cityChance;
    @Shadow @Final private int cityMinRadius;
    @Shadow @Final private int cityMaxRadius;
    @Unique private long apoc_city$seed;
    @Unique private int apoc_city$apart;

    @Inject(method = "<init>(JLmcjty/lostcities/config/LostCityProfile;Lmcjty/lostcities/worldgen/highway/ApproximateCityPotential$Modifier;F)V", at = @At("RETURN"))
    private void apoc_city$keep(long seed, LostCityProfile profile, ApproximateCityPotential.Modifier modifier, float most, CallbackInfo ci) {
        apoc_city$seed = seed;
        apoc_city$apart = Seeds.apart(profile);
    }

    @WrapMethod(method = "isCityCenter")
    private boolean apoc_city$centre(int x, int z, Operation<Boolean> original) {
        return Hook.SEED.on() ? Seeds.centre(apoc_city$seed, x, z, cityChance, apoc_city$apart) : original.call(x, z);
    }

    @WrapMethod(method = "getCityRadius")
    private float apoc_city$radius(int x, int z, Operation<Float> original) {
        return Hook.SEED.on() ? Seeds.radius(apoc_city$seed, x, z, cityMinRadius, cityMaxRadius) : original.call(x, z);
    }
}

package dev.apoc.city.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.apoc.city.lost.Hook;
import mcjty.lostcities.worldgen.LostCityTerrainFeature;
import mcjty.lostcities.worldgen.lost.BuildingInfo;
import mcjty.lostcities.worldgen.lost.Transform;
import mcjty.lostcities.worldgen.lost.cityassets.IBuildingPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** An open lot may bring its own ground: its part, marked {@code ground}, starts a layer lower than The Lost Cities sets it. */
@Mixin(value = LostCityTerrainFeature.class, remap = false)
abstract class LostCityTerrainFeatureMixin {
    @WrapOperation(method = "generateStreet", at = @At(value = "INVOKE", target =
            "Lmcjty/lostcities/worldgen/LostCityTerrainFeature;generatePart(Lmcjty/lostcities/worldgen/lost/BuildingInfo;Lmcjty/lostcities/worldgen/lost/cityassets/IBuildingPart;Lmcjty/lostcities/worldgen/lost/Transform;IIILmcjty/lostcities/worldgen/LostCityTerrainFeature$HardAirSetting;)I"))
    private int apoc_city$ground(LostCityTerrainFeature feature, BuildingInfo info, IBuildingPart part, Transform turn, int x, int y, int z,
                                 LostCityTerrainFeature.HardAirSetting air, Operation<Integer> original) {
        return original.call(feature, info, part, turn, x, Hook.LOTS.on() && part.getMetaBoolean("ground") ? y - 1 : y, z, air);
    }
}

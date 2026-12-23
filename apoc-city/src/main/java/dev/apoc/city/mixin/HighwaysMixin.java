package dev.apoc.city.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.apoc.city.lost.Hook;
import dev.apoc.city.lost.Under;
import mcjty.lostcities.worldgen.LostCityTerrainFeature;
import mcjty.lostcities.worldgen.gen.Highways;
import mcjty.lostcities.worldgen.lost.BuildingInfo;
import mcjty.lostcities.worldgen.lost.Transform;
import mcjty.lostcities.worldgen.lost.cityassets.BuildingPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** What came down from a broken highway lies on the street under it. Asked for the deck's columns, the deck is there already. */
@Mixin(value = Highways.class, remap = false)
abstract class HighwaysMixin {
    @WrapOperation(method = "generateHighwayPart", at = @At(value = "INVOKE", target =
            "Lmcjty/lostcities/worldgen/lost/cityassets/BuildingPart;getMetaChar(Ljava/lang/String;)Ljava/lang/Character;"))
    private static Character apoc_city$under(BuildingPart deck, String key, Operation<Character> original, @Local(argsOnly = true) LostCityTerrainFeature feature,
                                             @Local(argsOnly = true, ordinal = 0) BuildingInfo info, @Local(argsOnly = true) int level, @Local(argsOnly = true) Transform turn) {
        Character columns = original.call(deck, key);
        return Hook.UNDER.on() && Under.lay(feature, info, level, turn, deck) ? Under.NO_COLUMNS : columns;
    }
}

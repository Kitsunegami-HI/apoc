package dev.apoc.city.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.apoc.city.lost.Breaks;
import dev.apoc.city.lost.Hook;
import dev.apoc.city.lost.Under;
import java.util.List;
import mcjty.lostcities.worldgen.LostCityTerrainFeature;
import mcjty.lostcities.worldgen.gen.Highways;
import mcjty.lostcities.worldgen.lost.BuildingInfo;
import mcjty.lostcities.worldgen.lost.Transform;
import mcjty.lostcities.worldgen.lost.cityassets.BuildingPart;
import mcjty.lostcities.worldgen.lost.cityassets.WorldStyle;
import mcjty.lostcities.worldgen.lost.regassets.data.HighwayParts;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.At;

/** Where a highway is broken, what carries it, and what came down from it to the street. */
@Mixin(value = Highways.class, remap = false)
abstract class HighwaysMixin {
    @WrapOperation(method = "generateHighwayPart", at = @At(value = "INVOKE", target =
            "Lmcjty/lostcities/worldgen/gen/Highways;getBridgeParts(Lmcjty/lostcities/worldgen/lost/regassets/data/HighwayParts;Lmcjty/lostcities/worldgen/gen/Highways$PartType;)Ljava/util/List;"))
    private static List<String> apoc_city$breaks(HighwayParts parts, @Coerce Object type, Operation<List<String>> original, @Local(argsOnly = true, ordinal = 0) BuildingInfo info, @Local(argsOnly = true) Transform turn) {
        List<String> all = original.call(parts, type);
        return Hook.BREAKS.on() ? Breaks.decks(info, turn, all) : all;
    }

    /** A deck may name its own piers: only one with a hatch in it wants a ladder there. */
    @WrapOperation(method = "generateHighwayPart", at = @At(value = "INVOKE", target =
            "Lmcjty/lostcities/worldgen/lost/cityassets/WorldStyle;getHighwaySupportPart()Ljava/lang/String;"))
    private static String apoc_city$piers(WorldStyle style, Operation<String> original, @Local BuildingPart deck) {
        String own = Hook.BREAKS.on() ? deck.getMetaString("piers") : null;
        return own == null ? original.call(style) : own;
    }

    /** Asked for the deck's columns, the deck is there already. */
    @WrapOperation(method = "generateHighwayPart", at = @At(value = "INVOKE", target =
            "Lmcjty/lostcities/worldgen/lost/cityassets/BuildingPart;getMetaChar(Ljava/lang/String;)Ljava/lang/Character;"))
    private static Character apoc_city$under(BuildingPart deck, String key, Operation<Character> original, @Local(argsOnly = true) LostCityTerrainFeature feature,
                                             @Local(argsOnly = true, ordinal = 0) BuildingInfo info, @Local(argsOnly = true) int level, @Local(argsOnly = true) Transform turn) {
        Character columns = original.call(deck, key);
        return Hook.UNDER.on() && Under.lay(feature, info, level, turn, deck) ? Under.NO_COLUMNS : columns;
    }
}

package dev.apoc.fx.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.apoc.fx.client.tone.WorldTone;
import dev.apoc.fx.tone.ToneRules.BiomeColor;
import net.minecraft.world.level.FoliageColor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The leaves whose colour no biome changes (spruce, birch, mangrove), and leaves in the hand. */
@Mixin(FoliageColor.class)
public abstract class FoliageColorMixin {
    @ModifyReturnValue(method = {"getEvergreenColor", "getBirchColor", "getMangroveColor", "getDefaultColor"}, at = @At("RETURN"))
    private static int apoc_fx$foliage(int color) {
        return WorldTone.biome(BiomeColor.FOLIAGE, color);
    }
}

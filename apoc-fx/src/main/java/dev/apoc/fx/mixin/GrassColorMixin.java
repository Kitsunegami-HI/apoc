package dev.apoc.fx.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.apoc.fx.client.tone.WorldTone;
import dev.apoc.fx.tone.ToneRules.BiomeColor;
import net.minecraft.world.level.GrassColor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Grass in the hand; a biome's is toned in {@link BiomeMixin}. */
@Mixin(GrassColor.class)
public abstract class GrassColorMixin {
    @ModifyReturnValue(method = "getDefaultColor", at = @At("RETURN"))
    private static int apoc_fx$grass(int color) {
        return WorldTone.biome(BiomeColor.GRASS, color);
    }
}

package dev.apoc.fx.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.apoc.fx.client.tone.WorldTone;
import dev.apoc.fx.tone.ToneRules.BiomeColor;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A biome's colours toned ({@link WorldTone}). Only the client asks for them: vanilla, Sodium, Distant Horizons and the map mods alike. */
@Mixin(Biome.class)
public abstract class BiomeMixin {
    @ModifyReturnValue(method = "getGrassColor", at = @At("RETURN"))
    private int apoc_fx$grass(int color) {
        return WorldTone.biome(BiomeColor.GRASS, color);
    }

    @ModifyReturnValue(method = "getFoliageColor", at = @At("RETURN"))
    private int apoc_fx$foliage(int color) {
        return WorldTone.biome(BiomeColor.FOLIAGE, color);
    }

    @ModifyReturnValue(method = "getWaterColor", at = @At("RETURN"))
    private int apoc_fx$water(int color) {
        return WorldTone.biome(BiomeColor.WATER, color);
    }

    @ModifyReturnValue(method = "getWaterFogColor", at = @At("RETURN"))
    private int apoc_fx$waterFog(int color) {
        return WorldTone.biome(BiomeColor.WATER_FOG, color);
    }

    @ModifyReturnValue(method = "getSkyColor", at = @At("RETURN"))
    private int apoc_fx$sky(int color) {
        return WorldTone.biome(BiomeColor.SKY, color);
    }

    @ModifyReturnValue(method = "getFogColor", at = @At("RETURN"))
    private int apoc_fx$fog(int color) {
        return WorldTone.biome(BiomeColor.FOG, color);
    }
}

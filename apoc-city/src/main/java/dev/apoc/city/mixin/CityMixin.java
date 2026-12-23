package dev.apoc.city.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.apoc.city.lost.Hook;
import dev.apoc.city.lost.Land;
import dev.apoc.city.lost.Seeds;
import mcjty.lostcities.config.LostCityProfile;
import mcjty.lostcities.setup.Config;
import mcjty.lostcities.varia.ChunkCoord;
import mcjty.lostcities.varia.TimedCache;
import mcjty.lostcities.worldgen.IDimensionInfo;
import mcjty.lostcities.worldgen.lost.City;
import mcjty.lostcities.worldgen.lost.cityassets.CityStyle;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** Where towns are, how far they reach, of what style they are, and where none may be. */
@Mixin(value = City.class, remap = false)
abstract class CityMixin {
    @Shadow @Final @Mutable private static TimedCache<ChunkCoord, CityStyle> CITY_STYLE_CACHE;

    @WrapMethod(method = "isCityCenter")
    private static boolean apoc_city$centre(ChunkCoord chunk, IDimensionInfo of, Operation<Boolean> original) {
        LostCityProfile profile = of.getProfile();
        return apoc_city$ours(chunk, of) ? Seeds.centre(of.getSeed(), chunk.chunkX(), chunk.chunkZ(), profile.CITY_CHANCE, Seeds.apart(profile)) : original.call(chunk, of);
    }

    @WrapMethod(method = "getCityRadius")
    private static float apoc_city$radius(ChunkCoord chunk, IDimensionInfo of, Operation<Float> original) {
        LostCityProfile profile = of.getProfile();
        return apoc_city$ours(chunk, of) ? Seeds.radius(of.getSeed(), chunk.chunkX(), chunk.chunkZ(), profile.CITY_MINRADIUS, profile.CITY_MAXRADIUS) : original.call(chunk, of);
    }

    @WrapMethod(method = "getCityStyleForCityCenter")
    private static String apoc_city$centreStyle(ChunkCoord chunk, IDimensionInfo of, Operation<String> original) {
        return apoc_city$ours(chunk, of) ? of.getWorldStyle().getRandomCityStyle(of, chunk, Seeds.style(of.getSeed(), chunk.chunkX(), chunk.chunkZ())) : original.call(chunk, of);
    }

    @WrapMethod(method = "getCityFactor")
    private static float apoc_city$land(ChunkCoord chunk, IDimensionInfo of, LostCityProfile profile, Operation<Float> original) {
        return Hook.KEEP_OFF.on() ? Land.factor(chunk, of, profile, () -> original.call(chunk, of, profile)) : original.call(chunk, of, profile);
    }

    @WrapMethod(method = "getCityStyleInt")
    private static CityStyle apoc_city$style(ChunkCoord chunk, IDimensionInfo of, LostCityProfile profile, Operation<CityStyle> original) {
        return Hook.STYLE.on() ? Land.style(chunk, of, profile, () -> original.call(chunk, of, profile)) : original.call(chunk, of, profile);
    }

    /**
     * The cache is changed for a new one, not emptied. Emptying waits for whoever works out a style in it, and it is done
     * with {@code City} locked, which that one may be waiting for: a world left while its towns were made hung for good.
     */
    @WrapOperation(method = "cleanCache", at = @At(value = "INVOKE", target = "Lmcjty/lostcities/varia/TimedCache;clear()V"))
    private static void apoc_city$leave(TimedCache<ChunkCoord, CityStyle> cache, Operation<Void> original) {
        if (Hook.LEAVE.on()) CITY_STYLE_CACHE = new TimedCache<>(Config.CACHE_CLEANUP_SECONDS::get);
        else original.call(cache);
    }

    /** Not a town the world's data puts there, nor one in a sphere: those are as they are. */
    @Unique
    private static boolean apoc_city$ours(ChunkCoord chunk, IDimensionInfo of) {
        return Hook.SEED.on() && !of.getProfile().isSpace() && !of.getProfile().isSpheres() && City.getPredefinedCity(of.getWorld(), chunk) == null;
    }
}

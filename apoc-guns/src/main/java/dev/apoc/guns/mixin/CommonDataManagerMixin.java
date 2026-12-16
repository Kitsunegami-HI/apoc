package dev.apoc.guns.mixin;

import com.google.gson.JsonElement;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.tacz.guns.resource.manager.CommonDataManager;
import dev.apoc.guns.calibre.Calibres;
import dev.apoc.guns.tacz.Tacz;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.ProfilerFiller;
import org.spongepowered.asm.mixin.Mixin;

/**
 * TaCZ loads its data: the guns take the ammunition of their calibre, and that folded into another is not there. What it is
 * given here is what it reads and what it sends clients, so the two are both, or neither.
 */
@Mixin(value = CommonDataManager.class, remap = false)
abstract class CommonDataManagerMixin {
    @WrapMethod(method = "apply(Ljava/util/Map;Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/util/profiling/ProfilerFiller;)V")
    private void apoc_guns$calibres(Map<ResourceLocation, JsonElement> files, ResourceManager resources, ProfilerFiller profiler, Operation<Void> original) {
        original.call(Tacz.known() ? Calibres.applied(((CommonDataManager<?>) (Object) this).getType(), files, resources) : files, resources, profiler);
    }
}

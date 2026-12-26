package dev.apoc.instance.mixin;

import net.minecraft.world.level.chunk.storage.SectionStorage;
import net.minecraft.world.level.chunk.storage.SimpleRegionStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The files of the points of interest ({@code PoiManager}). */
@Mixin(SectionStorage.class)
public interface SectionStorageAccess {
    @Accessor("simpleRegionStorage")
    SimpleRegionStorage apoc_instance$files();
}

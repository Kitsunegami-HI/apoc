package dev.apoc.instance.mixin;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.EntityPersistentStorage;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Where entities are saved, and the chunks whose entities are read in or being read in. */
@Mixin(PersistentEntitySectionManager.class)
public interface EntityManagerAccess {
    @Accessor("permanentStorage")
    EntityPersistentStorage<Entity> apoc_instance$storage();

    @Accessor("chunkLoadStatuses")
    Long2ObjectMap<?> apoc_instance$chunks();
}

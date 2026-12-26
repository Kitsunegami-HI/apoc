package dev.apoc.mobs.mixin;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.entity.PartEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The parts of entities the level finds, by id: vanilla's dragon's, and with NeoForge anyone's. */
@Mixin(ServerLevel.class)
public interface ServerLevelParts {
    @Accessor("dragonParts")
    Int2ObjectMap<PartEntity<?>> apoc_mobs$parts();
}

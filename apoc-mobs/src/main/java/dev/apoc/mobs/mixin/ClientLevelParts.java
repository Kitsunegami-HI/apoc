package dev.apoc.mobs.mixin;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import net.minecraft.client.multiplayer.ClientLevel;
import net.neoforged.neoforge.entity.PartEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** As {@link ServerLevelParts}, on a client; the field is NeoForge's. */
@Mixin(ClientLevel.class)
public interface ClientLevelParts {
    @Accessor(value = "partEntities", remap = false)
    Int2ObjectMap<PartEntity<?>> apoc_mobs$parts();
}

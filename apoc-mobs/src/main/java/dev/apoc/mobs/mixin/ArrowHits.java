package dev.apoc.mobs.mixin;

import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import javax.annotation.Nullable;
import net.minecraft.world.entity.projectile.AbstractArrow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Prior hits count against the arrow's remaining pierces even after it leaves those entities behind. */
@Mixin(AbstractArrow.class)
public interface ArrowHits {
    @Accessor("piercingIgnoreEntityIds")
    @Nullable IntOpenHashSet apoc_mobs$pierced();
}

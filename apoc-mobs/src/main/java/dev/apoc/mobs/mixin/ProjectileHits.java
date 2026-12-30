package dev.apoc.mobs.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Use the shot's own exclusions, including its owner and anyone it already pierced. */
@Mixin(Projectile.class)
public interface ProjectileHits {
    @Invoker("canHitEntity")
    boolean apoc_mobs$canHit(Entity entity);
}

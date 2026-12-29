package dev.apoc.ark.mixin.boat;

import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.projectile.AbstractArrow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Its own sound for striking something solid, and whether it already sticks in that. */
@Mixin(AbstractArrow.class)
public interface ArrowAccess {
    @Invoker("getHitGroundSoundEvent")
    SoundEvent apoc_ark$hitSound();

    @Accessor("inGround")
    boolean apoc_ark$inGround();
}

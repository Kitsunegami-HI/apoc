package dev.apoc.ark.mixin.boat;

import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.projectile.AbstractArrow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** An arrow can have its own sound for striking something solid. */
@Mixin(AbstractArrow.class)
public interface ArrowSound {
    @Invoker("getHitGroundSoundEvent")
    SoundEvent apoc_ark$hitSound();
}

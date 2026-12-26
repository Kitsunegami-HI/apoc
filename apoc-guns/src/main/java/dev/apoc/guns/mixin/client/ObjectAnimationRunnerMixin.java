package dev.apoc.guns.mixin.client;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.tacz.guns.api.client.animation.ObjectAnimation;
import com.tacz.guns.api.client.animation.ObjectAnimationRunner;
import dev.apoc.guns.client.Reloads;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** The clock an animation of the gun in the player's hands goes by, and the sounds in it: a reload's, as he reloads. */
@Mixin(value = ObjectAnimationRunner.class, remap = false)
abstract class ObjectAnimationRunnerMixin {
    @Shadow @Final private ObjectAnimation animation;

    @WrapMethod(method = "elapsedSinceLastUpdate")
    private long apoc_guns$reload(Operation<Long> original) {
        return Reloads.elapsed(animation.name, original.call());
    }
}

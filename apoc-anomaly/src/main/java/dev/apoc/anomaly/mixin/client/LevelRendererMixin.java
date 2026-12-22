package dev.apoc.anomaly.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.apoc.anomaly.client.SlowBubbleLook;
import dev.apoc.anomaly.field.SlowBubble;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(LevelRenderer.class)
abstract class LevelRendererMixin {
    /** What ticks only now and then, in a slow bubble, is seen to move all the while. */
    @ModifyVariable(method = "renderEntity", at = @At("HEAD"), argsOnly = true)
    private float apoc_anomaly$slow(float partialTick, Entity entity) {
        return SlowBubble.partial(entity, partialTick);
    }

    /** Rain and snow come no further down than a slow bubble. Not needed if something else draws them: they only fall through it then. */
    @WrapOperation(method = "renderSnowAndRain", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getHeight(Lnet/minecraft/world/level/levelgen/Heightmap$Types;II)I"), require = 0)
    private int apoc_anomaly$stopRain(Level level, Heightmap.Types type, int x, int z, Operation<Integer> height) {
        return Math.max(height.call(level, type, x, z), SlowBubbleLook.roof(level, x, z));
    }
}

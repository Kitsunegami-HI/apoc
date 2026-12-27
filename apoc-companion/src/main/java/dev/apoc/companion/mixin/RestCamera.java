package dev.apoc.companion.mixin;

import dev.apoc.companion.client.render.CompanyMotion;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
abstract class RestCamera {
    @Shadow protected abstract void setPosition(Vec3 pos);

    @Inject(method = "setup", at = @At("TAIL"))
    private void companion$rest(BlockGetter level, Entity entity, boolean third, boolean reverse, float pt, CallbackInfo ci) {
        if (third || !(entity instanceof Player p) || Minecraft.getInstance().player != p) return;
        float sit = CompanyMotion.seat(p, pt);
        if (sit > 0) setPosition(((Camera) (Object) this).getPosition().add(0, -.568 * sit, 0));
    }
}

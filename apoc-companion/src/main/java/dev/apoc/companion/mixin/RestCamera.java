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
    @Shadow protected abstract void setRotation(float yaw, float pitch, float roll);
    @Shadow protected abstract void setPosition(Vec3 pos);

    @Inject(method = "setup", at = @At("TAIL"))
    private void companion$rest(BlockGetter level, Entity entity, boolean third, boolean reverse, float pt, CallbackInfo ci) {
        if (!(entity instanceof Player p) || Minecraft.getInstance().player != p) return;
        float w = dev.apoc.companion.client.render.TenderMotion.reclining(p, pt);
        if (w > 0) {
            var cam = (Camera) (Object) this;
            if (!third) {
                setPosition(cam.getPosition().lerp(p.getPosition(pt).add(0, .58, -.035), w));
                return;
            }
            var f = Vec3.directionFromRotation(0, net.minecraft.util.Mth.rotLerp(pt, p.yBodyRotO, p.yBodyRot));
            var side = new Vec3(f.z, 0, -f.x);
            var center = p.getPosition(pt).add(side.scale(.55)).add(f.scale(.22)).add(0, .51, 0);
            var aim = center.add(f.scale(reverse ? .75 : -1.12)).add(side.scale(reverse ? 1.26 : -.39)).add(0, 2.29, 0);
            var eye = cam.getPosition().lerp(aim, w);
            var clip = level.clip(new net.minecraft.world.level.ClipContext(center, eye,
                    net.minecraft.world.level.ClipContext.Block.VISUAL,
                    net.minecraft.world.level.ClipContext.Fluid.NONE, p));
            if (clip.getType() != net.minecraft.world.phys.HitResult.Type.MISS)
                eye = clip.getLocation().add(center.subtract(eye).normalize().scale(.16));
            var d = center.subtract(eye);
            if (d.length() < .74) return;
            setPosition(eye);
            setRotation(net.minecraft.util.Mth.rotLerp(w, cam.getYRot(), (float) Math.toDegrees(Math.atan2(-d.x, d.z))),
                    net.minecraft.util.Mth.lerp(w, cam.getXRot(), (float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance()))), 0);
            return;
        }
        if (third) {
            var view = dev.apoc.companion.client.render.DuetMotion.view(p,(Camera)(Object)this,reverse,pt);
            if (view != null) {
                setPosition(view.eye());
                setRotation(view.yaw(),view.pitch(),0);
            }
            return;
        }
        float sit = CompanyMotion.seat(p, pt);
        if (sit > 0) setPosition(((Camera) (Object) this).getPosition().add(0, -.568 * sit, 0));
    }
}

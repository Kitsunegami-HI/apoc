package dev.apoc.fx.mixin;

import dev.apoc.fx.client.CameraDirector;
import dev.apoc.fx.client.CameraView;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The one place a camera shot moves the camera: after vanilla has set it up for the frame. */
@Mixin(Camera.class)
public abstract class CameraMixin {
    @Shadow
    private boolean detached;

    @Shadow
    protected abstract void setPosition(Vec3 pos);

    @Shadow
    protected abstract void setRotation(float yRot, float xRot);

    @Shadow
    public abstract Vec3 getPosition();

    @Shadow
    public abstract float getYRot();

    @Shadow
    public abstract float getXRot();

    @Inject(method = "setup", at = @At("TAIL"))
    private void apoc_fx$cameraShot(BlockGetter level, Entity entity, boolean detached, boolean mirrored, float partialTick, CallbackInfo ci) {
        CameraView.Result r = CameraView.apply(entity, new CameraDirector.Pose(getPosition(), getYRot(), getXRot()), partialTick);
        if (r == null) return;
        setPosition(r.pose().pos());
        setRotation(r.pose().yaw(), r.pose().pitch());
        this.detached = r.away();
    }
}

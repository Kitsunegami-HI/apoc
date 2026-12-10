package dev.apoc.facility.client.weapon;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.military.FixedWeaponBlock;
import dev.apoc.facility.weapon.GunSeat;
import dev.apoc.facility.weapon.MachineGun;
import dev.apoc.facility.weapon.MachineGunBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.model.data.ModelData;

/**
 * The gun of a heavy machine gun, on the mount its block draws: it points where whoever mans it looks, and stays as they
 * left it. A broken one's is the block's to draw.
 */
public class MachineGunRenderer implements BlockEntityRenderer<MachineGunBlockEntity> {
    /** Pointing north, as the block's models do; it turns about {@link MachineGun#PIVOT}. */
    static final ModelResourceLocation GUN = ModelResourceLocation.standalone(ApocFacility.id("block/heavy_machine_gun_gun"));
    /** How far a round drives it back, in blocks. */
    private static final float RECOIL = 0.08F;
    /** How high over its barrel's line its sights reach, in blocks: the model's. */
    private static final double SIGHTS = 5.5 / 16;

    public MachineGunRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(MachineGunBlockEntity gun, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        BlockState state = gun.getBlockState();
        if (state.getValue(FixedWeaponBlock.BROKEN)) return;
        GunSeat seat = gun.seat();
        Entity gunner = seat == null ? null : seat.getFirstPassenger();
        if (gunner != null) gun.point(seat.arcYaw(gunner.getViewYRot(partialTick)), GunSeat.arcPitch(gunner.getViewXRot(partialTick)));
        pose.pushPose();
        Vec3 at = MachineGun.PIVOT.add(gunner == null ? Vec3.ZERO : lowered(seat, gunner, partialTick));
        pose.translate(at.x, at.y, at.z);
        pose.mulPose(Axis.YP.rotationDegrees(180 - gun.yaw()));
        pose.mulPose(Axis.XP.rotationDegrees(-gun.pitch()));
        pose.translate(-MachineGun.PIVOT.x, -MachineGun.PIVOT.y, -MachineGun.PIVOT.z + RECOIL * gun.recoil(partialTick));
        Minecraft mc = Minecraft.getInstance();
        mc.getBlockRenderer().getModelRenderer().renderModel(pose.last(), buffers.getBuffer(Sheets.cutoutBlockSheet()), state,
                mc.getModelManager().getModel(GUN), 1, 1, 1, light, overlay, ModelData.EMPTY, null);
        pose.popPose();
    }

    /**
     * How far from where it is the gun is drawn for whoever mans it, in first person: down, as far as it would be in the
     * way of what they look at. They see over it however far down they look; from where they stand, it turns into view.
     */
    static Vec3 lowered(GunSeat seat, Entity gunner, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (gunner != mc.getCameraEntity() || !mc.options.getCameraType().isFirstPerson()) return Vec3.ZERO;
        Vec3 up = Vec3.directionFromRotation(GunSeat.arcPitch(gunner.getViewXRot(partialTick)) - 90, seat.arcYaw(gunner.getViewYRot(partialTick)));
        double over = mc.gameRenderer.getMainCamera().getPosition().subtract(Vec3.atLowerCornerOf(seat.gun()).add(MachineGun.PIVOT)).dot(up);
        return up.scale(Math.min(0, over - SIGHTS));
    }

    /** It reaches out of its block. */
    @Override
    public AABB getRenderBoundingBox(MachineGunBlockEntity gun) {
        Vec3 at = Vec3.atLowerCornerOf(gun.getBlockPos()).add(MachineGun.PIVOT);
        return new AABB(at, at).inflate(MachineGun.BARREL + 0.5);
    }

    /** As far as its mount is seen, nearly. */
    @Override
    public int getViewDistance() {
        return 128;
    }
}

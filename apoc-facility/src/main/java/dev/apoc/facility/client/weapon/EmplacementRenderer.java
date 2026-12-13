package dev.apoc.facility.client.weapon;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.military.FixedWeaponBlock;
import dev.apoc.facility.weapon.EmplacementBlockEntity;
import dev.apoc.facility.weapon.EmplacementKind;
import dev.apoc.facility.weapon.EmplacementSeat;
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

/** Renders the traversing/elevating gun or mortar tube for {@link EmplacementBlockEntity}. */
public class EmplacementRenderer implements BlockEntityRenderer<EmplacementBlockEntity> {
    public static final ModelResourceLocation GRENADE_GUN = ModelResourceLocation.standalone(ApocFacility.id("block/grenade_launcher_gun"));
    public static final ModelResourceLocation MORTAR_TUBE = ModelResourceLocation.standalone(ApocFacility.id("block/mortar_tube"));
    public static final ModelResourceLocation RECOILLESS_GUN = ModelResourceLocation.standalone(ApocFacility.id("block/recoilless_rifle_gun"));

    public EmplacementRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(
            EmplacementBlockEntity be, float partialTick, PoseStack pose,
            MultiBufferSource buffers, int light, int overlay) {
        BlockState state = be.getBlockState();
        if (state.getValue(FixedWeaponBlock.BROKEN)) return;

        EmplacementKind kind = be.kind();
        EmplacementSeat seat = be.seat();
        Entity gunner = seat == null ? null : seat.getFirstPassenger();
        if (gunner != null) {
            be.point(seat.arcYaw(gunner.getViewYRot(partialTick)),
                    EmplacementSeat.aimPitch(kind, gunner.getViewXRot(partialTick)));
        }

        Vec3 pivot = kind.pivot();
        Vec3 at = pivot.add(gunner == null || kind.sights() <= 0.0 ? Vec3.ZERO : lowered(seat, kind, gunner, partialTick));
        float recoilDistance = switch (kind) {
            case GRENADE_LAUNCHER -> 0.10F;
            case MORTAR -> 0.08F;
            case RECOILLESS_RIFLE -> 0.16F;
        };

        pose.pushPose();
        pose.translate(at.x, at.y, at.z);
        pose.mulPose(Axis.YP.rotationDegrees(180.0F - be.yaw()));
        pose.mulPose(Axis.XP.rotationDegrees(-be.pitch()));
        pose.translate(-pivot.x, -pivot.y, -pivot.z + recoilDistance * be.recoil(partialTick));

        ModelResourceLocation modelId = switch (kind) {
            case GRENADE_LAUNCHER -> GRENADE_GUN;
            case MORTAR -> MORTAR_TUBE;
            case RECOILLESS_RIFLE -> RECOILLESS_GUN;
        };
        Minecraft mc = Minecraft.getInstance();
        mc.getBlockRenderer().getModelRenderer().renderModel(
                pose.last(), buffers.getBuffer(Sheets.cutoutBlockSheet()), state,
                mc.getModelManager().getModel(modelId), 1.0F, 1.0F, 1.0F, light, overlay, ModelData.EMPTY, null);
        pose.popPose();
    }

    private static Vec3 lowered(EmplacementSeat seat, EmplacementKind kind, Entity gunner, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (gunner != mc.getCameraEntity() || !mc.options.getCameraType().isFirstPerson()) return Vec3.ZERO;
        Vec3 up = Vec3.directionFromRotation(
                EmplacementSeat.clampPitch(kind, gunner.getViewXRot(partialTick)) - 90.0F,
                seat.arcYaw(gunner.getViewYRot(partialTick)));
        double over = mc.gameRenderer.getMainCamera().getPosition()
                .subtract(Vec3.atLowerCornerOf(seat.gun()).add(kind.pivot())).dot(up);
        return up.scale(Math.min(0.0, over - kind.sights()));
    }

    @Override
    public AABB getRenderBoundingBox(EmplacementBlockEntity be) {
        Vec3 at = Vec3.atLowerCornerOf(be.getBlockPos()).add(be.kind().pivot());
        return new AABB(at, at).inflate(be.kind().barrel() + 0.8);
    }

    @Override
    public int getViewDistance() {
        return 128;
    }
}

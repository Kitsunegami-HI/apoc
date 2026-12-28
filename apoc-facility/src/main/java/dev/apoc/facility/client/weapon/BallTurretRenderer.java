package dev.apoc.facility.client.weapon;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.weapon.BallTurretBlock;
import dev.apoc.facility.weapon.BallTurretBlockEntity;
import dev.apoc.facility.weapon.BallTurretSeat;
import dev.apoc.facility.weapon.BallTurretWeapon;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.client.RenderTypeHelper;
import net.neoforged.neoforge.client.model.data.ModelData;

/** Renders the static Ark ball turret mount, yaw-rotating cockpit sphere, and pitching alternating twin barrels. */
public class BallTurretRenderer implements BlockEntityRenderer<BallTurretBlockEntity> {
    public static final ModelResourceLocation BASE_UPRIGHT = standalone("block/ark_aa_turret_base");
    public static final ModelResourceLocation BASE_UNDERSLUNG = standalone("block/ark_aa_turret_underslung_base");
    public static final ModelResourceLocation BALL_UPRIGHT = standalone("block/ark_aa_turret_ball");
    public static final ModelResourceLocation BALL_UNDERSLUNG = standalone("block/ark_aa_turret_underslung_ball");
    public static final ModelResourceLocation SEAT = standalone("block/ark_aa_turret_seat");
    public static final ModelResourceLocation GLASS_UPRIGHT = standalone("block/ark_aa_turret_glass");
    public static final ModelResourceLocation GLASS_UNDERSLUNG = standalone("block/ark_aa_turret_underslung_glass");
    public static final ModelResourceLocation TRUNNION = standalone("block/ark_aa_turret_trunnion");
    public static final ModelResourceLocation BARREL_L = standalone("block/ark_aa_turret_barrel_l");
    public static final ModelResourceLocation BARREL_R = standalone("block/ark_aa_turret_barrel_r");

    private static final float RECOIL = 0.14F;

    public BallTurretRenderer(BlockEntityRendererProvider.Context context) {}

    private static ModelResourceLocation standalone(String path) {
        return ModelResourceLocation.standalone(ApocFacility.id(path));
    }

    @Override
    public void render(
            BallTurretBlockEntity be, float partialTick, PoseStack pose,
            MultiBufferSource buffers, int light, int overlay) {
        BlockState state = be.getBlockState();
        boolean hanging = be.hanging();
        BallTurretSeat seat = be.seat();
        Entity gunner = seat == null ? null : seat.getFirstPassenger();
        if (gunner != null) {
            be.point(gunner.getViewYRot(partialTick), BallTurretSeat.clampPitch(gunner.getViewXRot(partialTick), hanging));
        } else if (be.isPointed()) {
            be.resetAim();
        }

        Minecraft mc = Minecraft.getInstance();
        ModelManager models = mc.getModelManager();
        ModelBlockRenderer blockRenderer = mc.getBlockRenderer().getModelRenderer();
        float mountYaw = state.getValue(BallTurretBlock.FACING).toYRot();
        float aimYaw = be.yaw();
        float aimPitch = be.pitch();

        // 1. Static base ring / hull collar aligned to block facing
        pose.pushPose();
        pose.translate(BallTurretWeapon.PIVOT.x, BallTurretWeapon.PIVOT.y, BallTurretWeapon.PIVOT.z);
        pose.mulPose(Axis.YP.rotationDegrees(180.0F - mountYaw));
        pose.translate(-BallTurretWeapon.PIVOT.x, -BallTurretWeapon.PIVOT.y, -BallTurretWeapon.PIVOT.z);
        draw(blockRenderer, pose, buffers, state, models.getModel(hanging ? BASE_UNDERSLUNG : BASE_UPRIGHT), light, overlay);
        pose.popPose();

        // The seat turns with the cockpit. Keep the ventral sight clear when looking straight down.
        pose.pushPose();
        pose.translate(BallTurretWeapon.PIVOT.x, BallTurretWeapon.PIVOT.y, BallTurretWeapon.PIVOT.z);
        pose.mulPose(Axis.YP.rotationDegrees(180.0F - aimYaw));
        pose.translate(-BallTurretWeapon.PIVOT.x, -BallTurretWeapon.PIVOT.y, -BallTurretWeapon.PIVOT.z);
        draw(blockRenderer, pose, buffers, state, models.getModel(hanging ? BALL_UNDERSLUNG : BALL_UPRIGHT), light, overlay);
        boolean inside = gunner != null && gunner == mc.getCameraEntity() && mc.options.getCameraType().isFirstPerson();
        if (!inside) {
            draw(blockRenderer, pose, buffers, state, models.getModel(SEAT), light, overlay);
        }

        // Pitch about the shared pivot. The kit mesh already reaches the muzzle in item and world space.
        pose.pushPose();
        pose.translate(BallTurretWeapon.PIVOT.x, BallTurretWeapon.PIVOT.y, BallTurretWeapon.PIVOT.z);
        pose.mulPose(Axis.XP.rotationDegrees(-aimPitch));

        pose.pushPose();
        pose.translate(-BallTurretWeapon.PIVOT.x, -BallTurretWeapon.PIVOT.y, -BallTurretWeapon.PIVOT.z);
        draw(blockRenderer, pose, buffers, state, models.getModel(TRUNNION), light, overlay);
        pose.popPose();

        renderBarrel(blockRenderer, pose, buffers, state, models.getModel(BARREL_L), be.recoil(true, partialTick), light, overlay);
        renderBarrel(blockRenderer, pose, buffers, state, models.getModel(BARREL_R), be.recoil(false, partialTick), light, overlay);

        pose.popPose();

        // Submit the single outer visor last, after all solid geometry.
        if (!inside) {
            draw(blockRenderer, pose, buffers, state, models.getModel(hanging ? GLASS_UNDERSLUNG : GLASS_UPRIGHT), light, overlay);
        }
        pose.popPose();
    }

    private static void renderBarrel(
            ModelBlockRenderer renderer, PoseStack pose, MultiBufferSource buffers,
            BlockState state, BakedModel model, float recoil, int light, int overlay) {
        pose.pushPose();
        pose.translate(
                -BallTurretWeapon.PIVOT.x,
                -BallTurretWeapon.PIVOT.y,
                -BallTurretWeapon.PIVOT.z + RECOIL * recoil);
        draw(renderer, pose, buffers, state, model, light, overlay);
        pose.popPose();
    }

    private static void draw(
            ModelBlockRenderer renderer, PoseStack pose, MultiBufferSource buffers,
            BlockState state, BakedModel model, int light, int overlay) {
        RandomSource random = RandomSource.create(42L);
        for (RenderType chunkType : model.getRenderTypes(state, random, ModelData.EMPTY)) {
            RenderType entityType = RenderTypeHelper.getEntityRenderType(chunkType, false);
            renderer.renderModel(
                    pose.last(), buffers.getBuffer(entityType), state, model,
                    1.0F, 1.0F, 1.0F, light, overlay, ModelData.EMPTY, chunkType);
        }
    }

    @Override
    public AABB getRenderBoundingBox(BallTurretBlockEntity be) {
        return new AABB(be.getBlockPos()).inflate(3.0);
    }

    @Override
    public int getViewDistance() {
        return 160;
    }
}

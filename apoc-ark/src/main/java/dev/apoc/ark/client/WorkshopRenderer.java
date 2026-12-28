package dev.apoc.ark.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.block.ArkBlocks;
import dev.apoc.ark.cabin.WorkshopDrive;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.RenderTypeHelper;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.data.ModelData;

/** The belt indexes only with the ram clear. All moving pieces share the solid atlas and one light sample. */
@EventBusSubscriber(modid = ApocArk.MODID, value = Dist.CLIENT)
public final class WorkshopRenderer implements BlockEntityRenderer<WorkshopDrive.Motor> {
    private static final ModelResourceLocation TREADS = part("treads"), RAM = part("ram"), SEALER = part("sealer"),
            ROUNDS = part("rounds"), PARCEL = part("parcel");

    private static ModelResourceLocation part(String name) {
        return ModelResourceLocation.standalone(ApocArk.id("block/workshop_" + name));
    }

    @SubscribeEvent static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(ArkBlocks.WORKSHOP_MOTOR.get(), ctx -> new WorkshopRenderer());
    }

    @SubscribeEvent static void models(ModelEvent.RegisterAdditional event) {
        event.register(TREADS);
        event.register(RAM);
        event.register(SEALER);
        event.register(ROUNDS);
        event.register(PARCEL);
    }

    @Override public int getViewDistance() { return 24; }

    @Override public AABB getRenderBoundingBox(WorkshopDrive.Motor motor) {
        var pos = motor.getBlockPos();
        return new AABB(pos).inflate(1, 0, 0).expandTowards(0, 1, 0);
    }

    private static float ease(float t, float from, float to) {
        float u = Mth.clamp((t - from) / (to - from), 0, 1);
        return u * u * (3 - 2 * u);
    }

    @Override public void render(WorkshopDrive.Motor motor, float partial, PoseStack pose, MultiBufferSource buffers,
                                 int light, int overlay) {
        if (motor.getLevel() == null) return;
        var state = motor.getBlockState();
        boolean ammo = state.getValue(WorkshopDrive.AMMO);
        float t = motor.cycle(partial);
        float stroke = ease(t, .03f, .20f) - ease(t, .29f, .49f);
        float feed = 20 * ease(t, .51f, .99f);
        int local = LevelRenderer.getLightColor(motor.getLevel(), motor.getBlockPos().above());
        var out = buffers.getBuffer(RenderTypeHelper.getEntityRenderType(RenderType.solid(), false));
        var cargo = ammo ? ROUNDS : PARCEL;
        pose.pushPose();
        pose.translate(-1, 0, 0);
        draw(TREADS, 4 - feed % 4, 0, pose, out, state, local, overlay);
        draw(ammo ? RAM : SEALER, 0, 1.15f - (ammo ? 1.85f : 2.73f) * stroke, pose, out, state, local, overlay);
        draw(cargo, -feed, 0, pose, out, state, local, overlay);
        draw(cargo, 20 - feed, 0, pose, out, state, local, overlay);
        pose.popPose();
    }

    private static void draw(ModelResourceLocation id, float x, float y, PoseStack pose, VertexConsumer out,
                             BlockState state, int light, int overlay) {
        var mc = Minecraft.getInstance();
        var model = mc.getModelManager().getModel(id);
        pose.pushPose();
        pose.translate(x / 16, y / 16, 0);
        mc.getBlockRenderer().getModelRenderer().renderModel(pose.last(), out, state, model, 1, 1, 1, light, overlay,
                ModelData.EMPTY, RenderType.solid());
        pose.popPose();
    }
}

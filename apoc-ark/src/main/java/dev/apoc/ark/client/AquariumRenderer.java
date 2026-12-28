package dev.apoc.ark.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.block.Aquarium;
import dev.apoc.ark.block.ArkBlocks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.RenderTypeHelper;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.data.ModelData;

/** Two schools on offset elliptical paths, with independent tail strokes. Only visible on the bath deck. */
@EventBusSubscriber(modid = ApocArk.MODID, value = Dist.CLIENT)
public final class AquariumRenderer implements BlockEntityRenderer<Aquarium.Display> {
    private static final ModelResourceLocation FISH = ModelResourceLocation.standalone(ApocArk.id("block/bath_fish"));
    private static final ModelResourceLocation FIN = ModelResourceLocation.standalone(ApocArk.id("block/bath_fin"));

    @SubscribeEvent static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(ArkBlocks.AQUARIUM_DISPLAY.get(), ctx -> new AquariumRenderer());
    }

    @SubscribeEvent static void models(ModelEvent.RegisterAdditional event) {
        event.register(FISH);
        event.register(FIN);
    }

    @Override public int getViewDistance() { return 20; }

    @Override public AABB getRenderBoundingBox(Aquarium.Display tank) {
        return new AABB(tank.getBlockPos()).inflate(4, 0, 0).expandTowards(0, 4, 1);
    }

    @Override public void render(Aquarium.Display tank, float partial, PoseStack pose, MultiBufferSource buffers,
                                 int light, int overlay) {
        if (tank.getLevel() == null) return;
        var state = tank.getBlockState();
        var consumer = buffers.getBuffer(RenderTypeHelper.getEntityRenderType(RenderType.solid(), false));
        double time = (tank.getLevel().getGameTime() % 24000 + partial) * (Math.PI * 2 / 24000);
        for (int i = 0; i < 8; i++) {
            double t = time * (i < 4 ? 45 : -52) + (i % 4) * 1.57 + i * .072;
            double wave = time * 940 + i * 2.3;
            float size = .81f + .10f * (i % 3);
            pose.pushPose();
            pose.translate(.5 + 3.18 * Math.sin(t), 2.46 + i * .24 + .16 * Math.sin(t * 2 + i),
                    .72 + .22 * Math.cos(t));
            pose.mulPose(Axis.YP.rotation((float)Math.atan2(.22 * Math.sin(t), 3.18 * Math.cos(t))
                    + (i < 4 ? 0 : (float)Math.PI) + .066f * (float)Math.sin(wave)));
            pose.scale(size, size, size);
            part(FISH, state, pose, consumer, light, overlay);
            pose.translate(-.21, 0, 0);
            pose.mulPose(Axis.YP.rotation(.54f * (float)Math.sin(wave - .6)));
            part(FIN, state, pose, consumer, light, overlay);
            pose.popPose();
        }
    }

    private static void part(ModelResourceLocation id, BlockState state, PoseStack pose, VertexConsumer consumer, int light, int overlay) {
        var mc = Minecraft.getInstance();
        mc.getBlockRenderer().getModelRenderer().renderModel(pose.last(), consumer, state, mc.getModelManager().getModel(id),
                1, 1, 1, light, overlay, ModelData.EMPTY, RenderType.solid());
    }
}

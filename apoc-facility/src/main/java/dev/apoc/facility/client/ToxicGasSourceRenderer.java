package dev.apoc.facility.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityBlocks;
import dev.apoc.facility.gas.ToxicGasSourceBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/** Renders a pale grey-green wireframe box for builders holding a toxic gas source in creative mode. */
@EventBusSubscriber(modid = ApocFacility.MODID, value = Dist.CLIENT)
public final class ToxicGasSourceRenderer implements BlockEntityRenderer<ToxicGasSourceBlockEntity> {
    @SubscribeEvent
    static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(
                FacilityBlocks.TOXIC_GAS_SOURCE_ENTITY.get(), context -> new ToxicGasSourceRenderer());
    }

    @Override
    public void render(
            ToxicGasSourceBlockEntity source,
            float partialTick,
            PoseStack pose,
            MultiBufferSource buffers,
            int light,
            int overlay) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || !player.isCreative() || !player.isHolding(source.getBlockState().getBlock().asItem())) return;
        LevelRenderer.renderLineBox(
                pose, buffers.getBuffer(RenderType.lines()),
                0.15, 0.15, 0.15, 0.85, 0.85, 0.85,
                0.56f, 0.72f, 0.45f, 1.0f);
    }
}

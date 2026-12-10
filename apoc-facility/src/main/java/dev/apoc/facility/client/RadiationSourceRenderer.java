package dev.apoc.facility.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityBlocks;
import dev.apoc.facility.radiation.RadiationSourceBlockEntity;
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

/** A radiation source, as a yellow box, to whoever builds with them: in creative mode, one in hand. Nobody else sees it. */
@EventBusSubscriber(modid = ApocFacility.MODID, value = Dist.CLIENT)
public final class RadiationSourceRenderer implements BlockEntityRenderer<RadiationSourceBlockEntity> {
    @SubscribeEvent
    static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(FacilityBlocks.RADIATION_SOURCE_ENTITY.get(), context -> new RadiationSourceRenderer());
    }

    @Override
    public void render(RadiationSourceBlockEntity source, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || !player.isCreative() || !player.isHolding(source.getBlockState().getBlock().asItem())) return;
        LevelRenderer.renderLineBox(pose, buffers.getBuffer(RenderType.lines()), 0.15, 0.15, 0.15, 0.85, 0.85, 0.85, 1, 0.85f, 0, 1);
    }
}

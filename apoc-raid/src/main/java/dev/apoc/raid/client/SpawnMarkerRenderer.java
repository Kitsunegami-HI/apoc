package dev.apoc.raid.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.apoc.raid.director.SpawnMarkerBlockEntity;
import dev.apoc.raid.director.SpawnMarkers;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;

/** A spawn marker, as a red box, to whoever builds with them: in creative mode, one in hand. */
public class SpawnMarkerRenderer implements BlockEntityRenderer<SpawnMarkerBlockEntity> {
    @Override
    public void render(SpawnMarkerBlockEntity marker, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || !player.isCreative() || !player.isHolding(SpawnMarkers.ITEM.get())) return;
        LevelRenderer.renderLineBox(pose, buffers.getBuffer(RenderType.lines()), 0.15, 0.15, 0.15, 0.85, 0.85, 0.85, 1, 0.15f, 0.15f, 1);
    }
}

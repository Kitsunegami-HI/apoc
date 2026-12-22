package dev.apoc.anomaly.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.apoc.anomaly.marker.AnomalyMarkerBlockEntity;
import dev.apoc.anomaly.marker.MarkerBlock;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.core.Direction;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.entity.BlockEntity;

/** A marker as a box of its colour, with a bar the way it faces, to whoever builds with them: in creative mode, one in hand. */
final class MarkerRenderer<T extends BlockEntity> implements BlockEntityRenderer<T> {
    private final Supplier<? extends Item> item;
    private final float red, green, blue;

    MarkerRenderer(Supplier<? extends Item> item, float red, float green, float blue) {
        this.item = item;
        this.red = red;
        this.green = green;
        this.blue = blue;
    }

    @Override
    public void render(T marker, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || !player.isCreative() || !player.isHolding(item.get())) return;
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        LevelRenderer.renderLineBox(pose, lines, 0.15, 0.15, 0.15, 0.85, 0.85, 0.85, red, green, blue, 1);
        if (!(marker instanceof AnomalyMarkerBlockEntity)) return;
        Direction facing = marker.getBlockState().getValue(MarkerBlock.FACING);
        double x = 0.5 + facing.getStepX() * 0.35, z = 0.5 + facing.getStepZ() * 0.35;
        LevelRenderer.renderLineBox(pose, lines, x - 0.08, 0.42, z - 0.08, x + 0.08, 0.58, z + 0.08, red, green, blue, 1);
    }
}

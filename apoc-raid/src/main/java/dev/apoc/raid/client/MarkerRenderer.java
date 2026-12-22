package dev.apoc.raid.client;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.entity.BlockEntity;

/** A marker (a spawn marker, a nest marker), as a box of its colour, to whoever builds with them: in creative mode, one in hand. */
public class MarkerRenderer<T extends BlockEntity> implements BlockEntityRenderer<T> {
    private final Supplier<? extends Item> item;
    private final float red, green, blue;

    public MarkerRenderer(Supplier<? extends Item> item, float red, float green, float blue) {
        this.item = item;
        this.red = red;
        this.green = green;
        this.blue = blue;
    }

    @Override
    public void render(T marker, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || !player.isCreative() || !player.isHolding(item.get())) return;
        LevelRenderer.renderLineBox(pose, buffers.getBuffer(RenderType.lines()), 0.15, 0.15, 0.15, 0.85, 0.85, 0.85, red, green, blue, 1);
    }
}

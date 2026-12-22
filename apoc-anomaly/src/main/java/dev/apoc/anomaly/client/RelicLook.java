package dev.apoc.anomaly.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/**
 * How a relic looks: drawn by code, of {@link Solids}, wherever an item is (in hand, lying, in a slot). The pose is at its
 * middle, and a distance of 1 is as large as it may be.
 */
@FunctionalInterface
public interface RelicLook {
    /** @param seconds a clock that does not stop, for what turns and glows */
    void draw(ItemStack stack, ItemDisplayContext context, float seconds, PoseStack pose, MultiBufferSource buffers, int light);
}

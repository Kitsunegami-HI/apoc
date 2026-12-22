package dev.apoc.anomaly.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.apoc.anomaly.relic.RelicItem;
import dev.apoc.anomaly.relic.RelicItems;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;

/** The relics' looks. Each item's model is {@code "parent": "apoc_anomaly:item/relic"}, which has it drawn here. */
final class RelicLooks {
    private static final Map<Supplier<RelicItem>, RelicLook> LOOKS = new LinkedHashMap<>();
    /** How much of a block a relic is across, at most. */
    private static final float HALF = 0.42f;

    static {
        LOOKS.put(RelicItems.GLOW_ICOSAHEDRON, icosahedron());
        LOOKS.put(RelicItems.CALLING_RING, RelicBodies.callingRing());
        LOOKS.put(RelicItems.HUSH_POLYHEDRON, RelicBodies.hushPolyhedron());
        LOOKS.put(RelicItems.EVERGREEN_SPIRAL, RelicBodies.evergreenSpiral());
        LOOKS.put(RelicItems.INVERTED_TOP, RelicBodies.invertedTop());
        LOOKS.put(RelicItems.THUNDER_CORE, RelicBodies.thunderCore());
        LOOKS.put(RelicItems.SEEKING_CONE, new SeekerLook());
        LOOKS.put(RelicItems.THERMOSTATIC_PRISM, RelicBodies.thermostaticPrism());
        LOOKS.put(RelicItems.ZERO_CRYSTAL, RelicBodies.zeroCrystal());
        LOOKS.put(RelicItems.BOTTLED_CLOUD, BottledCloudLook.make());
    }

    private RelicLooks() {}

    static void register(RegisterClientExtensionsEvent event) {
        BlockEntityWithoutLevelRenderer drawer = new BlockEntityWithoutLevelRenderer(Minecraft.getInstance().getBlockEntityRenderDispatcher(), Minecraft.getInstance().getEntityModels()) {
            @Override
            public void renderByItem(ItemStack stack, ItemDisplayContext context, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
                for (Map.Entry<Supplier<RelicItem>, RelicLook> e : LOOKS.entrySet()) {
                    if (!stack.is(e.getKey().get())) continue;
                    pose.pushPose();
                    pose.translate(0.5, 0.5, 0.5);
                    pose.scale(HALF, HALF, HALF);
                    // Wraps round after an hour or so, unnoticed: floats are too coarse long before a day is out.
                    e.getValue().draw(stack, context, (net.minecraft.Util.getMillis() % 3_600_000L) / 1000f, pose, buffers, light);
                    pose.popPose();
                    return;
                }
            }
        };
        IClientItemExtensions drawn = new IClientItemExtensions() {
            @Override
            public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                return drawer;
            }
        };
        LOOKS.keySet().forEach(item -> event.registerItem(drawn, item.get()));
    }

    /** 辉光二十面体: a heart that glows and beats, in a cage of dark bronze, under faces of thin green glass. */
    private static RelicLook icosahedron() {
        Solids.Solid body = Solids.icosahedron().scaled(0.95f), cage = Solids.icosahedron().edges(0.075f), heart = Solids.icosahedron();
        return (stack, context, seconds, pose, buffers, light) -> {
            float beat = 0.5f + 0.5f * Mth.sin(seconds * 1.7f);
            pose.mulPose(Axis.YP.rotationDegrees(seconds * 24));
            pose.mulPose(Axis.XP.rotationDegrees(18));
            Solids.draw(cage, pose, buffers.getBuffer(Solids.SOLID), 0xFF6A5A3C, light);
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(-seconds * 60));
            pose.mulPose(Axis.ZP.rotationDegrees(seconds * 31));
            float size = 0.42f + 0.06f * beat;
            pose.scale(size, size, size);
            Solids.draw(heart, pose, buffers.getBuffer(Solids.GLOW), 0xFFB8FFD0, 0.45f, LightTexture.FULL_BRIGHT);
            pose.popPose();
            Solids.draw(body, pose, buffers.getBuffer(Solids.GLOW), (0x46 + (int) (beat * 0x20)) << 24 | 0x4CFF9A, 0.7f, LightTexture.FULL_BRIGHT);
        };
    }
}

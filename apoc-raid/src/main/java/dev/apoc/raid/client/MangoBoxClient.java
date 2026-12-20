package dev.apoc.raid.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.collectible.Collectibles;
import dev.apoc.raid.collectible.MangoBoxStealth;
import dev.apoc.raid.collectible.RipeMangoBoxBlock;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;

/**
 * Client visuals for the Ripe Mango Cardboard Box: replaces the entire player model with the 2-block-tall cardboard
 * carton in third-person and other players' views, and renders a cardboard peephole eye-slit overlay in first-person.
 */
@EventBusSubscriber(modid = ApocRaid.MODID, value = Dist.CLIENT)
public final class MangoBoxClient {
    private MangoBoxClient() {}

    @SubscribeEvent
    static void onRenderPlayer(RenderPlayerEvent.Pre event) {
        Player player = event.getEntity();
        if (!MangoBoxStealth.wearing(player)) return;
        event.setCanceled(true);

        PoseStack pose = event.getPoseStack();
        float pt = event.getPartialTick();
        float bodyRot = Mth.rotLerp(pt, player.yBodyRotO, player.yBodyRot);
        float age = player.tickCount + pt;
        float speed = player.walkAnimation.speed(pt);
        float walkPos = player.walkAnimation.position(pt);

        BlockState lower = Collectibles.RIPE_MANGO_BOX_BLOCK.get().defaultBlockState()
                .setValue(RipeMangoBoxBlock.FACING, Direction.NORTH)
                .setValue(RipeMangoBoxBlock.HALF, DoubleBlockHalf.LOWER);
        BlockState upper = lower.setValue(RipeMangoBoxBlock.HALF, DoubleBlockHalf.UPPER);

        BlockRenderDispatcher dispatcher = Minecraft.getInstance().getBlockRenderer();
        pose.pushPose();
        // Orient the front face ("完熟芒果") with the player's body direction.
        pose.mulPose(Axis.YP.rotationDegrees(180.0f - bodyRot));
        if (player.isCrouching()) {
            // Subtle nervous Bocchi tremble while hiding inside the carton.
            float shiver = Mth.sin(age * 1.9f) * 0.012f;
            pose.translate(shiver, -0.12f, 0);
            pose.scale(1.0f, 0.92f, 1.0f);
        } else if (speed > 0.05f) {
            // Gentle waddle when walking in the 2-block carton.
            pose.mulPose(Axis.ZP.rotationDegrees(Mth.sin(walkPos * 0.9f) * speed * 3.0f));
        }

        pose.translate(-0.5, 0.0, -0.5);
        dispatcher.renderSingleBlock(lower, pose, event.getMultiBufferSource(), event.getPackedLight(), OverlayTexture.NO_OVERLAY);
        pose.translate(0.0, 1.0, 0.0);
        dispatcher.renderSingleBlock(upper, pose, event.getMultiBufferSource(), event.getPackedLight(), OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }

    /** First-person cardboard peephole slit so the wearer feels tucked inside the carton while keeping clear sightlines. */
    public static void renderHudOverlay(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !mc.options.getCameraType().isFirstPerson() || mc.options.hideGui) return;
        if (!MangoBoxStealth.wearing(mc.player)) return;
        int w = graphics.guiWidth();
        int h = graphics.guiHeight();
        int topBand = (int) (h * 0.24f);
        int bottomStart = (int) (h * 0.74f);
        int sideBand = (int) (w * 0.07f);
        int kraft = 0xE63B2816;
        int trim = 0xFF6B4A2B;
        graphics.fill(0, 0, w, topBand, kraft);
        graphics.fill(0, bottomStart, w, h, kraft);
        graphics.fill(0, topBand, sideBand, bottomStart, kraft);
        graphics.fill(w - sideBand, topBand, w, bottomStart, kraft);
        // Inner cardboard cut-edge rim around the horizontal eye-slit.
        graphics.fill(sideBand, topBand, w - sideBand, topBand + 2, trim);
        graphics.fill(sideBand, bottomStart - 2, w - sideBand, bottomStart, trim);
    }
}

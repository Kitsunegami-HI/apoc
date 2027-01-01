package dev.apoc.ark.client.tram;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.tram.Tram;
import dev.apoc.lib.service.Trams.Side;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** Draws the tram: {@link TramBody}, its doors as far open as they are, its lamps if they are on, and what its board says. */
final class TramRenderer extends EntityRenderer<Tram> {
    private static final ResourceLocation PLAIN = ApocArk.id("textures/entity/tram_plain.png");
    /** How light it is in it with its lamps on. */
    private static final int LAMPS = 13;
    private static final TramBody BODY = TramBody.body(), GLOWS = TramBody.lamps(), LEAF = TramBody.leaf();

    TramRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    /** Before it has begun to form there is nothing to see of it. */
    @Override
    public boolean shouldRender(Tram tram, Frustum frustum, double x, double y, double z) {
        return (tram.formed() == 0 || tram.forming) && super.shouldRender(tram, frustum, x, y, z);
    }

    static int lit(int light) {
        return LightTexture.pack(Math.max(LAMPS, LightTexture.block(light)), LightTexture.sky(light));
    }

    @Override
    public void render(Tram tram, float yaw, float partialTick, PoseStack stack, MultiBufferSource buffers, int light) {
        int in = tram.lit() ? lit(light) : light, glow = tram.lit() ? LightTexture.FULL_BRIGHT : light;
        stack.pushPose();
        stack.mulPose(Axis.YP.rotationDegrees((float) -tram.drawn(partialTick).yaw()));
        VertexConsumer to = buffers.getBuffer(RenderType.entityCutoutNoCull(PLAIN));
        BODY.draw(stack, to, light, in, glow);
        GLOWS.draw(stack, to, light, in, glow);
        float open = Mth.lerp(partialTick, tram.doorWas, tram.door);
        open = open * open * (3 - 2 * open) * 1.3f;
        for (Side side : Side.values()) for (int end = -1; end <= 1; end += 2) {
            stack.pushPose();
            // Turned half round, the leaf on the left ahead is the one on the right behind.
            boolean turned = side == Side.RIGHT;
            if (turned) stack.mulPose(Axis.YP.rotationDegrees(180));
            boolean behind = end < 0 != turned;
            stack.translate(0, 0, (behind ? -9.2 : 0) + (side == tram.doorSide ? open * (behind ? 1 : -1) : 0));
            LEAF.draw(stack, to, light, in, glow);
            stack.popPose();
        }
        if (tram.lit() && (tram.formed() == 0 || !tram.forming) && !tram.fading) {
            Font font = getFont();
            stack.translate(0, 3.26, 6.535);
            stack.scale(0.022f, -0.022f, 0.022f);
            font.drawInBatch(tram.board(), -font.width(tram.board()) / 2f, 0, 0xFF2A211C, false, stack.last().pose(), buffers, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
        }
        stack.popPose();
    }

    @Override
    public ResourceLocation getTextureLocation(Tram tram) {
        return PLAIN;
    }
}

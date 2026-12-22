package dev.apoc.anomaly.client;

import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.util.Mth;

/** 瓶中黑云: a bottle of six sides without a seam, stopped with black metal, and in it a scrap of cloud that throws itself about. */
final class BottledCloudLook {
    private static final int LUMPS = 11;

    private BottledCloudLook() {}

    static RelicLook make() {
        Solids.Solid body = Solids.prism(6, 0.5f, 0.6f, 0.42f), shoulder = Solids.prism(6, 0.6f, 0.2f, 0.16f), neck = Solids.prism(6, 0.2f, 0.2f, 0.1f);
        Solids.Solid ribs = Solids.prism(6, 0.5f, 0.6f, 0.42f).edges(0.035f), slopes = Solids.prism(6, 0.6f, 0.2f, 0.16f).edges(0.03f);
        Solids.Solid stopper = Solids.prism(6, 0.24f, 0.15f, 0.1f), collar = Solids.ring(6, 4, 0.22f).scaled(0.25f), lump = Solids.icosahedron(), spark = Solids.spindle(4, 0.4f);
        return (stack, context, seconds, pose, buffers, light) -> {
            pose.mulPose(Axis.YP.rotationDegrees(seconds * 14));
            pose.mulPose(Axis.ZP.rotationDegrees(5 * Mth.sin(seconds * 1.1f)));
            pose.translate(0, -0.14f, 0);
            // What is inside first.
            float jerk = Mth.sin(seconds * 5.3f) * Mth.sin(seconds * 2.1f);
            pose.pushPose();
            pose.translate(0.1f * jerk, 0.06f * Mth.sin(seconds * 3.7f), 0.1f * Mth.sin(seconds * 4.4f + 1));
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(seconds * 190));
            pose.scale(0.05f, 0.36f, 0.05f);
            Solids.draw(spark, pose, buffers.getBuffer(Solids.GLOW), 0xFFC9A6FF, 0.3f, LightTexture.FULL_BRIGHT);
            pose.popPose();
            // Small ones thick in the middle, wide thin ones over them: smoke, not stones. Nothing that glows: shader packs would not show the black (see CloudDisc).
            for (int i = 0; i < LUMPS; i++) {
                boolean thin = i > LUMPS / 2;
                float way = i * 2.4f + seconds * (1.8f + 0.13f * i), out = thin ? 0.15f : 0.1f, size = (thin ? 0.19f : 0.11f) + 0.035f * Mth.sin(seconds * 6 + i * 2.4f);
                pose.pushPose();
                pose.translate(Mth.cos(way) * out, 0.15f * Mth.sin(seconds * 2.7f + i * 1.9f), Mth.sin(way) * out);
                pose.mulPose(Axis.XP.rotationDegrees(seconds * 80 + i * 50));
                pose.scale(size, size * 0.8f, size);
                Solids.draw(lump, pose, buffers.getBuffer(Solids.GLASS), thin ? 0x5A0F0B16 : 0xF20A0710, 0.2f, LightTexture.FULL_BRIGHT);
                pose.popPose();
            }
            pose.popPose();
            Solids.draw(ribs, pose, buffers.getBuffer(Solids.SOLID), 0xFF9FB3C0, light);
            Solids.draw(body, pose, buffers.getBuffer(Solids.GLASS), 0x38B9C8DC, light);
            pose.translate(0, 0.58f, 0);
            Solids.draw(slopes, pose, buffers.getBuffer(Solids.SOLID), 0xFF9FB3C0, light);
            Solids.draw(shoulder, pose, buffers.getBuffer(Solids.GLASS), 0x38B9C8DC, light);
            pose.translate(0, 0.24f, 0);
            Solids.draw(neck, pose, buffers.getBuffer(Solids.GLASS), 0x60B9C8DC, light);
            Solids.draw(collar, pose, buffers.getBuffer(Solids.SOLID), 0xFF4A4152, light);
            pose.translate(0, 0.14f, 0);
            Solids.draw(stopper, pose, buffers.getBuffer(Solids.SOLID), 0xFF2E2836, light);
        };
    }
}

package dev.apoc.anomaly.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.apoc.anomaly.field.AnomalyEntity;
import dev.apoc.anomaly.field.Placement;
import dev.apoc.fx.client.warp.SpaceWarp;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * The stable black cloud: a clean round of black that turns slowly, arm behind arm, down to a small light in the middle,
 * which is what light there is where it comes out. One that goes nowhere has none. As it takes somebody the light opens
 * wide and shuts again.
 */
final class BlackCloudLook implements AnomalyLook {
    private static final int ARMS = 3;
    private final CloudDisc disc = new CloudDisc();

    /** How far it is open, having taken somebody: 0 shut, 1 as far as it goes. */
    private static float open(AnomalyEntity one, float partialTick) {
        if (one.phase() != AnomalyEntity.Phase.DISCHARGING || one.kind() == null || one.kind().discharge() <= 0) return 0;
        float through = Mth.clamp((one.age() + partialTick) / one.kind().discharge(), 0, 1);
        return through < 0.25f ? CloudDisc.smooth(0, 0.25f, through) : 1 - CloudDisc.smooth(0.25f, 1, through);
    }

    /** Red, green and blue of the light at the other end; null without one. */
    private static float[] beyond(AnomalyEntity one) {
        Placement.Exit exit = one.placement().exit().orElse(null);
        Level level = one.level();
        if (exit == null) return null;
        BlockPos at = BlockPos.containing(exit.at().add(0, 1, 0));
        // Not loaded on this side of it: a grey that could be anything.
        if (!level.hasChunkAt(at)) return new float[] {0.55f, 0.55f, 0.6f};
        int light = LevelRenderer.getLightColor(level, at);
        float day = Minecraft.getInstance().level == null ? 1 : Minecraft.getInstance().level.getSkyDarken(1);
        float sky = LightTexture.sky(light) / 15f * day, lamp = LightTexture.block(light) / 15f;
        float dim = 0.3f;
        return new float[] {dim + 0.62f * sky + 0.7f * lamp, dim + 0.68f * sky + 0.5f * lamp, dim * 1.15f + 0.7f * sky + 0.22f * lamp};
    }

    @Override
    public void render(AnomalyEntity one, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        float shown = CloudDisc.shown(one, partialTick);
        if (shown <= 0) return;
        float time = (one.tickCount + partialTick) / 20f, open = open(one, partialTick), radius = one.shape().radius() * (1 + 0.012f * Mth.sin(time * 0.9f));
        float[] beyond = beyond(one);
        float hole = beyond == null ? 0 : 0.13f + 0.42f * open;
        disc.draw(one, partialTick, pose, buffers, (r, way, to) -> {
            to.out = r * radius;
            to.deep = radius * 0.6f * (1 - r) * (1 - r);
            // An arm is lit along its near edge, and falls off to nothing behind it; not so sharply that the quads show.
            float turned = way * ARMS + 7.5f * (float) Math.sqrt(r) * (1 - 0.35f * open) + time * 0.75f;
            float arm = (turned / Mth.TWO_PI) % 1;
            if (arm < 0) arm++;
            float lit = CloudDisc.smooth(0.1f, 0.72f, arm) * (1 - CloudDisc.smooth(0.74f, 1, arm)) * CloudDisc.smooth(0.14f, 0.4f, r) * (1 - 0.5f * CloudDisc.smooth(0.65f, 1, r));
            float rim = r >= 1 ? 1 : 0;
            float red = 0.016f + 0.25f * lit + 0.2f * rim, green = 0.013f + 0.225f * lit + 0.19f * rim, blue = 0.026f + 0.34f * lit + 0.27f * rim;
            if (beyond != null) {
                float in = 1 - CloudDisc.smooth(hole * (0.45f - 0.3f * open), hole * (1 + 0.15f * open), r), glow = 0.42f * (float) Math.exp(-Math.max(0, r - hole * 0.5f) * 9) * (1 + open);
                float by = Math.max(in, Math.min(glow, 0.9f));
                red = Mth.lerp(by, red, beyond[0]);
                green = Mth.lerp(by, green, beyond[1]);
                blue = Mth.lerp(by, blue, beyond[2]);
            }
            to.color = CloudDisc.argb(shown, red, green, blue);
        });
    }

    @Override
    public void warps(AnomalyEntity one, float partialTick, Consumer<SpaceWarp> warps) {
        float open = open(one, partialTick);
        // Turned, not drawn in: that would cover up the light in its middle.
        warps.accept(new SpaceWarp(one.middle(partialTick), one.shape().radius() * 1.5f, -0.18f * open, 0.45f + 0.5f * open, 0, 0));
    }
}

package dev.apoc.fx.client.view;

import com.mojang.blaze3d.pipeline.RenderTarget;
import dev.apoc.fx.client.FxPasses;
import dev.apoc.fx.client.atmosphere.AtmosphereRenderer;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

/** Draws {@link Views} over the picture. */
public final class ViewPass {
    /** How far round a pixel it must be dark for the pixel to count as dark, as a share of the screen's height. */
    private static final float ROUND = 0.01f;
    /** {@link View.Picture#blur()} of 1, likewise. */
    private static final float BLUR = 0.01f;
    /** How long a grain stays, in milliseconds; and with flashes hidden, when there is also less of it. */
    private static final int GRAIN = 20, CALM_GRAIN = 150;
    private static final float CALM = 0.3f;
    private static final LampLight LIT = new LampLight();
    private static final AtmosphereRenderer.GpuTimer TIMER = new AtmosphereRenderer.GpuTimer();

    private ViewPass() {}

    /** {@code depth} and {@code near}: null if not to be had, or not {@link Views#needsDepth() needed}. */
    public static void draw(RenderTarget main, RenderTarget copy, @Nullable RenderTarget depth, @Nullable RenderTarget near, Matrix4f invViewProj) {
        ShaderInstance sh = ViewShaders.view, bright = ViewShaders.bright;
        if (sh == null || bright == null) return;
        Minecraft mc = Minecraft.getInstance();
        View view = Views.shown;
        boolean goggles = view != null && !Views.lamp(), calm = mc.options.hideLightningFlash().get();
        TIMER.begin();
        RenderTarget blurred = copy;
        if (goggles && view.glow().amount() > 0) {
            bright.safeGetUniform("Threshold").set(view.glow().threshold());
            blurred = FxPasses.blurHalf(main, bright, view.glow().reach() * main.height);
        } else if (!goggles) {
            blurred = FxPasses.blurHalf(main, null, ROUND * main.height);
        }
        FxPasses.blit(main, copy, GL11.GL_NEAREST);
        sh.setSampler("DiffuseSampler", copy.getColorTextureId());
        sh.setSampler("BlurSampler", blurred.getColorTextureId());
        sh.safeGetUniform("ScreenSize").set((float) main.width, (float) main.height);
        sh.safeGetUniform("Turn").set((float) (Util.getMillis() / (calm ? CALM_GRAIN : GRAIN) % 1000));
        sh.safeGetUniform("Night").set(Views.nightShown, Views.darkShown.threshold(), Views.darkShown.floor());
        sh.safeGetUniform("Kind").set(view == null ? 0f : goggles ? 2f : 1f);
        if (view != null) {
            View.Shape shape = view.shape();
            View.Picture picture = view.picture();
            boolean deep = depth != null && near != null;
            if (deep) {
                sh.setSampler("DepthSampler", depth.getDepthTextureId());
                sh.setSampler("NearSampler", near.getDepthTextureId());
                sh.safeGetUniform("InvViewProjMat").set(invViewProj);
                sh.safeGetUniform("NearHand").set(AtmosphereRenderer.NEAR_HAND);
            }
            boolean lit = deep && !goggles && mc.level != null;
            if (lit) {
                Vec3 eye = mc.gameRenderer.getMainCamera().getPosition();
                sh.setSampler("LitSampler", LIT.texture(mc.level, eye));
                Vec3 origin = LIT.origin().subtract(eye);
                sh.safeGetUniform("LitOrigin").set((float) origin.x, (float) origin.y, (float) origin.z);
            }
            sh.safeGetUniform("LitSize").set(lit ? LampLight.SIDE : 0f, lit ? LampLight.HEIGHT : 0f, lit ? LampLight.SIDE : 0f);
            float grain = calm ? CALM : 1;
            sh.safeGetUniform("Gloom").set(Views.gloomShown);
            sh.safeGetUniform("Circles").set((float) shape.circles());
            sh.safeGetUniform("Shape").set(shape.radius(), shape.spread(), shape.softness(), shape.vignette());
            sh.safeGetUniform("Outside").set(shape.outside(), shape.highlights());
            sh.safeGetUniform("Bulge").set(shape.bulge());
            sh.safeGetUniform("Reach").set(deep ? picture.range() : 0f);
            sh.safeGetUniform("Picture").set(picture.gain(), picture.contrast(), picture.haze(), picture.phosphor());
            sh.safeGetUniform("Tint").set((picture.color() >> 16 & 255) / 255f, (picture.color() >> 8 & 255) / 255f, (picture.color() & 255) / 255f);
            sh.safeGetUniform("Soft").set(picture.blur() * BLUR);
            sh.safeGetUniform("Lines").set(picture.lines());
            sh.safeGetUniform("Grain").set(view.grain().amount() * grain, view.grain().size(), view.grain().specks() * grain);
            sh.safeGetUniform("Glow").set(goggles ? view.glow().amount() : 0f);
        }
        FxPasses.quad(sh, main);
        TIMER.end();
    }

    /** For a development scene. */
    public static AtmosphereRenderer.GpuTimer timer() {
        return TIMER;
    }
}

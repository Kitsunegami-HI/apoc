package dev.apoc.fx.client.view;

import com.mojang.blaze3d.pipeline.RenderTarget;
import dev.apoc.fx.client.FxPasses;
import dev.apoc.fx.client.atmosphere.AtmosphereRenderer;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

/** Draws {@link Views} over the picture. */
public final class ViewPass {
    /** How far round a pixel it must be dark for the pixel to count as dark, as a share of the screen's height. */
    private static final float ROUND = 0.01f;
    /** {@link View.Picture#blur()} of 1, likewise. */
    private static final float BLUR = 0.01f;
    /** What is bright enough to dazzle, and how far the glow round it goes, when goggles are dazzled altogether. */
    private static final float DAZZLING = 0.1f, DAZZLED_REACH = 0.06f;
    /** How long a grain stays, in milliseconds; and with flashes hidden, when there is also less of it. */
    private static final int GRAIN = 20, CALM_GRAIN = 150;
    private static final float CALM = 0.3f;
    private static final LampLight LIT = new LampLight();
    private static final AtmosphereRenderer.GpuTimer TIMER = new AtmosphereRenderer.GpuTimer();

    private ViewPass() {}

    /**
     * {@code depth} and {@code near}: null if not to be had, or not {@link Views#needsDepth() needed}; {@code heat}: to
     * draw into, there for what is {@link Views#thermal() thermal}.
     */
    public static void draw(RenderTarget main, RenderTarget copy, @Nullable RenderTarget depth, @Nullable RenderTarget near, @Nullable RenderTarget heat,
                            Matrix4f viewProj, Matrix4f invViewProj) {
        TIMER.begin();
        if (!Views.thermal()) byEye(main, copy, depth, near, invViewProj);
        else if (depth != null && near != null && heat != null) byHeat(main, copy, depth, near, heat, viewProj, invViewProj);
        TIMER.end();
    }

    /** With the bare eye, by a lamp or through goggles. */
    private static void byEye(RenderTarget main, RenderTarget copy, @Nullable RenderTarget depth, @Nullable RenderTarget near, Matrix4f invViewProj) {
        ShaderInstance sh = ViewShaders.view, bright = ViewShaders.bright;
        if (sh == null || bright == null) return;
        View view = Views.shown;
        boolean goggles = Views.is(View.Kind.GOGGLES);
        float dazzle = Views.dazzleShown;
        RenderTarget blurred = copy;
        if (goggles && (view.glow().amount() > 0 || dazzle > 0)) {
            bright.safeGetUniform("Threshold").set(Mth.lerp(dazzle, view.glow().threshold(), DAZZLING));
            blurred = FxPasses.blurHalf(main, bright, Mth.lerp(dazzle, view.glow().reach(), DAZZLED_REACH) * main.height);
        } else if (!goggles) {
            blurred = FxPasses.blurHalf(main, null, ROUND * main.height);
        }
        FxPasses.blit(main, copy, GL11.GL_NEAREST);
        sh.setSampler("DiffuseSampler", copy.getColorTextureId());
        sh.setSampler("BlurSampler", blurred.getColorTextureId());
        sh.safeGetUniform("ScreenSize").set((float) main.width, (float) main.height);
        sh.safeGetUniform("Turn").set(turn());
        sh.safeGetUniform("Night").set(Views.nightShown, Views.darkShown.threshold(), Views.darkShown.floor());
        sh.safeGetUniform("Kind").set(view == null ? 0f : goggles ? 2f : 1f);
        sh.safeGetUniform("Dazzle").set(dazzle);
        sh.safeGetUniform("Lit").set(Views.darkShown.lit() / 15);
        boolean deep = depth != null && near != null;
        if (deep) where(sh, depth, near, invViewProj);
        lit(sh, deep && !goggles);
        if (view != null) {
            View.Shape shape = view.shape();
            View.Picture picture = view.picture();
            grain(sh, view.grain());
            sh.safeGetUniform("Gloom").set(Views.gloomShown);
            sh.safeGetUniform("Circles").set((float) shape.circles());
            sh.safeGetUniform("Shape").set(shape.radius(), shape.spread(), shape.softness(), shape.vignette());
            sh.safeGetUniform("Outside").set(shape.outside(), shape.highlights());
            sh.safeGetUniform("Bulge").set(shape.bulge());
            sh.safeGetUniform("Reach").set(deep ? picture.range() : 0f);
            sh.safeGetUniform("Picture").set(picture.gain(), picture.contrast(), picture.haze(), picture.phosphor());
            tint(sh, picture.color());
            sh.safeGetUniform("Soft").set(picture.blur() * BLUR);
            sh.safeGetUniform("Lines").set(picture.lines());
            sh.safeGetUniform("Glow").set(goggles ? view.glow().amount() : 0f);
        }
        FxPasses.quad(sh, main);
    }

    /** Through a thermal imager. */
    private static void byHeat(RenderTarget main, RenderTarget copy, RenderTarget depth, RenderTarget near, RenderTarget heat, Matrix4f viewProj, Matrix4f invViewProj) {
        ShaderInstance sh = ViewShaders.thermal, soft = ViewShaders.soft;
        if (sh == null || soft == null) return;
        View view = Views.shown;
        View.Shape shape = view.shape();
        View.Picture picture = view.picture();
        Heat.draw(heat, depth, viewProj, invViewProj, picture.range());
        soft.setSampler("HeatSampler", heat.getColorTextureId());
        RenderTarget blurred = FxPasses.blurHalf(main, soft, view.glow().reach() * main.height);
        FxPasses.blit(main, copy, GL11.GL_NEAREST);
        sh.setSampler("DiffuseSampler", copy.getColorTextureId());
        sh.setSampler("BlurSampler", blurred.getColorTextureId());
        sh.setSampler("HeatSampler", heat.getColorTextureId());
        sh.safeGetUniform("ScreenSize").set((float) main.width, (float) main.height);
        sh.safeGetUniform("Turn").set(turn());
        where(sh, depth, near, invViewProj);
        lit(sh, true);
        grain(sh, view.grain());
        sh.safeGetUniform("Shape").set(shape.radius(), shape.spread(), shape.softness(), shape.vignette());
        sh.safeGetUniform("Outside").set(shape.outside());
        sh.safeGetUniform("Picture").set(picture.gain(), picture.contrast(), picture.haze());
        tint(sh, picture.color());
        sh.safeGetUniform("Lines").set(picture.lines());
        sh.safeGetUniform("Glow").set(view.glow().amount());
        FxPasses.quad(sh, main);
    }

    private static boolean calm() {
        return Minecraft.getInstance().options.hideLightningFlash().get();
    }

    private static float turn() {
        return (float) (Util.getMillis() / (calm() ? CALM_GRAIN : GRAIN) % 1000);
    }

    private static void grain(ShaderInstance sh, View.Grain grain) {
        float share = calm() ? CALM : 1;
        sh.safeGetUniform("Grain").set(grain.amount() * share, grain.size(), grain.specks() * share);
    }

    private static void tint(ShaderInstance sh, int color) {
        sh.safeGetUniform("Tint").set((color >> 16 & 255) / 255f, (color >> 8 & 255) / 255f, (color & 255) / 255f);
    }

    /** Where in the world a pixel is. */
    private static void where(ShaderInstance sh, RenderTarget depth, RenderTarget near, Matrix4f invViewProj) {
        sh.setSampler("DepthSampler", depth.getDepthTextureId());
        sh.setSampler("NearSampler", near.getDepthTextureId());
        sh.safeGetUniform("InvViewProjMat").set(invViewProj);
        sh.safeGetUniform("NearHand").set(AtmosphereRenderer.NEAR_HAND);
    }

    /** Whether any lamp shines round the camera, for the dark to be less there. */
    static boolean lamps() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return false;
        LIT.texture(mc.level, mc.gameRenderer.getMainCamera().getPosition());
        return LIT.any();
    }

    /** And how lit it is, if it is asked for. */
    private static void lit(ShaderInstance sh, boolean asked) {
        Minecraft mc = Minecraft.getInstance();
        boolean lit = asked && mc.level != null;
        if (lit) {
            Vec3 eye = mc.gameRenderer.getMainCamera().getPosition();
            sh.setSampler("LitSampler", LIT.texture(mc.level, eye));
            Vec3 origin = LIT.origin().subtract(eye);
            sh.safeGetUniform("LitOrigin").set((float) origin.x, (float) origin.y, (float) origin.z);
        }
        sh.safeGetUniform("LitSize").set(lit ? LampLight.SIDE : 0f, lit ? LampLight.HEIGHT : 0f, lit ? LampLight.SIDE : 0f);
    }

    /** For a development scene. */
    public static AtmosphereRenderer.GpuTimer timer() {
        return TIMER;
    }
}

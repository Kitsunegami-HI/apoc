package dev.apoc.fx.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.apoc.fx.ApocFx;
import dev.apoc.fx.CameraShot;
import dev.apoc.fx.FxConfig;
import dev.apoc.fx.ScreenBlur;
import dev.apoc.fx.ScreenFocus;
import dev.apoc.fx.client.atmosphere.AtmosphereClient;
import dev.apoc.fx.client.atmosphere.AtmosphereRenderer;
import dev.apoc.fx.client.beam.LightBeams;
import dev.apoc.fx.client.dissolve.DissolveOverlay;
import dev.apoc.fx.client.dissolve.Dissolves;
import dev.apoc.fx.client.light.FlashBurstClient;
import dev.apoc.fx.client.light.LocalLights;
import dev.apoc.fx.client.smoke.ColumnRenderer;
import dev.apoc.fx.client.smoke.SmokeClouds;
import dev.apoc.fx.client.veil.Veils;
import dev.apoc.fx.client.view.BrightWorld;
import dev.apoc.fx.client.view.ViewPass;
import dev.apoc.fx.client.view.Views;
import dev.apoc.fx.client.warp.Pressure;
import dev.apoc.fx.client.warp.SpaceWarps;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/**
 * The full-screen passes. All run at one point, after the world, the hand, vanilla's post effect and any shader pack's
 * final image, and before the HUD and screens ({@code GameRendererMixin}). They read only the finished picture and
 * their own copy of the depth, never Iris's or Sodium's classes or a shader pack's buffers, so vanilla, Sodium and Iris
 * take the same path. First the glow and sparks of things dissolving ({@link DissolveOverlay}) are added to the picture,
 * as if the world had drawn them; what is thin or shines ({@link Veils}) is laid over that; smoke ({@link ColumnRenderer}, then {@link SmokeClouds}) goes over what is behind it;
 * and all that is bent where space is ({@link SpaceWarps}).
 * Then the passes, in order, each working on what the one before left:
 * <ol>
 *     <li>the atmosphere ({@link AtmosphereRenderer}): haze and flashes, particles, its grade and lens surface; and
 *     beams of light ({@link LightBeams}), after the particles and before the grade;</li>
 *     <li>how the player sees ({@link Views}): in the dark, by a lamp, or through goggles or a thermal imager;</li>
 *     <li>depth of field ({@link ScreenFocus}): needs the depth, copied just before translucent terrain;</li>
 *     <li>blur ({@link ScreenBlur});</li>
 *     <li>how it looks to a player close to what is wrong ({@link Pressure}), or who is unwell ({@link Malaise});</li>
 *     <li>the film grade of a camera shot ({@link CameraShot#cinema()}).</li>
 * </ol>
 * A new pass goes in by what it should work on: dimming and colour changes before glowing effects, stylising after
 * bloom. When nothing is showing, no pass runs and nothing is copied.
 *
 * <p>Every framebuffer bind goes through {@link GlStateManager} or {@link RenderTarget}: Iris tracks those. Targets are
 * made and resized before the world draws ({@link RenderFrameEvent.Pre}), never during it.
 */
@EventBusSubscriber(modid = ApocFx.MODID, value = Dist.CLIENT)
public final class FxPasses {
    /** A blur of strength 1 reaches this share of the screen height. */
    static final float MAX_BLUR = 0.02f;

    /** {@code near}: the depth as it is at the insertion point (the hand in it), for the atmosphere and the beams. */
    private static @Nullable TextureTarget copy, halfA, halfB, depth, near;
    /** The depth with translucent terrain in it, for the haze and the mist over water. */
    private static @Nullable TextureTarget face;
    /** The picture when only the sky has been drawn, for the clouds. */
    private static @Nullable TextureTarget sky;
    private static boolean wantSky, skyValid, wantFace, faceValid;
    /** What is warm, for a thermal imager ({@link Views}); half the size of the screen. */
    private static @Nullable TextureTarget heat;
    private static final Matrix4f VIEW_PROJ = new Matrix4f(), INV_VIEW_PROJ = new Matrix4f();
    /** {@code airDepth}: local lights, flash bursts, the atmosphere, the beams or a view need the two copies of the depth. */
    private static boolean wantDepth, depthValid, dissolving, localLights, flashBursts, atmosphere, beams, columns, smoke, views, warps, veils, airDepth, pressed, unwell, stun, flash, flashImpact;

    private FxPasses() {}

    /** Before the frame: decide what is needed and make the targets fit the screen. */
    @SubscribeEvent
    static void framePre(RenderFrameEvent.Pre event) {
        depthValid = skyValid = faceValid = false;
        dissolving = Dissolves.active();
        localLights = FxConfig.localLights() && LocalLights.frame();
        flashBursts = FlashBurstClient.frame();
        atmosphere = AtmosphereClient.frame() && AtmosphereRenderer.active();
        beams = LightBeams.frame();
        columns = ColumnRenderer.frame();
        smoke = SmokeClouds.frame();
        views = Views.frame();
        warps = SpaceWarps.frame();
        veils = Veils.frame();
        pressed = Pressure.drawn();
        unwell = Malaise.drawn();
        FlashState.Sample fs = ScreenState.flashSample();
        flash = fs.active();
        flashImpact = fs.stage() > 0;
        stun = ScreenState.stunSample(fs).visibleAmount() > 1.0e-3f;
        airDepth = needsAirDepth();
        // The pressure needs no depth, only where on the screen it comes from (the matrices taken with the depth).
        wantDepth = ScreenState.focus() != null || dissolving || airDepth || pressed;
        boolean hadSky = wantSky;
        wantSky = atmosphere && AtmosphereRenderer.needsSky();
        wantFace = atmosphere && AtmosphereRenderer.needsFace();
        if (!anyActive() && !wantDepth) return;
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        if (anyActive()) {
            copy = fit(copy, main.width, main.height, false, false);
            halfA = fit(halfA, Math.max(1, main.width / 2), Math.max(1, main.height / 2), false, false);
            halfB = fit(halfB, halfA.width, halfA.height, false, false);
            halfA.setFilterMode(GL11.GL_LINEAR);
            halfB.setFilterMode(GL11.GL_LINEAR);
        }
        if (views && Views.thermal()) {
            heat = fit(heat, halfA.width, halfA.height, true, false);
            heat.setFilterMode(GL11.GL_LINEAR);
        }
        if (wantDepth) depth = fit(depth, main.width, main.height, true, main.isStencilEnabled());
        if (airDepth) near = fit(near, main.width, main.height, true, main.isStencilEnabled());
        if (wantFace) face = fit(face, main.width, main.height, true, main.isStencilEnabled());
        if (wantSky) sky = fit(sky, main.width, main.height, false, false);
        // On "fabulous" the game lays its clouds' own target over every frame, and clears it only when it draws them (as its
        // setting does when it is turned off): the last ones would stand still before ours.
        RenderTarget clouds = Minecraft.getInstance().levelRenderer.getCloudsTarget();
        if (wantSky && !hadSky && clouds != null) clouds.clear(Minecraft.ON_OSX);
        main.bindWrite(true);
    }

    /** After the frame; {@link #draw} does not come to it in a frame that shows no world. */
    @SubscribeEvent
    static void framePost(RenderFrameEvent.Post event) {
        BrightWorld.end();
    }

    private static boolean needsAirDepth() {
        return localLights || flashBursts || beams || columns || smoke || warps || veils || flashImpact || atmosphere && AtmosphereRenderer.needsDepth()
                || views && Views.needsDepth();
    }

    private static boolean anyActive() {
        return localLights || flashBursts || atmosphere || beams || columns || smoke || views || warps || veils || pressed || unwell || stun || flash || ScreenState.focus() != null || ScreenState.blur() != null || CameraDirector.has(CameraShot.CINEMA);
    }

    private static TextureTarget fit(@Nullable TextureTarget t, int width, int height, boolean withDepth, boolean stencil) {
        if (t != null && withDepth && t.isStencilEnabled() != stencil) {
            t.destroyBuffers();
            t = null;
        }
        if (t == null) {
            t = new TextureTarget(width, height, withDepth, Minecraft.ON_OSX);
            // A depth blit needs the same depth format on both sides: with stencil it is depth32f + stencil8.
            if (stencil) t.enableStencil();
        } else if (t.width != width || t.height != height) {
            t.resize(width, height, Minecraft.ON_OSX);
        }
        return t;
    }

    /** Right after the sky, before anything is drawn over it: also before other mods' far land, which writes no depth. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void afterSky(RenderLevelStageEvent event) {
        if (!wantSky || sky == null || event.getStage() != RenderLevelStageEvent.Stage.AFTER_SKY) return;
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        if (sky.width != main.width || sky.height != main.height) return;
        int read = GlStateManager._getInteger(GL30.GL_READ_FRAMEBUFFER_BINDING), draw = GlStateManager._getInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        blit(main, sky, GL11.GL_NEAREST);
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, draw);
        skyValid = true;
    }

    /**
     * Copies the world's depth: called inside the level render, just before translucent terrain, so it holds terrain,
     * every entity and block entity, but no water or glass. Under Iris the pack draws into this same depth texture.
     * The framebuffer bound before (vanilla's main, or the pack's own) is bound again exactly.
     */
    public static void captureDepth(Matrix4f modelView, Matrix4f projection) {
        if (!wantDepth || depth == null) return;
        // Vanilla puts view bobbing in the projection, Iris (with a pack) in the model-view: the product is right either way.
        new Matrix4f(projection).mul(modelView, VIEW_PROJ).invert(INV_VIEW_PROJ);
        if (smoke || columns) {
            // Prepare smoke against this frame's actual camera & frustum so teleports from >112m render on frame 1
            // and sightline-blocking clouds are kept over offscreen/peripheral clouds.
            Vec3 camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
            smoke = smoke && SmokeClouds.prepare(camera, VIEW_PROJ, INV_VIEW_PROJ);
            columns = columns && ColumnRenderer.prepare(camera, VIEW_PROJ);
            airDepth = needsAirDepth();
        }
        // Something dissolving but nothing of it in sight (no glow drawn so far this frame, no sparks): no copy.
        if (ScreenState.focus() == null && !Dissolves.overlayNeeded() && !airDepth) return;
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        if (depth.width != main.width || depth.height != main.height) return;
        int read = GlStateManager._getInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int draw = GlStateManager._getInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        depth.copyDepthFrom(main);
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, draw);
        depthValid = true;
    }

    /** Right after translucent terrain: on "fabulous" that has a target of its own, with the depth of the rest in it as well. */
    public static void captureFace() {
        if (!wantFace || !depthValid || face == null) return;
        Minecraft mc = Minecraft.getInstance();
        RenderTarget own = mc.levelRenderer.getTranslucentTarget(), from = own == null ? mc.getMainRenderTarget() : own;
        if (face.width != from.width || face.height != from.height || face.isStencilEnabled() != from.isStencilEnabled()) return;
        int read = GlStateManager._getInteger(GL30.GL_READ_FRAMEBUFFER_BINDING), draw = GlStateManager._getInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        face.copyDepthFrom(from);
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, draw);
        faceValid = true;
    }

    /**
     * Where the eye is, relative to the camera, by the inverse of the view and projection: the point every line of sight
     * goes through. Off the camera by as much as the view bobs (vanilla bobs the projection, Iris with a shader pack
     * the model-view), up to a tenth of a block as the player walks; and a line of sight worked out from the camera
     * instead, through a point as near as the one the shader takes, goes off by tens of degrees.
     */
    public static Vector3f eye(Matrix4f invViewProj) {
        // A perspective projection takes the eye, and nothing else, to x = y = w = 0.
        Vector4f eye = invViewProj.transform(new Vector4f(0, 0, 1, 0));
        if (!(Math.abs(eye.w) > 1e-12f)) return new Vector3f();
        Vector3f out = new Vector3f(eye.x / eye.w, eye.y / eye.w, eye.z / eye.w);
        return out.isFinite() ? out : new Vector3f();
    }

    /** Draws the passes over the main target. Called with the main target bound and its viewport set. */
    public static void draw() {
        BrightWorld.end();
        Minecraft mc = Minecraft.getInstance();
        RenderTarget main = mc.getMainRenderTarget();
        boolean drew = false;
        if (dissolving && depthValid && depth != null && FxShaders.dissolveGlow != null && DissolveOverlay.pending()) {
            DissolveOverlay.draw(FxShaders.dissolveGlow, main, depth.getDepthTextureId(), VIEW_PROJ, INV_VIEW_PROJ);
            drew = true;
        }
        if (!anyActive() || copy == null || halfA == null || halfB == null || copy.width != main.width || copy.height != main.height) {
            if (drew) restore(main);
            return;
        }

        if (localLights || flashBursts || atmosphere || beams || columns || smoke || views || warps || veils || flashImpact) {
            // The depth as it is now: the hand is in it (vanilla and Sodium cleared the depth before drawing the hand).
            boolean nearValid = airDepth && depthValid && near != null && near.width == main.width && near.height == main.height;
            if (nearValid) {
                near.copyDepthFrom(main);
                main.bindWrite(true);
            }
            if (localLights && nearValid) LocalLights.draw(main, copy, depth, near, INV_VIEW_PROJ);
            if (flashBursts && nearValid) FlashBurstClient.draw(main, copy, depth, near, INV_VIEW_PROJ);
            if (atmosphere) AtmosphereRenderer.drawAir(main, copy, nearValid ? depth : null, nearValid ? near : null, faceValid ? face : null, skyValid ? sky : null, VIEW_PROJ, INV_VIEW_PROJ);
            if (beams && nearValid) LightBeams.draw(main, depth, near, VIEW_PROJ, INV_VIEW_PROJ);
            if (veils && nearValid) Veils.draw(main, depth, near, VIEW_PROJ, INV_VIEW_PROJ);
            if (columns && nearValid) ColumnRenderer.draw(main, depth, near, INV_VIEW_PROJ);
            if (smoke && nearValid) SmokeClouds.draw(main, depth, near, VIEW_PROJ, INV_VIEW_PROJ);
            if (warps && nearValid) SpaceWarps.draw(main, copy, depth, near, VIEW_PROJ, INV_VIEW_PROJ);
            if (atmosphere) AtmosphereRenderer.drawGrade(main, copy);
            if (views) ViewPass.draw(main, copy, nearValid ? depth : null, nearValid ? near : null, heat, VIEW_PROJ, INV_VIEW_PROJ);
        }

        Timed<ScreenFocus> focus = ScreenState.focus();
        if (focus != null && depthValid && depth != null && FxShaders.focus != null) {
            float w = focus.weight();
            Vec3 at = focus.effect().focus().resolve(mc.level, mc.getTimer().getGameTimeDeltaPartialTick(false));
            if (w > 0 && at != null) {
                blurHalf(main, null, focus.effect().strength() * MAX_BLUR * main.height);
                blit(main, copy, GL11.GL_NEAREST);
                ShaderInstance sh = FxShaders.focus;
                sh.setSampler("DiffuseSampler", copy.getColorTextureId());
                sh.setSampler("BlurSampler", halfA.getColorTextureId());
                sh.setSampler("DepthSampler", depth.getDepthTextureId());
                sh.safeGetUniform("InvViewProjMat").set(INV_VIEW_PROJ);
                sh.safeGetUniform("FocusDistance").set((float) at.distanceTo(mc.gameRenderer.getMainCamera().getPosition()));
                sh.safeGetUniform("SharpDepth").set(focus.effect().depth());
                sh.safeGetUniform("Amount").set(w);
                quad(sh, main);
            }
        }

        Timed<ScreenBlur> blur = ScreenState.blur();
        if (blur != null && FxShaders.composite != null) {
            float w = blur.weight();
            if (w > 0) {
                blurHalf(main, null, blur.effect().strength() * MAX_BLUR * main.height);
                blit(main, copy, GL11.GL_NEAREST);
                ShaderInstance sh = FxShaders.composite;
                sh.setSampler("DiffuseSampler", copy.getColorTextureId());
                sh.setSampler("BlurSampler", halfA.getColorTextureId());
                sh.safeGetUniform("Amount").set(w);
                quad(sh, main);
            }
        }

        if (pressed) Pressure.draw(main, copy, VIEW_PROJ);

        if (unwell && FxShaders.malaise != null) {
            Malaise m = Malaise.now();
            double seconds = FxClock.now() / 20;
            boolean steady = mc.options.hideLightningFlash().get();
            blit(main, copy, GL11.GL_NEAREST);
            ShaderInstance sh = FxShaders.malaise;
            sh.setSampler("DiffuseSampler", copy.getColorTextureId());
            sh.safeGetUniform("OutSize").set((float) main.width, (float) main.height);
            sh.safeGetUniform("Ghost").set(m.doubling(seconds) * Malaise.distortion());
            sh.safeGetUniform("Fever").set(m.throb(seconds, steady));
            sh.safeGetUniform("Lights").set(steady ? 0 : m.lights());
            sh.safeGetUniform("Gray").set(m.gray());
            // An hour on, it starts over: a float keeps no more than that exactly enough.
            sh.safeGetUniform("Time").set((float) (seconds % 3600));
            quad(sh, main);
        }

        FlashState.Sample fs = ScreenState.flashSample();
        StunState.Sample ss = ScreenState.stunSample(fs);
        if (ss.visibleAmount() > 1.0e-3f && FxShaders.concussion != null) {
            float amt = ss.visibleAmount();
            float ghost = amt * Malaise.distortion();
            blurHalf(main, null, (0.35f + 0.65f * amt) * MAX_BLUR * 1.25f * main.height);
            blit(main, copy, GL11.GL_NEAREST);
            ShaderInstance sh = FxShaders.concussion;
            sh.setSampler("DiffuseSampler", copy.getColorTextureId());
            sh.setSampler("BlurSampler", halfA.getColorTextureId());
            sh.safeGetUniform("OutSize").set((float) main.width, (float) main.height);
            sh.safeGetUniform("StunParams").set(amt, ghost, (float) ((FxClock.now() / 20.0) % 3600.0), ss.phase());
            quad(sh, main);
        }

        if (fs.active() && FxShaders.impactFlash != null) {
            float uvX = 0.5f, uvY = 0.5f, lightDepth = 1.0f, hasSource = 0f;
            if (fs.stage() > 0 && fs.source() != null && mc.level != null) {
                Vec3 srcWorld = fs.source().resolve(mc.level, mc.getTimer().getGameTimeDeltaPartialTick(false));
                if (srcWorld != null) {
                    Vec3 rel = srcWorld.subtract(mc.gameRenderer.getMainCamera().getPosition());
                    Vector4f clip = new Vector4f((float) rel.x, (float) rel.y, (float) rel.z, 1f);
                    VIEW_PROJ.transform(clip);
                    if (clip.w > 1.0e-3f) {
                        uvX = clip.x / clip.w * 0.5f + 0.5f;
                        uvY = clip.y / clip.w * 0.5f + 0.5f;
                        lightDepth = Mth.clamp(clip.z / clip.w * 0.5f + 0.5f, 0f, 1f);
                        hasSource = 1f;
                    }
                }
            }
            blit(main, copy, GL11.GL_NEAREST);
            ShaderInstance sh = FxShaders.impactFlash;
            sh.setSampler("DiffuseSampler", copy.getColorTextureId());
            boolean hasDepth = depthValid && depth != null && near != null;
            sh.setSampler("DepthSampler", hasDepth ? depth.getDepthTextureId() : copy.getColorTextureId());
            sh.setSampler("NearSampler", hasDepth ? near.getDepthTextureId() : copy.getColorTextureId());
            sh.safeGetUniform("InvViewProjMat").set(INV_VIEW_PROJ);
            sh.safeGetUniform("ScreenSize").set((float) main.width, (float) main.height);
            sh.safeGetUniform("LightScreen").set(uvX, uvY, lightDepth, hasSource);
            sh.safeGetUniform("FlashParams").set((float) fs.stage(), fs.blackness(), fs.collapse(), fs.seed());
            sh.safeGetUniform("NearHand").set(AtmosphereRenderer.NEAR_HAND);
            quad(sh, main);
        }

        float grade = CameraDirector.has(CameraShot.CINEMA) ? CameraDirector.weight() : 0;
        if (grade > 0 && FxShaders.grade != null) {
            blit(main, copy, GL11.GL_NEAREST);
            ShaderInstance sh = FxShaders.grade;
            sh.setSampler("DiffuseSampler", copy.getColorTextureId());
            sh.safeGetUniform("Amount").set(grade);
            quad(sh, main);
        }

        restore(main);
    }

    /** As vanilla leaves things after its own post effect: the next call clears depth, which obeys the depth mask. */
    private static void restore(RenderTarget main) {
        RenderSystem.colorMask(true, true, true, true);
        RenderSystem.depthMask(true);
        main.bindWrite(true);
    }

    /**
     * {@code from} blurred by {@code radius} (in full-size pixels), worked at half size; put through {@code first} before
     * that, if there is one. For apoc-fx's own passes; good until the next.
     */
    public static RenderTarget blurHalf(RenderTarget from, @Nullable ShaderInstance first, float radius) {
        ShaderInstance sh = FxShaders.blur;
        blit(from, halfA, GL11.GL_LINEAR);
        if (sh == null) return halfA;
        if (first != null) {
            first.setSampler("DiffuseSampler", halfA.getColorTextureId());
            quad(first, halfB);
            blit(halfB, halfA, GL11.GL_NEAREST);
        }
        sh.safeGetUniform("Radius").set(radius / 2);
        sh.safeGetUniform("OutSize").set((float) halfA.width, (float) halfA.height);
        sh.safeGetUniform("BlurDir").set(1f, 0f);
        sh.setSampler("DiffuseSampler", halfA.getColorTextureId());
        quad(sh, halfB);
        sh.safeGetUniform("BlurDir").set(0f, 1f);
        sh.setSampler("DiffuseSampler", halfB.getColorTextureId());
        quad(sh, halfA);
        return halfA;
    }

    /** Copies colour from one target to another. For apoc-fx's own passes. */
    public static void blit(RenderTarget from, RenderTarget to, int filter) {
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, from.frameBufferId);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, to.frameBufferId);
        GlStateManager._glBlitFrameBuffer(0, 0, from.width, from.height, 0, 0, to.width, to.height, GL11.GL_COLOR_BUFFER_BIT, filter);
    }

    /** One quad over {@code into} with {@code sh}: no blending, no depth. */
    public static void quad(ShaderInstance sh, RenderTarget into) {
        into.bindWrite(true);
        RenderSystem.disableBlend();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.colorMask(true, true, true, false);
        sh.apply();
        BufferBuilder bb = RenderSystem.renderThreadTesselator().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
        bb.addVertex(0f, 0f, 0f);
        bb.addVertex(1f, 0f, 0f);
        bb.addVertex(1f, 1f, 0f);
        bb.addVertex(0f, 1f, 0f);
        BufferUploader.draw(bb.buildOrThrow());
        sh.clear();
    }
}

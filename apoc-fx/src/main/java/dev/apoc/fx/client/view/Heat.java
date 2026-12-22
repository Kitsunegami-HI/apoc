package dev.apoc.fx.client.view;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import dev.apoc.fx.ApocFx;
import dev.apoc.fx.client.dissolve.Dissolves;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.slf4j.Logger;

/**
 * What is warm, for a thermal imager ({@link View.Kind#THERMAL}): everything alive but what is {@link #COLD}, and
 * whatever burns. Their renderers draw them once more at apoc-fx's insertion point, when the world is done, into a
 * picture of nothing else; what the world's depth has before them hides them, and so does what is {@link Heatproof}.
 */
public final class Heat {
    private static final Logger LOG = LogUtils.getLogger();
    /** Alive, if one can call it that, and no warmer than the walls. */
    public static final TagKey<EntityType<?>> COLD = TagKey.create(Registries.ENTITY_TYPE, ApocFx.id("cold"));
    /** How warm: 0–1. */
    private static final float NONE = 0, BODY = 0.8f, FIRE = 1;

    private static final HeatBuffers BUFFERS = new HeatBuffers();
    private static final Heatproof HEATPROOF = new Heatproof();
    /** Those whose renderer does not bear being called just then. */
    private static final Set<EntityType<?>> LEFT_OUT = new HashSet<>();
    private static final List<Predicate<Entity>> HOT = new CopyOnWriteArrayList<>();
    private static long took;

    private Heat() {}

    /** Whomever {@code which} says shows as hot as what burns: a client feature that knows of a heat of its own says so here, once. */
    public static void hot(Predicate<Entity> which) {
        HOT.add(which);
    }

    /**
     * Into {@code into}, at that: how warm it shows, whether it burns, and that it is there.
     *
     * @param depth    the world's depth
     * @param viewProj takes camera-relative world coordinates to the screen as the world was drawn
     * @param range    blocks to where it ends; 0: nowhere
     */
    static void draw(RenderTarget into, RenderTarget depth, Matrix4f viewProj, Matrix4f invViewProj, float range) {
        long start = System.nanoTime();
        gather();
        RenderSystem.colorMask(true, true, true, true);
        RenderSystem.depthMask(true);
        into.setClearColor(0, 0, 0, 0);
        into.clear(Minecraft.ON_OSX);
        ShaderInstance sh = ViewShaders.heat;
        if (sh != null) {
            into.bindWrite(true);
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.disableBlend();
            RenderSystem.disableCull();
            sh.setSampler("DepthSampler", depth.getDepthTextureId());
            sh.safeGetUniform("ViewProjMat").set(viewProj);
            sh.safeGetUniform("InvViewProjMat").set(invViewProj);
            sh.safeGetUniform("OutSize").set((float) into.width, (float) into.height);
            sh.safeGetUniform("Reach").set(range);
            BUFFERS.draw(sh);
            RenderSystem.enableCull();
        }
        took = System.nanoTime() - start;
    }

    /** What the last frame's took of the render thread, in nanoseconds; for a development scene. */
    public static long took() {
        return took;
    }

    private static void gather() {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        Camera camera = mc.gameRenderer.getMainCamera();
        // Water lets no heat through.
        if (level == null || camera.getFluidInCamera() == FogType.WATER) return;
        Vec3 eye = camera.getPosition();
        Frustum frustum = mc.levelRenderer.getFrustum();
        EntityRenderDispatcher dispatcher = mc.getEntityRenderDispatcher();
        HEATPROOF.clear();
        dispatcher.setRenderShadow(false);
        try {
            for (Entity entity : level.entitiesForRendering()) {
                float warmth = of(entity);
                if (warmth <= NONE || !drawn(entity, mc, camera, frustum, eye) || LEFT_OUT.contains(entity.getType())) continue;
                float t = mc.getTimer().getGameTimeDeltaPartialTick(!level.tickRateManager().isEntityFrozen(entity));
                Vec3 at = entity.getPosition(t).subtract(eye);
                HEATPROOF.find(level, eye, at, entity);
                BUFFERS.next(warmth, warmth >= FIRE);
                try {
                    dispatcher.render(entity, at.x, at.y, at.z, Mth.lerp(t, entity.yRotO, entity.getYRot()), t, new PoseStack(), BUFFERS, LightTexture.FULL_BRIGHT);
                } catch (RuntimeException e) {
                    LOG.error("apoc-fx: a thermal imager does not show any {} from now on", EntityType.getKey(entity.getType()), e);
                    LEFT_OUT.add(entity.getType());
                    BUFFERS.drop();
                    return;
                }
            }
            HEATPROOF.draw(level, eye, BUFFERS.heatproof());
        } finally {
            dispatcher.setRenderShadow(true);
        }
    }

    private static float of(Entity entity) {
        if (entity.isInvisible() || entity.isSpectator()) return NONE;
        if (entity.isOnFire()) return FIRE;
        for (Predicate<Entity> hot : HOT) if (hot.test(entity)) return FIRE;
        return entity instanceof LivingEntity && !entity.getType().is(COLD) ? BODY : NONE;
    }

    /** Whether it is among what the world was drawn with: as {@link LevelRenderer} has it. */
    private static boolean drawn(Entity entity, Minecraft mc, Camera camera, Frustum frustum, Vec3 eye) {
        if (entity == camera.getEntity() && !camera.isDetached() && !(entity instanceof LivingEntity living && living.isSleeping())) return false;
        if (entity instanceof LocalPlayer && entity != camera.getEntity() && entity != mc.player) return false;
        if (Dissolves.dissolving(entity)) return false;
        return (mc.getEntityRenderDispatcher().shouldRender(entity, frustum, eye.x, eye.y, eye.z) || entity.hasIndirectPassenger(mc.player))
                && (entity.level().isOutsideBuildHeight(entity.getBlockY()) || mc.levelRenderer.isSectionCompiled(entity.blockPosition()));
    }
}

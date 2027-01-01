package dev.apoc.raid.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.apoc.lib.tag.ApocTags;
import dev.apoc.raid.corpse.MobCorpse;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.inventory.InventoryMenu;

/**
 * A monster's corpse: the monster as its own renderer draws it, laid on its back or its front; where there is no room
 * for that, up to its waist in the ground it fell apart on. An infected one has turned to ash, all grey.
 */
public class MobCorpseRenderer extends EntityRenderer<MobCorpse> {
    /** How far the middle of the body is over the ground it lies on. */
    private static final float THICK = 0.08f;

    private final Map<MobCorpse, Optional<LivingEntity>> bodies = new WeakHashMap<>();

    public MobCorpseRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 0.5f;
    }

    /** One of its kind, that is only drawn; null if there is no such thing. */
    private @Nullable LivingEntity body(MobCorpse corpse) {
        return bodies.computeIfAbsent(corpse, c -> c.mob().map(type -> stand(c, type))).orElse(null);
    }

    @Override
    public void render(MobCorpse corpse, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        if (corpse.dying()) return;
        LivingEntity body = body(corpse);
        if (body != null) {
            MultiBufferSource drawn = body.getType().is(ApocTags.Entities.INFECTED) ? type -> new Ash(buffers.getBuffer(type)) : buffers;
            drawLying(entityRenderDispatcher, body, corpse.pose(), corpse.getYRot(), pose, drawn, light);
        }
        super.render(corpse, yaw, partialTick, pose, buffers, light);
    }

    /**
     * Draws {@code body}, one only drawn, as its own renderer does, laid out as a corpse at {@code yRot}: on its back or
     * its front, or up to its waist in the ground. Also for a corpse left by a companion ({@link CorpseRenderer}).
     */
    static void drawLying(net.minecraft.client.renderer.entity.EntityRenderDispatcher dispatcher, LivingEntity body, dev.apoc.raid.corpse.CorpsePose lie,
                          float yRot, PoseStack pose, MultiBufferSource buffers, int light) {
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(180 - yRot));
        float middle = body.getBbHeight() / 2;
        // A broad torso would otherwise lie half underground.
        float lift = THICK;
        if (MobCorpse.broadInfected(body.getType())) lift += body.getBbWidth() * 0.25F;
        switch (lie) {
            case BACK -> lay(pose, 90, middle, lift);
            case FRONT -> lay(pose, -90, middle, lift);
            default -> {
                pose.translate(0, -middle, 0);
                pose.mulPose(Axis.ZP.rotationDegrees(8));
            }
        }
        dispatcher.getRenderer(body).render(body, 0, 0, pose, buffers, light);
        pose.popPose();
    }

    /** One of {@code type}, only drawn, where {@code corpse} lies, facing as a corpse is laid; null if there is no such living thing. */
    static @Nullable LivingEntity stand(net.minecraft.world.entity.Entity corpse, net.minecraft.world.entity.EntityType<?> type) {
        net.minecraft.world.entity.Entity entity = type.create(corpse.level());
        if (!(entity instanceof LivingEntity body)) return null;
        body.moveTo(corpse.position());
        body.yBodyRot = body.yBodyRotO = body.yHeadRot = body.yHeadRotO = 180;
        return body;
    }

    @Override
    protected float getShadowRadius(MobCorpse corpse) {
        return corpse.dying() ? 0 : super.getShadowRadius(corpse);
    }

    /** Lays what stands facing -z on its back, or its front if turned the other way, its middle over where it stood. */
    private static void lay(PoseStack pose, float degrees, float middle, float lift) {
        pose.translate(0, lift, 0);
        pose.mulPose(Axis.XP.rotationDegrees(degrees));
        pose.translate(0, -middle, 0);
    }

    @Override
    public ResourceLocation getTextureLocation(MobCorpse corpse) {
        return InventoryMenu.BLOCK_ATLAS;
    }

    /** Whatever is drawn, in ash's grey: darkened, and whitened as vanilla whitens a creeper about to go off. */
    private record Ash(VertexConsumer to) implements VertexConsumer {
        private static final int WHITE = OverlayTexture.u(0.4f);
        private static final float DARK = 0.4f;

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            to.addVertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            to.setColor((int) (red * DARK), (int) (green * DARK), (int) (blue * DARK), alpha);
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            to.setUv(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            to.setUv1(WHITE, v);
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            to.setUv2(u, v);
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            to.setNormal(x, y, z);
            return this;
        }
    }
}

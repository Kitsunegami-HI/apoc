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
        return bodies.computeIfAbsent(corpse, c -> c.mob().map(type -> type.create(c.level())).filter(LivingEntity.class::isInstance).map(entity -> {
            LivingEntity body = (LivingEntity) entity;
            body.moveTo(c.position());
            body.yBodyRot = body.yBodyRotO = body.yHeadRot = body.yHeadRotO = 180;
            return body;
        })).orElse(null);
    }

    @Override
    public void render(MobCorpse corpse, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        if (corpse.dying()) return;
        LivingEntity body = body(corpse);
        if (body != null) {
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(180 - corpse.getYRot()));
            float middle = body.getBbHeight() / 2;
            switch (corpse.pose()) {
                case BACK -> lay(pose, 90, middle);
                case FRONT -> lay(pose, -90, middle);
                default -> {
                    pose.translate(0, -middle, 0);
                    pose.mulPose(Axis.ZP.rotationDegrees(8));
                }
            }
            MultiBufferSource drawn = body.getType().is(ApocTags.Entities.INFECTED) ? type -> new Ash(buffers.getBuffer(type)) : buffers;
            entityRenderDispatcher.getRenderer(body).render(body, 0, 0, pose, drawn, light);
            pose.popPose();
        }
        super.render(corpse, yaw, partialTick, pose, buffers, light);
    }

    @Override
    protected float getShadowRadius(MobCorpse corpse) {
        return corpse.dying() ? 0 : super.getShadowRadius(corpse);
    }

    /** Lays what stands facing -z on its back, or its front if turned the other way, its middle over where it stood. */
    private static void lay(PoseStack pose, float degrees, float middle) {
        pose.translate(0, THICK, 0);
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

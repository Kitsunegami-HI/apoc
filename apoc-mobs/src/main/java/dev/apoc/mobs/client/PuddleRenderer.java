package dev.apoc.mobs.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.kind.Puddle;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Draws a puddle on the ground it lies on, block by block as a shadow falls, up a step and down one: acid that shines, or
 * scorched ground with the game's own flames on it.
 */
public class PuddleRenderer extends EntityRenderer<Puddle> {
    private static final ResourceLocation ACID = ApocMobs.id("textures/entity/puddle/acid.png"), FIRE = ApocMobs.id("textures/entity/puddle/fire.png");
    /** Flames to a puddle, and how high one is, of a block. */
    private static final int FLAMES = 5;
    private static final float FLAME = 0.55F;

    private final BlockRenderDispatcher blocks;

    public PuddleRenderer(EntityRendererProvider.Context context) {
        super(context);
        blocks = context.getBlockRenderDispatcher();
    }

    @Override
    public void render(Puddle puddle, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        float there = puddle.there(partialTick), r = puddle.radius();
        if (there <= 0) return;
        boolean fire = puddle.of() == Puddle.Of.FIRE;
        VertexConsumer ground = buffers.getBuffer(RenderType.entityTranslucent(getTextureLocation(puddle)));
        // Two that overlap must not lie in one plane.
        float lift = 0.01F + (puddle.getId() % 7) * 0.0015F;
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(puddle.getX() - r, puddle.getY(), puddle.getZ() - r),
                BlockPos.containing(puddle.getX() + r, puddle.getY(), puddle.getZ() + r))) {
            double top = top(puddle.level(), pos, puddle.getY());
            if (Double.isNaN(top)) continue;
            float x0 = (float) Math.max(pos.getX() - puddle.getX(), -r), x1 = (float) Math.min(pos.getX() + 1 - puddle.getX(), r);
            float z0 = (float) Math.max(pos.getZ() - puddle.getZ(), -r), z1 = (float) Math.min(pos.getZ() + 1 - puddle.getZ(), r);
            float y = (float) (top - puddle.getY()) + lift;
            int lit = fire ? light : LightTexture.pack(Math.max(11, LightTexture.block(light)), LightTexture.sky(light));
            for (float[] c : new float[][] {{x0, z0}, {x0, z1}, {x1, z1}, {x1, z0}}) {
                // It spreads from the middle: what is drawn is drawn in place, further in the texture's own edge.
                float u = 0.5F + c[0] / (2 * r) / spread(there), v = 0.5F + c[1] / (2 * r) / spread(there);
                ground.addVertex(pose.last(), c[0], y, c[1]).setColor(1, 1, 1, Math.min(1, there * 1.5F)).setUv(Mth.clamp(u, 0, 1), Mth.clamp(v, 0, 1))
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(lit).setNormal(pose.last(), 0, 1, 0);
            }
        }
        if (fire) flames(puddle, there, pose, buffers);
        super.render(puddle, yaw, partialTick, pose, buffers, light);
    }

    /** How much of its breadth it has. */
    private static float spread(float there) {
        return 0.5F + 0.5F * there;
    }

    private void flames(Puddle puddle, float there, PoseStack pose, MultiBufferSource buffers) {
        RandomSource random = RandomSource.create(puddle.getId());
        BlockState flame = Blocks.FIRE.defaultBlockState();
        for (int i = 0; i < FLAMES; i++) {
            float turn = i * Mth.TWO_PI / (FLAMES - 1), out = i == 0 ? 0 : puddle.radius() * (0.45F + random.nextFloat() * 0.2F), size = FLAME * there * (0.8F + random.nextFloat() * 0.5F);
            float x = Mth.cos(turn) * out, z = Mth.sin(turn) * out;
            double top = top(puddle.level(), BlockPos.containing(puddle.getX() + x, puddle.getY(), puddle.getZ() + z), puddle.getY());
            if (Double.isNaN(top)) continue;
            pose.pushPose();
            pose.translate(x, top - puddle.getY(), z);
            pose.mulPose(Axis.YP.rotationDegrees(random.nextFloat() * 90));
            pose.scale(size, size, size);
            pose.translate(-0.5F, 0, -0.5F);
            blocks.renderSingleBlock(flame, pose, buffers, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
            pose.popPose();
        }
    }

    /** How high the ground is at {@code pos}, no more than a step from {@code y}; not a number where there is none. */
    private static double top(Level level, BlockPos pos, double y) {
        for (int up = 1; up >= -1; up--) {
            BlockPos at = pos.above(up);
            double top = level.getBlockState(at).getCollisionShape(level, at).max(Direction.Axis.Y);
            if (top > 0 && level.getBlockState(at.above()).getCollisionShape(level, at.above()).isEmpty()) {
                double high = at.getY() + top;
                return Math.abs(high - y) <= 1.05 ? high : Double.NaN;
            }
        }
        return Double.NaN;
    }

    @Override
    public ResourceLocation getTextureLocation(Puddle puddle) {
        return puddle.of() == Puddle.Of.FIRE ? FIRE : ACID;
    }
}

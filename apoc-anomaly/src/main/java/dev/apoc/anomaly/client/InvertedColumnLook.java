package dev.apoc.anomaly.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.apoc.anomaly.field.AnomalyEntity;
import dev.apoc.anomaly.field.InvertedColumn;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * The inverted column: dust going up in it from its foot to its top, in streaks, and bits of the ground among it that fall
 * upwards as whoever steps in does, and hang turning where they will come to hang.
 */
final class InvertedColumnLook implements AnomalyLook {
    /** So many of them for each block of its height, or for each block of what it stands on; and no more than so many. */
    private static final float DUST = 20, BITS = 1.7f;
    private static final int MOST_DUST = 560, MOST_BITS = 48;
    /** The part of its way up in which one gets to its speed. */
    private static final float START = 0.12f;

    /** @param speed in blocks a tick; {@code from} where in its round it is at first, 0–1 */
    private record Mote(float out, float way, float from, float speed, float size, float shade) {}

    /** @param rests how long it hangs at the top, in ticks */
    private record Bit(BlockState of, float size, float out, float way, float from, float speed, float rests, float tumble, float hangs) {}

    private record Dust(float height, List<Mote> motes, List<Bit> bits) {}

    private final Map<Integer, Dust> dust = new HashMap<>();

    private static Dust scatter(AnomalyEntity one) {
        Level level = one.level();
        RandomSource random = RandomSource.create(one.blockPosition().asLong());
        float r = one.shape().radius(), h = one.shape().height();
        List<BlockState> ground = new ArrayList<>();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int i = 0; i < 8; i++) {
            double way = random.nextDouble() * Math.TAU, out = Math.sqrt(random.nextDouble()) * r;
            for (int down = 0; down < 5; down++) {
                p.set(one.getX() + Math.cos(way) * out, one.getY() - down, one.getZ() + Math.sin(way) * out);
                BlockState there = level.getBlockState(p);
                if (there.getCollisionShape(level, p).isEmpty()) continue;
                if (there.getRenderShape() == RenderShape.MODEL && !there.hasBlockEntity()) ground.add(there.is(Blocks.GRASS_BLOCK) ? Blocks.DIRT.defaultBlockState() : there);
                break;
            }
        }
        if (ground.isEmpty()) ground.add(Blocks.GRAVEL.defaultBlockState());
        List<Mote> motes = new ArrayList<>();
        for (int i = (int) Math.min(MOST_DUST, DUST * h * Math.max(1, r / 1.5f)); i > 0; i--) {
            motes.add(new Mote(Mth.sqrt(random.nextFloat()) * r, random.nextFloat() * Mth.TWO_PI, random.nextFloat(), 0.12f + 0.22f * random.nextFloat(),
                    0.012f + 0.02f * random.nextFloat(), random.nextInt(3) == 0 ? 0.3f + 0.2f * random.nextFloat() : 0.8f + 0.2f * random.nextFloat()));
        }
        List<Bit> bits = new ArrayList<>();
        for (int i = (int) Math.min(MOST_BITS, 8 + BITS * h * Math.max(1, r / 1.5f)); i > 0; i--) {
            bits.add(new Bit(ground.get(random.nextInt(ground.size())), 0.07f + 0.21f * random.nextFloat() * random.nextFloat(), (0.1f + 0.85f * Mth.sqrt(random.nextFloat())) * r, random.nextFloat() * Mth.TWO_PI,
                    random.nextFloat(), 0.16f + 0.2f * random.nextFloat(), 30 + 150 * random.nextFloat(), 3 + 6 * random.nextFloat(), random.nextFloat()));
        }
        return new Dust(h, List.copyOf(motes), List.copyOf(bits));
    }

    /** How far up it is, 0–1, at {@code at} (0–1) of its time: slow to start, as anything that falls. */
    private static float up(float at) {
        return at < START ? at * at / (2 * START * (1 - START / 2)) : (at - START / 2) / (1 - START / 2);
    }

    @Override
    public void render(AnomalyEntity one, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        if (one.phase() == AnomalyEntity.Phase.SPENT || one.kind() == null) return;
        Dust all = dust.get(one.getId());
        if (all == null || all.height() != one.shape().height()) dust.put(one.getId(), all = scatter(one));
        double time = one.level().getGameTime() % 1728000 + (double) partialTick;
        float hang = one.kind().behaviour() instanceof InvertedColumn c ? c.hang() : 0.5f, h = all.height(), top = Math.max(0.5f, h - hang);

        int[] lit = new int[Mth.ceil(h / 3) + 1];
        for (int i = 0; i < lit.length; i++) lit[i] = LevelRenderer.getLightColor(one.level(), BlockPos.containing(one.getX(), one.getY() + 0.5 + i * 3, one.getZ()));

        for (Bit bit : all.bits()) {
            float rises = top / bit.speed(), whole = rises + bit.rests(), at = (float) ((time / whole + bit.from()) % 1) * whole;
            float gone = Math.max(0, at - rises), y = top * up(Math.min(1, at / rises)) + (at > rises ? 0.25f * (bit.hangs() - 0.5f) + 0.05f * Mth.sin(gone * 0.07f) : 0);
            // Eased into its place, not stopped in it.
            if (at > rises && gone < 12) y = Mth.lerp(Mth.sin(gone / 12 * Mth.HALF_PI), top, y);
            float grown = Mth.clamp(at / 6, 0, 1) * Mth.clamp((whole - at) / 14, 0, 1), size = bit.size() * grown;
            if (size < 0.004f) continue;
            float way = bit.way() + (float) (time * 0.012), x = Mth.cos(way) * bit.out(), z = Mth.sin(way) * bit.out(), turned = (float) ((time * bit.tumble()) % 360);
            pose.pushPose();
            pose.translate(x, y + bit.size() / 2, z);
            pose.mulPose(Axis.YP.rotationDegrees(turned));
            pose.mulPose(Axis.XP.rotationDegrees(turned * 2));
            pose.scale(size, size, size);
            pose.translate(-0.5, -0.5, -0.5);
            Minecraft.getInstance().getBlockRenderer().renderSingleBlock(bit.of(), pose, buffers, lit[Mth.clamp((int) (y / 3), 0, lit.length - 1)], OverlayTexture.NO_OVERLAY);
            pose.popPose();
        }

        Vec3 eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        // From afar each is thicker, or it would be lost between two points of the screen.
        float least = 0.0016f * (float) Math.sqrt((eye.x - one.getX()) * (eye.x - one.getX()) + (eye.z - one.getZ()) * (eye.z - one.getZ()));
        // Each a streak that stands upright and faces whoever looks, and trails off below: which way it goes is to be seen at a glance.
        Vector3f left = Minecraft.getInstance().gameRenderer.getMainCamera().getLeftVector();
        float sx = left.x, sz = left.z, flat = Math.max(1.0e-3f, Mth.sqrt(sx * sx + sz * sz));
        sx /= flat;
        sz /= flat;
        VertexConsumer to = buffers.getBuffer(Solids.GLASS);
        PoseStack.Pose last = pose.last();
        for (Mote mote : all.motes()) {
            float at = (float) ((time * mote.speed() / h + mote.from()) % 1), y = h * up(at);
            float way = mote.way() + 0.5f * Mth.sin(y * 0.35f + mote.way() * 5), x = Mth.cos(way) * mote.out(), z = Mth.sin(way) * mote.out();
            // One right before the eye of someone going up in it would be a slab across the screen.
            float off = (float) Math.sqrt((x + one.getX() - eye.x) * (x + one.getX() - eye.x) + (z + one.getZ() - eye.z) * (z + one.getZ() - eye.z));
            float seen = Mth.clamp(y / 0.8f, 0, 1) * Mth.clamp((h - y) / 1.6f, 0, 1) * Mth.clamp((off - 0.5f) / 0.9f, 0, 1);
            if (seen <= 0.02f) continue;
            float w = Math.max(mote.size(), least), tall = mote.size() * (4 + 66 * mote.speed() * Mth.clamp(at / START, 0.1f, 1));
            int color = FastColor.ARGB32.color((int) (225 * seen), (int) (232 * mote.shade()), (int) (222 * mote.shade()), (int) (202 * mote.shade()));
            int l = lit[Mth.clamp((int) (y / 3), 0, lit.length - 1)];
            float foot = Math.max(0, y - tall);
            corner(to, last, x - sx * w * 0.4f, foot, z - sz * w * 0.4f, color & 0xFFFFFF, l);
            corner(to, last, x + sx * w * 0.4f, foot, z + sz * w * 0.4f, color & 0xFFFFFF, l);
            corner(to, last, x + sx * w, y, z + sz * w, color, l);
            corner(to, last, x - sx * w, y, z - sz * w, color, l);
        }
    }

    private static void corner(VertexConsumer to, PoseStack.Pose pose, float x, float y, float z, int color, int light) {
        to.addVertex(pose, x, y, z).setColor(color).setUv(0.5f, 0.5f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0, 1, 0);
    }

    @Override
    public void gone(AnomalyEntity one) {
        dust.remove(one.getId());
    }
}

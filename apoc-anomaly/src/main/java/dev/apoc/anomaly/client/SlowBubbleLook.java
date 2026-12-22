package dev.apoc.anomaly.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.apoc.anomaly.field.About;
import dev.apoc.anomaly.field.AnomalyEntity;
import dev.apoc.anomaly.field.SlowBubble;
import dev.apoc.fx.client.warp.SpaceWarp;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;

/**
 * The slow bubble: a skin as of soap, thick only where one looks along it, that bends what is behind it a little; and in
 * it the drops of the last rain, still on their way down. When it rains there are more of them, and the rain itself ends on
 * the skin ({@code mixin.client.LevelRendererMixin}).
 */
public final class SlowBubbleLook implements AnomalyLook {
    private static final int ROUND = 40, HIGH = 20;
    /** Drops for each cubic block: of the last rain, and of this one. */
    private static final float LEFT = 0.3f, RAIN = 1.1f;
    private static final int MOST = 480;
    /** Further off than this none are drawn, in blocks. */
    private static final double SEEN = 40;
    /** Seen from both sides, by its own light and that of the place, and it hides nothing: it is not in the depth. */
    private static final RenderType SKIN = RenderType.entityTranslucentEmissive(Solids.WHITE, false);

    /** The corners of a square, going round it: across at one, and along at the one before. */
    private static final int[] ACROSS = {1, 1, -1, -1};

    private record Drop(float x, float y, float z, float size) {}

    private record Rain(float radius, List<Drop> drops) {}

    private final Map<Integer, Rain> rain = new HashMap<>();

    /** Down to where rain falls at {@code x}, {@code z}, if a slow bubble is in its way: over it; else as low as it goes. */
    public static int roof(Level level, int x, int z) {
        int roof = Integer.MIN_VALUE;
        for (AnomalyEntity one : About.in(level)) {
            if (one.kind() == null || !(one.kind().behaviour() instanceof SlowBubble) || one.phase() == AnomalyEntity.Phase.SPENT) continue;
            Vec3 m = one.middle();
            double r = one.shape().radius(), dx = x + 0.5 - m.x, dz = z + 0.5 - m.z, up = r * r - dx * dx - dz * dz;
            if (up > 0) roof = Math.max(roof, Mth.floor(m.y + Math.sqrt(up)));
        }
        return roof;
    }

    private static Rain scatter(AnomalyEntity one) {
        RandomSource random = RandomSource.create(one.blockPosition().asLong());
        float r = one.shape().radius();
        List<Drop> drops = new ArrayList<>();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int i = (int) Math.min(MOST, 4.19f * r * r * r * RAIN); i > 0; i--) {
            float x, y, z;
            do {
                x = random.nextFloat() * 2 - 1;
                y = random.nextFloat() * 2 - 1;
                z = random.nextFloat() * 2 - 1;
            } while (x * x + y * y + z * z > 0.94f);
            p.set(one.getX() + x * r, one.getY() + y * r, one.getZ() + z * r);
            // None hangs in a wall; those that would are left out, so that the first are the first still.
            if (one.level().getBlockState(p).getCollisionShape(one.level(), p).isEmpty()) drops.add(new Drop(x * r, y * r, z * r, 0.045f + 0.05f * random.nextFloat()));
        }
        return new Rain(r, List.copyOf(drops));
    }

    @Override
    public void render(AnomalyEntity one, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        if (one.phase() == AnomalyEntity.Phase.SPENT || !(one.level() instanceof ClientLevel level)) return;
        Vec3 eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        float r = one.shape().radius();
        if (one.outside(eye) < SEEN) {
            Rain all = rain.get(one.getId());
            if (all == null || all.radius() != r) rain.put(one.getId(), all = scatter(one));
            float falls = level.getRainLevel(partialTick);
            int shown = (int) (all.drops().size() * Mth.lerp(falls, LEFT / RAIN, 1));
            float bright = bright(level, one.middle(partialTick), partialTick);
            VertexConsumer to = buffers.getBuffer(SKIN);
            for (int i = 0; i < shown; i++) drop(all.drops().get(i), pose.last(), to, bright);
        }
        skin(one, level, partialTick, pose, buffers.getBuffer(SKIN), one.middle(partialTick), eye, r);
    }

    /** How bright it is there, 0–1; never quite dark, or the bubble would not be seen at all by night. */
    private static float bright(ClientLevel level, Vec3 where, float partialTick) {
        BlockPos at = BlockPos.containing(where);
        return Mth.lerp(Math.max(level.getBrightness(LightLayer.BLOCK, at) / 15f, level.getBrightness(LightLayer.SKY, at) / 15f * level.getSkyDarken(partialTick)), 0.34f, 1);
    }

    /** A long drop, four-sided, pointed above and below; as water does, it takes its light from under it. */
    private static void drop(Drop drop, PoseStack.Pose pose, VertexConsumer to, float bright) {
        float wide = drop.size() * 0.3f, low = -drop.size() * 0.35f;
        for (int side = 0; side < 4; side++) {
            float ax = drop.x() + wide * ACROSS[side], az = drop.z() + wide * ACROSS[(side + 1) % 4], bx = drop.x() + wide * ACROSS[(side + 1) % 4], bz = drop.z() + wide * ACROSS[(side + 2) % 4];
            int over = shade(side % 2 == 0 ? 0.8f : 0.92f, bright), under = shade(side % 2 == 0 ? 1 : 0.88f, bright);
            corner(to, pose, drop.x(), drop.y() + drop.size(), drop.z(), over);
            corner(to, pose, ax, drop.y() + low, az, over);
            corner(to, pose, bx, drop.y() + low, bz, over);
            corner(to, pose, drop.x(), drop.y() + drop.size(), drop.z(), over);
            corner(to, pose, drop.x(), drop.y() - drop.size() * 0.8f, drop.z(), under);
            corner(to, pose, bx, drop.y() + low, bz, under);
            corner(to, pose, ax, drop.y() + low, az, under);
            corner(to, pose, drop.x(), drop.y() - drop.size() * 0.8f, drop.z(), under);
        }
    }

    private static int shade(float by, float bright) {
        return FastColor.ARGB32.color(180, (int) (222 * by * bright), (int) (238 * by * bright), (int) (255 * by * bright));
    }

    private static void skin(AnomalyEntity one, ClientLevel level, float partialTick, PoseStack pose, VertexConsumer to, Vec3 middle, Vec3 eye, float r) {
        float lit = bright(level, middle, partialTick), time = (one.tickCount + partialTick) / 20f;
        float ex = (float) (eye.x - middle.x), ey = (float) (eye.y - middle.y), ez = (float) (eye.z - middle.z);
        PoseStack.Pose last = pose.last();
        int[] colors = new int[(ROUND + 1) * (HIGH + 1)];
        for (int j = 0; j <= HIGH; j++) for (int i = 0; i <= ROUND; i++) colors[j * (ROUND + 1) + i] = color(Ball.X[j][i], Ball.Y[j], Ball.Z[j][i], r, ex, ey, ez, time, lit);
        for (int j = 0; j < HIGH; j++) for (int i = 0; i < ROUND; i++) {
            corner(to, last, j, i, r, colors);
            corner(to, last, j + 1, i, r, colors);
            corner(to, last, j + 1, i + 1, r, colors);
            corner(to, last, j, i + 1, r, colors);
        }
    }

    /** The skin at a point of it: thicker the more one looks along it, and of a colour that goes with that, in bands that wander. */
    private static int color(float x, float y, float z, float r, float ex, float ey, float ez, float time, float lit) {
        float dx = ex - x * r, dy = ey - y * r, dz = ez - z * r;
        float along = 1 - Math.abs(dx * x + dy * y + dz * z) / Math.max(1.0e-3f, Mth.sqrt(dx * dx + dy * dy + dz * dz));
        float bands = Mth.sin(along * 9 + y * 3.1f + 1.7f * Mth.sin(x * 2.3f + time * 0.11f) + 1.3f * Mth.sin(z * 2.9f - time * 0.09f));
        float thick = 0.045f + 0.03f * Math.max(0, bands) + 0.5f * along * along * along * along;
        float warm = 0.5f + 0.5f * bands;
        return FastColor.ARGB32.color((int) (255 * Mth.clamp(thick, 0, 0.6f)), (int) (lit * Mth.lerp(warm, 178, 236)), (int) (lit * Mth.lerp(warm, 226, 214)), (int) (lit * 250));
    }

    private static void corner(VertexConsumer to, PoseStack.Pose pose, int j, int i, float r, int[] colors) {
        corner(to, pose, Ball.X[j][i] * r, Ball.Y[j] * r, Ball.Z[j][i] * r, colors[j * (ROUND + 1) + i]);
    }

    /** Lit from above wherever it faces: how bright it is has been seen to. */
    private static void corner(VertexConsumer to, PoseStack.Pose pose, float x, float y, float z, int color) {
        to.addVertex(pose, x, y, z).setColor(color).setUv(0.5f, 0.5f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xF000F0).setNormal(pose, 0, 1, 0);
    }

    /** Points of a ball, by how high and how far round. */
    private static final class Ball {
        static final float[][] X = new float[HIGH + 1][ROUND + 1], Z = new float[HIGH + 1][ROUND + 1];
        static final float[] Y = new float[HIGH + 1];

        static {
            for (int j = 0; j <= HIGH; j++) {
                float up = Mth.PI * j / HIGH;
                Y[j] = Mth.cos(up);
                for (int i = 0; i <= ROUND; i++) {
                    float way = Mth.TWO_PI * (i % ROUND) / ROUND;
                    X[j][i] = Mth.sin(up) * Mth.cos(way);
                    Z[j][i] = Mth.sin(up) * Mth.sin(way);
                }
            }
        }
    }

    /** Turned a little about its middle, and only from some way off: near it, that would tear what is seen in it apart. */
    @Override
    public void warps(AnomalyEntity one, float partialTick, Consumer<SpaceWarp> warps) {
        double off = one.outside(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition());
        float twist = 0.24f * (float) Mth.clamp((off - 3) / 7, 0, 1);
        if (twist > 0.01f && one.phase() != AnomalyEntity.Phase.SPENT) warps.accept(new SpaceWarp(one.middle(partialTick), one.shape().radius() * 1.02f, 0, twist, 0, 0));
    }

    @Override
    public void gone(AnomalyEntity one) {
        rain.remove(one.getId());
    }
}

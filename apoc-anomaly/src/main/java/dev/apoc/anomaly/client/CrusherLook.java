package dev.apoc.anomaly.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.apoc.anomaly.field.AnomalyEntity;
import dev.apoc.fx.client.warp.SpaceWarp;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * The death zone: nothing to see but what it does. Bits of the ground under it hang in the air and turn about its middle,
 * and what is behind is drawn in. As it goes off they are all drawn to the middle; spent, they lie on the ground, and rise
 * again as it recovers.
 */
final class CrusherLook implements AnomalyLook {
    private static final int BITS = 22, DOWN = 14, UP = 60;

    /** A bit of ground: how it goes round, and where it lies when it does not. */
    private record Bit(BlockState of, float size, float out, float high, float way, float turns, float tumble, float ground) {}

    private final Map<Integer, List<Bit>> bits = new HashMap<>();

    /** How far off the ground they are: 1 hanging, 0 lying. */
    private static float risen(AnomalyEntity one, float partialTick) {
        if (one.phase() != AnomalyEntity.Phase.SPENT) return 1;
        float age = one.age() + partialTick, left = one.kind() == null ? 0 : one.kind().recover() - age;
        if (age < DOWN) return 1 - Mth.square(age / DOWN);
        return left < UP ? (float) Mth.smoothstep(Mth.clamp(1 - left / UP, 0, 1)) : 0;
    }

    /** How far it is through going off, 0–1. */
    private static float gripping(AnomalyEntity one, float partialTick) {
        if (one.phase() != AnomalyEntity.Phase.DISCHARGING || one.kind() == null || one.kind().discharge() <= 0) return 0;
        return Mth.clamp((one.age() + partialTick) / one.kind().discharge(), 0, 1);
    }

    private static List<Bit> scatter(AnomalyEntity one) {
        Level level = one.level();
        RandomSource random = RandomSource.create(one.blockPosition().asLong());
        float r = one.shape().radius();
        Vec3 at = one.position();
        List<Bit> all = new ArrayList<>();
        for (int i = 0; i < BITS; i++) {
            // One in two outside of where space bends, to be seen for what it is.
            float out = r * (i % 2 == 0 ? 0.35f + 0.5f * random.nextFloat() : 1.15f + 0.4f * random.nextFloat()), way = random.nextFloat() * Mth.TWO_PI;
            BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
            BlockState of = Blocks.GRAVEL.defaultBlockState();
            float ground = -r;
            for (int down = 0; down <= Mth.ceil(r) + 3; down++) {
                p.set(at.x + Math.cos(way) * out, at.y - down, at.z + Math.sin(way) * out);
                BlockState there = level.getBlockState(p);
                if (there.getCollisionShape(level, p).isEmpty()) continue;
                if (there.getRenderShape() == RenderShape.MODEL && !there.hasBlockEntity()) of = there.is(Blocks.GRASS_BLOCK) ? Blocks.DIRT.defaultBlockState() : there;
                ground = (float) (p.getY() + there.getCollisionShape(level, p).max(net.minecraft.core.Direction.Axis.Y) - at.y);
                break;
            }
            all.add(new Bit(of, 0.1f + 0.22f * random.nextFloat() * random.nextFloat(), out, (random.nextFloat() - 0.5f) * r * 1.2f, way,
                    (0.25f + 0.5f * random.nextFloat()) * (random.nextInt(5) == 0 ? -1 : 1), 20 + 60 * random.nextFloat(), ground));
        }
        return all;
    }

    @Override
    public void render(AnomalyEntity one, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        float time = (one.tickCount + partialTick) / 20f, risen = risen(one, partialTick), grip = gripping(one, partialTick);
        float in = 1 - grip * grip * grip * 0.92f;
        for (Bit bit : bits.computeIfAbsent(one.getId(), id -> scatter(one))) {
            float way = bit.way() + time * bit.turns() * risen + grip * grip * 4 * Math.signum(bit.turns());
            float x = Mth.cos(way) * bit.out() * in, z = Mth.sin(way) * bit.out() * in;
            float hangs = (bit.high() + 0.08f * Mth.sin(time * 1.3f + bit.way() * 3)) * in;
            float y = Mth.lerp(risen, bit.ground() + bit.size() / 2, hangs);
            pose.pushPose();
            pose.translate(x, y, z);
            float tumbled = (time * bit.tumble()) * risen;
            pose.mulPose(Axis.YP.rotationDegrees(bit.way() * 57 + tumbled));
            pose.mulPose(Axis.XP.rotationDegrees(tumbled * 0.7f));
            pose.scale(bit.size(), bit.size(), bit.size());
            pose.translate(-0.5, -0.5, -0.5);
            int lit = LevelRenderer.getLightColor(one.level(), BlockPos.containing(one.getX() + x, one.getY() + Math.max(y, bit.ground() + 0.2), one.getZ() + z));
            Minecraft.getInstance().getBlockRenderer().renderSingleBlock(bit.of(), pose, buffers, lit, OverlayTexture.NO_OVERLAY);
            pose.popPose();
        }
    }

    @Override
    public void warps(AnomalyEntity one, float partialTick, Consumer<SpaceWarp> warps) {
        float risen = risen(one, partialTick), grip = gripping(one, partialTick), time = (one.tickCount + partialTick) / 20f;
        float pull = 0.34f * risen * (1 + 0.12f * Mth.sin(time * 2.1f)) + 0.5f * grip * grip;
        // Let go all at once: space springs back a little past itself.
        if (one.phase() == AnomalyEntity.Phase.SPENT && one.age() < 6) pull = -0.35f * (1 - (one.age() + partialTick) / 6);
        if (Math.abs(pull) < 0.02f) return;
        warps.accept(new SpaceWarp(one.middle(partialTick), one.shape().radius() * 1.45f, pull, 0.25f * risen, 0.12f * risen, 0.35f * risen + 0.4f * grip));
    }

    @Override
    public void tick(AnomalyEntity one) {
        Level level = one.level();
        List<Bit> all = bits.get(one.getId());
        if (all == null || all.isEmpty()) return;
        boolean going = one.phase() == AnomalyEntity.Phase.DISCHARGING;
        if (one.phase() == AnomalyEntity.Phase.SPENT || !going && level.random.nextInt(3) != 0) return;
        for (int i = going ? 6 : 1; i > 0; i--) {
            Bit bit = all.get(level.random.nextInt(all.size()));
            double way = level.random.nextDouble() * Math.TAU, out = one.shape().radius() * 1.3;
            Vec3 at = one.position().add(Math.cos(way) * out, bit.ground() + 0.1, Math.sin(way) * out);
            Vec3 in = one.middle().subtract(at).scale(going ? 0.25 : 0.05);
            level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, bit.of()), at.x, at.y, at.z, in.x, in.y + 0.05, in.z);
        }
    }

    @Override
    public void gone(AnomalyEntity one) {
        bits.remove(one.getId());
    }
}

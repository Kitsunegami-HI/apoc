package dev.apoc.anomaly.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.apoc.anomaly.AnomalyTags;
import dev.apoc.anomaly.field.AnomalyEntity;
import dev.apoc.anomaly.field.AnomalyEntity.Phase;
import dev.apoc.anomaly.field.BallLightning;
import dev.apoc.fx.client.light.FlashBurstClient;
import dev.apoc.fx.client.veil.Veil;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/**
 * Ball lightning: a white heart in blue light, arcs crawling out of it and now and then down to the ground. As it strikes,
 * a bolt comes down into it where there is room overhead, and others go on from it to whoever they struck. It bursts into
 * sparks, and there is nothing there; they come together again as it recovers.
 */
final class BallLightningLook implements AnomalyLook {
    /** How long its sparks take to fly apart and to come together again, in ticks. */
    private static final int APART = 16, TOGETHER = 50;
    private static final int SPARKS = 26, CRAWLING = 7;
    /** How far up its bolt comes from, and with how little room there is none, in blocks. */
    private static final double SKY = 18, LOW = 5;
    private static final float HEART = 0.17f, BODY = 0.3f, EDGE = 0.4f;
    private static final int BLUE = 0x5A8CFF, PALE = 0xA9C8FF, LIGHT = 0x3C68FF;

    /** What is drawn of one but for the ball itself. */
    private static final class Drawn {
        long struck = Long.MIN_VALUE;
        List<BallLightning.Bolt> bolts = List.of();
        double room;
        Vec3 ground = Vec3.ZERO;
        long until;
    }

    private final Map<Integer, Drawn> drawn = new HashMap<>();

    private static int with(int rgb, float alpha) {
        return FastColor.ARGB32.color(Mth.clamp((int) (alpha * 255), 0, 255), rgb);
    }

    private static int recover(AnomalyEntity one) {
        return one.kind() == null ? 0 : one.kind().recover();
    }

    /** How far its sparks have come together again: 0 not begun, 1 it is whole. */
    private static float gathered(AnomalyEntity one, float partialTick) {
        return one.phase() != Phase.SPENT ? 1 : Mth.clamp(1 - (recover(one) - one.age() - partialTick) / TOGETHER, 0, 1);
    }

    /** How large the ball is: 1 as it is, 0 gone. */
    private static float size(AnomalyEntity one, float partialTick) {
        float age = one.age() + partialTick;
        return switch (one.phase()) {
            case CALM -> 1;
            case DISCHARGING -> one.kind() == null || one.kind().discharge() <= 0 ? 1 : 1 + 0.7f * Mth.sin(Mth.PI * Mth.clamp(age / one.kind().discharge(), 0, 1));
            case SPENT -> Math.max(1 - age / 4, (float) Mth.smoothstep(Mth.clamp(gathered(one, partialTick) * 2.2f - 1.2f, 0, 1)));
        };
    }

    @Override
    public double reach(AnomalyEntity one) {
        return one.phase() == Phase.DISCHARGING ? SKY : 3;
    }

    @Override
    public void render(AnomalyEntity one, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        Vec3 here = one.getPosition(partialTick), eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().subtract(here);
        float size = size(one, partialTick), time = one.level().getGameTime() % 24000 + partialTick;
        Drawn more = drawn.get(one.getId());
        PoseStack.Pose at = pose.last();
        VertexConsumer glow = buffers.getBuffer(Solids.GLOW);
        ball(one, at, glow, true, size, time, more, eye);
        sparks(one, partialTick, at, glow, true, eye);
        bolts(one, partialTick, here, at, glow, true, more, eye);
    }

    /** The light round all of that. */
    @Override
    public void veils(AnomalyEntity one, float partialTick, Consumer<Veil> veils) {
        veils.accept(new Veil(one.middle(partialTick), one.shape().radius() + reach(one), (camera, thin, light) -> {
            Vec3 here = one.getPosition(partialTick), eye = camera.subtract(here);
            PoseStack pose = new PoseStack();
            pose.translate(-eye.x, -eye.y, -eye.z);
            PoseStack.Pose at = pose.last();
            Drawn more = drawn.get(one.getId());
            ball(one, at, light, false, size(one, partialTick), one.level().getGameTime() % 24000 + partialTick, more, eye);
            sparks(one, partialTick, at, light, false, eye);
            bolts(one, partialTick, here, at, light, false, more, eye);
        }));
    }

    private static void ball(AnomalyEntity one, PoseStack.Pose pose, VertexConsumer into, boolean glow, float size, float time, Drawn more, Vec3 eye) {
        if (size <= 0.02f) return;
        float beats = size * (1 + 0.05f * Mth.sin(time * 0.61f) + 0.04f * Mth.sin(time * 0.37f + 2));
        if (glow) {
            Arcs.disc(pose, into, Vec3.ZERO, 0, HEART * beats, with(0xFFFFFF, 1), with(0xFFFFFF, 1), eye);
            Arcs.disc(pose, into, Vec3.ZERO, HEART * beats, BODY * beats, with(0xFFFFFF, 1), with(BLUE, 0.8f), eye);
            Arcs.disc(pose, into, Vec3.ZERO, BODY * beats, EDGE * beats, with(BLUE, 0.8f), with(LIGHT, 0.1f), eye);
        } else {
            Arcs.shine(pose, into, Vec3.ZERO, 1.5f * beats, with(LIGHT, 0.75f), eye);
        }
        for (int i = 0; i < CRAWLING; i++) {
            // Each its own time, or all would jump at once.
            long seed = one.getId() * 7919L + i * 104729L + (long) ((time + i * 1.7f) / 3) * 31;
            float up = Arcs.roll(seed) * 2 - 1, round = Arcs.roll(seed + 1) * Mth.TWO_PI, flat = Mth.sqrt(1 - up * up), out = (0.5f + 0.45f * Arcs.roll(seed + 2)) * size;
            Vec3 way = new Vec3(Mth.cos(round) * flat, up, Mth.sin(round) * flat);
            if (glow) Arcs.arc(pose, into, way.scale(HEART * size), way.scale(out), 0.13f * size, 6, 0.055f * size, true, seed + 3, with(PALE, 0.95f), eye);
            else Arcs.halo(pose, into, way.scale(HEART * size), way.scale(out), 0.13f * size, 6, 0.12f * size, true, seed + 3, with(LIGHT, 0.5f), eye);
        }
        if (more != null && one.phase() == Phase.CALM && one.level().getGameTime() < more.until) {
            Vec3 to = more.ground.subtract(one.position());
            long seed = more.until * 131 + (long) (time / 2);
            if (glow) Arcs.arc(pose, into, Vec3.ZERO, to, 0.16f, 9, 0.06f, false, seed, with(PALE, 0.95f), eye);
            else Arcs.halo(pose, into, Vec3.ZERO, to, 0.16f, 9, 0.18f, false, seed, with(LIGHT, 0.6f), eye);
        }
    }

    /** Flung apart by the strike, and drawn in again. */
    private static void sparks(AnomalyEntity one, float partialTick, PoseStack.Pose pose, VertexConsumer into, boolean glow, Vec3 eye) {
        if (one.phase() != Phase.SPENT) return;
        float apart = (one.age() + partialTick) / APART, in = gathered(one, partialTick);
        if (apart >= 1 && in <= 0) return;
        for (int i = 0; i < SPARKS; i++) {
            long seed = one.getId() * 131L + i * 7L;
            float up = Arcs.roll(seed) * 2 - 1, far = 0.6f + 0.4f * Arcs.roll(seed + 1), large = apart < 1 ? 1 - apart : Math.min(1, in * 3) * (1 - 0.6f * in * in);
            // Each draws a crooked tail along the way it came.
            Vec3 at = spark(i, up, far, apart, in), tail = apart < 1 ? spark(i, up, far, Math.max(0, apart - 0.16f), in) : spark(i, up, far, apart, Math.max(0, in - 0.05f));
            long flicker = seed + (long) ((one.age() + partialTick) / 2) * 17;
            if (glow) {
                Arcs.disc(pose, into, at, 0, 0.03f * large, with(0xFFFFFF, 1), with(PALE, 0.9f), eye);
                Arcs.arc(pose, into, at, tail, 0.05f, 4, 0.035f * large, true, flicker, with(PALE, 0.9f), eye);
            } else {
                Arcs.shine(pose, into, at, 0.24f * large, with(LIGHT, 0.6f), eye);
                Arcs.halo(pose, into, at, tail, 0.05f, 4, 0.08f * large, true, flicker, with(LIGHT, 0.4f), eye);
            }
        }
    }

    /** Where the {@code i}th spark is: flung out to {@code far} and falling, or, once that is over, coming in round and round, the nearer the faster. */
    private static Vec3 spark(int i, float up, float far, float apart, float in) {
        float flat = Mth.sqrt(1 - up * up), round = i * 2.4f, out, high;
        if (apart < 1) {
            out = 0.3f + 2.6f * far * (1 - (1 - apart) * (1 - apart));
            high = up * out * 0.7f - 1.1f * apart * apart;
        } else {
            out = Mth.lerp(in * in, 2.4f * far, 0.1f);
            round += 7 * in * in * (i % 2 == 0 ? 1 : 1.4f);
            high = up * out;
        }
        return new Vec3(Mth.cos(round) * flat * out, high, Mth.sin(round) * flat * out);
    }

    private static void bolts(AnomalyEntity one, float partialTick, Vec3 here, PoseStack.Pose pose, VertexConsumer into, boolean glow, Drawn more, Vec3 eye) {
        if (more == null || one.phase() != Phase.DISCHARGING || one.kind() == null) return;
        float age = one.age() + partialTick, left = 1 - Mth.square(Mth.clamp(age / Math.max(1, one.kind().discharge()), 0, 1));
        long seed = more.struck * 977 + (long) (age / 2) * 53;
        if (more.room >= LOW) {
            Vec3 from = new Vec3((Arcs.roll(more.struck) - 0.5) * 5, more.room, (Arcs.roll(more.struck + 1) - 0.5) * 5);
            bolt(pose, into, glow, from, Vec3.ZERO, 0.7f, 16, 0.22f, false, seed, left, eye);
            // Two that lose their way.
            for (int i = 1; i <= 2; i++) {
                Vec3 off = from.scale(0.3 * i + 0.1), lost = off.add((Arcs.roll(seed + i) - 0.5) * 5, -more.room * 0.22, (Arcs.roll(seed + i + 9) - 0.5) * 5);
                bolt(pose, into, glow, off, lost, 0.35f, 7, 0.1f, true, seed + i * 17L, left, eye);
            }
        }
        for (int i = 0; i < more.bolts.size(); i++) {
            BallLightning.Bolt bolt = more.bolts.get(i);
            Vec3 from = bolt.from() == null ? Vec3.ZERO : body(bolt.from(), partialTick).subtract(here), to = body(bolt.to(), partialTick).subtract(here);
            bolt(pose, into, glow, from, to, 0.28f, Mth.clamp((int) (from.distanceTo(to) * 3), 5, 16), bolt.touched() ? 0.16f : 0.1f, false, seed + 101L * (i + 1), left, eye);
        }
    }

    private static void bolt(PoseStack.Pose pose, VertexConsumer into, boolean glow, Vec3 from, Vec3 to, float jag, int pieces, float wide, boolean tapers, long seed, float left, Vec3 eye) {
        if (glow) Arcs.arc(pose, into, from, to, jag, pieces, wide, tapers, seed, with(PALE, left), eye);
        else Arcs.halo(pose, into, from, to, jag, pieces, wide * 2.8f, tapers, seed, with(LIGHT, 0.65f * left), eye);
    }

    private static Vec3 body(Entity who, float partialTick) {
        return who.getPosition(partialTick).add(0, who.getBbHeight() * 0.55, 0);
    }

    /** Whoever it killed is dead already as this is worked out, and it is them above all that it struck. */
    private static boolean struck(Entity e) {
        return AnomalyEntity.feels(e) || e instanceof LivingEntity who && who.isDeadOrDying() && who.deathTime < 10 && !who.isSpectator() && !who.getType().is(AnomalyTags.UNFELT);
    }

    @Override
    public void tick(AnomalyEntity one) {
        Level level = one.level();
        RandomSource random = level.random;
        Drawn more = drawn.computeIfAbsent(one.getId(), id -> new Drawn());
        Vec3 at = one.middle();
        long now = level.getGameTime(), began = now - one.age();
        if (one.phase() == Phase.DISCHARGING && more.struck < began - 2 && one.kind() != null && one.kind().behaviour() instanceof BallLightning ball) {
            more.struck = began;
            more.bolts = ball.strike(one, BallLightningLook::struck);
            BlockHitResult over = level.clip(new ClipContext(at, at.add(0, SKY, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
            more.room = over.getLocation().y - at.y;
            // It lights up what is round it for a moment: the once in many seconds, and not for who has flashes off.
            FlashBurstClient.add(at.x, at.y, at.z, 13, 0.9f, 6);
            burst(level, at, 24, 0.5);
            for (BallLightning.Bolt bolt : more.bolts) burst(level, body(bolt.to(), 1), 14, 0.35);
        }
        if (one.phase() != Phase.CALM) return;
        if (now >= more.until && random.nextInt(24) == 0) {
            BlockHitResult hit = level.clip(new ClipContext(at, at.add(random.nextGaussian() * 0.9, -3, random.nextGaussian() * 0.9), ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, CollisionContext.empty()));
            if (hit.getType() == HitResult.Type.BLOCK) {
                more.ground = hit.getLocation();
                more.until = now + 4;
                for (int i = 0; i < 4; i++) level.addParticle(ParticleTypes.ELECTRIC_SPARK, more.ground.x, more.ground.y + 0.05, more.ground.z, random.nextGaussian() * 0.4, 0.4, random.nextGaussian() * 0.4);
            }
        }
        if (random.nextInt(3) == 0) burst(level, at, 1, 0.15);
    }

    private static void burst(Level level, Vec3 at, int many, double hard) {
        RandomSource random = level.random;
        for (int i = 0; i < many; i++) {
            level.addParticle(ParticleTypes.ELECTRIC_SPARK, at.x + random.nextGaussian() * 0.25, at.y + random.nextGaussian() * 0.25, at.z + random.nextGaussian() * 0.25,
                    random.nextGaussian() * hard * 4, random.nextGaussian() * hard * 4, random.nextGaussian() * hard * 4);
        }
    }

    @Override
    public void gone(AnomalyEntity one) {
        drawn.remove(one.getId());
    }
}

package dev.apoc.anomaly.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.apoc.anomaly.field.About;
import dev.apoc.anomaly.field.AnomalyEntity;
import dev.apoc.anomaly.field.TornCloud;
import dev.apoc.fx.client.smoke.SmokeCloud;
import dev.apoc.fx.client.smoke.SmokeClouds;
import dev.apoc.fx.client.warp.SpaceWarp;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * The torn black cloud: smoke round a rag of black, its edge in tatters, now larger and now smaller and never the same. No
 * light in it, but pale dashes all over, as of a picture that will not come in: by night they are what one sees of it. Going off it bursts; spent, there are a few wisps by the
 * ground, and they draw together as it recovers.
 */
final class TornCloudLook implements AnomalyLook {
    private static final int BURST = 14, GATHER = 70, PUFFS = 3, DASHES = 18, SMOKE = 0x0E0B14;
    private static final double SEEN = 64;
    private static final DustParticleOptions SHRED = new DustParticleOptions(new Vector3f(0.05f, 0.04f, 0.07f), 1.3f);
    private final CloudDisc disc = new CloudDisc();

    TornCloudLook() {
        SmokeClouds.register(this::smoke);
    }

    /** How much of it is together: 1 whole, 0 gone to pieces. */
    private static float together(AnomalyEntity one, float partialTick) {
        if (one.phase() != AnomalyEntity.Phase.SPENT || one.kind() == null) return 1;
        return CloudDisc.smooth(0, 1, 1 - (one.kind().recover() - one.age() - partialTick) / GATHER);
    }

    /** How far apart it has burst: 0 not, 1 all over the place. */
    private static float burst(AnomalyEntity one, float partialTick) {
        if (one.phase() == AnomalyEntity.Phase.CALM) return 0;
        float age = one.age() + partialTick + (one.phase() == AnomalyEntity.Phase.SPENT && one.kind() != null ? one.kind().discharge() : 0);
        return Mth.clamp(age / BURST, 0, 1);
    }

    /** Its size now, by its own: it cannot settle on one. */
    private static float size(AnomalyEntity one, float partialTick) {
        float time = (one.tickCount + partialTick) / 20f;
        int seed = one.getId();
        return 0.72f + 0.34f * CloudDisc.noise(time * 0.9f, 0.5f, 4096, seed) + 0.22f * CloudDisc.noise(time * 3.1f, 7.5f, 4096, seed + 1);
    }

    @Override
    public void render(AnomalyEntity one, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        float together = together(one, partialTick), burst = one.phase() == AnomalyEntity.Phase.SPENT && together > 0 ? 0 : burst(one, partialTick);
        float shown = CloudDisc.shown(one, partialTick) * (1 - burst * burst) * together;
        if (shown <= 0.01f) return;
        float time = (one.tickCount + partialTick) / 20f, radius = one.shape().radius() * size(one, partialTick) * (0.35f + 0.65f * together) * (1 + 1.1f * burst);
        int seed = one.getId();
        // What it is torn into changes a few times a second, all at once.
        int torn = (int) (time * 7);
        disc.draw(one, partialTick, pose, buffers, (r, way, to) -> {
            float round = way / Mth.TWO_PI;
            float tatters = 0.62f + 0.3f * CloudDisc.noise(round * 7 + time * 0.35f, time * 0.8f, 7, seed) + 0.34f * CloudDisc.noise(round * 30, torn, 30, seed + 3);
            float drag = (CloudDisc.noise(round * 15, time * 1.7f, 15, seed + 5) - 0.5f) * 0.5f;
            to.out = radius * r * Mth.lerp(r, 1, tatters);
            to.deep = radius * (0.35f * (1 - r) + drag * r);
            float ragged = CloudDisc.noise(round * 12 + r * 5 - time * 1.4f, r * 6 - time * 2.2f, 12, seed + 7);
            float lit = CloudDisc.smooth(0.5f, 0.95f, ragged) * 0.16f;
            float holes = 1 - CloudDisc.smooth(0.68f, 0.86f, CloudDisc.noise(round * 9 - time, r * 4 + time * 1.5f, 9, seed + 13)) * CloudDisc.smooth(0.3f, 0.7f, r) - 1.2f * burst * ragged;
            float alpha = shown * Mth.clamp(holes, 0, 1) * (1 - CloudDisc.smooth(0.72f, 1, r));
            to.color = CloudDisc.argb(alpha, 0.014f + lit, 0.011f + lit * 0.9f, 0.022f + lit * 1.25f);
        });
        dashes(one, partialTick, pose, buffers.getBuffer(Solids.GLOW), torn, one.shape().radius() * (0.4f + 0.6f * together), shown);
    }

    /** Dashes on the side of it that is looked at, before the smoke; others every time it is torn anew. */
    private static void dashes(AnomalyEntity one, float partialTick, PoseStack pose, VertexConsumer into, int torn, float radius, float shown) {
        var camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        Vec3 from = one.middle(partialTick).subtract(one.getPosition(partialTick));
        Vector3f eye = camera.getPosition().subtract(one.middle(partialTick)).toVector3f();
        // As far before its middle as that is wide, and so much smaller that they are over it and not round it.
        float off = eye.length(), near = radius * 0.95f, less = Math.max(0, off - near) / off;
        eye.normalize();
        Vector3f right = camera.getLeftVector().negate(new Vector3f()), up = camera.getUpVector();
        RandomSource random = RandomSource.create(torn * 341873128712L + one.getId());
        for (int i = 0; i < DASHES; i++) {
            float way = random.nextFloat() * Mth.TWO_PI, out = less * radius * 0.85f * Mth.sqrt(random.nextFloat()), wide = less * radius * (0.04f + 0.13f * random.nextFloat()), high = less * radius * (0.012f + 0.014f * random.nextFloat());
            float pale = 0.45f + 0.4f * random.nextFloat();
            int color = CloudDisc.argb(shown * 0.9f, pale * 0.92f, pale * 0.9f, pale);
            float x = Mth.cos(way) * out, y = Mth.sin(way) * out;
            Vector3f at = new Vector3f((float) from.x, (float) from.y, (float) from.z).add(eye.mul(near, new Vector3f())).add(right.mul(x, new Vector3f())).add(up.mul(y, new Vector3f()));
            for (int c = 0; c < 4; c++) {
                Vector3f corner = new Vector3f(at).add(right.mul(c == 0 || c == 3 ? -wide : wide, new Vector3f())).add(up.mul(c < 2 ? -high : high, new Vector3f()));
                into.addVertex(pose.last(), corner.x, corner.y, corner.z).setColor(color).setUv(0.5f, 0.5f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(pose.last(), eye.x, eye.y, eye.z);
            }
        }
    }

    /** The smoke round every one of them about. */
    private void smoke(float partialTick, Consumer<SmokeCloud> clouds) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Vec3 eye = mc.gameRenderer.getMainCamera().getPosition();
        for (AnomalyEntity one : About.in(mc.level)) {
            if (one.kind() == null || !(one.kind().behaviour() instanceof TornCloud) || one.outside(eye) > SEEN) continue;
            float together = together(one, partialTick), burst = burst(one, partialTick), time = (one.tickCount + partialTick) / 20f, size = size(one, partialTick), radius = one.shape().radius();
            boolean spent = one.phase() == AnomalyEntity.Phase.SPENT;
            // Thrown apart it thins out; by the time it gathers it comes from all round.
            float apart = spent && together > 0 ? 1 - together : burst, thick = spent ? Math.max(0.10f, Math.max(together * together, 1 - (one.age() + partialTick) / 26)) : 1;
            Vec3 middle = one.middle(partialTick);
            for (int i = 0; i < PUFFS; i++) {
                float way = i * Mth.TWO_PI / PUFFS + time * (i % 2 == 0 ? 0.9f : -0.6f) + one.getId();
                float out = radius * (0.34f + 0.22f * CloudDisc.noise(time * 1.6f, i * 3 + 0.5f, 4096, one.getId() + 17)) + radius * 1.5f * apart;
                float up = radius * 0.6f * (CloudDisc.noise(time * 1.1f, i * 5 + 0.5f, 4096, one.getId() + 23) - 0.5f) - radius * 0.75f * (spent ? 1 - together : 0);
                float wide = radius * size * (i == 0 ? 0.95f : 0.72f) * (1 + 0.35f * apart);
                clouds.accept(new SmokeCloud(middle.add(Mth.cos(way) * out, up, Mth.sin(way) * out), wide, wide * (spent ? 1.1f : 1.9f), SMOKE, 2.6f * thick, time * 2.5f, one.getId() * 0.37f + i * 1.9f));
            }
        }
    }

    @Override
    public void warps(AnomalyEntity one, float partialTick, Consumer<SpaceWarp> warps) {
        float together = together(one, partialTick), burst = burst(one, partialTick);
        if (one.phase() == AnomalyEntity.Phase.SPENT && together < 0.05f) return;
        float jerk = CloudDisc.noise((one.tickCount + partialTick) / 20f * 5, 3.5f, 4096, one.getId() + 31) - 0.5f;
        float going = one.phase() == AnomalyEntity.Phase.DISCHARGING ? burst : 0;
        warps.accept(new SpaceWarp(one.middle(partialTick), one.shape().radius() * (1.5f + going), (0.07f + 0.26f * jerk) * together - 0.5f * going, 0.6f * jerk * together, 0.4f * together, 0));
    }

    @Override
    public void tick(AnomalyEntity one) {
        RandomSource random = one.level().random;
        AnomalyEntity.Phase phase = one.phase();
        Vec3 middle = one.middle();
        float radius = one.shape().radius();
        int shreds = phase == AnomalyEntity.Phase.DISCHARGING ? 9 : phase == AnomalyEntity.Phase.CALM ? 1 : random.nextInt(4) == 0 ? 1 : 0;
        for (int i = 0; i < shreds; i++) {
            Vec3 way = new Vec3(random.nextGaussian(), random.nextGaussian() * 0.7, random.nextGaussian()).normalize();
            if (phase == AnomalyEntity.Phase.DISCHARGING) {
                Vec3 at = middle.add(way.scale(radius * 0.5)), off = way.scale(0.25 + 0.3 * random.nextDouble());
                one.level().addParticle(ParticleTypes.SQUID_INK, at.x, at.y, at.z, off.x, off.y, off.z);
            } else {
                Vec3 at = middle.add(way.scale(radius * (phase == AnomalyEntity.Phase.CALM ? 1.05 : 1.6)));
                one.level().addParticle(SHRED, at.x, at.y, at.z, 0, 0, 0);
            }
        }
    }
}

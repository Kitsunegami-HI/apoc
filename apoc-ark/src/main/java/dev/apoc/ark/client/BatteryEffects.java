package dev.apoc.ark.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.battery.MainBattery;
import dev.apoc.ark.battery.ShipFeed;
import java.util.LinkedHashMap;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/** The overworld and the remote camera run the same bounded, deterministic effect. No particle entities or chunk requests. */
@EventBusSubscriber(modid = ApocArk.MODID, value = Dist.CLIENT)
public final class BatteryEffects {
    private static final RenderType LAYER = RenderType.entityTranslucentEmissive(ApocArk.id("textures/effect/battery.png"), false);
    private static final RenderType MUZZLE_LAYER = RenderType.entityTranslucent(ApocArk.id("textures/effect/battery.png"), false);
    private static final int LIMIT = 8, LIFETIME = 86;
    private static final LinkedHashMap<Integer, ShipFeed.Round> SHOTS = new LinkedHashMap<>();
    private static final int WHITE = 0xffffff, GOLD = 0xffc94f, FIRE = 0xff7320, ICE = 0x99f6fb;

    private record Muzzle(Direction front, float age) {}
    private static final LinkedHashMap<BlockPos, Muzzle> MUZZLES = new LinkedHashMap<>();

    private BatteryEffects() {}

    static void queueMuzzle(BlockPos pos, Direction front, float age) {
        if (MUZZLES.size() < LIMIT) MUZZLES.put(pos, new Muzzle(front, age));
    }

    static void receive(ShipFeed.Round event, boolean gunner) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        var prev = SHOTS.get(event.id());
        if (prev != null && (prev.impact() || !event.impact())) return;
        SHOTS.put(event.id(), event);
        if (SHOTS.size() > LIMIT) SHOTS.pollFirstEntry();
        if (gunner) {
            if (event.impact()) mc.player.playSound(SoundEvents.GENERIC_EXPLODE.value(), .78f, .64f);
            else mc.player.playSound(SoundEvents.BREEZE_SHOOT, .5f, .8f);
        } else if (!event.impact() && mc.level.dimension().equals(event.surface())) {
            var p = event.pos();
            mc.level.playLocalSound(p.getX() + .5, p.getY() + 9, p.getZ() + .5, SoundEvents.BREEZE_SHOOT,
                    SoundSource.BLOCKS, 3.4f, .62f, false);
        }
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        var level = Minecraft.getInstance().level;
        if (level == null) SHOTS.clear();
        else if (!SHOTS.isEmpty()) SHOTS.values().removeIf(r -> {
            long age = level.getGameTime() - r.time();
            return age < -40 || age > (r.impact() ? LIFETIME : MainBattery.FLIGHT + 40);
        });
    }

    @SubscribeEvent
    static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        SHOTS.clear();
        MUZZLES.clear();
    }

    @SubscribeEvent
    static void world(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || MUZZLES.isEmpty()) return;
        // Finish the muzzle in the translucent world pass, before Iris and the ark's distant terrain composite.
        var stack = event.getPoseStack();
        var buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        var camera = event.getCamera();
        try {
            for (var entry : MUZZLES.entrySet()) {
                var pos = entry.getKey();
                var muzzle = entry.getValue();
                var relative = Vec3.atLowerCornerOf(pos).subtract(camera.getPosition());
                stack.pushPose();
                stack.translate(relative.x, relative.y, relative.z);
                muzzle(stack, buffers, muzzle.front, muzzle.age, pos.hashCode());
                stack.popPose();
            }
            buffers.endBatch(MUZZLE_LAYER);
        } finally {
            MUZZLES.clear();
        }
    }

    @SubscribeEvent
    static void surface(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL || SHOTS.isEmpty()) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null || SHOTS.values().stream().noneMatch(s -> mc.level.dimension().equals(s.surface()))) return;
        // Ground effects use finished world depth, outside the opaque entity pass used by shader packs.
        var stack = new PoseStack();
        stack.mulPose(event.getModelViewMatrix());
        float start = RenderSystem.getShaderFogStart(), end = RenderSystem.getShaderFogEnd();
        RenderSystem.setShaderFogStart(MainBattery.VISIBILITY - 32);
        RenderSystem.setShaderFogEnd(MainBattery.VISIBILITY + 32);
        RenderSystem.enableDepthTest();
        try {
            draw(stack, mc.renderBuffers().bufferSource(), event.getCamera(), mc.level.dimension(),
                    event.getPartialTick().getGameTimeDeltaPartialTick(false), null);
        } finally {
            RenderSystem.setShaderFogStart(start);
            RenderSystem.setShaderFogEnd(end);
        }
    }

    static boolean observing(GunneryView view) {
        for (var r : SHOTS.values()) if (r.surface().equals(view.area.surface()) && view.area.contains(r.pos())) return true;
        return false;
    }

    static void draw(PoseStack stack, MultiBufferSource.BufferSource buffers, Camera camera, ResourceKey<Level> surface,
                     float partial, GunneryView map) {
        var mc = Minecraft.getInstance();
        int drawn = 0;
        for (var r : SHOTS.values()) {
            if (!r.surface().equals(surface) || map != null && !map.area.contains(r.pos())) continue;
            float age = Math.max(0, (float) (mc.level.getGameTime() - r.time()) + partial);
            BlockPos p = r.pos();
            int y = map != null && !map.camera.live ? map.sampleHeight(p.getX(), p.getZ(), p.getY()) : p.getY();
            Vec3 at = new Vec3(p.getX() + .5, y + .35, p.getZ() + .5);
            Vec3 d = at.subtract(camera.getPosition());
            double distance = d.length();
            if (distance > (map == null ? MainBattery.VISIBILITY + 32 : 570)) continue;
            if (d.x * camera.getLookVector().x + d.y * camera.getLookVector().y + d.z * camera.getLookVector().z < -40) continue;
            stack.pushPose();
            stack.translate(d.x, d.y, d.z);
            var effect = new Painter(stack.last().pose(), buffers.getBuffer(LAYER), camera, r.id(), distance, drawn++);
            if (r.impact()) effect.blast(age, r.water());
            else effect.descent(age);
            stack.popPose();
        }
        if (drawn != 0) buffers.endBatch(LAYER);
    }

    /** Called in the block's unrotated frame so every mounting direction sees the same plume. */
    private static void muzzle(PoseStack stack, MultiBufferSource buffers, Direction front, float age, int seed) {
        if (age >= 36) return;
        var mc = Minecraft.getInstance();
        var camera = mc.gameRenderer.getMainCamera();
        Vec3 axis = Vec3.atLowerCornerOf(front.getNormal());
        stack.pushPose();
        stack.translate(.5 + axis.x * 8.5, 2.5, .5 + axis.z * 8.5);
        var effect = new Painter(stack.last().pose(), buffers.getBuffer(MUZZLE_LAYER), camera, seed, 0, 0);
        effect.discharge(axis, age);
        stack.popPose();
    }

    private static final class Painter {
        private final Matrix4f pose;
        private final VertexConsumer out;
        private final Vec3 right, up, facing;
        private final int seed, stride;
        private final float intensity;

        Painter(Matrix4f pose, VertexConsumer out, Camera camera, int seed, double distance, int ordinal) {
            this.pose = pose;
            this.out = out;
            this.seed = seed;
            up = new Vec3(camera.getUpVector());
            right = new Vec3(camera.getLeftVector()).reverse();
            facing = new Vec3(camera.getLookVector());
            var options = Minecraft.getInstance().options;
            var particles = options.particles().get();
            stride = particles == ParticleStatus.MINIMAL || distance > 112 || ordinal >= 3 ? 4
                    : particles == ParticleStatus.DECREASED || distance > 60 || ordinal >= 1 ? 2 : 1;
            intensity = options.hideLightningFlash().get() ? .46f : 1f;
        }

        private float noise(int i) {
            int h = Mth.murmurHash3Mixer(seed * 198491317 + i * 6542989);
            return (h & 65535) / 65535f;
        }

        private static float fade(float t, float begin, float end) {
            float u = Mth.clamp((t - begin) / (end - begin), 0, 1);
            return u * u * (3 - 2 * u);
        }

        private static Vec3 radial(float a) {
            return new Vec3(Mth.cos(a), 0, Mth.sin(a));
        }

        private void vertex(Vec3 p, int tile, int uv, int rgb, float alpha) {
            float u = ((tile & 3) + ((uv & 1) == 0 ? .016f : .984f)) * .25f;
            float v = ((tile >> 2) + ((uv & 2) == 0 ? .016f : .984f)) * .25f;
            out.addVertex(pose, (float) p.x, (float) p.y, (float) p.z)
                    .setColor(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, Mth.clamp((int) (255 * alpha), 0, 255))
                    .setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 1, 0);
        }

        private void sprite(int tile, Vec3 p, double size, float angle, int rgb, float alpha) {
            if (alpha < .01f || size < .01) return;
            double c = Mth.cos(angle) * size, s = Mth.sin(angle) * size;
            Vec3 u = right.scale(c).add(up.scale(s)), v = up.scale(c).subtract(right.scale(s));
            vertex(p.subtract(u).add(v), tile, 0, rgb, alpha);
            vertex(p.subtract(u).subtract(v), tile, 2, rgb, alpha);
            vertex(p.add(u).subtract(v), tile, 3, rgb, alpha);
            vertex(p.add(u).add(v), tile, 1, rgb, alpha);
        }

        private void band(Vec3 p, Vec3 q, Vec3 a, Vec3 b, int color, float first, float last) {
            vertex(p.subtract(a), 11, 0, color, first);
            vertex(p.add(a), 11, 1, color, first);
            vertex(q.add(b), 11, 3, color, last);
            vertex(q.subtract(b), 11, 2, color, last);
        }

        private void streak(Vec3 from, Vec3 to, double width, int color, float alpha) {
            Vec3 side = to.subtract(from).cross(facing).normalize().scale(width);
            band(from, to, side, side.scale(.18), color, alpha, 0);
        }

        private void ring(Vec3 center, Vec3 x, Vec3 z, double radius, double width, int tint, float alpha) {
            if (alpha < .01f) return;
            int segments = stride == 4 ? 24 : 48;
            Vec3 p = x;
            for (int i = 1; i <= segments; i++) {
                float a = i * Mth.TWO_PI / segments;
                Vec3 q = x.scale(Mth.cos(a)).add(z.scale(Mth.sin(a)));
                vertex(center.add(p.scale(radius)), 11, 0, tint, alpha);
                vertex(center.add(q.scale(radius)), 11, 1, tint, alpha);
                vertex(center.add(q.scale(radius - width)), 11, 3, tint, 0);
                vertex(center.add(p.scale(radius - width)), 11, 2, tint, 0);
                p = q;
            }
        }

        private void discharge(Vec3 dir, float t) {
            Vec3 cross = new Vec3(-dir.z, 0, dir.x);
            float burn = (1 - fade(t, 2, 10)) * intensity;
            if (burn > 0) {
                Vec3 tip = dir.scale(.8 + .16 * t);
                // Keep a legible silhouette even in packs that treat blended entity fragments as cutouts.
                float width = Mth.sqrt(burn);
                for (int i = 0; i < 6; i++) {
                    Vec3 p = dir.scale(.35 + i * .69 + t * .18);
                    sprite(4 + (i & 3), p, (1.4 - i * .125) * (1 + t * .042) * width, noise(i) - .4f, WHITE, burn);
                }
                for (int i = 0; i < 12; i++) {
                    float a = i * Mth.TWO_PI / 12;
                    Vec3 flare = cross.scale(Mth.sin(a)).add(0, Mth.cos(a), 0);
                    double reach = (2.4 + noise(i + 20) * 2.6) * width;
                    Vec3 end = tip.add(dir.scale(reach)).add(flare.scale(1.7 * width));
                    streak(tip, end, .062 * width, (i & 1) == 0 ? 0xff9f22 : GOLD, burn);
                    sprite(11, end, .048 * width, a, 0xffdf80, burn);
                }
                sprite(10, tip, 1.38 * width, 0, 0xffefb3, burn);
            }
            for (int i = 0; i < 2; i++) {
                float a = t - 2 * i;
                if (a > 0) ring(dir.scale(.45 * a), cross, new Vec3(0, 1, 0), .52 + .22 * a,
                        .072 * (1 - fade(a, 2, 11)), i == 0 ? ICE : GOLD, (1 - fade(a, 1, 11)) * .8f);
            }
            for (int i = 0; i < 15; i += stride) {
                float a = t - i * .36f;
                if (a < 0) continue;
                Vec3 p = dir.scale(.25 + a * (.06 + .14 * noise(i))).add(cross.scale((noise(23 + i) - .5) * a * .17))
                        .add(0, a * (.064 + .085 * noise(i + 12)), 0);
                float density = fade(a, 2, 8) * (1 - fade(a, 8, 22 + 8 * noise(i + 61)));
                double radius = (.36 + a * .048) * Mth.sqrt(density);
                sprite(12 + (i & 3), p, radius * 1.45, .036f * a, 0x8f877f, .74f * density);
                if (i % 3 == 0) sprite(i & 3, p, radius * .82, -.032f * a, 0x756f69, .5f * density);
            }
        }

        // A slanting visual trajectory expressed relative to the authoritative impact column.
        private Vec3 path(float remaining) {
            return new Vec3(-.20 * remaining, remaining * (1.32 - .006 * remaining), -.75 * remaining);
        }

        private void descent(float age) {
            float remaining = MainBattery.FLIGHT - age;
            if (remaining < -2) return;
            Vec3 nose = path(Math.max(0, remaining));
            Vec3 dir = path(remaining + 1).subtract(path(remaining)).normalize();
            Vec3 tail = nose.add(dir.scale(2.25));
            Vec3 u = dir.cross(new Vec3(1, 0, 0)).normalize(), v = dir.cross(u);
            for (int i = 0; i < 10; i++) {
                float a = i * Mth.TWO_PI / 10, b = (i + 1) * Mth.TWO_PI / 10;
                Vec3 p = u.scale(Mth.cos(a)).add(v.scale(Mth.sin(a)));
                Vec3 q = u.scale(Mth.cos(b)).add(v.scale(Mth.sin(b)));
                for (int j = 1; j < LENGTH.length; j++) {
                    int rgb = j == 2 || j == 4 ? GOLD : j == 5 ? ICE : (i < 4 ? 0x787773 : 0x343943);
                    Vec3 from = nose.add(dir.scale(LENGTH[j - 1])), to = nose.add(dir.scale(LENGTH[j]));
                    vertex(from.add(p.scale(RADIUS[j - 1])), 11, 0, rgb, 1);
                    vertex(from.add(q.scale(RADIUS[j - 1])), 11, 1, rgb, 1);
                    vertex(to.add(q.scale(RADIUS[j])), 11, 3, rgb, 1);
                    vertex(to.add(p.scale(RADIUS[j])), 11, 2, rgb, 1);
                }
            }
            for (int i = 0; i < 13; i += stride) {
                float k = i / 13f;
                Vec3 p = path(remaining + 1.3f + i * .62f);
                sprite(i & 3, p, .46 + k * 1.32, .42f * noise(i), 0xd7d3c6, .6f * (1 - k));
            }
            sprite(8, tail, 2.6, 0, FIRE, .83f * intensity);
            sprite(10, tail, 1.33, .32f, 0xfff5b0, intensity);
            streak(tail, path(remaining + 7), .51, FIRE, 1);
            streak(tail, path(remaining + 5), .27, 0xffefa5, 1);
            for (int i = 0; i < 14; i += stride) {
                float k = ((noise(i) * 7 + age) % 6);
                Vec3 p = path(remaining + 1.5f + k).add(radial(i * 2.4f).scale(.21 * k));
                streak(p, p.add(dir.scale(.9)), .045, GOLD, 1 - k / 7);
            }
        }

        private static final double[] LENGTH = {0, .75, .91, 1.85, 2.02, 2.23};
        private static final double[] RADIUS = {.028, .36, .37, .37, .39, .31};
        private static final Vec3 X = new Vec3(1, 0, 0), Z = new Vec3(0, 0, 1);

        private void blast(float t, boolean water) {
            float swell = 1 - Mth.square(Math.max(0, 1 - t / 16f));
            float radius = .75f + (MainBattery.POWER * 2 - .75f) * swell;
            float heat = intensity * (1 - fade(t, 3, 18));
            Vec3 center = new Vec3(0, .6 + t * .24, 0);
            if (t < 18) {
                ring(new Vec3(0, .1, 0), X, Z, radius, .48 + .065 * radius, water ? ICE : 0xffebae, 1 - fade(t, 4, 16));
                ring(new Vec3(0, .21, 0), X, Z, radius * .83, .21, WHITE, .76f * (1 - fade(t, 2, 13)));
                sprite(8, center, 11 + radius * .31, 0, water ? ICE : FIRE, .61f * heat);
                sprite(10, center, 10, 0, 0xfff4be, heat);
            }
            // Low rolling skirt lifts and breaks apart as the pressure front passes.
            for (int i = 0; i < 40; i += stride) {
                float a = t - 3 * noise(70 + i);
                if (a < 0) continue;
                float v = noise(120 + i);
                Vec3 p = radial(i * 2.39996f).scale(radius * (.62 + v * .31) + a * .033)
                        .add(a * .036, .18 + a * (.014 + .033 * v), 0);
                float opacity = fade(a, 0, 4) * (1 - fade(a, 9, 32 + 14 * v));
                sprite((i + 1) & 3, p, (.78 + 1.54 * v) * (.68 + .033 * a), v - .5f + a * .017f,
                        water ? 0xd5faff : 0xc5a685, .62f * opacity);
            }
            // Hot lobes, dark rising smoke, then torn wisps drifting off the column.
            for (int i = 0; i < 26; i += stride) {
                float v = noise(i + 37), a = t - noise(250 + i) * 6;
                if (a < 0) continue;
                Vec3 p = radial(i * 2.39996f).scale((1 - Math.exp(-a * .22)) * (1.4 + 4.5 * v))
                        .add(a * a * .0016, .34 + a * (.105 + .29 * noise(i + 250)) + .93 * v, -.023 * a);
                float roll = (noise(i + 87) - .5f) * (1.4f + .067f * a);
                float size = 1.25f + 1.95f * noise(i + 45) + a * .048f;
                float smog = fade(a, 3, 11) * (1 - fade(a, 22 + 10 * v, 53 + 25 * noise(i + 32)));
                if (smog > 0) {
                    int color = water ? 0xd2e6f1 : net.minecraft.util.FastColor.ARGB32.lerp(fade(a, 10, 20), 0x885441, i % 3 == 0 ? 0x998c7d : 0x6b6663);
                    sprite(i & 3, p, size, roll, color, smog * .67f);
                    sprite(12 + (i & 3), p.add(.4, .3, .7), size * 1.5, -roll, color, smog * .56f);
                }
                float burn = 1 - fade(a, 4 + 3 * v, 11 + 8 * v);
                if (burn > 0) sprite((water ? 0 : 4) + (i & 3), p, size * (.58 + .48 * fade(a, 0, 4)),
                        roll, water ? 0xe8fdff : WHITE, burn * (.52f + .48f * intensity));
            }
            // Ejecta fan. The denser roots linger under the crown, then thin as the upper edge loses speed.
            for (int i = 0; i < 9; i += stride) {
                float a = t - noise(230 + i) * 5;
                if (a < 0 || a > 31) continue;
                float rise = (.7f + noise(i + 93) * .67f) * (water ? 1.4f : 1);
                Vec3 direction = radial(2.39996f * i).scale(.42 + .55 * noise(i + 258));
                Vec3 tip = direction.scale(a / (1 + .06 * a)).add(0, a * (rise - .029 * a), 0);
                float alpha = fade(a, 0, 3) * (1 - fade(a, 8, 27));
                for (int j = 1; j <= 5; j++) {
                    var p = tip.scale(.2 * j);
                    if (p.y < -.1) continue;
                    sprite((i + j) & 3, p, (1.4 - .15 * j) * (.48 + a * .055), .3f * i + .023f * a,
                            water ? 0xe1faff : 0x786658, alpha * .69f);
                    if (!water && a < 15 && j <= 3)
                        sprite(4 + (i & 3), p.add(0, .23, 0), 1.3 - .19 * j, -.41f * i, WHITE, alpha * (1 - fade(a, 6, 15)));
                }
            }
            if (t < 42) {
                for (int i = 0; i < 64; i += stride) {
                    float a = t - 4 * noise(341 + i);
                    if (a < 0) continue;
                    float rise = .48f + noise(i + 407) * 1.14f;
                    Vec3 axis = radial(i * 2.39996f).scale(.38 + .98 * noise(i + 487));
                    double height = .22 + a * (rise - .042 * a);
                    if (height < 0) continue;
                    Vec3 p = axis.scale(a / (1 + .044 * a)).add(0, height, 0);
                    Vec3 velocity = axis.scale(1 / Mth.square(1 + .044 * a)).add(0, rise - .084 * a, 0);
                    float opacity = 1 - fade(a, 7, 35);
                    int tint = water ? ICE : a > 13 ? 0xff8840 : GOLD;
                    if (i % 3 == 1 && !water) {
                        sprite(i & 3, p, .13 + .21 * noise(801 + i), a * .28f, 0x423934, opacity);
                    } else {
                        streak(p, p.subtract(velocity.scale(3.6)), .105, tint, opacity);
                        sprite(8, p, .68, 0, tint, .83f * opacity);
                        sprite(11, p, .074, a, WHITE, opacity);
                    }
                }
            }
            if (t < 12) sprite(8, new Vec3(0, 1 + t * .27, 0), 4.5, 0, 0xfff6b0, heat);
        }
    }
}

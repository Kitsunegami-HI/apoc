package dev.apoc.anomaly.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.apoc.anomaly.client.Solids.Solid;
import java.util.List;
import java.util.stream.IntStream;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import org.joml.Vector3f;

/**
 * The looks of those relics that move by the clock alone. Told apart in a slot by their outline first and their colour
 * second: a ring, a black star, a double helix, a top on its head, rings about a spark, a prism, a crystal with its shards.
 */
final class RelicBodies {
    private RelicBodies() {}

    /** Every other of {@code sides} faces of a prism that comes to a point ({@link Solids#prism} with a head of 0), so that it is seen to turn. */
    private static Solid stripes(Solid cone, int each, int which) {
        List<Vector3f[]> faces = cone.faces();
        return new Solid(IntStream.range(0, faces.size()).filter(i -> i / each % 2 == which).mapToObj(faces::get).toList());
    }

    static Solid stripes(int sides, float foot, float head, float half, int which) {
        return stripes(Solids.prism(sides, foot, head, half), 1 + (head > 0 ? 1 : 0) + (foot > 0 ? 1 : 0), which);
    }

    private static int argb(float alpha, int rgb) {
        return Mth.clamp((int) (alpha * 255), 0, 255) << 24 | rgb;
    }

    /** 呼唤之环: brass, upright, never turned so far that it is no ring to see. The bead swings higher and higher until it strikes. */
    static RelicLook callingRing() {
        Solid ring = Solids.ring(28, 6, 0.26f).scaled(0.8f), line = Solids.ring(28, 4, 0.05f).scaled(0.675f), bead = Solids.icosahedron().scaled(0.19f);
        float from = 0.68f, thread = 0.6f;
        return (stack, context, seconds, pose, buffers, light) -> {
            float round = seconds / 6 % 1, struck = (float) Math.exp(-round * 7);
            float swing = (47 * struck + 43 * round * round * round) * Mth.cos(round * Mth.TWO_PI * 6);
            pose.mulPose(Axis.YP.rotationDegrees(34 * Mth.sin(seconds * 0.6f)));
            pose.pushPose();
            pose.mulPose(Axis.XP.rotationDegrees(90));
            Solids.draw(ring, pose, buffers.getBuffer(Solids.SOLID), 0xFFE3AC45, light);
            Solids.shine(line, pose, buffers.getBuffer(Solids.GLOW), argb(0.55f + 0.45f * struck, 0xFFE9B0), 0);
            pose.popPose();
            pose.translate(0, from, 0);
            pose.mulPose(Axis.ZP.rotationDegrees(swing));
            Solids.shine(Solids.bar(new Vector3f(), new Vector3f(0, -thread, 0), 0.03f), pose, buffers.getBuffer(Solids.GLOW), 0xFFC79A4A, 0);
            pose.translate(0, -thread, 0);
            Solids.shine(bead, pose, buffers.getBuffer(Solids.GLOW), 0xFFFFE2A0, 0.5f);
        };
    }

    /** 静默多面体: two black tetrahedra through one another, working to and fro and never in line: a star of wedges, as the walls of a room without echo have. It gives off no light. */
    static RelicLook hushPolyhedron() {
        Solid towards = tetrahedron(1), away = tetrahedron(-1), rim = towards.edges(0.045f), otherRim = away.edges(0.045f);
        return (stack, context, seconds, pose, buffers, light) -> {
            pose.mulPose(Axis.YP.rotationDegrees(24 * Mth.sin(seconds * 0.45f)));
            pose.mulPose(Axis.XP.rotationDegrees(12 * Mth.cos(seconds * 0.37f)));
            VertexConsumer into = buffers.getBuffer(Solids.SOLID);
            for (int i = 0; i < 2; i++) {
                pose.pushPose();
                pose.mulPose(Axis.ZP.rotationDegrees(seconds * 12 + (i == 0 ? 9 : -9) * Mth.sin(seconds * 0.8f)));
                Solids.draw(i == 0 ? towards : away, pose, into, i == 0 ? 0xFF17191F : 0xFF23262E, light);
                Solids.draw(i == 0 ? rim : otherRim, pose, into, i == 0 ? 0xFF8D95A8 : 0xFF5E6575, light);
                pose.popPose();
            }
        };
    }

    /** Four corners at a distance of 0.98, one of them on the z axis, at the side {@code to}. */
    private static Solid tetrahedron(int to) {
        float r = 0.98f, back = -to * r / 3, wide = r * Mth.sqrt(8) / 3;
        Vector3f tip = new Vector3f(0, 0, to * r);
        Vector3f[] foot = new Vector3f[3];
        for (int i = 0; i < 3; i++) {
            float a = Mth.TWO_PI * i / 3 + to * Mth.HALF_PI;
            foot[i] = new Vector3f(Mth.cos(a) * wide, Mth.sin(a) * wide, back);
        }
        return new Solid(List.of(foot, new Vector3f[] {tip, foot[0], foot[1]}, new Vector3f[] {tip, foot[1], foot[2]}, new Vector3f[] {tip, foot[2], foot[0]}));
    }

    /** 常青螺旋: a strand like bone and one like a shoot, turning so that both climb; buds come up the green one and are gone at its end. */
    static RelicLook evergreenSpiral() {
        float turns = 1.6f, wide = 0.42f, high = 0.94f;
        Solid pale = Solids.helix(turns, wide, 0.17f), green = Solids.helix(turns, wide, 0.2f), bud = Solids.spindle(4, 0.55f);
        int buds = 5;
        return (stack, context, seconds, pose, buffers, light) -> {
            pose.mulPose(Axis.ZP.rotationDegrees(-14));
            pose.mulPose(Axis.YP.rotationDegrees(seconds * 48));
            pose.scale(1, high, 1);
            Solids.draw(pale, pose, buffers.getBuffer(Solids.SOLID), 0xFFF0E6C8, light);
            pose.mulPose(Axis.YP.rotationDegrees(180));
            VertexConsumer glow = buffers.getBuffer(Solids.GLOW);
            Solids.shine(green, pose, glow, 0xFF8EDB3C, 0.5f);
            for (int i = 0; i < buds; i++) {
                float t = (i / (float) buds + seconds * 0.07f) % 1, a = t * turns * Mth.TWO_PI, size = 0.24f * Mth.sin(t * Mth.PI);
                pose.pushPose();
                pose.translate(Mth.cos(a) * wide * 1.35f, t * 2 - 1, Mth.sin(a) * wide * 1.35f);
                pose.mulPose(Axis.YP.rotation(-a));
                pose.mulPose(Axis.ZP.rotationDegrees(-40));
                pose.scale(size, size, size);
                Solids.shine(bud, pose, glow, 0xFFD6FF7A, 0.5f);
                pose.popPose();
            }
        };
    }

    /** 倒置陀螺: a top with its point up and its stem down, spinning, and reeling slowly as one does. */
    static RelicLook invertedTop() {
        int sides = 10;
        Solid light1 = stripes(sides, 0.8f, 0, 0.46f, 0), dark1 = stripes(sides, 0.8f, 0, 0.46f, 1), under = Solids.prism(sides, 0.4f, 0.8f, 0.12f),
                stem = Solids.prism(6, 0.07f, 0.13f, 0.24f), knob = Solids.icosahedron().scaled(0.13f), rim = Solids.ring(20, 4, 0.09f).scaled(0.81f);
        return (stack, context, seconds, pose, buffers, light) -> {
            pose.translate(0, 0.03f * Mth.sin(seconds * 1.9f), 0);
            float reel = seconds * 70;
            pose.mulPose(Axis.YP.rotationDegrees(reel));
            pose.mulPose(Axis.ZP.rotationDegrees(15));
            pose.mulPose(Axis.YP.rotationDegrees(-reel + seconds * 430 % 360));
            VertexConsumer solid = buffers.getBuffer(Solids.SOLID);
            pose.pushPose();
            pose.translate(0, 0.42, 0);
            Solids.draw(light1, pose, solid, 0xFFC9A2FF, light);
            Solids.draw(dark1, pose, solid, 0xFF6A35B8, light);
            pose.translate(0, -0.58, 0);
            Solids.draw(under, pose, solid, 0xFF4A2585, light);
            pose.translate(0, -0.34, 0);
            Solids.draw(stem, pose, solid, 0xFFB9B2C8, light);
            pose.translate(0, -0.26, 0);
            Solids.draw(knob, pose, solid, 0xFFB9B2C8, light);
            pose.popPose();
            pose.translate(0, -0.04, 0);
            Solids.shine(rim, pose, buffers.getBuffer(Solids.GLOW), 0xFFD9A8FF, 0);
        };
    }

    /** 雷核: a spark in three steel rings that turn through one another, with lightning from it to them. That jumps about, but there is always as much of it: no flicker. */
    static RelicLook thunderCore() {
        Solid heart = Solids.icosahedron(), outer = Solids.ring(26, 4, 0.11f).scaled(0.91f), middle = Solids.ring(24, 4, 0.12f).scaled(0.75f), inner = Solids.ring(22, 4, 0.13f).scaled(0.6f);
        Solid[] rings = {outer, middle, inner};
        return (stack, context, seconds, pose, buffers, light) -> {
            VertexConsumer solid = buffers.getBuffer(Solids.SOLID);
            for (int i = 0; i < 3; i++) {
                pose.pushPose();
                pose.mulPose(Axis.YP.rotationDegrees(seconds * (22 + 9 * i) * (i == 1 ? -1 : 1) + 60 * i));
                pose.mulPose(Axis.XP.rotationDegrees(62 + 38 * i + 14 * Mth.sin(seconds * 0.7f + i * 2)));
                Solids.draw(rings[i], pose, solid, i == 0 ? 0xFF5B6E86 : i == 1 ? 0xFF6F86A3 : 0xFF87A3C4, light);
                pose.popPose();
            }
            VertexConsumer glow = buffers.getBuffer(Solids.GLOW);
            float pulse = 0.5f + 0.5f * Mth.sin(seconds * 2.6f);
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(seconds * 80));
            pose.pushPose();
            pose.scale(0.25f + 0.02f * pulse, 0.25f + 0.02f * pulse, 0.25f + 0.02f * pulse);
            Solids.shine(heart, pose, glow, 0xFFEAF6FF, 0.25f);
            pose.popPose();
            pose.popPose();
            for (int i = 0; i < 4; i++) {
                // Each goes elsewhere five times a second, and not all at once.
                RandomSource random = RandomSource.create((long) (seconds * 5 + i * 0.25f) * 31L + i * 7919L);
                Vector3f to = new Vector3f((float) random.nextGaussian(), (float) random.nextGaussian(), (float) random.nextGaussian()).normalize(), last = new Vector3f(to).mul(0.22f);
                for (int s = 1; s <= 4; s++) {
                    Vector3f next = new Vector3f(to).mul(0.22f + 0.66f * s / 4);
                    if (s < 4) next.add((random.nextFloat() - 0.5f) * 0.3f, (random.nextFloat() - 0.5f) * 0.3f, (random.nextFloat() - 0.5f) * 0.3f);
                    Solids.shine(Solids.bar(last, next, 0.065f - 0.01f * s), pose, glow, 0xFF9FD6FF, 0);
                    last = next;
                }
            }
            pose.scale(0.44f + 0.05f * pulse, 0.44f + 0.05f * pulse, 0.44f + 0.05f * pulse);
            Solids.shine(heart, pose, glow, argb(0.32f, 0x4AA8FF), 0.4f);
        };
    }

    /** 恒温棱镜: a filament that goes from orange to red and back, in three-sided glass held by copper, and warmth going up it. */
    static RelicLook thermostaticPrism() {
        Solid glass = Solids.prism(3, 0.56f, 0.56f, 0.8f), frame = glass.edges(0.085f), filament = Solids.prism(3, 0.2f, 0.2f, 0.72f), warmth = Solids.ring(3, 4, 0.07f);
        return (stack, context, seconds, pose, buffers, light) -> {
            float hot = 0.5f + 0.5f * Mth.sin(seconds * 1.1f);
            pose.mulPose(Axis.ZP.rotationDegrees(12));
            pose.mulPose(Axis.YP.rotationDegrees(seconds * 30));
            Solids.draw(frame, pose, buffers.getBuffer(Solids.SOLID), 0xFFB8703F, light);
            VertexConsumer glow = buffers.getBuffer(Solids.GLOW);
            Solids.shine(filament, pose, glow, 0xFF000000 | 0xFF << 16 | (int) (0x5A + 0x70 * hot) << 8 | (int) (0x20 + 0x38 * hot), 0.15f);
            for (int i = 0; i < 2; i++) {
                float t = (seconds * 0.28f + i * 0.5f) % 1;
                pose.pushPose();
                pose.translate(0, -0.7 + 1.4 * t, 0);
                pose.scale(0.42f, 1, 0.42f);
                Solids.shine(warmth, pose, glow, argb(0.9f * Mth.sin(t * Mth.PI), 0xFFC070), 0);
                pose.popPose();
            }
            Solids.shine(glass, pose, glow, argb(0.2f, 0xFFA868), 0.6f);
        };
    }

    /** 零点晶体: a tall crystal of ice, and shards that circle it, and every few seconds stand still, all at once. */
    static RelicLook zeroCrystal() {
        Solid crystal = Solids.spindle(6, 0.38f), core = Solids.spindle(4, 0.3f), shard = Solids.spindle(3, 0.42f);
        int shards = 6;
        return (stack, context, seconds, pose, buffers, light) -> {
            float round = seconds / 4.5f, part = Math.min(1, round % 1 / 0.72f), gone = (float) Math.floor(round) + part * part * (3 - 2 * part);
            VertexConsumer glow = buffers.getBuffer(Solids.GLOW);
            pose.mulPose(Axis.ZP.rotationDegrees(-10));
            for (int i = 0; i < shards; i++) {
                float a = gone * 1.7f + Mth.TWO_PI * i / shards, high = 0.42f * Mth.sin(i * 2.4f + gone);
                float size = i % 2 == 0 ? 0.24f : 0.16f;
                pose.pushPose();
                pose.translate(Mth.cos(a) * 0.72f, high, Mth.sin(a) * 0.72f);
                pose.mulPose(Axis.YP.rotation(gone * 3 + i));
                pose.mulPose(Axis.ZP.rotationDegrees(i * 40));
                pose.scale(size, size, size);
                Solids.shine(shard, pose, glow, 0xFFB4ECFF, 0.35f);
                pose.popPose();
            }
            pose.mulPose(Axis.YP.rotationDegrees(gone * 40));
            pose.pushPose();
            pose.scale(0.55f, 0.72f, 0.55f);
            Solids.shine(core, pose, glow, 0xFFFFFFFF, 0.1f);
            pose.popPose();
            pose.scale(0.97f, 0.97f, 0.97f);
            Solids.shine(crystal, pose, glow, argb(0.78f, 0xF2FCFF), 0.36f);
        };
    }
}

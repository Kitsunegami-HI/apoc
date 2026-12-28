package dev.apoc.facility.client.radiation;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.radiation.Glow;
import dev.apoc.facility.reactor.ReactorPayloads;
import dev.apoc.fx.client.beam.LightBeam;
import dev.apoc.fx.client.beam.LightBeams;
import dev.apoc.fx.client.veil.Veil;
import dev.apoc.fx.client.veil.Veils;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

/**
 * The light that stands over a reactor that has blown up, blue and almost white in the middle, until the map is made new: a mark to be seen
 * from hundreds of blocks off, by day too, beside its smoke ({@link dev.apoc.fx.SmokeColumns}). It breathes, slowly and never dark. Near by
 * there are beams in it, as when it flared ({@link FlareLight}). For the first seconds a ball of white light stands there, which grows, rises and
 * goes out: what one sees of the blast from afar.
 */
@EventBusSubscriber(modid = ApocFacility.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
final class Afterglow {
    private static final int COLUMN = 0x4C8CFF, CORE = 0xE6EEFF;
    private static final double HIGH = 150, WIDER = 1.35;
    /** How far it is seen, in blocks, and from where on it fades. */
    private static final double FAR = 640, FADES = 160;
    /** It is not drawn to an eye in it; and it is whole from so far off. */
    private static final double IN_IT = 6, WHOLE = 18;
    private static final float BY_NIGHT = 0.8f, BY_DAY = 0.75f, CORE_SHARE = 0.6f, NARROW = 0.4f;
    /** It rises in so many ticks. */
    private static final int RISES = 30;
    /** The ball: how many ticks it lasts, how large it grows, and in how many pieces it is drawn, round and outwards. */
    private static final int BURNS = 64, ROUND = 32;
    private static final double LARGE = 42;
    private static final float[] RINGS = {0, 0.34f, 0.62f, 1, 2.6f}, BRIGHT = {1, 1, 0.62f, 0.26f, 0};

    private Afterglow() {}

    @SubscribeEvent
    static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            LightBeams.register((partial, beams) -> each(partial, (glow, age, strong) -> beams(glow, strong, beams)));
            Veils.register((partial, veils) -> each(partial, (glow, age, strong) -> {
                // Veils are drawn as far as they reach and little more: this one reaches as far as it is seen.
                float day = FlareLight.day(partial);
                veils.accept(new Veil(glow.pit().add(0, HIGH / 2, 0), FAR, (eye, thin, light) -> column(glow, eye, strong, day, thin, light)));
            }));
            Veils.register((partial, veils) -> each(partial, (glow, age, strong) -> {
                if (age < BURNS) veils.accept(new Veil(glow.pit(), FAR, (eye, thin, light) -> ball(glow, eye, (float) age, thin, light)));
            }));
        });
    }

    private interface Draws {
        void draw(Glow glow, double age, float strong);
    }

    private static void each(float partial, Draws does) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        for (ReactorPayloads.Known known : ReactorPayloads.known().values()) {
            if (!known.course().gone()) continue;
            double age = level.getGameTime() + partial - known.course().blown();
            if (age <= 0) continue;
            does.draw(known.sight().glow(), age, (float) Math.min(1, age / RISES) * (0.88f + 0.12f * Mth.sin((float) (age % 20_000) * 0.045f)));
        }
    }

    private static void beams(Glow glow, float strong, Consumer<LightBeam> out) {
        Vec3 from = glow.pit().subtract(0, 0.4, 0), to = glow.pit().add(0, 0.8 * HIGH, 0);
        float wide = (float) (WIDER * glow.wide());
        out.accept(new LightBeam(from, to, 0.95f * wide, 1.3f * wide, COLUMN, strong));
        out.accept(new LightBeam(from, to, 0.32f * wide, 0.45f * wide, CORE, strong));
    }

    /** Turned to the eye, bright in the middle, with a wide glow round it; laid on as well as added, or by day there were nothing of it. */
    private static void ball(Glow glow, Vec3 eye, float age, VertexConsumer thin, VertexConsumer light) {
        Vec3 middle = glow.pit().add(0, 20 + 0.55 * age, 0).subtract(eye);
        double off = middle.length();
        if (off < LARGE) return;                                // in it all is white anyway
        double large = LARGE * (0.35 + 0.65 * (1 - Math.exp(-age / 9)));
        float left = 1 - age / BURNS, strong = (float) Math.pow(left, 1.4) * (float) Mth.clamp((FAR - off) / FADES, 0, 1);
        Vec3 side = new Vec3(-middle.z, 0, middle.x).normalize(), up = side.cross(middle.scale(1 / off));
        int color = FastColor.ARGB32.lerp(left, 0xFF9DBBFF, 0xFFFFFFFF) & 0xFFFFFF;
        for (int i = 0; i < ROUND; i++) {
            double a = 2 * Math.PI * i / ROUND, b = 2 * Math.PI * (i + 1) / ROUND;
            Vec3 at = side.scale(Math.cos(a)).add(up.scale(Math.sin(a))), next = side.scale(Math.cos(b)).add(up.scale(Math.sin(b)));
            for (int ring = 0; ring + 1 < RINGS.length; ring++) {
                Vec3 in = middle.add(at.scale(large * RINGS[ring])), out = middle.add(at.scale(large * RINGS[ring + 1]));
                Vec3 in2 = middle.add(next.scale(large * RINGS[ring])), out2 = middle.add(next.scale(large * RINGS[ring + 1]));
                FlareLight.corner(thin, in, color, strong * BRIGHT[ring]);
                FlareLight.corner(thin, out, color, strong * BRIGHT[ring + 1]);
                FlareLight.corner(thin, out2, color, strong * BRIGHT[ring + 1]);
                FlareLight.corner(thin, in2, color, strong * BRIGHT[ring]);
                FlareLight.corner(light, in, color, strong * BRIGHT[ring]);
                FlareLight.corner(light, out, color, strong * BRIGHT[ring + 1]);
                FlareLight.corner(light, out2, color, strong * BRIGHT[ring + 1]);
                FlareLight.corner(light, in, color, strong * BRIGHT[ring]);
                FlareLight.corner(light, out2, color, strong * BRIGHT[ring + 1]);
                FlareLight.corner(light, in2, color, strong * BRIGHT[ring]);
            }
        }
    }

    private static void column(Glow glow, Vec3 eye, float strong, float day, VertexConsumer thin, VertexConsumer light) {
        Vec3 foot = glow.pit().subtract(eye);
        double off = foot.horizontalDistance();
        float there = (float) (Mth.clamp((off - IN_IT) / (WHOLE - IN_IT), 0, 1) * Mth.clamp((FAR - off) / FADES, 0, 1)) * strong;
        if (there <= 0) return;
        // Far off it is wider than it is, or it would be a hair.
        double wide = 1.25 * WIDER * glow.wide() * Math.max(1, off / 220);
        float laid = BY_DAY * day * there, added = BY_NIGHT * (1 - 0.6f * day) * there;
        Vec3 side = new Vec3(-foot.z / off, 0, foot.x / off);
        FlareLight.strips(HIGH, foot, side, wide, COLUMN, laid, added, thin, light);
        FlareLight.strips(HIGH, foot, side, NARROW * wide, CORE, CORE_SHARE * laid, CORE_SHARE * added, thin, light);
    }
}

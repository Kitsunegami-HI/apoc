package dev.apoc.facility.client.radiation;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.radiation.Glow;
import dev.apoc.facility.radiation.RadiationSourceBlockEntity;
import dev.apoc.facility.reactor.Course;
import dev.apoc.facility.reactor.ReactorPayloads;
import dev.apoc.fx.client.beam.LightBeam;
import dev.apoc.fx.client.beam.LightBeams;
import dev.apoc.fx.client.veil.Veil;
import dev.apoc.fx.client.veil.Veils;
import java.util.function.BiConsumer;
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
 * The light of a radiation source that shows its flares ({@link Glow}): blue, up out of the pit, as strong as
 * {@link dev.apoc.facility.radiation.Flare#share} has it at the moment, or what has been done to it ({@link Course#share}); while it is
 * quiet there is none. Before it blows up it turns white. No block changes for it.
 *
 * <p>Near by it is apoc-fx's beams, which have a depth and light up in haze. But of those a quarter is left by day, and from
 * {@link LightBeam#NEAR} blocks on they fade: people who watch for it from far off, or at noon, would see nothing. What those
 * lose, a column that is turned to the eye makes up ({@link Veils}): over a bright sky it is laid on, as light alone would not
 * show there; at night it is added.
 */
@EventBusSubscriber(modid = ApocFacility.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class FlareLight {
    private static final int HALO = 0x2468FF, CORE = 0xA9C6FF, COLUMN = 0x2F78FF, WHITE = 0xEDF2FF;
    /** How much of the column there is by night, where the beams are gone; and at noon, near by and where they begin to go: there is all the more haze and sky before it. */
    private static final float BY_NIGHT = 0.9f, BY_DAY = 0.42f, BY_DAY_FAR = 0.85f;
    /** Its middle is narrower by so much, and as strong again by so much, and paler. */
    private static final float NARROW = 0.42f, AGAIN = 0.55f;
    /** It is not drawn to an eye this near its middle, in it or as good as in it; and it is whole from so far off. */
    private static final double IN_IT = 4, WHOLE = 14;
    /** Veils are drawn as far as this from their edge, so the column is seen that far and half its height; before that it fades, over so many blocks. */
    private static final double VEILS = 128, FADES = 24;
    private static final int ACROSS = 8, UP = 12, ROUND = 24;

    private FlareLight() {}

    @SubscribeEvent
    static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            LightBeams.register((partial, beams) -> each((glow, share) -> beams(glow, share, beams)));
            Veils.register((partial, veils) -> each((glow, share) -> veils(glow, share, day(partial), veils)));
        });
    }

    /** Those that shine now, and how much. */
    private static void each(BiConsumer<Source, Float> does) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || RadiationSourceBlockEntity.SEEN.isEmpty()) return;
        RadiationSourceBlockEntity.SEEN.removeIf(source -> source.isRemoved() || source.getLevel() != level);
        for (RadiationSourceBlockEntity source : RadiationSourceBlockEntity.SEEN) {
            RadiationSourceBlockEntity.Shown shown = source.shown();
            if (shown == null) continue;
            Course course = ReactorPayloads.course(source.getBlockPos());
            float share = (float) course.share(level.getGameTime(), shown.flare());
            if (share > 0) does.accept(new Source(Vec3.atCenterOf(source.getBlockPos()), shown.glow(), (float) course.white(level.getGameTime())), share);
        }
    }

    private record Source(Vec3 at, Glow glow, float white) {
        /** {@code color}, as white as it has turned. */
        int turned(int color) {
            return FastColor.ARGB32.lerp(white, 0xFF000000 | color, 0xFF000000 | WHITE) & 0xFFFFFF;
        }
    }

    /** 0 at midnight, 1 at noon; less in bad weather: as the beams have it. */
    static float day(float partial) {
        ClientLevel level = Minecraft.getInstance().level;
        return level == null ? 0 : Mth.clamp((level.getSkyDarken(partial) - 0.2f) / 0.8f, 0, 1);
    }

    private static void beams(Source source, float share, Consumer<LightBeam> out) {
        Glow glow = source.glow();
        Vec3 pit = glow.pit();
        float wide = (float) glow.wide() * (1 + 0.35f * source.white());
        // In the water, from what shines to a little over its face.
        Vec3 up = pit.subtract(source.at());
        if (up.y > 0.5) out.accept(new LightBeam(source.at(), source.at().add(up.scale(1.9)), 0.45f * wide, 1.1f * wide, source.turned(HALO), share));
        // Out of it: a wide one, a narrow one, and what is almost white in the middle.
        Vec3 from = pit.subtract(0, 0.4, 0), to = pit.add(0, glow.high(), 0);
        out.accept(new LightBeam(from, to, 0.95f * wide, 1.35f * wide, source.turned(HALO), share));
        out.accept(new LightBeam(from, to, 0.6f * wide, 0.8f * wide, source.turned(HALO), share));
        out.accept(new LightBeam(from, to, 0.28f * wide, 0.42f * wide, source.turned(CORE), share));
    }

    private static void veils(Source source, float share, float day, Consumer<Veil> out) {
        Glow glow = source.glow();
        double high = glow.high();
        out.accept(new Veil(glow.pit(), 1.6 * glow.wide(), (eye, thin, light) -> water(source, eye, share, light)));
        out.accept(new Veil(glow.pit().add(0, high / 2, 0), high / 2 + 1.5 * glow.wide(), (eye, thin, light) -> column(source, eye, share, day, thin, light)));
    }

    /** The water's face, bright in the middle. */
    private static void water(Source source, Vec3 eye, float share, VertexConsumer light) {
        Glow glow = source.glow();
        int color = source.turned(HALO);
        Vec3 middle = glow.pit().add(0, 0.03, 0).subtract(eye);
        float r = (float) (1.6 * glow.wide());
        float[] at = {0, 0.4f, 1};
        float[] strong = {0.75f * share, 0.42f * share, 0};
        for (int i = 0; i < ROUND; i++) {
            float a = Mth.TWO_PI * i / ROUND, b = Mth.TWO_PI * (i + 1) / ROUND;
            for (int ring = 0; ring < 2; ring++) {
                Vec3 in0 = middle.add(Mth.cos(a) * r * at[ring], 0, Mth.sin(a) * r * at[ring]), in1 = middle.add(Mth.cos(b) * r * at[ring], 0, Mth.sin(b) * r * at[ring]);
                Vec3 out0 = middle.add(Mth.cos(a) * r * at[ring + 1], 0, Mth.sin(a) * r * at[ring + 1]), out1 = middle.add(Mth.cos(b) * r * at[ring + 1], 0, Mth.sin(b) * r * at[ring + 1]);
                corner(light, in0, color, strong[ring]);
                corner(light, out0, color, strong[ring + 1]);
                corner(light, out1, color, strong[ring + 1]);
                if (ring == 0) continue;
                corner(light, in0, color, strong[ring]);
                corner(light, out1, color, strong[ring + 1]);
                corner(light, in1, color, strong[ring]);
            }
        }
    }

    /** The column, upright and turned to the eye. */
    private static void column(Source source, Vec3 eye, float share, float day, VertexConsumer thin, VertexConsumer light) {
        Glow glow = source.glow();
        Vec3 foot = glow.pit().subtract(eye);
        double off = foot.horizontalDistance();
        float there = (float) (Mth.clamp((off - IN_IT) / (WHOLE - IN_IT), 0, 1) * Mth.clamp((VEILS + glow.high() / 2 - off) / FADES, 0, 1)) * share;
        if (there <= 0) return;
        // What the beams have lost by here.
        float gone = (float) Mth.clamp((off - LightBeam.NEAR) / (LightBeam.FAR - LightBeam.NEAR), 0, 1);
        float laid = day * there * Mth.lerp((float) Mth.clamp((off - WHOLE) / (LightBeam.NEAR - WHOLE), 0, 1), BY_DAY, BY_DAY_FAR), added = BY_NIGHT * gone * (1 - day) * there;
        Vec3 side = new Vec3(-foot.z / off, 0, foot.x / off);
        strips(glow.high(), foot, side, 1.25 * glow.wide(), source.turned(COLUMN), laid, added, thin, light);
        strips(glow.high(), foot, side, 1.25 * NARROW * glow.wide(), source.turned(CORE), AGAIN * laid, AGAIN * added, thin, light);
    }

    static void strips(double high, Vec3 foot, Vec3 side, double wide, int color, float laid, float added, VertexConsumer thin, VertexConsumer light) {
        for (int k = 0; k < UP; k++) {
            float low = (float) k / UP, up = (float) (k + 1) / UP;
            for (int i = 0; i < ACROSS; i++) {
                float q0 = 2f * i / ACROSS - 1, q1 = 2f * (i + 1) / ACROSS - 1;
                Vec3 a = at(foot, side, wide * q0, high * low), b = at(foot, side, wide * q1, high * low);
                Vec3 c = at(foot, side, wide * q1, high * up), d = at(foot, side, wide * q0, high * up);
                float sa = shape(q0, low), sb = shape(q1, low), sc = shape(q1, up), sd = shape(q0, up);
                if (laid > 0.004f) {
                    corner(thin, a, color, laid * sa);
                    corner(thin, b, color, laid * sb);
                    corner(thin, c, color, laid * sc);
                    corner(thin, d, color, laid * sd);
                }
                if (added > 0.004f) {
                    corner(light, a, color, added * sa);
                    corner(light, b, color, added * sb);
                    corner(light, c, color, added * sc);
                    corner(light, a, color, added * sa);
                    corner(light, c, color, added * sc);
                    corner(light, d, color, added * sd);
                }
            }
        }
    }

    private static Vec3 at(Vec3 foot, Vec3 side, double aside, double up) {
        return new Vec3(foot.x + side.x * aside, foot.y + up, foot.z + side.z * aside);
    }

    /** How much of it there is so far from its middle, and so far up: as in the beams. */
    private static float shape(float q, float up) {
        float round = 1 - q * q, dies = Mth.clamp((up - 0.55f) / 0.45f, 0, 1);
        return round * round * (1 - dies * dies * (3 - 2 * dies));
    }

    static void corner(VertexConsumer out, Vec3 at, int color, float alpha) {
        out.addVertex((float) at.x, (float) at.y, (float) at.z).setColor(color >> 16 & 255, color >> 8 & 255, color & 255, Mth.clamp(Math.round(alpha * 255), 0, 255));
    }
}

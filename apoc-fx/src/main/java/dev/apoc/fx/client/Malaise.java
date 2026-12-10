package dev.apoc.fx.client;

import dev.apoc.fx.ApocFx;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ViewportEvent;

/**
 * How the world looks to a player who is unwell. Client side: a mod whose client knows how its player feels says so with
 * {@link #set}, as often as it likes, and it stays until said otherwise; every change comes on over two seconds. Not
 * while a shot has the camera away from the player's eyes. Each is how much, 0–1:
 *
 * @param sway    dizzy: the view sways slowly
 * @param vertigo the view tilts and is seen double
 * @param fever   the edge of the view is reddish and throbs
 * @param lights  specks and streaks of light that are not there, now and then
 * @param gray    the colour gone
 */
public record Malaise(float sway, float vertigo, float fever, float lights, float gray) {
    public static final Malaise NONE = new Malaise(0, 0, 0, 0, 0);
    /** A change from nothing to all of it, and back, takes this long. */
    private static final int TICKS = 40;

    private static Malaise target = NONE, before = NONE, now = NONE;

    /** How the view is to look from now on. */
    public static void set(Malaise malaise) {
        target = malaise;
    }

    /** At once, not over two seconds; for development scenes. */
    public static void jump(Malaise malaise) {
        target = before = now = malaise;
    }

    /** Each client tick the clock counts. */
    static void tick() {
        before = now;
        if (now.equals(target)) return;
        float by = 1f / TICKS;
        now = new Malaise(Mth.approach(now.sway, target.sway, by), Mth.approach(now.vertigo, target.vertigo, by),
                Mth.approach(now.fever, target.fever, by), Mth.approach(now.lights, target.lights, by), Mth.approach(now.gray, target.gray, by));
    }

    /** As it is this frame. */
    static Malaise now() {
        float t = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
        return new Malaise(Mth.lerp(t, before.sway, now.sway), Mth.lerp(t, before.vertigo, now.vertigo), Mth.lerp(t, before.fever, now.fever),
                Mth.lerp(t, before.lights, now.lights), Mth.lerp(t, before.gray, now.gray));
    }

    /** Whether this frame needs the picture changed; the sway alone does not. */
    static boolean drawn() {
        if (CameraView.away()) return false;
        Malaise m = now();
        return m.vertigo > 0 || m.fever > 0 || m.lights > 0 || m.gray > 0;
    }

    /** Vanilla's "distortion effects": the view keeps still at 0. */
    static float distortion() {
        return Minecraft.getInstance().options.screenEffectScale().get().floatValue();
    }

    /** Where the sight is doubled to, as a share of the screen's height: the two pictures drift apart and together. */
    float doubling(double seconds) {
        return vertigo * 0.012f * (0.7f + 0.3f * Mth.sin((float) (seconds * 1.1)));
    }

    /** How red the edge is now. It throbs once in two and a half seconds, well under what flashing is; not at all with {@code steady}. */
    float throb(double seconds, boolean steady) {
        return fever * (steady ? 0.75f : 0.65f + 0.35f * (float) Math.sin(seconds * Math.TAU / 2.5));
    }

    /** The view swaying and tilting; what the player aims at is where the middle of the view is, but for a slight drift. */
    @EventBusSubscriber(modid = ApocFx.MODID, value = Dist.CLIENT)
    static final class Sway {
        private Sway() {}

        @SubscribeEvent
        static void sway(ViewportEvent.ComputeCameraAngles event) {
            if (CameraView.away()) return;
            Malaise m = Malaise.now();
            float scale = distortion();
            if (scale <= 0 || m.sway <= 0 && m.vertigo <= 0) return;
            double t = FxClock.now() / 20;
            event.setYaw(event.getYaw() + scale * m.sway * 0.8f * wave(t, 8.1));
            event.setPitch(event.getPitch() + scale * m.sway * 0.6f * wave(t, 5.3));
            event.setRoll(event.getRoll() + scale * (m.sway * 1.6f * wave(t, 7) + m.vertigo * (6 * wave(t, 9.7) + 2 * wave(t, 4.3))));
        }

        /** -1 to 1 and back in {@code seconds}. */
        private static float wave(double t, double seconds) {
            return (float) Math.sin(t * Math.TAU / seconds);
        }
    }
}

package dev.apoc.ark.client.voyage;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.client.ArkSights;
import dev.apoc.ark.ship.ArkPlace;
import dev.apoc.ark.voyage.VoyagePlan;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;

/**
 * The voyage under way, as this client knows it ({@code Voyages} sends the plan when it changes): where the ark seems
 * to be at any moment, worked out each frame from the plan and the world's time, so it glides with nothing more sent.
 * Aboard: a horn as it sets off and as it moors, and the wind's sound while it flies; the cloud layers below the deck
 * ({@link VoyageClouds}) and a line on the screen ({@link VoyageHud}).
 */
@EventBusSubscriber(modid = ApocArk.MODID, value = Dist.CLIENT)
public final class VoyageClient {
    /** Ticks the cloud layers take to come and to go. */
    static final int CLOUDS_FADE = 400;

    private static @Nullable VoyagePlan plan;
    private static int percent = -1;
    /** The time last ticked: the horn sounds as it passes the moment of setting off. */
    private static double lastTime = Double.NaN;
    private static @Nullable WindSound wind;
    private static int sinceWind;
    /** The surface's weather as the server last said, and as eased towards it for the clouds (0–1 each). */
    private static float rainTold, thunderTold;
    private static double rain, thunder;
    /** The voyage's clock ({@link #time}), and when it was last moved on. */
    private static double clock = Double.NaN;
    private static long clockNanos;

    private VoyageClient() {}

    /** The server says what voyage is under way, how far its destination has been prepared, and whether it has just moored. */
    public static void receive(Optional<VoyagePlan> voyage, int prepared, boolean moored) {
        plan = voyage.orElse(null);
        percent = prepared;
        if (moored && aboard()) horn(0.5f);
    }

    /** The server says how hard it rains and storms on the surface below. */
    public static void receiveWeather(float rainLevel, float thunderLevel) {
        rainTold = rainLevel;
        thunderTold = thunderLevel;
    }

    /** How hard it rains on the surface below, eased (0–1). */
    public static double rain() {
        return rain;
    }

    /** How hard it storms on the surface below, eased (0–1). */
    public static double thunder() {
        return thunder;
    }

    public static @Nullable VoyagePlan plan() {
        return plan;
    }

    /** How far the destination's landing area has been prepared, 0–100; -1 with no voyage. */
    public static int percent() {
        return percent;
    }

    /**
     * The world's time now, in ticks, with the frame's fraction, as the voyage goes by: it runs on smoothly with the
     * frames and is drawn towards the world's time a little each frame. The world's time on the client is set back
     * whenever the server says it has fallen behind (a server that cannot keep up), and the ground would jump back
     * with it.
     */
    public static double time() {
        return Double.isNaN(clock) ? 0 : clock;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void frame(RenderFrameEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        long nanos = System.nanoTime();
        double seconds = clockNanos == 0 ? 0 : Math.min(0.25, (nanos - clockNanos) / 1e9);
        clockNanos = nanos;
        rain = CloudCover.ease(rain, rainTold, seconds);
        thunder = CloudCover.ease(thunder, thunderTold, seconds);
        if (mc.level == null) {
            clock = Double.NaN;
            return;
        }
        double world = mc.level.getGameTime() + event.getPartialTick().getGameTimeDeltaPartialTick(false);
        if (Double.isNaN(clock) || world - clock > 200) {
            clock = world;
            return;
        }
        // On with the frames, drawn towards the world's time; but never back: ahead of a server that has fallen behind,
        // it slows down or waits.
        var rate = mc.level.tickRateManager();
        double next = clock + (!mc.isPaused() && rate.runsNormally() ? seconds * rate.tickrate() : 0);
        clock = Math.max(clock, next + (world - next) * Math.min(1, seconds * 2));
    }

    /** Where the hull's middle seems to hang over the surface now: where the plan has got to, or where it is moored. */
    public static Vec3 over(ArkPlace place) {
        VoyagePlan p = plan;
        if (p == null || !p.surface().equals(place.surface())) return Vec3.atLowerCornerOf(place.over());
        VoyagePlan.Point at = p.at(time());
        return new Vec3(at.x(), place.over().getY(), at.z());
    }

    /**
     * How fast the hull's middle seems to be moving over the surface now, in blocks a second; null while it is not
     * (moored, counting down, or over another surface).
     */
    public static @Nullable Vec3 velocity(ArkPlace place) {
        VoyagePlan p = plan;
        if (p == null || !p.surface().equals(place.surface())) return null;
        VoyagePlan.Point at = p.at(time());
        if (at.vx() == 0 && at.vz() == 0) return null;
        return new Vec3(at.vx() * 20, 0, at.vz() * 20);
    }

    /** Whether the player is aboard: in the ark's dimension. */
    static boolean aboard() {
        var level = Minecraft.getInstance().level;
        return level != null && ArkSights.place().filter(p -> p.dimension().equals(level.dimension())).isPresent();
    }

    /** How much the cloud layers show: coming in over the last moments before setting off, going as it slows to moor. */
    static float clouds(double time) {
        VoyagePlan p = plan;
        if (p == null) return 0;
        double in = (time - (p.departs() - CLOUDS_FADE)) / CLOUDS_FADE;
        double out = p.arrives() < 0 ? 1 : (p.arrives() - time) / CLOUDS_FADE;
        double f = Mth.clamp(Math.min(in, out), 0, 1);
        return (float) (f * f * (3 - 2 * f));
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.isPaused()) return;
        double now = time();
        VoyagePlan p = plan;
        sinceWind++;
        if (p != null && aboard()) {
            if (lastTime < p.departs() && p.departs() <= now) horn(0.45f);
            // Gone if it stopped, or never started (a reload of resources drops the sounds playing).
            boolean blowing = wind != null && !wind.isStopped() && (mc.getSoundManager().isActive(wind) || sinceWind < 20);
            if (!blowing && p.throttle(now) > 0) {
                wind = new WindSound();
                mc.getSoundManager().queueTickingSound(wind);
                sinceWind = 0;
            }
        }
        lastTime = now;
    }

    /** The ark's horn, low: a goat horn played slowly. */
    private static void horn(float pitch) {
        SoundEvent horn = SoundEvents.GOAT_HORN_SOUND_VARIANTS.getFirst().value();
        Minecraft.getInstance().getSoundManager().play(new SimpleSoundInstance(horn.getLocation(), SoundSource.AMBIENT, 1.6f, pitch,
                SoundInstance.createUnseededRandom(), false, 0, SoundInstance.Attenuation.NONE, 0, 0, 0, true));
    }

    @SubscribeEvent
    static void loggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        plan = null;
        percent = -1;
        lastTime = Double.NaN;
        wind = null;
        clock = Double.NaN;
        rainTold = thunderTold = 0;
        rain = thunder = 0;
    }
}

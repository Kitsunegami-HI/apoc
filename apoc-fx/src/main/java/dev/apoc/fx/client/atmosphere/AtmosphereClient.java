package dev.apoc.fx.client.atmosphere;

import dev.apoc.fx.ApocFx;
import dev.apoc.fx.FxConfig;
import dev.apoc.fx.atmosphere.AirNoise;
import dev.apoc.fx.atmosphere.AtmosphereMix;
import dev.apoc.fx.atmosphere.AtmosphereProfile;
import dev.apoc.fx.atmosphere.Indoors;
import dev.apoc.fx.client.CameraView;
import dev.apoc.fx.client.FxClock;
import dev.apoc.fx.client.ShaderPacks;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;

/**
 * What the atmosphere does between the server's messages and the passes: each frame it mixes the sources
 * ({@link AtmosphereMix}) and moves the particles with the wind; each tick it follows the camera in and out of doors
 * and water, builds up and clears the lens, and rolls for flashes; and it sways the camera with the wind.
 */
@EventBusSubscriber(modid = ApocFx.MODID, value = Dist.CLIENT)
public final class AtmosphereClient {
    /** Ticks for the haze to follow the camera indoors or out, and in or out of water. */
    private static final float INDOOR_TICKS = 20, FLUID_TICKS = 10;

    private static AtmosphereMix.Mixed mixed = new AtmosphereMix.Mixed();
    private static float indoor, indoorBefore, hazeIndoor, hazeIndoorBefore, inAir = 1, inAirBefore = 1;
    private static final Map<AtmosphereProfile.LensKind, float[]> LENS = new EnumMap<>(AtmosphereProfile.LensKind.class);
    private static final Map<AtmosphereProfile.LensKind, AtmosphereMix.LensTarget> LENS_LOOK = new EnumMap<>(AtmosphereProfile.LensKind.class);
    private static final dev.apoc.fx.atmosphere.FlashSchedule FLASH = new dev.apoc.fx.atmosphere.FlashSchedule();
    private static final RandomSource RANDOM = RandomSource.create();
    /** How far each particle layer has drifted, in blocks, by layer. */
    private static final Map<LayerKey, double[]> DRIFT = new HashMap<>();
    /** The layers moved this frame: each moves once, however the mix came to it. */
    private static final Set<LayerKey> MOVED = new HashSet<>();
    private static double lastFrame = Double.NaN;
    private static float gust;
    /** Blocks up the clouds are: how fast they go by as one walks, and as they drift. */
    public static final int CLOUD_HEIGHT = 600;
    /** Where the camera is in the clouds' pattern, in heights of them. */
    private static double cloudX, cloudZ;
    private static @Nullable Vec3 eyeBefore;
    /** Where the camera is in the mist's pattern, in textures. */
    private static double mistX, mistZ;
    /** How much of the pools of dawn and rain there is, 0 to 1; follows what it should be over {@link #POOL_TICKS}. */
    private static float dawn;
    private static final int POOL_TICKS = 100;

    record LayerKey(Object key, int index) {}

    private AtmosphereClient() {}

    /** The mix for this frame. */
    public static AtmosphereMix.Mixed mixed() {
        return mixed;
    }

    /**
     * Before each frame (from the passes): mixes what shows now and moves the particles. Returns whether there is
     * anything to draw.
     */
    public static boolean frame() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !AtmosphereState.any()) {
            mixed = new AtmosphereMix.Mixed();
            lastFrame = Double.NaN;
            return lensShowing();
        }
        double now = FxClock.now();
        // The camera of the frame before: a point the directional haze lies towards is far enough away for that.
        Vec3 eye = mc.gameRenderer.getMainCamera().getPosition();
        mixed = AtmosphereMix.mix(AtmosphereState.layers(now), mc.level.getSeaLevel(), eye.x, eye.z);
        // A pack paints its own sky; and where the game draws no sky there is nothing to have clouds on.
        if (mixed.clouds && (!FxConfig.clouds() || ShaderPacks.inUse() || skyHidden(mc))) mixed.clouds = false;
        if (mixed.mist && (!FxConfig.groundMist() || ShaderPacks.inUse() || skyHidden(mc))) mixed.mist = false;
        float dt = Double.isNaN(lastFrame) ? 0 : (float) Math.clamp(now - lastFrame, 0, 10) / 20f;
        lastFrame = now;
        gust = mixed.gust <= 0 ? 0 : Gusts.at(now / Math.max(20, mixed.gustPeriod));
        float windFactor = 1 + mixed.gust * gust;
        drift(eye, dt);
        MOVED.clear();
        for (AtmosphereMix.ParticleLayer p : mixed.particles) {
            LayerKey key = new LayerKey(p.key(), p.index());
            if (!MOVED.add(key)) continue;
            double[] d = DRIFT.computeIfAbsent(key, k -> new double[3]);
            d[0] += mixed.windX * windFactor * p.particles().wind() * dt;
            d[1] -= p.particles().fall() * dt;
            d[2] += mixed.windZ * windFactor * p.particles().wind() * dt;
            for (int c = 0; c < 3; c++) if (!Double.isFinite(d[c])) d[c] = 0;
        }
        return mixed.any() || lensShowing();
    }

    /**
     * The clouds and the mist go with the wind (a little south of east where there is none), and by as the camera moves. The
     * place in each pattern is moved on and not worked out from where the camera is, so nothing jumps when the size of the
     * patches or the wind changes from one look of the land to the next.
     */
    private static void drift(Vec3 eye, float dt) {
        double speed = Math.hypot(mixed.windX, mixed.windZ), calm = Math.max(0, 1 - speed / 0.3);
        double wx = mixed.windX / Math.max(0.3, speed) + 0.9 * calm, wz = mixed.windZ / Math.max(0.3, speed) + 0.4 * calm;
        double dx = eyeBefore == null ? 0 : eye.x - eyeBefore.x, dz = eyeBefore == null ? 0 : eye.z - eyeBefore.z;
        eyeBefore = eye;
        if (mixed.clouds) {
            cloudX += (dx - wx * mixed.cloudDrift * dt) / CLOUD_HEIGHT;
            cloudZ += (dz - wz * mixed.cloudDrift * dt) / CLOUD_HEIGHT;
        }
        if (mixed.mist) {
            double far = mixed.mistDrift * (1 + mixed.gust * gust) * dt, across = mixed.mistPatch * AirNoise.PATCHES;
            mistX += (dx - wx * far) / across;
            mistZ += (dz - wz * far) / across;
        }
    }

    static double cloudX() {
        return cloudX;
    }

    static double cloudZ() {
        return cloudZ;
    }

    static double mistX() {
        return mistX;
    }

    static double mistZ() {
        return mistZ;
    }

    /** How much of the mist's pools there is now. */
    static float pools() {
        return Math.min(1, mixed.poolAlways + mixed.poolDawn * dawn);
    }

    /** What {@link #dawn} should be: from an hour and a half before sunrise to three hours after, and in rain. */
    private static float dawnNow(Level level) {
        float hour = (level.getDayTime() % 24000 + 6000) % 24000 / 1000f;
        return Math.max(Mth.clamp((hour - 4) / 1.5f, 0, 1) * Mth.clamp((9.5f - hour) / 2, 0, 1), level.getRainLevel(1));
    }

    /** Blind or in the dark the game draws no sky, only its fog. */
    private static boolean skyHidden(Minecraft mc) {
        return mc.getCameraEntity() instanceof LivingEntity seer && (seer.hasEffect(MobEffects.BLINDNESS) || seer.hasEffect(MobEffects.DARKNESS));
    }

    /** How far a particle layer has drifted (blocks): x, y, z. */
    static double[] drift(AtmosphereMix.ParticleLayer p) {
        return DRIFT.getOrDefault(new LayerKey(p.key(), p.index()), new double[3]);
    }

    /** The gust of the moment, −1 to 1. */
    static float gust() {
        return gust;
    }

    /** 0 outdoors to 1 indoors, for this frame. */
    static float indoor(float partialTick) {
        return Mth.lerp(partialTick, indoorBefore, indoor);
    }

    /** The same for the haze, to which under trees is outdoors. */
    static float hazeIndoor(float partialTick) {
        return Mth.lerp(partialTick, hazeIndoorBefore, hazeIndoor);
    }

    /** 1 with the camera in the open air, 0 in water, lava or powder snow. */
    static float inAir(float partialTick) {
        return Mth.lerp(partialTick, inAirBefore, inAir);
    }

    /** How much of each kind of lens surface shows now. */
    static float lens(AtmosphereProfile.LensKind kind) {
        float[] a = LENS.get(kind);
        return a == null ? 0 : a[0];
    }

    /** The look of a lens surface (its colour), from the last profile that had it. */
    static int lensColor(AtmosphereProfile.LensKind kind) {
        AtmosphereMix.LensTarget t = LENS_LOOK.get(kind);
        return t == null ? 0x808080 : t.color();
    }

    /** How much of a flash shows now, 0–1 (times the mix's brightness for the lift). */
    static float flash() {
        return FLASH.amount(FxClock.now());
    }

    private static boolean lensShowing() {
        for (float[] a : LENS.values()) if (a[0] > 0) return true;
        return false;
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        double now = FxClock.now();
        AtmosphereState.tick(now, mc.level == null ? null : mc.level.dimension());
        if (mc.level == null) {
            reset();
            return;
        }
        if (mc.isPaused()) return;
        Camera camera = mc.gameRenderer.getMainCamera();
        follow(mc, camera, false);
        FLASH.tick(FxClock.tick(), mixed.flashRate, !mc.options.hideLightningFlash().get(), RANDOM::nextDouble);
        AtmosphereRenderer.tickHeights(mc, camera, !mixed.particles.isEmpty());
        dawn = approach(dawn, dawnNow(mc.level), 1f / POOL_TICKS);
        MistGround.tick(mc, camera, mixed.mist || mixed.clouds && mixed.cloudShade > 0);
        // Layers no longer drawn forget their drift.
        if (DRIFT.size() > mixed.particles.size() + 8) {
            DRIFT.keySet().removeIf(k -> mixed.particles.stream().noneMatch(p -> Objects.equals(p.key(), k.key()) && p.index() == k.index()));
        }
    }

    /**
     * Follows the camera in and out of doors and water, and builds up or clears the lens: a step a tick, or all the way
     * at once ({@code jump}).
     */
    private static void follow(Minecraft mc, Camera camera, boolean jump) {
        indoorBefore = indoor;
        hazeIndoorBefore = hazeIndoor;
        inAirBefore = inAir;
        BlockPos at = BlockPos.containing(camera.getPosition());
        float indoorTarget = Indoors.byLight(mc.level, at), hazeIndoorTarget = Indoors.forHaze(mc.level, at);
        float inAirTarget = camera.getFluidInCamera() == FogType.NONE ? 1 : 0;
        indoor = jump ? indoorTarget : approach(indoor, indoorTarget, 1 / INDOOR_TICKS);
        hazeIndoor = jump ? hazeIndoorTarget : approach(hazeIndoor, hazeIndoorTarget, 1 / INDOOR_TICKS);
        inAir = jump ? inAirTarget : approach(inAir, inAirTarget, 1 / FLUID_TICKS);
        if (jump) {
            indoorBefore = indoor;
            hazeIndoorBefore = hazeIndoor;
            inAirBefore = inAir;
        }

        // The lens builds up out in the open, facing into the wind, and clears indoors or as the atmosphere goes.
        Vec3 look = Vec3.directionFromRotation(0, camera.getYRot());
        float windLength = Mth.sqrt(mixed.windX * mixed.windX + mixed.windZ * mixed.windZ);
        float into = windLength < 1e-3f ? 1 : (float) Math.max(0, -(look.x * mixed.windX + look.z * mixed.windZ) / windLength);
        for (AtmosphereProfile.LensKind kind : AtmosphereProfile.LensKind.values()) {
            AtmosphereMix.LensTarget t = mixed.lens.get(kind);
            if (t != null) LENS_LOOK.put(kind, t);
            AtmosphereMix.LensTarget look2 = LENS_LOOK.get(kind);
            if (look2 == null) continue;
            float target = t == null ? 0 : t.amount() * (1 - indoor) * inAir * (1 - t.facing() + t.facing() * into);
            float[] a = LENS.computeIfAbsent(kind, k -> new float[1]);
            if (jump) a[0] = target;
            else a[0] = target > a[0] ? Math.min(target, a[0] + 1f / look2.build()) : Math.max(target, a[0] - 1f / look2.clear());
            if (a[0] <= 0 && t == null) {
                LENS.remove(kind);
                LENS_LOOK.remove(kind);
            }
        }
    }

    @SubscribeEvent
    static void chunkCame(ChunkEvent.Load event) {
        if (event.getLevel() instanceof ClientLevel level) MistGround.arrived(level, event.getChunk().getPos().x, event.getChunk().getPos().z);
    }

    /**
     * The game's own fog, at the end of the view, and what is behind everything have the haze's colour: at sunrise and sunset the game
     * has them glow, before a sky that does not (which is ours, too, from half its strength on). Early, so that a mod that closes the view in (a surge) has the last word.
     * Not under a shader pack, which goes by the colour for its sky.
     */
    @SubscribeEvent(priority = EventPriority.HIGH)
    static void fogColor(ViewportEvent.ComputeFogColor event) {
        Minecraft mc = Minecraft.getInstance();
        if (!mixed.haze || event.getCamera().getFluidInCamera() != FogType.NONE || skyHidden(mc) || ShaderPacks.inUse()) return;
        float pt = (float) event.getPartialTick(), share = Math.min(1, 2 * mixed.hazeShown) * (1 - hazeIndoor(pt));
        float[] haze = AtmosphereRenderer.hazeColor(mc);
        event.setRed(Mth.lerp(share, event.getRed(), haze[0]));
        event.setGreen(Mth.lerp(share, event.getGreen(), haze[1]));
        event.setBlue(Mth.lerp(share, event.getBlue(), haze[2]));
    }

    /** The camera sways with the wind: a little, slowly, scaled by vanilla's distortion effects setting. */
    @SubscribeEvent
    static void sway(ViewportEvent.ComputeCameraAngles event) {
        Minecraft mc = Minecraft.getInstance();
        if (mixed.shake <= 0 || mc.level == null || CameraView.away()) return;
        float scale = mc.options.screenEffectScale().get().floatValue();
        if (scale <= 0) return;
        float a = mixed.shake * scale * (0.6f + 0.4f * Math.max(0, gust));
        double t = FxClock.now() / 20;
        event.setYaw(event.getYaw() + a * 0.3f * Gusts.at(t * 0.8));
        event.setPitch(event.getPitch() + a * 0.3f * Gusts.at(t * 0.9 + 17));
        event.setRoll(event.getRoll() + a * 0.5f * Gusts.at(t * 0.6 + 31));
    }

    /**
     * For development scenes only: the slow-following state (indoors or out, the lens building up) jumps to where it is
     * heading, so a picture shows it without waiting half a minute.
     */
    public static void settle() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        follow(mc, mc.gameRenderer.getMainCamera(), true);
        dawn = dawnNow(mc.level);
    }

    /** For development scenes only: a flash starts now if the rules allow one. */
    public static void flashNow() {
        FLASH.tick(FxClock.tick(), 1, !Minecraft.getInstance().options.hideLightningFlash().get(), () -> 0);
    }

    /** Everything gone: leaving the world. */
    public static void reset() {
        AtmosphereState.clearNow();
        mixed = new AtmosphereMix.Mixed();
        LENS.clear();
        LENS_LOOK.clear();
        DRIFT.clear();
        MOVED.clear();
        FLASH.reset();
        AtmosphereRenderer.forgetHeights();
        MistGround.forget();
        dawn = 0;
        indoor = indoorBefore = hazeIndoor = hazeIndoorBefore = 0;
        inAir = inAirBefore = 1;
        lastFrame = Double.NaN;
        eyeBefore = null;
    }

    private static float approach(float from, float to, float step) {
        return from < to ? Math.min(to, from + step) : Math.max(to, from - step);
    }
}

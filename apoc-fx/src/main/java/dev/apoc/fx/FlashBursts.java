package dev.apoc.fx;

import dev.apoc.fx.net.FxPayloads;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * Server-side broadcaster for transient world-space flash illumination bursts (e.g. flashbang detonations): lights up
 * and bleaches the surrounding area via post-processing without rebuilding chunks or leaking through sealed walls,
 * fading smoothly back to normal over {@code durationTicks} (typically 4–6 ticks / 0.2–0.3 s).
 */
public final class FlashBursts {
    public static final float MIN_RADIUS = 1f;
    public static final float MAX_RADIUS = 24f;
    public static final float MIN_INTENSITY = 0.05f;
    public static final float MAX_INTENSITY = 2.5f;
    public static final int MIN_DURATION_TICKS = 4;
    public static final int MAX_DURATION_TICKS = 20;
    private static final double BROADCAST_MARGIN = 96.0;

    private FlashBursts() {}

    /**
     * Broadcasts a brief whitish area illumination burst at {@code center} to nearby players whose clients have
     * {@code apoc_fx}. Returns the number of players notified, or {@code 0} if inputs are invalid or unloaded.
     */
    public static int emit(ServerLevel level, Vec3 center, float radius, float intensity, int durationTicks) {
        if (!valid(center, radius, intensity) || durationTicks < 1) return 0;
        if (!level.isLoaded(BlockPos.containing(center))) return 0;

        float r = Math.clamp(radius, MIN_RADIUS, MAX_RADIUS);
        float power = Math.clamp(intensity, MIN_INTENSITY, MAX_INTENSITY);
        int dur = Math.clamp(durationTicks, MIN_DURATION_TICKS, MAX_DURATION_TICKS);
        double reachSq = (BROADCAST_MARGIN + r) * (BROADCAST_MARGIN + r);

        List<ServerPlayer> targets = new ArrayList<>();
        for (ServerPlayer sp : level.players()) {
            if (sp.position().distanceToSqr(center) <= reachSq) {
                targets.add(sp);
            }
        }
        if (targets.isEmpty()) return 0;
        return FxPayloads.sendTo(targets, new FxPayloads.FlashBurst(center.x, center.y, center.z, r, power, dur));
    }

    private static boolean valid(Vec3 center, float radius, float intensity) {
        return center != null
                && Double.isFinite(center.x) && Double.isFinite(center.y) && Double.isFinite(center.z)
                && Float.isFinite(radius) && radius > 0f
                && Float.isFinite(intensity) && intensity > 0f;
    }
}

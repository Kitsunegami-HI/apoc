package dev.apoc.fx;

import com.mojang.logging.LogUtils;
import dev.apoc.fx.net.FxPayloads;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;

/**
 * Server side: the weather and disaster atmosphere a player sees (grade, haze, particles, wind, lens, flashes). The
 * server only says which profile each source puts on the player and how strongly; the profiles live in resource packs
 * ({@code assets/<namespace>/apoc_fx/atmosphere/<path>.json}, see {@link dev.apoc.fx.atmosphere.AtmosphereProfile}) and
 * the client draws them. Like {@link ScreenFx} this keeps no state: each call is one message, and returns false (sending
 * nothing) if the player's client does not have apoc-fx.
 *
 * <p>A <b>source</b> is whoever wants the atmosphere ({@code apoc_raid:disaster}, {@code apoc_raid:surge}); each has at
 * most one profile on a player at a time. Several sources show together: those of one priority blend, a higher priority
 * covers the lower ones by its strength (the rules: {@link dev.apoc.fx.atmosphere.AtmosphereMix}).
 *
 * <p>Every change runs over {@code ticks} (at least six), eased, from the strength drawn at that moment, and carries
 * its speed into the next, so calling {@link #strength} every few ticks with a moving target is cheap and smooth. New
 * {@link AtmosphereOptions} for the same profile (the wind turning, the storm's eye moving) ease in place over the same
 * ticks; only a different profile cross-fades. The client drops every atmosphere when the player leaves the world or
 * changes dimension (behind the loading screen) and keeps them through a respawn in the same dimension, so set them
 * again after a login or a change of dimension.
 *
 * <p>A strength or options that are not finite numbers are not sent: the call logs a warning (once) and returns false.
 */
public final class Atmosphere {
    private static final Logger LOG = LogUtils.getLogger();
    private static boolean warned;

    private Atmosphere() {}

    /** Puts {@code profile} on the player for {@code source} at priority 0. */
    public static boolean set(ServerPlayer player, ResourceLocation source, ResourceLocation profile, float strength, int ticks) {
        return set(player, source, profile, strength, ticks, 0, AtmosphereOptions.NONE);
    }

    /**
     * Puts {@code profile} on the player for {@code source}, or changes its strength, priority or options. A different
     * profile cross-fades: the old fades out over {@code ticks} as the new fades in. Different options for the same
     * profile ease in place over {@code ticks}.
     */
    public static boolean set(ServerPlayer player, ResourceLocation source, ResourceLocation profile, float strength, int ticks, int priority,
                              AtmosphereOptions options) {
        if (!finite(source, strength, options)) return false;
        return CameraShots.send(player, new FxPayloads.SetAtmosphere(source, profile, strength, ticks, priority, options));
    }

    /** Moves the strength of {@code source}'s atmosphere towards {@code strength} over {@code ticks}; the rest stays. */
    public static boolean strength(ServerPlayer player, ResourceLocation source, float strength, int ticks) {
        if (!finite(source, strength, AtmosphereOptions.NONE)) return false;
        return CameraShots.send(player, new FxPayloads.AtmosphereStrength(source, strength, ticks, Optional.empty()));
    }

    /** As {@link #strength}, with new options (a new wind, say), which ease in over the same ticks. */
    public static boolean strength(ServerPlayer player, ResourceLocation source, float strength, int ticks, AtmosphereOptions options) {
        if (!finite(source, strength, options)) return false;
        return CameraShots.send(player, new FxPayloads.AtmosphereStrength(source, strength, ticks, Optional.of(options)));
    }

    /** Fades {@code source}'s atmosphere out over {@code ticks}, then drops it. */
    public static boolean clear(ServerPlayer player, ResourceLocation source, int ticks) {
        return CameraShots.send(player, new FxPayloads.ClearAtmosphere(Optional.of(source), ticks));
    }

    /** Fades every source's atmosphere out over {@code ticks}. */
    public static boolean clearAll(ServerPlayer player, int ticks) {
        return CameraShots.send(player, new FxPayloads.ClearAtmosphere(Optional.empty(), ticks));
    }

    /** Whether {@code strength} and {@code options} are finite numbers; warns once if not. */
    static boolean finite(ResourceLocation source, float strength, AtmosphereOptions options) {
        if (Float.isFinite(strength) && options.finite()) return true;
        if (!warned) {
            warned = true;
            LOG.warn("atmosphere: not sending a change from {} that is not a finite number (strength {}, options {}); further ones are dropped quietly",
                    source, strength, options);
        }
        return false;
    }
}

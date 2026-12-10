package dev.apoc.fx.client.atmosphere;

import com.mojang.logging.LogUtils;
import dev.apoc.fx.AtmosphereOptions;
import dev.apoc.fx.atmosphere.AtmosphereMix;
import dev.apoc.fx.atmosphere.AtmosphereSources;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;

/**
 * The atmospheres on this client ({@link AtmosphereSources}). All of them end with the level: on leaving the world and
 * on a change of dimension (a respawn in the same dimension keeps them).
 */
public final class AtmosphereState {
    private static final Logger LOG = LogUtils.getLogger();
    private static final AtmosphereSources SOURCES = new AtmosphereSources();
    /** The dimension the atmospheres were set in. */
    private static @Nullable ResourceKey<Level> dimension;
    private static boolean warned;

    private AtmosphereState() {}

    /** {@code source} puts {@code profile} on, or changes it; a different profile cross-fades, different options ease in place. */
    public static void set(ResourceLocation source, ResourceLocation profile, float strength, int ticks, int priority, AtmosphereOptions options,
                           double now, @Nullable ResourceKey<Level> in) {
        if (dimension != null && in != null && !dimension.equals(in)) {
            // Set again in a new dimension before a tick saw the change: the old dimension's height map goes too.
            SOURCES.clearAll();
            AtmosphereRenderer.forgetHeights();
        }
        dimension = in;
        if (!SOURCES.set(source, profile, strength, ticks, priority, options, now)) refused(source, strength, options);
    }

    /** Moves {@code source}'s strength, and with {@code options} eases to them. */
    public static void strength(ResourceLocation source, float strength, int ticks, @Nullable AtmosphereOptions options, double now) {
        if (!SOURCES.strength(source, strength, ticks, options, now)) refused(source, strength, options);
    }

    /** Fades out {@code source}'s atmosphere, or every source's (null). */
    public static void clear(@Nullable ResourceLocation source, int ticks, double now) {
        SOURCES.clear(source, ticks, now);
    }

    /** Everything gone at once: a new world, a change of dimension. */
    public static void clearNow() {
        SOURCES.clearAll();
        AtmosphereRenderer.forgetHeights();
        dimension = null;
    }

    /** Drops what has faded out, and everything if the level is no longer the one the atmospheres were set in. */
    public static void tick(double now, @Nullable ResourceKey<Level> in) {
        if (dimension != null && (in == null || !dimension.equals(in))) {
            clearNow();
            return;
        }
        SOURCES.tick(now);
    }

    public static boolean any() {
        return SOURCES.any();
    }

    /** Every profile showing at {@code now}, for {@link AtmosphereMix}. Missing profiles are left out. */
    public static List<AtmosphereMix.Layer> layers(double now) {
        return SOURCES.layers(now, AtmosphereProfiles::get);
    }

    private static void refused(ResourceLocation source, float strength, @Nullable AtmosphereOptions options) {
        if (warned) return;
        warned = true;
        LOG.warn("atmosphere: ignored a change from {} that is not a finite number (strength {}, options {}); further ones are ignored quietly",
                source, strength, options);
    }
}

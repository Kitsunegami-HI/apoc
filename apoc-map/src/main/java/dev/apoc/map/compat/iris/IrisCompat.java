package dev.apoc.map.compat.iris;

import com.mojang.logging.LogUtils;
import net.irisshaders.iris.api.v0.IrisApi;
import org.slf4j.Logger;

/**
 * Iris, through its public API only (no internal class, no mixin). Loaded only when Iris is there: callers check
 * {@code ModList} first. If the API turns out missing or changed (a {@link LinkageError}), it is logged once and the far
 * view takes it that no shader pack is on.
 */
public final class IrisCompat {
    private static final Logger LOG = LogUtils.getLogger();
    private static volatile boolean disabled;

    private IrisCompat() {}

    /** Whether a shader pack draws the world: then the far view is composited after the pack's final image. */
    public static boolean shaderPackInUse() {
        if (disabled) return false;
        try {
            return IrisApi.getInstance().isShaderPackInUse();
        } catch (LinkageError e) {
            disabled = true;
            LOG.warn("apoc-map: Iris' public API failed; the far view takes it that no shader pack is on", e);
            return false;
        }
    }
}

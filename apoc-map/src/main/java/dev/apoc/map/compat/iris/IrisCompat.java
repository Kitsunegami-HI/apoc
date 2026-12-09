package dev.apoc.map.compat.iris;

import net.irisshaders.iris.api.v0.IrisApi;

/**
 * Iris, through its public API only (no internal class, no mixin). Loaded only when Iris is there: callers check
 * {@code ModList} first.
 */
public final class IrisCompat {
    private IrisCompat() {}

    /** Whether a shader pack draws the world: then the far view is composited after the pack's final image. */
    public static boolean shaderPackInUse() {
        return IrisApi.getInstance().isShaderPackInUse();
    }
}

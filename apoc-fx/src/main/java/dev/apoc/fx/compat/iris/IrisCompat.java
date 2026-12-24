package dev.apoc.fx.compat.iris;

import com.mojang.logging.LogUtils;
import net.irisshaders.iris.api.v0.IrisApi;
import org.slf4j.Logger;

/**
 * Iris, through its public API only. Loaded only when Iris is there ({@link dev.apoc.fx.client.ShaderPacks}). If the API
 * turns out missing or changed, it is logged once and no shader pack is taken to be on.
 */
public final class IrisCompat {
    private static final Logger LOG = LogUtils.getLogger();
    private static boolean disabled;

    private IrisCompat() {}

    public static boolean shaderPackInUse() {
        if (disabled) return false;
        try {
            return IrisApi.getInstance().isShaderPackInUse();
        } catch (LinkageError e) {
            disabled = true;
            LOG.warn("apoc-fx: Iris' public API failed; it is taken that no shader pack is on", e);
            return false;
        }
    }
}

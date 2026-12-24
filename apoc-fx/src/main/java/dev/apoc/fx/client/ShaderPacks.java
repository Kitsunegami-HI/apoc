package dev.apoc.fx.client;

import dev.apoc.fx.compat.iris.IrisCompat;
import net.neoforged.fml.ModList;

/** Whether a shader pack draws the world. On NeoForge 1.21.1 only Iris runs them: without it, none is on. */
public final class ShaderPacks {
    private static final boolean IRIS = ModList.get().isLoaded("iris");

    private ShaderPacks() {}

    public static boolean inUse() {
        return IRIS && IrisCompat.shaderPackInUse();
    }
}

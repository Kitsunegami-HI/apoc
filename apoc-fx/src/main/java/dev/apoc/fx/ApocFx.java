package dev.apoc.fx;

import dev.apoc.fx.net.FxPayloads;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;

/**
 * apoc-fx: camera shots, full-screen effects and dissolving, for cutscenes and moments of play. The server decides who
 * sees what ({@link CameraShots}, {@link ScreenFx}, {@link Dissolving}); each client draws it after the world (and any
 * shader pack) and before the HUD, reading only the finished picture and its own copy of the depth. Embedded
 * (Jar-in-Jar) in the mods that use it.
 * Rules and the order of the passes: docs/design, the cinematics section.
 */
@Mod(ApocFx.MODID)
public final class ApocFx {
    public static final String MODID = "apoc_fx";

    public ApocFx(IEventBus modBus) {
        modBus.addListener(FxPayloads::register);
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }
}

package dev.apoc.ui;

import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.common.Mod;

/**
 * apoc-ui: the widgets and the look every apoc screen shares (panels, buttons, tabs, lists, item slots with drag and
 * drop, progress bars, number inputs, counters), drawn from one skin that a resource pack can replace. Embedded
 * (Jar-in-Jar) in the mods that use it. Design: docs/design, the apoc-ui part of the architecture, and issue #133.
 *
 * <p>Everything that draws is client-only and lives in {@code dev.apoc.ui.client}; the library has no gameplay and no
 * network payloads. A mod opens its screen however it likes (a menu, its own payload) and builds it from these
 * widgets. The skin's format ({@link SkinSpec}) is common code, so a server-side test can read it too.
 */
@Mod(ApocUi.MODID)
public final class ApocUi {
    public static final String MODID = "apoc_ui";

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }
}

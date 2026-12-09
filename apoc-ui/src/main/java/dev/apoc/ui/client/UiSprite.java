package dev.apoc.ui.client;

import net.minecraft.resources.ResourceLocation;

/**
 * A sprite every skin has its own of, by name: {@code skin/<skin>/<name>} in the GUI atlas
 * ({@link dev.apoc.ui.Skins#sprite}), the default skin's where a skin has none. {@link UiSprites} lists the library's;
 * a mod may name its own and draw them with {@link UiDraw#sprite(net.minecraft.client.gui.GuiGraphics, UiSprite, Rect)}.
 */
public record UiSprite(String name) {
    /** This sprite of the skin in effect. */
    public ResourceLocation id() {
        return UiSkin.get().sprite(name);
    }

    public ResourceLocation id(UiSkin skin) {
        return skin.sprite(name);
    }
}

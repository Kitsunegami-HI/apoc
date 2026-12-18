package dev.apoc.lib.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * One part of the player's status on a screen that gathers them (apoc-companion's integrated screen, its status tab):
 * each mod adds its own as the screen opens ({@link dev.apoc.lib.event.StatusPanelsEvent}) and draws what its client
 * already knows, as its HUD does. The screen draws the heading and the box; the panel draws inside it, in the screen's
 * look (an apoc-ui screen's skin is the one apoc-ui's widgets draw in while it is open). A panel is made each time such
 * a screen opens and closed when it shuts, so one whose data is not on the client asks its server for it meanwhile
 * ({@link #tick}). Client only. Lib 1.25.0.
 */
public interface StatusPanel {
    /** Where it goes among the others: lower first; panels of one order in the order they were added. */
    int order();

    /** Its heading. */
    Component title();

    /** How tall its inside is when it is {@code width} GUI pixels wide; 0 or less leaves it out for now (nothing to show yet). */
    int height(int width);

    /** Draws its inside in the box at x, y, {@code width} by {@code height} GUI pixels; the mouse at {@code mouseX, mouseY}. */
    void render(GuiGraphics g, int x, int y, int width, int height, int mouseX, int mouseY, float partialTick);

    /** A click on the screen, where its box was last drawn; whether it took it. */
    default boolean mouseClicked(double mouseX, double mouseY, int button) {
        return false;
    }

    /** Each client tick while it is shown. */
    default void tick() {}

    /** The screen has shut: it will not be shown again. */
    default void close() {}
}

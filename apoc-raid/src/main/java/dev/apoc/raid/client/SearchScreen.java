package dev.apoc.raid.client;

import dev.apoc.raid.search.Quality;
import dev.apoc.raid.search.SearchMenu;
import dev.apoc.raid.search.SearchState;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * The search screen: vanilla's chest background; unsearched slots dark with a question mark, the one being searched
 * filling up from the bottom; found items on their quality's colour, with a short beam of it as they turn up.
 */
public class SearchScreen extends AbstractContainerScreen<SearchMenu> {
    private static final ResourceLocation BACKGROUND = ResourceLocation.withDefaultNamespace("textures/gui/container/generic_54.png");
    private static final long BEAM_MILLIS = 700;
    private static final int HIDDEN = 0xFF2A2A2E;
    private static final int SEARCHING = 0xFF8A8A92;

    private final boolean[] wasHidden = new boolean[SearchState.MAX_SLOTS];
    private final long[] revealedAt = new long[SearchState.MAX_SLOTS];

    public SearchScreen(SearchMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageHeight = 114 + menu.rows() * 18;
        inventoryLabelY = imageHeight - 94;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int x = (width - imageWidth) / 2;
        int y = (height - imageHeight) / 2;
        int rows = menu.rows();
        g.blit(BACKGROUND, x, y, 0, 0, imageWidth, rows * 18 + 17);
        g.blit(BACKGROUND, x, y + rows * 18 + 17, 0, 126, imageWidth, 96);
    }

    private boolean isContainerSlot(Slot slot) {
        return slot.index < menu.rows() * 9;
    }

    @Override
    protected void renderSlot(GuiGraphics g, Slot slot) {
        if (!isContainerSlot(slot)) {
            super.renderSlot(g, slot);
            return;
        }
        int i = slot.getContainerSlot();
        boolean hidden = menu.isHidden(i);
        if (wasHidden[i] && !hidden) revealedAt[i] = Util.getMillis();
        wasHidden[i] = hidden;
        int x = slot.x;
        int y = slot.y;
        if (hidden) {
            g.fill(x, y, x + 16, y + 16, HIDDEN);
            if (menu.searchCursor() == i) {
                int h = Math.round(16 * menu.searchProgress());
                g.fill(x, y + 16 - h, x + 16, y + 16, SEARCHING);
            } else {
                g.drawString(font, "?", x + 5, y + 4, 0xFF77777F, false);
            }
            return;
        }
        ItemStack stack = slot.getItem();
        if (!stack.isEmpty()) {
            int rgb = Quality.of(stack).color();
            g.fill(x, y, x + 16, y + 16, 0x50000000 | rgb);
            g.renderOutline(x, y, 16, 16, 0xA0000000 | rgb);
        }
        super.renderSlot(g, slot);
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        // The beams go over the slots, so after all of them.
        long now = Util.getMillis();
        for (Slot slot : menu.slots) {
            if (!isContainerSlot(slot) || slot.getItem().isEmpty()) continue;
            long age = now - revealedAt[slot.getContainerSlot()];
            if (revealedAt[slot.getContainerSlot()] == 0 || age > BEAM_MILLIS) continue;
            int alpha = Math.round(0xC0 * (1 - age / (float) BEAM_MILLIS));
            int rgb = Quality.of(slot.getItem()).color();
            g.fillGradient(slot.x + 3, slot.y - 14, slot.x + 13, slot.y + 16, rgb, alpha << 24 | rgb);
        }
        super.renderLabels(g, mouseX, mouseY);
    }
}

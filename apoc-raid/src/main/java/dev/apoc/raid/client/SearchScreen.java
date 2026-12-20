package dev.apoc.raid.client;

import dev.apoc.raid.search.Quality;
import dev.apoc.raid.search.SearchMenu;
import dev.apoc.raid.search.SearchState;
import dev.apoc.ui.client.UiDraw;
import dev.apoc.ui.client.UiSkin;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * The search screen, for loot containers and corpses: unsearched slots dark with a question mark, the one being searched
 * filling up from the bottom; found items on their quality's colour, with a short beam of it as they turn up.
 */
public final class SearchScreen extends SlotScreen<SearchMenu> {
    private static final long BEAM_MILLIS = 700;
    private static final long MYTHIC_BEAM_MILLIS = 1200;
    private static final FormattedCharSequence QUESTION = Component.literal("?").getVisualOrderText();

    private final boolean[] wasHidden = new boolean[SearchState.MAX_SLOTS];
    private final long[] revealedAt = new long[SearchState.MAX_SLOTS];

    public SearchScreen(SearchMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, SearchMenu.WIDTH, SearchMenu.height(menu.rows()), SearchMenu.labelY(menu.rows()), menu.carried());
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
        if (wasHidden[i] && !hidden) {
            revealedAt[i] = Util.getMillis();
            playRevealSound(slot.getItem());
        }
        wasHidden[i] = hidden;
        int x = slot.x;
        int y = slot.y;
        if (hidden) {
            UiSkin skin = UiSkin.get();
            g.fill(x, y, x + 16, y + 16, skin.colour(UiSkin.SLOT_DIM));
            if (menu.searchCursor() == i) {
                int h = Math.round(16 * menu.searchProgress());
                g.fill(x, y + 16 - h, x + 16, y + 16, 0xB0000000 | skin.colour(UiSkin.FOCUS) & 0xFFFFFF);
            } else {
                UiDraw.text(g, QUESTION, x + 6, y + 4, skin.colour(UiSkin.MUTED));
            }
            return;
        }
        ItemStack stack = slot.getItem();
        if (!stack.isEmpty()) {
            Quality quality = Quality.of(stack);
            int rgb = quality.color();
            int fillAlpha = quality == Quality.MYTHIC ? 0x50000000 : 0x38000000;
            int borderAlpha = quality == Quality.MYTHIC ? 0xE0000000 : 0x90000000;
            g.fill(x, y, x + 16, y + 16, fillAlpha | rgb);
            g.renderOutline(x, y, 16, 16, borderAlpha | rgb);
        }
        super.renderSlot(g, slot);
    }

    private static void playRevealSound(ItemStack stack) {
        if (stack.isEmpty()) return;
        Quality quality = Quality.of(stack);
        Minecraft mc = Minecraft.getInstance();
        if (quality == Quality.LEGENDARY) {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.AMETHYST_BLOCK_CHIME, 1.25f, 0.9f));
        } else if (quality == Quality.MYTHIC) {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.RESPAWN_ANCHOR_CHARGE, 1.15f, 0.85f));
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.AMETHYST_CLUSTER_BREAK, 1.3f, 0.8f));
        }
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        // The beams go over the slots, so after all of them.
        long now = Util.getMillis();
        for (Slot slot : menu.slots) {
            if (!isContainerSlot(slot) || slot.getItem().isEmpty()) continue;
            Quality quality = Quality.of(slot.getItem());
            long duration = quality == Quality.MYTHIC ? MYTHIC_BEAM_MILLIS : BEAM_MILLIS;
            long age = now - revealedAt[slot.getContainerSlot()];
            if (revealedAt[slot.getContainerSlot()] == 0 || age > duration) continue;
            int peak = quality == Quality.MYTHIC ? 0xE8 : 0xC0;
            int alpha = Math.round(peak * (1 - age / (float) duration));
            int rgb = quality.color();
            // Not up over the title bar.
            g.fillGradient(slot.x + 3, Math.max(-4, slot.y - 14), slot.x + 13, slot.y + 16, rgb, alpha << 24 | rgb);
        }
        super.renderLabels(g, mouseX, mouseY);
    }
}

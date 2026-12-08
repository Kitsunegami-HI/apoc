package dev.apoc.raid.client;

import dev.apoc.raid.sortie.SortieSummary;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** The sortie summary: how the player got out, how long it took, kills, the intel settled and what they carried home. */
public class SummaryScreen extends Screen {
    private static final int COLUMNS = 9;
    private final SortieSummary summary;
    private int left;
    private int top;

    public SummaryScreen(SortieSummary summary) {
        super(Component.translatable("apoc_raid.summary.title"));
        this.summary = summary;
    }

    @Override
    protected void init() {
        left = width / 2 - COLUMNS * 9;
        top = Math.max(10, height / 2 - 100);
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose())
                .bounds(width / 2 - 50, Math.min(height - 28, top + 190), 100, 20).build());
    }

    /** {@code apoc_raid.extraction.<namespace>.<path>}; an unknown method shows its id. */
    private static Component method(ResourceLocation id) {
        return Component.translatableWithFallback("apoc_raid.extraction." + id.getNamespace() + "." + id.getPath().replace('/', '.'), id.toString());
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        int y = top;
        g.drawCenteredString(font, title, width / 2, y, 0xFFFFFF);
        y += 14;
        g.drawCenteredString(font, method(summary.method()), width / 2, y, 0xAAAAAA);
        y += 16;
        long seconds = summary.durationTicks() / 20;
        g.drawString(font, Component.translatable("apoc_raid.summary.duration", String.format("%d:%02d", seconds / 60, seconds % 60)), left, y, 0xFFFFFF);
        y += 11;
        g.drawString(font, Component.translatable("apoc_raid.summary.kills", summary.kills()), left, y, 0xFFFFFF);
        y += 15;
        g.drawString(font, Component.translatable("apoc_raid.summary.intel", summary.intel().stream().mapToInt(ItemStack::getCount).sum()), left, y, 0xFFD966);
        y += 11;
        y = items(g, summary.intel(), y, mouseX, mouseY) + 4;
        g.drawString(font, Component.translatable("apoc_raid.summary.carried"), left, y, 0xFFFFFF);
        y += 11;
        items(g, summary.carried(), y, mouseX, mouseY);
    }

    /** Draws a grid of stacks from {@code y}; returns the y below it. */
    private int items(GuiGraphics g, List<ItemStack> stacks, int y, int mouseX, int mouseY) {
        if (stacks.isEmpty()) {
            g.drawString(font, Component.translatable("apoc_raid.summary.none"), left, y, 0x808080);
            return y + 11;
        }
        ItemStack hovered = ItemStack.EMPTY;
        for (int i = 0; i < stacks.size(); i++) {
            int x = left + (i % COLUMNS) * 18;
            int sy = y + (i / COLUMNS) * 18;
            ItemStack stack = stacks.get(i);
            g.renderItem(stack, x, sy);
            g.renderItemDecorations(font, stack, x, sy);
            if (mouseX >= x && mouseX < x + 16 && mouseY >= sy && mouseY < sy + 16) hovered = stack;
        }
        if (!hovered.isEmpty()) g.renderTooltip(font, hovered, mouseX, mouseY);
        return y + ((stacks.size() + COLUMNS - 1) / COLUMNS) * 18;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}

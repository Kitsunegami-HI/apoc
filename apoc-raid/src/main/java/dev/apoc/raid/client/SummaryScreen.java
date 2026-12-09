package dev.apoc.raid.client;

import dev.apoc.raid.sortie.SortieSummary;
import dev.apoc.raid.sortie.SortieSummary.Bearing;
import dev.apoc.raid.sortie.SortieSummary.CorpseReport;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * The sortie summary. Extracted: how the player got out, how long it took, kills, the intel settled and what they carried
 * home. Died: the time and kills, where the corpse lies and how long it has, this sortie's intel left on it, and what it
 * holds. Abandoned: the time and kills, and the intel voided. The two failures have their own title and colour and say
 * that nothing was granted (#129).
 */
public class SummaryScreen extends Screen {
    private static final int COLUMNS = 9;
    /** The widest the text runs before it wraps. */
    private static final int TEXT_WIDTH = 260;
    private static final int WHITE = 0xFFFFFF;
    private static final int GREY = 0xAAAAAA;
    private static final int DARK_GREY = 0x808080;
    private static final int GOLD = 0xFFD966;
    private final SortieSummary summary;
    private int left;
    private int top;
    private int textWidth;

    public SummaryScreen(SortieSummary summary) {
        super(Component.translatable(switch (summary.outcome()) {
            case EXTRACTED -> "apoc_raid.summary.title";
            case DIED -> "apoc_raid.summary.died.title";
            case ABANDONED -> "apoc_raid.summary.abandoned.title";
        }));
        this.summary = summary;
    }

    public SortieSummary summary() {
        return summary;
    }

    /** The title's colour, and the tint over the background (none for an extraction). */
    private int accent() {
        return switch (summary.outcome()) {
            case EXTRACTED -> WHITE;
            case DIED -> 0xFF5555;
            case ABANDONED -> 0xFFAA33;
        };
    }

    @Override
    protected void init() {
        textWidth = Math.min(TEXT_WIDTH, width - 20);
        left = width / 2 - textWidth / 2;
        top = 0;
        int content = layout(null, 0, 0);
        top = Math.max(10, (height - content - 26) / 2);
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose())
                .bounds(width / 2 - 50, Math.min(height - 24, top + content + 6), 100, 20).build());
    }

    /** {@code apoc_raid.extraction.<namespace>.<path>}; an unknown method shows its id. */
    private static Component method(ResourceLocation id) {
        return Component.translatableWithFallback("apoc_raid.extraction." + id.getNamespace() + "." + id.getPath().replace('/', '.'), id.toString());
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(g, mouseX, mouseY, partialTick);
        if (summary.outcome().failed()) {
            int tint = accent() & 0xFFFFFF;
            g.fillGradient(0, 0, width, height, 0x50000000 | tint, 0x18000000 | tint);
        }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        layout(g, mouseX, mouseY);
    }

    /** Lays the summary out from {@link #top}, drawing it if {@code g} is given; returns its height. */
    private int layout(@Nullable GuiGraphics g, int mouseX, int mouseY) {
        int y = top;
        if (g != null) g.drawCenteredString(font, title, width / 2, y, accent());
        y += 14;
        Component subtitle = summary.outcome().failed() ? Component.translatable("apoc_raid.summary.failed") : method(summary.method());
        if (g != null) g.drawCenteredString(font, subtitle, width / 2, y, GREY);
        y += 16;
        long seconds = summary.durationTicks() / 20;
        y = text(g, Component.translatable("apoc_raid.summary.duration", String.format("%d:%02d", seconds / 60, seconds % 60)), y, WHITE);
        y = text(g, Component.translatable("apoc_raid.summary.kills", summary.kills()), y, WHITE) + 4;
        switch (summary.outcome()) {
            case EXTRACTED -> {
                y = text(g, Component.translatable("apoc_raid.summary.intel", summary.intelCount()), y, GOLD);
                y = items(g, summary.intel(), y, mouseX, mouseY) + 4;
                y = text(g, Component.translatable("apoc_raid.summary.carried"), y, WHITE);
                y = items(g, summary.carried(), y, mouseX, mouseY);
            }
            case DIED -> {
                if (summary.corpse().isEmpty()) {
                    y = text(g, Component.translatable("apoc_raid.summary.corpse.none"), y, GREY);
                } else {
                    y = corpse(g, summary.corpse().get(), y) + 4;
                    y = text(g, summary.intelCount() > 0 ? Component.translatable("apoc_raid.summary.corpse.intel", summary.intelCount())
                            : Component.translatable("apoc_raid.summary.corpse.no_intel"), y, GOLD) + 4;
                    y = text(g, Component.translatable("apoc_raid.summary.corpse.items"), y, WHITE);
                    y = items(g, summary.carried(), y, mouseX, mouseY);
                }
            }
            case ABANDONED -> {
                y = text(g, Component.translatable("apoc_raid.summary.voided", summary.intelCount()), y, accent());
                if (!summary.intel().isEmpty()) y = items(g, summary.intel(), y, mouseX, mouseY);
            }
        }
        if (g != null) tooltip(g, mouseX, mouseY);
        return y - top;
    }

    /** Where the corpse lies, the way there and how long it has; returns the y below it. */
    private int corpse(@Nullable GuiGraphics g, CorpseReport corpse, int y) {
        BlockPos pos = corpse.pos().pos();
        Component at = corpse.pos().dimension() == Level.OVERWORLD
                ? Component.translatable("apoc_raid.summary.corpse.pos", pos.getX(), pos.getY(), pos.getZ())
                : Component.translatable("apoc_raid.summary.corpse.pos_in", pos.getX(), pos.getY(), pos.getZ(), corpse.pos().dimension().location().toString());
        y = text(g, at, y, WHITE);
        if (corpse.region().isPresent()) {
            int rx = corpse.region().get().x();
            int rz = corpse.region().get().z();
            Component region = corpse.regionType()
                    .map(t -> Component.translatable("apoc_raid.summary.corpse.region", rx, rz,
                            Component.translatableWithFallback("region_type." + t.getNamespace() + "." + t.getPath().replace('/', '.'), t.toString())))
                    .orElse(Component.translatable("apoc_raid.summary.corpse.region_untyped", rx, rz));
            y = text(g, region, y, GREY);
        }
        if (corpse.bearing().isPresent()) {
            Bearing b = corpse.bearing().get();
            Component compass = Component.translatable("apoc_raid.compass." + b.compass());
            y = text(g, Component.translatable(b.fromArk() ? "apoc_raid.summary.corpse.from_ark" : "apoc_raid.summary.corpse.from_spawn",
                    compass, b.distance()), y, GREY);
        }
        long privateMinutes = minutes(corpse.privateTicks());
        long lifeMinutes = minutes(corpse.lifeTicks());
        Component time = privateMinutes > 0
                ? Component.translatable("apoc_raid.summary.corpse.private", privateMinutes, lifeMinutes)
                : Component.translatable("apoc_raid.summary.corpse.open", lifeMinutes);
        return text(g, time, y, GREY);
    }

    /** Active ticks as whole minutes, rounded up. */
    private static long minutes(long ticks) {
        return (ticks + 1199) / 1200;
    }

    /** Draws {@code text} from {@code y}, wrapped to the panel; returns the y below it. */
    private int text(@Nullable GuiGraphics g, Component text, int y, int colour) {
        for (FormattedCharSequence line : font.split(text, textWidth)) {
            if (g != null) g.drawString(font, line, left, y, colour);
            y += 11;
        }
        return y;
    }

    private ItemStack hovered = ItemStack.EMPTY;

    /** Lays out a grid of stacks from {@code y}, drawing it if {@code g} is given; returns the y below it. */
    private int items(@Nullable GuiGraphics g, List<ItemStack> stacks, int y, int mouseX, int mouseY) {
        if (stacks.isEmpty()) {
            if (g != null) g.drawString(font, Component.translatable("apoc_raid.summary.none"), left, y, DARK_GREY);
            return y + 11;
        }
        if (g != null) {
            for (int i = 0; i < stacks.size(); i++) {
                int x = left + (i % COLUMNS) * 18;
                int sy = y + (i / COLUMNS) * 18;
                ItemStack stack = stacks.get(i);
                g.renderItem(stack, x, sy);
                g.renderItemDecorations(font, stack, x, sy);
                if (mouseX >= x && mouseX < x + 16 && mouseY >= sy && mouseY < sy + 16) hovered = stack;
            }
        }
        return y + ((stacks.size() + COLUMNS - 1) / COLUMNS) * 18;
    }

    /** The tooltip of the stack under the mouse, drawn last so that nothing covers it. */
    private void tooltip(GuiGraphics g, int mouseX, int mouseY) {
        if (!hovered.isEmpty()) g.renderTooltip(font, hovered, mouseX, mouseY);
        hovered = ItemStack.EMPTY;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}

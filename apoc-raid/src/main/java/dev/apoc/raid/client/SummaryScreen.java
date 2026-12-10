package dev.apoc.raid.client;

import dev.apoc.raid.sortie.SortieSummary;
import dev.apoc.raid.sortie.SortieSummary.Bearing;
import dev.apoc.raid.sortie.SortieSummary.CorpseReport;
import dev.apoc.raid.sortie.SortieSummary.Listing;
import dev.apoc.ui.client.UiButton;
import dev.apoc.ui.client.UiScreen;
import dev.apoc.ui.client.UiSkin;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.level.Level;

/**
 * The sortie summary. Extracted: how the player got out, how long it took, kills, the intel settled and what they carried
 * home. Died: the time and kills, where the corpse lies and how long it has (or that it is gone), this sortie's intel left
 * on it, and what it holds. Abandoned: the time and kills, and the intel voided. The two failures have their own title
 * and colour and say that nothing was granted (#129).
 *
 * <p>The item lists are apoc-ui slots that scroll a row at a time ({@link ItemScroller}); the rows they show are what the
 * window has room for once the text and the button are placed, so the screen fits the smallest window Minecraft allows
 * (320 × 240 GUI pixels). The text keeps the summary's own look until the screen moves to apoc-ui (#133).
 */
public class SummaryScreen extends UiScreen {
    private static final int COLUMNS = 9;
    /** The widest the text runs before it wraps. */
    private static final int TEXT_WIDTH = 260;
    /** Space above and below everything. */
    private static final int MARGIN = 8;
    private static final int LINE = 11;
    private static final int WHITE = 0xFFFFFF;
    private static final int GREY = 0xAAAAAA;
    private static final int DARK_GREY = 0x808080;
    private static final int GOLD = 0xFFD966;
    private final SortieSummary summary;
    /** The rows each list was scrolled to, kept when the window changes size. */
    private final List<Integer> scrolledTo = new ArrayList<>();
    private final List<ItemScroller> lists = new ArrayList<>();
    private final List<Text> texts = new ArrayList<>();
    private int left;
    private int textWidth;

    /** A line of text to draw, centred on the screen or from the text's left edge. */
    private record Text(FormattedCharSequence line, int y, int colour, boolean centred) {}

    /** Text lines, a gap, or a list of items, laid out top to bottom. */
    private sealed interface Block permits Lines, Gap, Items {}

    private record Lines(List<FormattedCharSequence> lines, int colour, boolean centred, int after) implements Block {}

    private record Gap(int height) implements Block {}

    private static final class Items implements Block {
        final Listing listing;
        final int need;
        int rows;

        Items(Listing listing) {
            this.listing = listing;
            need = ItemScroller.rows(listing.stacks().size(), COLUMNS);
            rows = Math.min(need, 1);
        }
    }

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

    /** {@code apoc_raid.extraction.<namespace>.<path>}; an unknown method shows its id. */
    private static Component method(ResourceLocation id) {
        return Component.translatableWithFallback("apoc_raid.extraction." + id.getNamespace() + "." + id.getPath().replace('/', '.'), id.toString());
    }

    @Override
    protected void init() {
        for (int i = 0; i < lists.size(); i++) {
            if (i < scrolledTo.size()) scrolledTo.set(i, lists.get(i).firstRow());
            else scrolledTo.add(lists.get(i).firstRow());
        }
        lists.clear();
        texts.clear();
        textWidth = Math.min(TEXT_WIDTH, width - 20);
        left = width / 2 - textWidth / 2;
        List<Block> blocks = blocks();

        // The lists get the rows the window has left, a row at a time to whichever hides the most, each at least one.
        int slot = UiSkin.get().slotSize();
        int button = UiSkin.get().buttonHeight();
        int fixed = 0;
        for (Block b : blocks) {
            fixed += switch (b) {
                case Lines l -> l.lines().size() * LINE + l.after();
                case Gap gap -> gap.height();
                case Items items -> items.rows * slot;
            };
        }
        int spare = height - 2 * MARGIN - fixed - 6 - button;
        while (spare >= slot) {
            Items most = null;
            for (Block b : blocks) {
                if (b instanceof Items items && items.rows < items.need && (most == null || items.need - items.rows > most.need - most.rows)) most = items;
            }
            if (most == null) break;
            most.rows++;
            spare -= slot;
        }
        int content = fixed;
        for (Block b : blocks) if (b instanceof Items items) content += (items.rows - Math.min(items.need, 1)) * slot;

        int y = Math.max(MARGIN, (height - content - 6 - button) / 2);
        addDrawn((g, mouseX, mouseY, partialTick) -> drawTexts(g));
        for (Block b : blocks) {
            switch (b) {
                case Lines l -> {
                    for (FormattedCharSequence line : l.lines()) {
                        texts.add(new Text(line, y, l.colour(), l.centred()));
                        y += LINE;
                    }
                    y += l.after();
                }
                case Gap gap -> y += gap.height();
                case Items items -> {
                    ItemScroller list = addRenderableWidget(new ItemScroller(left, y, COLUMNS, items.rows, items.listing.stacks()));
                    int index = lists.size();
                    if (index < scrolledTo.size()) list.scrollToRow(scrolledTo.get(index));
                    lists.add(list);
                    y += items.rows * slot;
                }
            }
        }
        int buttonY = Math.min(height - button - 4, y + 6);
        addRenderableWidget(new UiButton(width / 2 - 50, buttonY, 100, button, Component.translatable("gui.done"), b -> onClose()));
    }

    /** What the summary says, in order. */
    private List<Block> blocks() {
        List<Block> blocks = new ArrayList<>();
        blocks.add(new Lines(List.of(title.getVisualOrderText()), accent(), true, 3));
        Component subtitle = summary.outcome().failed() ? Component.translatable("apoc_raid.summary.failed") : method(summary.method());
        blocks.add(new Lines(List.of(subtitle.getVisualOrderText()), GREY, true, 5));
        long seconds = summary.durationTicks() / 20;
        text(blocks, Component.translatable("apoc_raid.summary.duration", String.format("%d:%02d", seconds / 60, seconds % 60)), WHITE);
        text(blocks, Component.translatable("apoc_raid.summary.kills", summary.kills()), WHITE);
        blocks.add(new Gap(4));
        switch (summary.outcome()) {
            case EXTRACTED -> {
                text(blocks, Component.translatable("apoc_raid.summary.intel", summary.intelCount()), GOLD);
                items(blocks, summary.intel());
                blocks.add(new Gap(4));
                text(blocks, Component.translatable("apoc_raid.summary.carried"), WHITE);
                items(blocks, summary.carried());
            }
            case DIED -> {
                if (summary.corpse().isEmpty()) {
                    text(blocks, Component.translatable("apoc_raid.summary.corpse.none"), GREY);
                } else {
                    CorpseReport corpse = summary.corpse().get();
                    boolean gone = corpse.gone();
                    corpse(blocks, corpse, gone);
                    blocks.add(new Gap(4));
                    Component intel = summary.intelCount() == 0 ? Component.translatable("apoc_raid.summary.corpse.no_intel")
                            : Component.translatable(gone ? "apoc_raid.summary.corpse.gone_intel" : "apoc_raid.summary.corpse.intel", summary.intelCount());
                    text(blocks, intel, GOLD);
                    blocks.add(new Gap(4));
                    text(blocks, Component.translatable(gone ? "apoc_raid.summary.corpse.gone_items" : "apoc_raid.summary.corpse.items"), WHITE);
                    items(blocks, summary.carried());
                }
            }
            case ABANDONED -> {
                text(blocks, Component.translatable("apoc_raid.summary.voided", summary.intelCount()), accent());
                if (!summary.intel().isEmpty()) items(blocks, summary.intel());
            }
        }
        return blocks;
    }

    /**
     * Where the corpse lies (where it was last seen, if it was not found there), the way there and how long it has, or
     * that it is gone.
     */
    private void corpse(List<Block> blocks, CorpseReport corpse, boolean gone) {
        BlockPos pos = corpse.pos().pos();
        String key = corpse.mayHaveMoved() ? "apoc_raid.summary.corpse.last_pos" : "apoc_raid.summary.corpse.pos";
        text(blocks, corpse.pos().dimension() == Level.OVERWORLD
                ? Component.translatable(key, pos.getX(), pos.getY(), pos.getZ())
                : Component.translatable(key + "_in", pos.getX(), pos.getY(), pos.getZ(), corpse.pos().dimension().location().toString()),
                WHITE);
        if (corpse.region().isPresent()) {
            int rx = corpse.region().get().x();
            int rz = corpse.region().get().z();
            text(blocks, corpse.regionType()
                    .map(t -> Component.translatable("apoc_raid.summary.corpse.region", rx, rz,
                            Component.translatableWithFallback("region_type." + t.getNamespace() + "." + t.getPath().replace('/', '.'), t.toString())))
                    .orElse(Component.translatable("apoc_raid.summary.corpse.region_untyped", rx, rz)), GREY);
        }
        if (corpse.bearing().isPresent()) {
            Bearing b = corpse.bearing().get();
            text(blocks, Component.translatable(b.fromArk() ? "apoc_raid.summary.corpse.from_ark" : "apoc_raid.summary.corpse.from_spawn",
                    Component.translatable("apoc_raid.compass." + b.compass()), b.distance()), GREY);
        }
        if (gone) {
            text(blocks, Component.translatable("apoc_raid.summary.corpse.gone"), accent());
            return;
        }
        long privateMinutes = minutes(corpse.privateTicks());
        long lifeMinutes = minutes(corpse.lifeTicks());
        text(blocks, privateMinutes > 0
                ? Component.translatable("apoc_raid.summary.corpse.private", privateMinutes, lifeMinutes)
                : Component.translatable("apoc_raid.summary.corpse.open", lifeMinutes), GREY);
    }

    /** Active ticks as whole minutes, rounded up. */
    private static long minutes(long ticks) {
        return (ticks + 1199) / 1200;
    }

    /** {@code text} wrapped to the text's width. */
    private void text(List<Block> blocks, Component text, int colour) {
        blocks.add(new Lines(font.split(text, textWidth), colour, false, 0));
    }

    /** A list of items, "none" if it is empty, and how many more there were if it was cut short. */
    private void items(List<Block> blocks, Listing listing) {
        if (listing.stacks().isEmpty()) text(blocks, Component.translatable("apoc_raid.summary.none"), DARK_GREY);
        else blocks.add(new Items(listing));
        if (listing.unlisted() > 0) text(blocks, Component.translatable("apoc_raid.summary.more", listing.unlisted()), GREY);
    }

    private void drawTexts(GuiGraphics g) {
        for (Text t : texts) {
            if (t.centred()) g.drawCenteredString(font, t.line(), width / 2, t.y(), t.colour());
            else g.drawString(font, t.line(), left, t.y(), t.colour());
        }
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(g, mouseX, mouseY, partialTick);
        if (summary.outcome().failed()) {
            int tint = accent() & 0xFFFFFF;
            g.fillGradient(0, 0, width, height, 0x50000000 | tint, 0x18000000 | tint);
        }
    }
}

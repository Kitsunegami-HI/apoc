package dev.apoc.raid.client;

import dev.apoc.raid.sortie.SortieSummary;
import dev.apoc.raid.sortie.SortieSummary.Bearing;
import dev.apoc.raid.sortie.SortieSummary.CorpseReport;
import dev.apoc.raid.sortie.SortieSummary.Listing;
import dev.apoc.ui.client.Panel;
import dev.apoc.ui.client.Rect;
import dev.apoc.ui.client.UiButton;
import dev.apoc.ui.client.UiDraw;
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
 * <p>An apoc-ui panel as high as what it says. The item lists scroll a row at a time ({@link ItemScroller}); the rows they
 * show are what the window has room for once the text and the button are placed, so the screen fits the smallest window
 * Minecraft allows (320 × 240 GUI pixels).
 */
public class SummaryScreen extends UiScreen {
    /** Items to a row, where a skin's slots are not too big for it. */
    private static final int COLUMNS = 14;
    /** Space around the panel at least. */
    private static final int MARGIN = 4;
    private static final int LINE = 11;
    /** Around the text in the box at the top. */
    private static final int BOX_PADDING = 4;
    private final SortieSummary summary;
    /** The rows each list was scrolled to, kept when the window changes size. */
    private final List<Integer> scrolledTo = new ArrayList<>();
    private final List<ItemScroller> lists = new ArrayList<>();
    private final Panel panel;
    private int columns;

    /** What is laid out top to bottom: the box of how it went, lines of text, a gap, or a list of items. */
    private sealed interface Block permits Box, Lines, Gap, Items {
        int height();
    }

    /** A line across the top, under it one at the left and one at the right, sunk into the panel. */
    private record Box(Component top, int topColour, Component left, Component right) implements Block {
        @Override
        public int height() {
            return 2 * LINE + 2 * BOX_PADDING;
        }
    }

    /** Text, its colour a skin's. */
    private record Lines(List<FormattedCharSequence> lines, String colour) implements Block {
        @Override
        public int height() {
            return lines.size() * LINE;
        }
    }

    private record Gap(int height) implements Block {}

    private final class Items implements Block {
        final Listing listing;
        final int need;
        int rows;

        Items(Listing listing) {
            this.listing = listing;
            need = ItemScroller.rows(listing.stacks().size(), columns);
            rows = Math.min(need, 1);
        }

        @Override
        public int height() {
            return rows * UiSkin.get().slotSize();
        }
    }

    public SummaryScreen(SortieSummary summary) {
        super(Component.translatable(switch (summary.outcome()) {
            case EXTRACTED -> "apoc_raid.summary.title";
            case DIED -> "apoc_raid.summary.died.title";
            case ABANDONED -> "apoc_raid.summary.abandoned.title";
        }));
        this.summary = summary;
        panel = new Panel(new Rect(0, 0, 0, 0), title);
    }

    public SortieSummary summary() {
        return summary;
    }

    /** How it went, as the skin colours it. */
    private String outcomeColour() {
        return switch (summary.outcome()) {
            case EXTRACTED -> UiSkin.POSITIVE;
            case DIED -> UiSkin.NEGATIVE;
            case ABANDONED -> UiSkin.WARNING;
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
        // What the panel takes around its content, and how wide the content is.
        Rect any = new Rect(0, 0, 1000, 1000);
        Rect inside = panel.bounds(any).content();
        int above = inside.y(), below = any.bottom() - inside.bottom(), beside = any.width() - inside.width();
        int slot = UiSkin.get().slotSize();
        columns = COLUMNS;
        while (columns > 1 && ItemScroller.width(columns, 0, 1) + beside > width - 2 * MARGIN) columns--; // a minimised window is one pixel wide
        int wide = ItemScroller.width(columns, 0, 1);
        int button = UiSkin.get().buttonHeight();
        List<Block> blocks = blocks(wide);

        // The lists get the rows the window has left, a row at a time to whichever hides the most, each at least one.
        int room = height - 2 * MARGIN - above - below - UiSkin.get().gap() - button;
        while (heightOf(blocks) + slot <= room) {
            Items most = null;
            for (Block b : blocks) {
                if (b instanceof Items items && items.rows < items.need && (most == null || items.need - items.rows > most.need - most.rows)) most = items;
            }
            if (most == null) break;
            most.rows++;
        }
        // With more to say than there is room for, the button goes: the panel's own still closes it.
        boolean done = heightOf(blocks) <= room;
        int high = above + heightOf(blocks) + (done ? UiSkin.get().gap() + button : 0) + below;
        panel.bounds(Rect.centred(width, height, wide + beside, high));
        addPanel(panel.title(title.copy().withColor(UiSkin.get().colour(outcomeColour()) & 0xFFFFFF)));
        addRenderableWidget(UiButton.close(panel, this::onClose));

        Rect content = panel.content();
        int y = content.y();
        for (Block b : blocks) {
            Rect at = new Rect(content.x(), y, content.width(), b.height());
            y += b.height();
            switch (b) {
                case Box box -> addDrawn((g, mouseX, mouseY, partialTick) -> draw(g, box, at));
                case Lines lines -> addDrawn((g, mouseX, mouseY, partialTick) -> draw(g, lines, at));
                case Gap gap -> {}
                case Items items -> {
                    ItemScroller list = addRenderableWidget(new ItemScroller(at.x(), at.y(), columns, items.rows, items.listing.stacks()));
                    int index = lists.size();
                    if (index < scrolledTo.size()) list.scrollToRow(scrolledTo.get(index));
                    lists.add(list);
                }
            }
        }
        if (!done) return;
        Rect at = content.bottom(button).centred(100, button);
        addRenderableWidget(new UiButton(at.x(), at.y(), at.width(), at.height(), Component.translatable("gui.done"), b -> onClose()));
    }

    private static int heightOf(List<Block> blocks) {
        return blocks.stream().mapToInt(Block::height).sum();
    }

    private static void draw(GuiGraphics g, Box box, Rect at) {
        UiSkin skin = UiSkin.get();
        UiDraw.inset(g, at);
        Rect text = at.inset(BOX_PADDING + 2, BOX_PADDING);
        UiDraw.textIn(g, box.top(), text.top(LINE), box.topColour());
        Rect under = text.bottom(LINE);
        UiDraw.textIn(g, box.left(), under, skin.colour(UiSkin.BODY));
        UiDraw.textIn(g, box.right(), under, skin.colour(UiSkin.BODY), UiDraw.Align.RIGHT);
    }

    private static void draw(GuiGraphics g, Lines lines, Rect at) {
        int colour = UiSkin.get().colour(lines.colour());
        int y = at.y() + 1;
        for (FormattedCharSequence line : lines.lines()) {
            UiDraw.text(g, line, at.x(), y, colour);
            y += LINE;
        }
    }

    /** What the summary says, in order, {@code wide} pixels wide. */
    private List<Block> blocks(int wide) {
        List<Block> blocks = new ArrayList<>();
        Component how = summary.outcome().failed() ? Component.translatable("apoc_raid.summary.failed") : method(summary.method());
        long seconds = summary.durationTicks() / 20;
        blocks.add(new Box(how, UiSkin.get().colour(outcomeColour()),
                Component.translatable("apoc_raid.summary.duration", String.format("%d:%02d", seconds / 60, seconds % 60)),
                Component.translatable("apoc_raid.summary.kills", summary.kills())));
        blocks.add(new Gap(4));
        switch (summary.outcome()) {
            case EXTRACTED -> {
                text(blocks, wide, Component.translatable("apoc_raid.summary.intel", summary.intelCount()), UiSkin.TITLE);
                items(blocks, wide, summary.intel());
                blocks.add(new Gap(4));
                text(blocks, wide, Component.translatable("apoc_raid.summary.carried"), UiSkin.BODY);
                items(blocks, wide, summary.carried());
            }
            case DIED -> {
                if (summary.corpse().isEmpty()) {
                    text(blocks, wide, Component.translatable("apoc_raid.summary.corpse.none"), UiSkin.MUTED);
                } else {
                    CorpseReport corpse = summary.corpse().get();
                    boolean gone = corpse.gone();
                    corpse(blocks, wide, corpse, gone);
                    blocks.add(new Gap(4));
                    Component intel = summary.intelCount() == 0 ? Component.translatable("apoc_raid.summary.corpse.no_intel")
                            : Component.translatable(gone ? "apoc_raid.summary.corpse.gone_intel" : "apoc_raid.summary.corpse.intel", summary.intelCount());
                    text(blocks, wide, intel, UiSkin.TITLE);
                    blocks.add(new Gap(4));
                    text(blocks, wide, Component.translatable(gone ? "apoc_raid.summary.corpse.gone_items" : "apoc_raid.summary.corpse.items"), UiSkin.BODY);
                    items(blocks, wide, summary.carried());
                }
            }
            case ABANDONED -> {
                text(blocks, wide, Component.translatable("apoc_raid.summary.voided", summary.intelCount()), outcomeColour());
                if (!summary.intel().isEmpty()) items(blocks, wide, summary.intel());
            }
        }
        return blocks;
    }

    /** A dimension's name, if a mod gives one ({@code dimension.<namespace>.<path>}); else its id. */
    private static Component dimension(ResourceLocation id) {
        return Component.translatableWithFallback(id.toLanguageKey("dimension"), id.toString());
    }

    /**
     * Where the corpse lies (where it was last seen, if it was not found there), the way there and how long it has, or
     * that it is gone.
     */
    private void corpse(List<Block> blocks, int wide, CorpseReport corpse, boolean gone) {
        BlockPos pos = corpse.pos().pos();
        String key = corpse.mayHaveMoved() ? "apoc_raid.summary.corpse.last_pos" : "apoc_raid.summary.corpse.pos";
        text(blocks, wide, corpse.pos().dimension() == Level.OVERWORLD
                ? Component.translatable(key, pos.getX(), pos.getY(), pos.getZ())
                : Component.translatable(key + "_in", pos.getX(), pos.getY(), pos.getZ(), dimension(corpse.pos().dimension().location())),
                UiSkin.BODY);
        if (corpse.region().isPresent()) {
            int rx = corpse.region().get().x();
            int rz = corpse.region().get().z();
            text(blocks, wide, corpse.regionType()
                    .map(t -> Component.translatable("apoc_raid.summary.corpse.region", rx, rz,
                            Component.translatableWithFallback("region_type." + t.getNamespace() + "." + t.getPath().replace('/', '.'), t.toString())))
                    .orElse(Component.translatable("apoc_raid.summary.corpse.region_untyped", rx, rz)), UiSkin.MUTED);
        }
        if (corpse.bearing().isPresent()) {
            Bearing b = corpse.bearing().get();
            text(blocks, wide, Component.translatable(b.fromArk() ? "apoc_raid.summary.corpse.from_ark" : "apoc_raid.summary.corpse.from_spawn",
                    Component.translatable("apoc_raid.compass." + b.compass()), b.distance()), UiSkin.MUTED);
        }
        if (gone) {
            text(blocks, wide, Component.translatable("apoc_raid.summary.corpse.gone"), outcomeColour());
            return;
        }
        long privateMinutes = minutes(corpse.privateTicks());
        long lifeMinutes = minutes(corpse.lifeTicks());
        text(blocks, wide, privateMinutes > 0
                ? Component.translatable("apoc_raid.summary.corpse.private", privateMinutes, lifeMinutes)
                : Component.translatable("apoc_raid.summary.corpse.open", lifeMinutes), UiSkin.MUTED);
    }

    /** Active ticks as whole minutes, rounded up. */
    private static long minutes(long ticks) {
        return (ticks + 1199) / 1200;
    }

    /** {@code text} wrapped to {@code wide}. */
    private void text(List<Block> blocks, int wide, Component text, String colour) {
        blocks.add(new Lines(font.split(text, wide), colour));
    }

    /** A list of items, "none" if it is empty, and how many more there were if it was cut short. */
    private void items(List<Block> blocks, int wide, Listing listing) {
        if (listing.stacks().isEmpty()) text(blocks, wide, Component.translatable("apoc_raid.summary.none"), UiSkin.MUTED);
        else blocks.add(new Items(listing));
        if (listing.unlisted() > 0) text(blocks, wide, Component.translatable("apoc_raid.summary.more", listing.unlisted()), UiSkin.MUTED);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(g, mouseX, mouseY, partialTick);
        if (summary.outcome().failed()) {
            int tint = UiSkin.get().colour(outcomeColour()) & 0xFFFFFF;
            g.fillGradient(0, 0, width, height, 0x50000000 | tint, 0x18000000 | tint);
        }
    }
}

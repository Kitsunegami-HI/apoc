package dev.apoc.ark.client;

import dev.apoc.ark.cabin.CabinBill;
import dev.apoc.ark.cabin.CabinDesign;
import dev.apoc.ark.cabin.BathDeck;
import dev.apoc.ark.cabin.CabinLayout;
import dev.apoc.ark.cabin.CabinPayloads;
import dev.apoc.ark.cabin.CabinPayloads.Act;
import dev.apoc.ark.cabin.CabinPayloads.CabinAction;
import dev.apoc.ark.cabin.CabinPayloads.CabinView;
import dev.apoc.ark.cabin.CabinPayloads.Person;
import dev.apoc.ark.cabin.CabinTier;
import dev.apoc.ui.client.Panel;
import dev.apoc.ui.client.Rect;
import dev.apoc.ui.client.ScrollList;
import dev.apoc.ui.client.TabBar;
import dev.apoc.ui.client.TextBlock;
import dev.apoc.ui.client.UiButton;
import dev.apoc.ui.client.UiDraw;
import dev.apoc.ui.client.UiScreen;
import dev.apoc.ui.client.UiSkin;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The cabin lift's screen (apoc-ui, the ark's copper skin). Left, one's own cabin: its tier, size and entities, going
 * up to it (or, in a cabin, back down), and growing it a tier for its price. Right, three tabs: the cabins one may go
 * into (their owners online, with one on their guest list or in their squad), one's guest list, and who is in one's
 * cabin now, to send out. Every button asks the server, which checks again and answers with how things stand.
 */
public final class CabinScreen extends UiScreen {
    private static final int WIDTH = 420, HEIGHT = 250;

    private CabinView view;
    private int tab;
    private boolean decorating, furnishing;
    private CabinLayout picked = CabinLayout.NEST;
    private String typed = "";
    private final List<String> offerings = new ArrayList<>();
    private int offeringPage = -1;
    private @Nullable UUID pickedCabin, pickedGuest, pickedVisitor;
    private @Nullable EditBox name;

    private CabinScreen(CabinView view) {
        super(Component.translatable("block.apoc_ark.cabin_lift"));
        this.view = view;
    }

    /**
     * Opens the screen the server sent, or brings the open one up to date: an answer to it may come from another lift (the
     * cabin grew from its own lift, whose place in the wall moved).
     */
    public static void open(CabinView view) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof CabinScreen open && (open.view.lift().equals(view.lift()) || view.reply())) {
            open.view = view;
            open.offeringPage = -1;
            open.offerings.clear();
            open.rebuildWidgets();
        } else if (!view.reply()) {
            mc.setScreen(new CabinScreen(view));
        }
    }

    private void send(Act act, @Nullable UUID who, String text) {
        PacketDistributor.sendToServer(new CabinAction(view.lift(), act, who == null ? new UUID(0, 0) : who, text, 0));
    }

    private void go(Act act, @Nullable UUID who) {
        send(act, who, "");
        if (act == Act.HOME || act == Act.VISIT || act == Act.BACK || act == Act.BATH) onClose();
    }

    @Override
    protected void init() {
        name = null;
        UiSkin skin = UiSkin.get();
        Panel panel = addPanel(new Panel(Rect.centred(width, height, Math.min(width - 16, WIDTH), Math.min(height - 16, HEIGHT)), title));
        addRenderableWidget(UiButton.close(panel, this::onClose));
        Rect body = panel.content();
        int gap = skin.gap(), button = skin.buttonHeight();
        if (offeringPage >= 0) {
            choosePurple(body, gap, button);
            return;
        }
        if (decorating && view.atHome()) {
            if (furnishing && view.layouts().size() == CabinLayout.values().length) furnishing(body, gap, button);
            else designs(body, gap, button);
            return;
        }
        Rect left = body.left(body.width() * 9 / 20);
        Rect right = body.withoutLeft(left.width() + gap);

        // ---- One's own cabin.
        Rect buttons = left.bottom(2 * button + gap);
        addRenderableWidget(new TextBlock(left.withoutBottom(buttons.height() + gap))).lines(mine());
        Rect first = buttons.top(button), second = buttons.bottom(button);
        if (view.inCabin()) {
            if (view.atHome()) {
                int half = (first.width() - gap) / 2;
                addRenderableWidget(new UiButton(first.left(half), Component.translatable("apoc_ark.cabin_screen.back"), b -> go(Act.BACK, null)));
                addRenderableWidget(new UiButton(first.withoutLeft(half + gap), Component.translatable("apoc_ark.cabin.decor"), b -> showDecor(true)));
            } else {
                int half = (first.width() - gap) / 2;
                addRenderableWidget(new UiButton(first.left(half), Component.translatable("apoc_ark.cabin_screen.back"), b -> go(Act.BACK, null)));
                addRenderableWidget(new UiButton(first.withoutLeft(half + gap), Component.translatable("apoc_ark.cabin_screen.home"), b -> go(Act.HOME, null)));
            }
        } else {
            addRenderableWidget(new UiButton(first, Component.translatable("apoc_ark.cabin_screen.home"), b -> go(Act.HOME, null)));
        }
        Component upgrade = view.tier() > 0 && view.price() >= 0
                ? Component.translatable("apoc_ark.cabin_screen.upgrade", view.tier() + 1) : Component.translatable("apoc_ark.cabin_screen.upgrade_none");
        // The tier the button shows goes with it: pressed twice, only the first grows the cabin.
        int to = view.tier() + 1;
        if (view.inCabin()) {
            int half = (second.width() - gap) / 2;
            var label = BathDeck.lower(view.lift()) ? "foyer" : "baths";
            addRenderableWidget(new UiButton(second.left(half), Component.translatable("apoc_ark.cabin_screen." + label), b -> go(Act.BATH, null)));
            second = second.withoutLeft(half + gap);
        }
        addRenderableWidget(new UiButton(second, upgrade, b -> {
            if (to == 5 && !view.materials().isEmpty()) {
                showPurple();
            } else PacketDistributor.sendToServer(CabinAction.upgrade(view.lift(), to));
        }))
                .enabledUnless(upgradeRefusal());

        // ---- The tabs.
        TabBar tabs = addRenderableWidget(new TabBar(right.top(skin.metric(UiSkin.TAB_HEIGHT))));
        tabs.tabs(List.of(Component.translatable("apoc_ark.cabin_screen.tab.visit"), Component.translatable("apoc_ark.cabin_screen.tab.guests"),
                Component.translatable("apoc_ark.cabin_screen.tab.visitors")));
        tabs.select(tab);
        tabs.onSelect(i -> {
            tab = i;
            rebuildWidgets();
        });
        Rect page = right.withoutTop(skin.metric(UiSkin.TAB_HEIGHT) + gap);
        switch (tab) {
            case 1 -> guests(page, gap, button);
            case 2 -> visitors(page, gap, button);
            default -> cabins(page, gap, button);
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (name != null) typed = name.getValue();
    }

    public void showPurple() {
        offeringPage = 0;
        rebuildWidgets();
    }

    private void choosePurple(Rect body, int gap, int button) {
        var inventory = Minecraft.getInstance().player.getInventory().items;
        List<Integer> slots = new ArrayList<>();
        for (int i = 0; i < inventory.size(); i++) if (CabinBill.purple(inventory.get(i))) slots.add(i);
        int pages = Math.max(1, (slots.size() + 5) / 6);
        offeringPage = Math.min(offeringPage, pages - 1);
        int cell = (body.width() - 2 * gap) / 3;
        addRenderableWidget(new TextBlock(body.top(26))).lines(List.of(
                TextBlock.Line.of(Component.translatable("apoc_ark.cabin.choose", offerings.size(), offeringPage + 1, pages), UiSkin.HEADER),
                TextBlock.Line.of(Component.translatable("apoc_ark.cabin_screen.price", view.price(), view.balance()))));
        Rect grid = body.withoutTop(28);
        int half = (body.width() - gap) / 2;
        for (int i = 0; i < 6 && offeringPage * 6 + i < slots.size(); i++) {
            int slot = slots.get(offeringPage * 6 + i);
            var stack = inventory.get(slot);
            String choice = CabinBill.choice(slot, stack);
            int count = java.util.Collections.frequency(offerings, choice);
            Rect bounds = grid.withoutTop((i / 2) * (button + gap)).top(button);
            Component label = Component.translatable("apoc_ark.cabin.line", count, stack.getCount(), stack.getHoverName());
            UiButton item = addRenderableWidget(new UiButton(i % 2 == 0 ? bounds.left(half) : bounds.right(half), label, b -> {
                offerings.add(choice);
                rebuildWidgets();
            }));
            item.tooltip(Component.translatable("apoc_ark.cabin.slot", slot + 1, stack.getHoverName()));
            if (count >= stack.getCount() || offerings.size() == 4) item.disable(label);
        }
        Rect footer = body.bottom(button);
        Rect nav = body.bottom(2 * button + gap).top(button);
        if (offeringPage > 0) addRenderableWidget(new UiButton(nav.left(cell), Component.literal("←"), b -> {
            offeringPage--;
            rebuildWidgets();
        }));
        if (offeringPage + 1 < pages) addRenderableWidget(new UiButton(nav.right(cell), Component.literal("→"), b -> {
            offeringPage++;
            rebuildWidgets();
        }));
        addRenderableWidget(new UiButton(footer.left(cell), Component.translatable("apoc_ark.cabin.menu"), b -> {
            offeringPage = -1;
            offerings.clear();
            rebuildWidgets();
        }));
        addRenderableWidget(new UiButton(footer.withoutLeft(cell + gap).left(cell), Component.translatable("apoc_ark.cabin.reset"), b -> {
            offerings.clear();
            rebuildWidgets();
        }));
        UiButton confirm = addRenderableWidget(new UiButton(footer.right(cell), Component.translatable("apoc_ark.cabin_screen.upgrade", 5),
                b -> PacketDistributor.sendToServer(new CabinAction(view.lift(), Act.UPGRADE, new UUID(0, 0), String.join(",", offerings), 5))));
        if (offerings.size() != 4) confirm.disable(Component.translatable("apoc_ark.cabin.purple"));
    }

    public void showDecor(boolean show) {
        decorating = show;
        furnishing = false;
        rebuildWidgets();
    }

    private void designs(Rect body, int gap, int button) {
        int stride = (body.height() - button - gap) / 4;
        for (int group = 0; group < 4; group++) {
            int count = group == 3 ? 4 : 3;
            int cell = (body.width() - (count - 1) * gap) / count;
            Rect row = body.withoutTop(group * stride).top(stride);
            addRenderableWidget(new TextBlock(row.top(13))).lines(List.of(TextBlock.Line.of(
                    Component.translatable("apoc_ark.cabin.group" + group), UiSkin.HEADER)));
            int col = 0;
            for (CabinDesign option : CabinDesign.values()) {
                if (option.group != group) continue;
                boolean current = (view.chosen() & option.bit()) != 0;
                boolean locked = (view.unlocked() & option.bit()) == 0;
                boolean have = (view.carried() & option.bit()) != 0;
                Component title = Component.translatable("apoc_ark.cabin." + option.id());
                if (current) title = Component.translatable("apoc_ark.cabin.current", title);
                else if (locked) title = Component.translatable(have ? "apoc_ark.cabin.learn" : "apoc_ark.cabin.lock", title);
                Rect slot = row.withoutTop(14).top(button).withoutLeft(col++ * (cell + gap)).left(cell);
                UiButton choice = addRenderableWidget(new UiButton(slot, title, b -> send(Act.DECORATE, null, option.id())));
                if (current) choice.disable(Component.translatable("apoc_ark.cabin.applied"));
                else if (locked && !have) choice.disable(Component.translatable("apoc_ark.cabin.source." + option.id()));
                else if (locked) choice.tooltip(Component.translatable("apoc_ark.cabin.use_pattern"));
            }
        }
        Rect bottom = body.bottom(button);
        addRenderableWidget(new UiButton(bottom.left(80), Component.translatable("apoc_ark.cabin.menu"), b -> showDecor(false)));
        addRenderableWidget(new UiButton(bottom.withoutLeft(80 + gap), Component.translatable("apoc_ark.cabin.layouts"), b -> {
            furnishing = true;
            send(Act.PREVIEW, null, "");
        }));
    }

    public void showFurniture() {
        furnishing = true;
        rebuildWidgets();
    }

    private void furnishing(Rect body, int gap, int button) {
        Rect footer = body.bottom(button);
        Rect area = body.withoutBottom(button + gap);
        int width = area.width() / 3;
        Rect list = area.left(width), info = area.withoutLeft(width + gap);
        for (CabinLayout layout : List.of(CabinLayout.NEST, CabinLayout.HEARTH, CabinLayout.GARDEN,
                CabinLayout.LIBRARY, CabinLayout.PALACE)) {
            var quote = view.layouts().get(layout.ordinal());
            Component label = Component.translatable("apoc_ark.cabin." + layout.id());
            if (!quote.known()) label = Component.translatable("apoc_ark.cabin.lock", label);
            UiButton item = addRenderableWidget(new UiButton(list.top(button), label, b -> {
                picked = layout;
                rebuildWidgets();
            }));
            if (layout == picked) item.disable(label);
            list = list.withoutTop(button + gap);
        }
        var q = view.layouts().get(picked.ordinal());
        List<TextBlock.Line> lines = new ArrayList<>();
        lines.add(TextBlock.Line.of(Component.translatable("apoc_ark.cabin.about." + picked.id()), UiSkin.HEADER));
        lines.add(TextBlock.Line.of(Component.translatable("apoc_ark.cabin.groups", q.available(), q.total() - q.available())));
        lines.add(TextBlock.Line.of(Component.translatable("apoc_ark.cabin.keep"), UiSkin.MUTED));
        if (view.wallet()) {
            lines.add(TextBlock.Line.of(Component.translatable("apoc_ark.cabin_screen.price", q.price(), view.balance()),
                    view.balance() >= q.price() ? UiSkin.PRICE : UiSkin.PRICE_SHORT));
        } else {
            lines.add(TextBlock.Line.of(Component.translatable("apoc_ark.cabin_screen.free"), UiSkin.MUTED));
        }
        lines.add(TextBlock.Line.of(Component.translatable("apoc_ark.cabin.arrange"), UiSkin.MUTED));
        if (!q.known()) lines.add(TextBlock.Line.of(Component.translatable("apoc_ark.cabin.source." + picked.id())));
        addRenderableWidget(new TextBlock(info)).lines(lines);
        addRenderableWidget(new UiButton(list.top(button), Component.translatable("apoc_ark.cabin.refresh"),
                b -> send(Act.PREVIEW, null, "")));
        int cell = (footer.width() - 2 * gap) / 3;
        addRenderableWidget(new UiButton(footer.left(cell), Component.translatable("apoc_ark.cabin.decor"), b -> showDecor(true)));
        Component full = q.available() == 0 ? Component.translatable("apoc_ark.cabin.occupied") : null;
        UiButton buy = addRenderableWidget(new UiButton(footer.withoutLeft(cell + gap).left(cell),
                Component.translatable(q.known() ? "apoc_ark.cabin.pay" : "apoc_ark.cabin.unlock_layout"),
                b -> order(q.known() ? Act.FURNISH : Act.LEARN, q)));
        if (!q.known()) {
            if (!q.blueprint()) buy.disable(Component.translatable("apoc_ark.cabin.pattern_needed"));
            else buy.tooltip(Component.translatable("apoc_ark.cabin.use_blueprint"));
        } else buy.enabledUnless(full != null ? full
                : view.wallet() && view.balance() < q.price() ? Component.translatable("apoc_ark.cabin.cannot_pay") : null);
        addRenderableWidget(new UiButton(footer.right(cell), Component.translatable("apoc_ark.cabin.use_permit"), b -> order(Act.PERMIT, q)))
                .tooltip(Component.translatable("apoc_ark.cabin.once"))
                .enabledUnless(full != null ? full : !q.permit() ? Component.translatable("apoc_ark.cabin.need_permit") : null);
    }

    private void order(Act action, CabinLayout.Quote quote) {
        PacketDistributor.sendToServer(CabinAction.order(view.lift(), action, picked, quote));
    }

    private List<TextBlock.Line> mine() {
        List<TextBlock.Line> lines = new ArrayList<>();
        lines.add(TextBlock.Line.of(Component.translatable("apoc_ark.cabin_screen.mine"), UiSkin.HEADER));
        CabinTier tier = CabinTier.of(view.tier()).orElse(null);
        if (tier == null) {
            lines.add(TextBlock.Line.of(Component.translatable("apoc_ark.cabin_screen.none", CabinTier.T1.width(), CabinTier.T1.width(), CabinTier.T1.height())));
            return lines;
        }
        lines.add(TextBlock.Line.of(Component.translatable("apoc_ark.cabin_screen.tier", tier.number(), tier.width(), tier.width(), tier.height())));
        lines.add(TextBlock.Line.of(view.entities() >= 0
                ? Component.translatable("apoc_ark.cabin_screen.entities", view.entities(), tier.cap())
                : Component.translatable("apoc_ark.cabin_screen.cap", tier.cap()), UiSkin.MUTED));
        lines.add(TextBlock.Line.gap());
        CabinTier next = tier.next().orElse(null);
        if (next == null || view.price() < 0) {
            lines.add(TextBlock.Line.of(Component.translatable("apoc_ark.cabin_screen.top", tier.number()), UiSkin.MUTED));
            return lines;
        }
        lines.add(TextBlock.Line.of(Component.translatable("apoc_ark.cabin_screen.next", next.number(), next.width(), next.width(), next.height(), next.cap())));
        if (!view.wallet() || view.price() == 0) {
            lines.add(TextBlock.Line.of(Component.translatable("apoc_ark.cabin_screen.free"), UiSkin.MUTED));
        } else {
            lines.add(TextBlock.Line.of(Component.translatable("apoc_ark.cabin_screen.price", view.price(), view.balance()),
                    view.balance() >= view.price() ? UiSkin.PRICE : UiSkin.PRICE_SHORT));
        }
        List<CabinBill.Need> needs = CabinBill.materials(next);
        if (!view.materials().isEmpty()) lines.add(TextBlock.Line.of(Component.translatable("apoc_ark.cabin.salvage"), UiSkin.HEADER));
        for (int i = 0; i < view.materials().size(); i++) {
            CabinBill.Need need = needs.get(i);
            int held = view.materials().get(i);
            lines.add(TextBlock.Line.of(Component.translatable("apoc_ark.cabin.line", held, need.count(), need.label()),
                    held < need.count() ? UiSkin.PRICE_SHORT : UiSkin.PRICE));
        }
        return lines;
    }

    private @Nullable Component upgradeRefusal() {
        if (view.tier() == 0) return Component.translatable("apoc_ark.cabin.none_yet");
        if (view.price() < 0) return Component.translatable("apoc_ark.cabin.top");
        if (!view.materials().isEmpty()) {
            List<CabinBill.Need> needs = CabinBill.materials(CabinTier.of(view.tier() + 1).orElseThrow());
            for (int i = 0; i < needs.size(); i++) {
                if (view.materials().get(i) < needs.get(i).count()) return Component.translatable("apoc_ark.cabin.short_materials");
            }
        }
        if (view.wallet() && view.balance() < view.price()) return Component.translatable("apoc_ark.cabin.cannot_pay");
        return null;
    }

    private ScrollList<Person> list(Rect where, List<Person> rows, @Nullable UUID picked, Component empty, boolean tiers) {
        List<ScrollList.Column<Person>> columns = new ArrayList<>();
        columns.add(ScrollList.Column.text(Component.empty(), 3, p -> Component.literal(p.name())));
        if (tiers) columns.add(ScrollList.Column.fixed(Component.empty(), 28, UiDraw.Align.RIGHT, p -> Component.literal("T" + p.tier())));
        ScrollList<Person> list = new ScrollList<Person>(where).columns(columns).header(false).emptyText(empty).rows(rows);
        rows.stream().filter(p -> p.id().equals(picked)).findFirst().ifPresent(list::select);
        return list;
    }

    private void cabins(Rect page, int gap, int button) {
        Rect go = page.bottom(button);
        Rect hint = page.withoutBottom(button + gap).bottom(3 * (font.lineHeight + 1));
        addRenderableWidget(new TextBlock(hint)).lines(List.of(TextBlock.Line.of(Component.translatable("apoc_ark.cabin_screen.visit_hint"), UiSkin.MUTED)));
        ScrollList<Person> list = addRenderableWidget(list(page.withoutBottom(button + hint.height() + 2 * gap), view.cabins(), pickedCabin,
                Component.translatable("apoc_ark.cabin_screen.no_cabins"), true));
        UiButton visit = addRenderableWidget(new UiButton(go, Component.translatable("apoc_ark.cabin_screen.visit"),
                b -> go(Act.VISIT, Objects.requireNonNull(pickedCabin))));
        visit.enabledUnless(picked(view.cabins(), pickedCabin) ? null : Component.translatable("apoc_ark.cabin_screen.pick_one"));
        list.onSelect(p -> {
            pickedCabin = p.id();
            visit.enable();
        }).onActivate(p -> go(Act.VISIT, p.id()));
    }

    private void guests(Rect page, int gap, int button) {
        Rect controls = page.bottom(2 * button + gap);
        ScrollList<Person> list = addRenderableWidget(list(page.withoutBottom(controls.height() + gap), view.guests(), pickedGuest,
                Component.translatable("apoc_ark.cabin_screen.no_guests"), false));
        Rect row = controls.top(button);
        int addWidth = Math.max(48, font.width(Component.translatable("apoc_ark.cabin_screen.add")) + 12);
        name = addRenderableWidget(new EditBox(font, row.x() + 1, row.y() + 1, row.width() - addWidth - gap - 2, row.height() - 2,
                Component.translatable("apoc_ark.cabin_screen.name")));
        name.setMaxLength(16);
        name.setHint(Component.translatable("apoc_ark.cabin_screen.name"));
        name.setValue(typed);
        UiButton add = addRenderableWidget(new UiButton(row.right(addWidth), Component.translatable("apoc_ark.cabin_screen.add"), b -> {
            send(Act.ADD_GUEST, null, typed.trim());
            typed = "";
        }));
        add.enabledUnless(view.tier() == 0 ? Component.translatable("apoc_ark.cabin.none_yet") : null);
        UiButton remove = addRenderableWidget(new UiButton(controls.bottom(button), Component.translatable("apoc_ark.cabin_screen.remove"),
                b -> send(Act.REMOVE_GUEST, pickedGuest, "")));
        remove.enabledUnless(picked(view.guests(), pickedGuest) ? null : Component.translatable("apoc_ark.cabin_screen.pick_one"));
        list.onSelect(p -> {
            pickedGuest = p.id();
            remove.enable();
        });
    }

    private void visitors(Rect page, int gap, int button) {
        Rect out = page.bottom(button);
        ScrollList<Person> list = addRenderableWidget(list(page.withoutBottom(button + gap), view.visitors(), pickedVisitor,
                Component.translatable("apoc_ark.cabin_screen.no_visitors"), false));
        UiButton kick = addRenderableWidget(new UiButton(out, Component.translatable("apoc_ark.cabin_screen.kick"), b -> send(Act.KICK, pickedVisitor, "")));
        kick.enabledUnless(picked(view.visitors(), pickedVisitor) ? null : Component.translatable("apoc_ark.cabin_screen.pick_one"));
        list.onSelect(p -> {
            pickedVisitor = p.id();
            kick.enable();
        });
    }

    /** Shows tab {@code index} (0 the cabins to visit, 1 the guest list, 2 who is here): for the screenshot scenes. */
    public void showTab(int index) {
        tab = index;
        rebuildWidgets();
    }

    private static boolean picked(List<Person> rows, @Nullable UUID id) {
        return id != null && rows.stream().anyMatch(p -> p.id().equals(id));
    }
}

package dev.apoc.ark.client;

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
    private String typed = "";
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
        if (act == Act.HOME || act == Act.VISIT || act == Act.BACK) onClose();
    }

    @Override
    protected void init() {
        name = null;
        UiSkin skin = UiSkin.get();
        Panel panel = addPanel(new Panel(Rect.centred(width, height, Math.min(width - 16, WIDTH), Math.min(height - 16, HEIGHT)), title));
        addRenderableWidget(UiButton.close(panel, this::onClose));
        Rect body = panel.content();
        int gap = skin.gap(), button = skin.buttonHeight();
        Rect left = body.left(body.width() * 9 / 20);
        Rect right = body.withoutLeft(left.width() + gap);

        // ---- One's own cabin.
        Rect buttons = left.bottom(2 * button + gap);
        addRenderableWidget(new TextBlock(left.withoutBottom(buttons.height() + gap))).lines(mine());
        Rect first = buttons.top(button), second = buttons.bottom(button);
        if (view.inCabin()) {
            if (view.atHome()) {
                addRenderableWidget(new UiButton(first, Component.translatable("apoc_ark.cabin_screen.back"), b -> go(Act.BACK, null)));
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
        addRenderableWidget(new UiButton(second, upgrade, b -> PacketDistributor.sendToServer(CabinAction.upgrade(view.lift(), to))))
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
        return lines;
    }

    private @Nullable Component upgradeRefusal() {
        if (view.tier() == 0) return Component.translatable("apoc_ark.cabin.none_yet");
        if (view.price() < 0) return Component.translatable("apoc_ark.cabin.top");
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

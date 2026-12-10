package dev.apoc.ui.client.gametest;

import dev.apoc.ui.ApocUi;
import dev.apoc.ui.Skins;
import dev.apoc.ui.client.CountingLabel;
import dev.apoc.ui.client.DropCheck;
import dev.apoc.ui.client.DropTarget;
import dev.apoc.ui.client.ItemGrid;
import dev.apoc.ui.client.NumberInput;
import dev.apoc.ui.client.Panel;
import dev.apoc.ui.client.ProgressBar;
import dev.apoc.ui.client.Rect;
import dev.apoc.ui.client.ScrollList;
import dev.apoc.ui.client.TabBar;
import dev.apoc.ui.client.TextBlock;
import dev.apoc.ui.client.UiButton;
import dev.apoc.ui.client.UiDrag;
import dev.apoc.ui.client.UiDraw;
import dev.apoc.ui.client.UiIcon;
import dev.apoc.ui.client.UiScreen;
import dev.apoc.ui.client.UiSkin;
import dev.apoc.ui.client.UiSprites;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Development only (not in the jar): every widget on two made-up screens, to look at in both languages and at every
 * GUI scale ({@link UiScenes}). {@link Mode#SHOP} is a shop (tabs, a list with dimmed rows, details, a quantity, a buy
 * button, a balance that counts); {@link Mode#DRAG} drags items from an inventory onto body parts and into a bin (drop
 * targets that accept and refuse), with progress bars and the other button states; {@link Mode#SKINS} is two panels with
 * the same widgets, the second in a skin of its own. The data is made up; the strings
 * are here rather than in the language files, which ship.
 */
public final class UiGallery extends UiScreen {
    public enum Mode { SHOP, DRAG, SKINS }

    /** A development-only skin ({@code apoc_ui/skin/gametest/loud.json}): other colours and sizes, copper's sprites. */
    static final ResourceLocation LOUD = ApocUi.id("gametest/loud");

    /** A made-up offer. */
    record Offer(ItemStack stack, long price, int left, @Nullable String reason, int category) {}

    /** A made-up body part: where it is in the figure and what it takes. */
    record Part(String key, int x, int y, int w, int h) {}

    static final List<Offer> OFFERS = List.of(
            new Offer(new ItemStack(Items.PAPER, 2), 15, 3, null, 1),
            new Offer(new ItemStack(Items.BREAD, 3), 12, -1, null, 2),
            new Offer(new ItemStack(Items.COOKED_PORKCHOP, 2), 30, 0, "sold_out", 2),
            new Offer(new ItemStack(Items.GOLDEN_APPLE), 400, 1, "short", 1),
            new Offer(new ItemStack(Items.IRON_PICKAXE), 120, 2, null, 3),
            new Offer(new ItemStack(Items.TORCH, 16), 8, -1, null, 3),
            new Offer(new ItemStack(Items.ARROW, 32), 40, 5, "trust", 5),
            new Offer(new ItemStack(Items.IRON_INGOT, 4), 60, -1, null, 4),
            new Offer(new ItemStack(Items.GLASS_BOTTLE, 3), 6, -1, null, 4),
            new Offer(new ItemStack(Items.TNT), 250, 1, "trust", 5),
            new Offer(new ItemStack(Items.SPYGLASS), 90, 1, null, 3),
            new Offer(new ItemStack(Items.HONEY_BOTTLE, 2), 25, 4, null, 1));

    static final List<Part> PARTS = List.of(
            new Part("head", 18, 0, 24, 22), new Part("chest", 14, 24, 32, 36),
            new Part("left_arm", 0, 24, 12, 36), new Part("right_arm", 48, 24, 12, 36),
            new Part("left_leg", 14, 62, 15, 40), new Part("right_leg", 31, 62, 15, 40));

    private static final Map<String, String[]> TEXT = Map.ofEntries(
            Map.entry("shop", new String[] {"Ration office", "配给处"}),
            Map.entry("drag", new String[] {"Treatment (drag test)", "治疗（拖放测试）"}),
            Map.entry("tab0", new String[] {"All", "全部"}),
            Map.entry("tab1", new String[] {"Medical", "医疗"}),
            Map.entry("tab2", new String[] {"Food", "食物"}),
            Map.entry("tab3", new String[] {"Tools", "工具"}),
            Map.entry("tab4", new String[] {"Materials", "材料"}),
            Map.entry("tab5", new String[] {"Ammunition and explosives", "弹药与爆炸物"}),
            Map.entry("item", new String[] {"Item", "商品"}),
            Map.entry("price", new String[] {"Price", "价格"}),
            Map.entry("left", new String[] {"Left", "限购"}),
            Map.entry("no_limit", new String[] {"No limit", "不限"}),
            Map.entry("n_left", new String[] {"%s left", "剩 %s"}),
            Map.entry("sold_out", new String[] {"Sold out: restocks in 2h 14m", "售罄：2 小时 14 分后补货"}),
            Map.entry("short", new String[] {"Not enough money: 166 short", "钱不够：还差 166"}),
            Map.entry("trust", new String[] {"Needs trust level 2 with the quartermaster", "需要军需官信任 2 级"}),
            Map.entry("you_get", new String[] {"You get", "得到"}),
            Map.entry("costs", new String[] {"Costs", "花费"}),
            Map.entry("have", new String[] {"you have %s", "身上有 %s"}),
            Map.entry("quantity", new String[] {"Quantity", "数量"}),
            Map.entry("buy", new String[] {"Buy", "购买"}),
            Map.entry("allowance", new String[] {"Today's allowance: 320 of 500", "今日额度：已用 320 / 500"}),
            Map.entry("empty", new String[] {"Nothing on this shelf", "这一类没有货"}),
            Map.entry("bin", new String[] {"Recycle", "回收栏"}),
            Map.entry("not_medicine", new String[] {"Not a medicine", "不是药品"}),
            Map.entry("no_bleeding", new String[] {"No bleeding here", "这里没有出血"}),
            Map.entry("not_broken", new String[] {"Nothing broken here", "这里没有骨折"}),
            Map.entry("holds_items", new String[] {"It holds items: empty it first", "里面装着东西，先清空"}),
            Map.entry("already", new String[] {"Already in the bin", "已经在回收栏里"}),
            Map.entry("treating", new String[] {"Bandaging the left arm", "正在包扎左臂"}),
            Map.entry("confirm", new String[] {"Recycle all", "全部回收"}),
            Map.entry("cancel", new String[] {"Cancel", "取消"}),
            Map.entry("nothing", new String[] {"Put something in the bin first", "先把东西放进回收栏"}),
            Map.entry("head", new String[] {"Head", "头"}),
            Map.entry("chest", new String[] {"Chest", "胸"}),
            Map.entry("left_arm", new String[] {"Left arm", "左臂"}),
            Map.entry("right_arm", new String[] {"Right arm", "右臂"}),
            Map.entry("left_leg", new String[] {"Left leg", "左腿"}),
            Map.entry("right_leg", new String[] {"Right leg", "右腿"}),
            Map.entry("dropped", new String[] {"%s on %s", "%s 用在 %s"}),
            Map.entry("binned", new String[] {"%s into the bin", "%s 放进回收栏"}));

    private final Mode mode;
    // State kept across init() (resizes).
    private int tab;
    @Nullable
    private Offer selected = OFFERS.get(0);
    private long quantity = 1;
    private long balance = 1234;
    private final List<ItemStack> inventory = fakeInventory();
    private final Set<Integer> bin = new LinkedHashSet<>();
    private final List<TextBlock.Line> log = new ArrayList<>();

    // Widgets of the current layout.
    private CountingLabel balanceLabel;
    private ScrollList<Offer> list;
    private ScrollList<Offer> plainList;
    private TextBlock details;
    private NumberInput amount;
    private UiButton buy;
    private Rect detailIcon = new Rect(0, 0, 0, 0);
    private Rect figure = new Rect(0, 0, 0, 0);
    private ItemGrid inventoryGrid;
    private ItemGrid binGrid;
    private TextBlock events;

    public UiGallery(Mode mode) {
        super(Component.literal(t(mode == Mode.DRAG ? "drag" : "shop")));
        this.mode = mode;
    }

    static boolean chinese() {
        return Minecraft.getInstance().getLanguageManager().getSelected().startsWith("zh");
    }

    static String t(String key) {
        String[] both = TEXT.get(key);
        return both == null ? key : both[chinese() ? 1 : 0];
    }

    static Component c(String key, Object... args) {
        return Component.literal(String.format(t(key), args));
    }

    private static List<ItemStack> fakeInventory() {
        List<ItemStack> inv = new ArrayList<>();
        for (int i = 0; i < 36; i++) inv.add(ItemStack.EMPTY);
        inv.set(0, new ItemStack(Items.IRON_SWORD));
        inv.set(1, new ItemStack(Items.PAPER, 8));
        inv.set(2, new ItemStack(Items.STICK, 3));
        inv.set(3, new ItemStack(Items.BREAD, 5));
        inv.set(4, new ItemStack(Items.HONEY_BOTTLE, 2));
        inv.set(9, new ItemStack(Items.IRON_INGOT, 12));
        inv.set(10, new ItemStack(Items.COBBLESTONE, 64));
        inv.set(11, new ItemStack(Items.CHEST));
        inv.set(12, new ItemStack(Items.TORCH, 16));
        inv.set(13, new ItemStack(Items.ROTTEN_FLESH, 7));
        inv.set(18, new ItemStack(Items.GOLD_NUGGET, 23));
        inv.set(20, new ItemStack(Items.STRING, 6));
        inv.set(27, new ItemStack(Items.BONE, 4));
        return inv;
    }

    // --- layout

    @Override
    protected void init() {
        if (mode == Mode.SKINS) {
            initSkins();
            return;
        }
        UiSkin skin = UiSkin.get();
        int w = Math.min(width - 16, mode == Mode.SHOP ? 400 : 360);
        int h = Math.min(height - 16, mode == Mode.SHOP ? 280 : 260);
        Panel panel = addPanel(new Panel(Rect.centred(width, height, w, h), getTitle()).titleReserve(mode == Mode.SHOP ? 70 : 0));
        addRenderableWidget(UiButton.close(panel, this::onClose));
        if (mode == Mode.SHOP) initShop(panel, skin);
        else initDrag(panel, skin);
    }

    private void initSkins() {
        Rect all = Rect.centred(width, height, Math.min(width - 16, 400), Math.min(height - 16, 200));
        Panel plain = addPanel(new Panel(all.left(all.width() / 2 - 2), Component.literal(Skins.DEFAULT.toString())));
        fillSkinPanel(plain);
        plainList = list;
        Panel loud = addPanel(new Panel(all.right(all.width() / 2 - 2), Component.literal(LOUD.toString())).skin(LOUD));
        try (UiSkin.Scope in = building(loud)) {
            fillSkinPanel(loud);
        }
    }

    private void fillSkinPanel(Panel panel) {
        UiSkin skin = UiSkin.get();
        addRenderableWidget(UiButton.close(panel, this::onClose));
        Rect body = panel.content();
        addRenderableWidget(new TabBar(body.top(skin.metric(UiSkin.TAB_HEIGHT)))).tabs(List.of(c("tab0"), c("tab1"), c("tab2")));
        Rect foot = body.bottom(skin.buttonHeight());
        amount = addRenderableWidget(new NumberInput(foot.left(60), 1, 64, 3));
        addRenderableWidget(new UiButton(foot.withoutLeft(64), c("buy"), b -> {}));
        Rect grid = body.withoutBottom(skin.buttonHeight() + skin.gap()).bottom(skin.slotSize());
        addRenderableWidget(new ItemGrid(grid.x(), grid.y(), 6, 1, inventory::get));
        Rect rest = body.withoutTop(skin.metric(UiSkin.TAB_HEIGHT)).withoutBottom(skin.buttonHeight() + skin.slotSize() + 2 * skin.gap());
        list = addRenderableWidget(new ScrollList<Offer>(rest)).columns(List.of(
                ScrollList.Column.icon(o -> UiIcon.item(o.stack())),
                ScrollList.Column.text(c("item"), 1, o -> o.stack().getHoverName()),
                ScrollList.Column.fixed(c("price"), 36, UiDraw.Align.RIGHT, o -> Component.literal(String.valueOf(o.price())))))
                .header(true).rows(OFFERS).select(OFFERS.get(0))
                .tooltip(o -> List.of(o.stack().getHoverName(), c("n_left", o.left())));
    }

    private void initShop(Panel panel, UiSkin skin) {
        Rect bar = panel.titleBarRect();
        balanceLabel = addRenderableWidget(new CountingLabel(new Rect(bar.right() - 4 - skin.metric(UiSkin.CLOSE_SIZE) - 6 - 70, bar.y(), 70, bar.height()),
                v -> Component.literal(v + " C").withColor(skin.colour(UiSkin.PRICE))).icon(UiIcon.item(new ItemStack(Items.GOLD_NUGGET))));
        balanceLabel.set(balance);

        Rect body = panel.content();
        TabBar tabs = addRenderableWidget(new TabBar(body.top(skin.metric(UiSkin.TAB_HEIGHT))));
        List<Component> names = new ArrayList<>();
        for (int i = 0; i < 6; i++) names.add(Component.literal(t("tab" + i)));
        tabs.tabs(names).select(tab).onSelect(i -> {
            tab = i;
            refreshList();
        });

        Rect rest = body.withoutTop(skin.metric(UiSkin.TAB_HEIGHT));
        int leftWidth = Math.max(150, rest.width() * 58 / 100);
        Rect listBox = rest.left(leftWidth);
        Rect detailBox = rest.withoutLeft(leftWidth + skin.gap());
        addDrawn((g, mx, my, pt) -> {
            UiDraw.inset(g, listBox);
            UiDraw.inset(g, detailBox);
            if (selected != null) {
                drawLargeSlot(g, detailIcon, selected.stack());
                Rect name = new Rect(detailIcon.right() + skin.gap(), detailIcon.y(), detailBox.right() - detailIcon.right() - 2 * skin.gap(), detailIcon.height());
                UiDraw.textIn(g, selected.stack().getHoverName(), name, skin.colour(UiSkin.TITLE));
            }
        });

        list = addRenderableWidget(new ScrollList<Offer>(listBox.inset(3)))
                .columns(List.of(
                        ScrollList.Column.icon(o -> UiIcon.item(o.stack())),
                        ScrollList.Column.text(Component.literal(t("item")), 1, o -> o.stack().getHoverName()),
                        ScrollList.Column.custom(Component.literal(t("price")), 44, 0, (g, o, cell, state) -> {
                            String key = state.dimmed() ? UiSkin.MUTED : "short".equals(o.reason()) ? UiSkin.PRICE_SHORT : UiSkin.PRICE;
                            return UiDraw.textIn(g, Component.literal(String.valueOf(o.price())), cell.inset(2, 0), skin.colour(key), UiDraw.Align.RIGHT);
                        }),
                        ScrollList.Column.custom(Component.literal(t("left")), 42, 0, (g, o, cell, state) -> {
                            Component text = o.left() < 0 ? Component.literal(t("no_limit")) : c("n_left", o.left());
                            String key = o.left() == 0 ? UiSkin.LIMIT_OUT : o.left() < 0 ? UiSkin.MUTED : UiSkin.LIMIT;
                            return UiDraw.textIn(g, text, cell.inset(2, 0), skin.colour(key), UiDraw.Align.RIGHT);
                        })))
                .dimmed(o -> o.reason() != null && !"short".equals(o.reason()))
                .tooltip(o -> o.reason() == null ? List.of() : List.of(Component.literal(t(o.reason())).withColor(skin.colour(UiSkin.NEGATIVE))))
                .emptyText(Component.literal(t("empty")))
                .onSelect(o -> {
                    selected = o;
                    quantity = 1;
                    amount.value(1);
                    updateDetails();
                });
        refreshList();

        Rect inner = detailBox.inset(skin.padding() / 2 + 2);
        detailIcon = inner.top(26).left(26);
        Rect footer = inner.bottom(skin.buttonHeight() * 2 + skin.gap() + skin.metric(UiSkin.PROGRESS_HEIGHT) + skin.gap());
        details = addRenderableWidget(new TextBlock(inner.withoutTop(30).withoutBottom(footer.height() + skin.gap())));
        ProgressBar allowance = addRenderableWidget(new ProgressBar(footer.top(skin.metric(UiSkin.PROGRESS_HEIGHT))))
                .tooltip(List.of(Component.literal(t("allowance"))));
        allowance.value(0.64);
        Rect row = footer.withoutTop(skin.metric(UiSkin.PROGRESS_HEIGHT) + skin.gap()).top(skin.buttonHeight());
        amount = addRenderableWidget(new NumberInput(row, 1, 64, quantity)).onChange(v -> {
            quantity = v;
            updateDetails();
        });
        buy = addRenderableWidget(new UiButton(footer.bottom(skin.buttonHeight()), Component.literal(t("buy")), b -> {
            if (selected == null) return;
            balance -= selected.price() * quantity;
            balanceLabel.set(balance);
        }));
        updateDetails();
    }

    private void refreshList() {
        List<Offer> rows = new ArrayList<>();
        for (Offer o : OFFERS) if (tab == 0 || o.category() == tab) rows.add(o);
        list.rows(rows);
        list.select(selected);
    }

    private void updateDetails() {
        UiSkin skin = UiSkin.get();
        List<TextBlock.Line> lines = new ArrayList<>();
        if (selected == null) {
            details.lines(lines);
            return;
        }
        long max = selected.left() < 0 ? 64 : Math.max(1, selected.left());
        amount.range(1, max);
        amount.limitReason(selected.left() >= 0 ? c("n_left", selected.left()) : null);
        lines.add(TextBlock.Line.of(Component.literal(t("you_get")), UiSkin.HEADER));
        ItemStack goods = selected.stack().copyWithCount(selected.stack().getCount() * (int) quantity);
        lines.add(TextBlock.Line.of(UiIcon.item(goods), Component.literal(goods.getCount() + " × ").append(goods.getHoverName())));
        lines.add(TextBlock.Line.gap());
        lines.add(TextBlock.Line.of(Component.literal(t("costs")), UiSkin.HEADER));
        long cost = selected.price() * quantity;
        lines.add(TextBlock.Line.of(UiIcon.item(new ItemStack(Items.GOLD_NUGGET)), Component.literal(cost + " C  (" + String.format(t("have"), balance + " C") + ")"),
                cost > balance ? UiSkin.PRICE_SHORT : UiSkin.PRICE));
        if (selected.reason() != null) {
            lines.add(TextBlock.Line.gap());
            lines.add(TextBlock.Line.of(Component.literal(t(selected.reason())), UiSkin.NEGATIVE));
        }
        details.lines(lines);
        buy.setMessage(quantity > 1 ? Component.literal(t("buy") + " ×" + quantity) : Component.literal(t("buy")));
        buy.enabledUnless(selected.reason() != null ? Component.literal(t(selected.reason())) : cost > balance ? Component.literal(t("short")) : null);
    }

    private void initDrag(Panel panel, UiSkin skin) {
        Rect body = panel.content();
        Rect bottom = body.bottom(ItemGrid.inventoryHeight());
        inventoryGrid = addRenderableWidget(ItemGrid.playerInventory(bottom.x(), bottom.y(), inventory::get))
                .draggable(true)
                .dimmed(bin::contains)
                .onQuickMove(slot -> {
                    if (!bin.contains(slot)) bin.add(slot);
                });
        Rect top = body.withoutBottom(ItemGrid.inventoryHeight() + skin.gap());

        figure = new Rect(top.x() + 4, top.y() + 4, 60, 102);
        addDrawn((g, mx, my, pt) -> drawFigure(g));
        for (Part part : PARTS) {
            Rect r = new Rect(figure.x() + part.x(), figure.y() + part.y(), part.w(), part.h());
            addDropTarget(DropTarget.region(() -> r, drag -> checkPart(drag, part), (drag, rect) ->
                    addLog(c("dropped", drag.stack().getHoverName().getString(), t(part.key())))));
        }

        Rect right = top.withoutLeft(figure.width() + 12);
        Rect binLabel = right.top(10);
        addDrawn((g, mx, my, pt) -> UiDraw.textIn(g, Component.literal(t("bin")), binLabel, skin.colour(UiSkin.HEADER)));
        int columns = Math.min(8, Math.max(4, right.width() / skin.slotSize()));
        binGrid = addRenderableWidget(new ItemGrid(right.x(), binLabel.bottom(), columns, 2, cell -> ItemStack.EMPTY));
        binGrid.items(cell -> {
            List<Integer> slots = new ArrayList<>(bin);
            return cell < slots.size() ? inventory.get(slots.get(cell)) : ItemStack.EMPTY;
        }).slots(cell -> {
            List<Integer> slots = new ArrayList<>(bin);
            return cell < slots.size() ? slots.get(cell) : -1;
        }).onClick(bin::remove).acceptDrops(drag -> {
            if (drag.source() == binGrid) return DropCheck.IGNORE;
            if (bin.contains(drag.slot())) return DropCheck.deny(Component.literal(t("already")));
            if (drag.stack().is(Items.CHEST)) return DropCheck.deny(Component.literal(t("holds_items")));
            return DropCheck.OK;
        }, (drag, slot) -> {
            bin.add(drag.slot());
            addLog(c("binned", drag.stack().getHoverName().getString()));
        });
        addDropTarget(binGrid);

        int y = binGrid.getBottom() + skin.gap();
        Rect bars = new Rect(right.x(), y, right.width(), skin.metric(UiSkin.PROGRESS_HEIGHT));
        addRenderableWidget(new ProgressBar(bars)).tooltip(List.of(Component.literal(t("treating")))).value(0.6);
        y = bars.bottom() + skin.gap();
        int half = (right.width() - skin.gap()) / 2;
        addRenderableWidget(new UiButton(new Rect(right.x(), y, half, skin.buttonHeight()), Component.literal(t("confirm")), b -> {
            bin.clear();
            addLog(Component.literal(t("confirm")));
        })).enabledUnless(bin.isEmpty() ? Component.literal(t("nothing")) : null);
        addRenderableWidget(new UiButton(new Rect(right.x() + half + skin.gap(), y, half, skin.buttonHeight()), Component.literal(t("cancel")), b -> bin.clear()));
        y += skin.buttonHeight() + skin.gap();
        events = addRenderableWidget(new TextBlock(new Rect(right.x(), y, right.width(), Math.max(0, top.bottom() - y))));
        events.lines(log);
    }

    private DropCheck checkPart(UiDrag drag, Part part) {
        boolean bandage = drag.stack().is(Items.PAPER), splint = drag.stack().is(Items.STICK), honey = drag.stack().is(Items.HONEY_BOTTLE);
        if (!bandage && !splint && !honey) return DropCheck.deny(Component.literal(t("not_medicine")));
        if (honey) return part.key().equals("head") ? DropCheck.OK : DropCheck.deny(Component.literal(t("not_medicine")));
        if (bandage) return part.key().endsWith("arm") || part.key().equals("chest") ? DropCheck.OK : DropCheck.deny(Component.literal(t("no_bleeding")));
        return part.key().endsWith("leg") ? DropCheck.OK : DropCheck.deny(Component.literal(t("not_broken")));
    }

    private void addLog(Component line) {
        log.add(0, TextBlock.Line.of(line, UiSkin.BODY));
        while (log.size() > 8) log.remove(log.size() - 1);
        if (events != null) events.lines(log);
    }

    private void drawFigure(GuiGraphics g) {
        UiSkin skin = UiSkin.get();
        int[] shades = {0xFF8CD08C, 0xFFE8B34A, 0xFF8CD08C, 0xFFE07060, 0xFF8CD08C, 0xFFE8B34A};
        for (int i = 0; i < PARTS.size(); i++) {
            Part p = PARTS.get(i);
            Rect r = new Rect(figure.x() + p.x(), figure.y() + p.y(), p.w(), p.h());
            UiDraw.fill(g, r, shades[i] & 0x00FFFFFF | 0x90000000);
            UiDraw.outline(g, r, skin.colour(UiSkin.DIVIDER));
        }
    }

    // --- the harness's handles

    /** The first panel's list in SKINS mode ({@link #list} is the second's). */
    @Nullable
    ScrollList<Offer> plainList() {
        return plainList;
    }

    /** The number input: the shop's, or the second panel's in SKINS mode. */
    NumberInput amount() {
        return amount;
    }

    /** The shop's list (null in DRAG mode). */
    @Nullable
    ScrollList<Offer> list() {
        return list;
    }

    @Nullable
    ItemGrid inventoryGrid() {
        return inventoryGrid;
    }

    @Nullable
    ItemGrid binGrid() {
        return binGrid;
    }

    @Nullable
    UiButton buyButton() {
        return buy;
    }

    Rect partRect(String key) {
        for (Part p : PARTS) if (p.key().equals(key)) return new Rect(figure.x() + p.x(), figure.y() + p.y(), p.w(), p.h());
        throw new IllegalArgumentException(key);
    }

    Rect detailIcon() {
        return detailIcon;
    }

    void addToBin(int slot) {
        bin.add(slot);
    }

    void pay(long amount) {
        balance -= amount;
        if (balanceLabel != null) balanceLabel.set(balance);
    }

    static void drawLargeSlot(GuiGraphics g, Rect r, ItemStack stack) {
        UiDraw.sprite(g, UiSprites.SLOT_LARGE, r);
        if (!stack.isEmpty()) g.renderItem(stack, r.x() + (r.width() - 16) / 2, r.y() + (r.height() - 16) / 2);
    }
}

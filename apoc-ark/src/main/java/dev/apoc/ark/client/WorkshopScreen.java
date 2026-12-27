package dev.apoc.ark.client;

import static dev.apoc.ark.cabin.WorkshopMenu.*;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.cabin.Production;
import dev.apoc.ark.cabin.WorkshopMenu;
import dev.apoc.ark.cabin.WorkshopPlans;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Items;
import dev.apoc.ui.client.UiButton;
import dev.apoc.ui.client.UiDraw;
import dev.apoc.ui.client.UiHost;
import dev.apoc.ui.client.UiLayer;
import dev.apoc.ui.client.UiSprites;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

public final class WorkshopScreen extends AbstractContainerScreen<WorkshopMenu> implements UiHost {
    private static final int IVORY = 0xfff5edd8, CYAN = 0xff8af4dd, GOLD = 0xfff1c483, SHADE = 0xff172c33;
    private final UiLayer ui = new UiLayer();
    private enum Page { RUN, SELECT_PRODUCT, BILL }
    private final Inventory inventory;
    private final Map<Choice, ItemStack> samples = new HashMap<>();
    private final UiButton[] tabs = new UiButton[3], options = new UiButton[4];
    private UiButton upgrade, previous, next, back, buy, pick, limit, feed, pause, take;
    private Page page = Page.RUN;
    private int slot, offset;

    public WorkshopScreen(WorkshopMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        inventory = inv;
        imageWidth = 312;
        imageHeight = 226;
    }

    @Override public UiLayer ui() { return ui; }

    private static Component tr(String name, Object... args) {
        return Component.translatable("apoc_ark.workshop." + name, args);
    }

    private boolean repair() { return menu.sheet.tier() == 0; }
    private int value(int key) { return menu.read(slot, key); }
    private void send(int action) { minecraft.gameMode.handleInventoryButtonClick(menu.containerId, action); }

    private UiButton button(int x, int y, int width, Component label, Runnable action) {
        return addRenderableWidget(new UiButton(leftPos + x, topPos + y, width, 18, label, b -> action.run()));
    }

    private UiButton action(int x, int width, Component text, int command) {
        return button(x, 90, width, text, () -> send(slot * STRIDE + command));
    }

    @Override protected void init() {
        super.init();
        if (repair()) {
            button(106, 107, 100, tr("anvil"), () -> send(ANVIL));
            return;
        }
        for (int i = 0; i < tabs.length; i++) {
            int n = i;
            tabs[i] = button(10 + 73 * i, 23, 69, tr("slot", i + 1), () -> slot = n);
        }
        upgrade = button(229, 23, 73, tr("upgrade"), () -> page = Page.BILL);
        pick = button(10, 90, 60, tr("choose"), () -> {
            offset = 0;
            page = Page.SELECT_PRODUCT;
        });
        limit = action(73, 54, tr("target", 0), LIMIT);
        feed = action(130, 66, tr("feed", fuel().getDescription()), FEED);
        pause = action(199, 44, tr("pause"), PAUSE);
        take = action(246, 56, tr("take"), TAKE);
        for (int i = 0; i < options.length; i++) {
            int n = i;
            options[i] = button(226, 26 + i * 20, 72, tr("choose"), () -> {
                send(slot * STRIDE + SELECT + offset + n);
                page = Page.RUN;
            });
        }
        previous = button(10, 111, 45, Component.literal("◀"), () -> offset -= 4);
        next = button(96, 111, 45, Component.literal("▶"), () -> offset += 4);
        buy = button(10, 111, 165, tr("confirm"), () -> send(UPGRADE));
        back = button(230, 111, 72, tr("back"), () -> page = Page.RUN);
        controls();
    }

    private net.minecraft.world.item.Item fuel() { return menu.sheet.ammo() ? Items.COPPER_INGOT : Items.COAL; }

    private ItemStack sample(Choice choice) {
        return samples.computeIfAbsent(choice, c -> c.available() ? WorkshopPlans.sample(menu.sheet.ammo(), c.id()) : ItemStack.EMPTY);
    }

    private Component name(Choice c) {
        if (c == null) return tr("idle");
        return c.label().isBlank() ? sample(c).getHoverName() : Component.literal(c.label());
    }

    private static Component blueprint(Choice choice) {
        var id = net.minecraft.resources.ResourceLocation.parse(choice.blueprint());
        return Component.translatableWithFallback("apoc_ark.workshop." + id.getPath(), id.toString());
    }

    private void controls() {
        boolean run = page == Page.RUN, choose = page == Page.SELECT_PRODUCT;
        for (int i = 0; i < 3; i++) {
            var tab = tabs[i].enable();
            tab.visible = run;
            if (i >= menu.sheet.slots()) {
                tab.setMessage(tr("locked_slot", 1 + i * 2));
                tab.active = false;
            } else {
                tab.setMessage(tr("slot", i + 1));
                tab.tooltip(name(menu.selected(i)));
            }
        }
        upgrade.visible = run;
        upgrade.active = !menu.sheet.bill().isEmpty();
        upgrade.setMessage(tr(menu.sheet.tier() == 5 ? "max" : "upgrade"));
        pick.visible = limit.visible = feed.visible = pause.visible = take.visible = run;
        previous.visible = next.visible = choose;
        previous.active = offset > 0;
        next.active = offset + 4 < menu.sheet.choices().size();
        for (int i = 0; i < options.length; i++) {
            var b = options[i].enable();
            b.visible = choose && i + offset < menu.sheet.choices().size();
            if (!b.visible) continue;
            var choice = menu.sheet.choices().get(i + offset);
            b.setMessage(tr("choose"));
            if (!choice.available()) b.disable(tr("missing")).setMessage(tr("missing"));
            else if (choice.level() > menu.sheet.tier()) b.disable(tr("upgrade")).setMessage(tr("locked_slot", choice.level()));
            else if (!choice.learned() && !choice.blueprint().isEmpty()) b.disable(tr("research", blueprint(choice))).setMessage(tr("blueprint"));
            else if (choice == menu.selected(slot)) b.disable(name(choice)).setMessage(tr("current"));
            else if (value(STOCK) > 0) b.disable(tr("empty_first")).setMessage(tr("collect_first"));
            else b.tooltip(name(choice), tr("reset"));
        }
        back.visible = !run;
        buy.visible = page == Page.BILL;
        if (buy.visible) {
            buy.enable();
            for (var entry : menu.sheet.bill().entrySet())
                if (Production.held(inventory, entry.getKey()) < entry.getValue()) buy.disable(tr("short"));
        }
        if (!run) return;
        boolean active = value(MISSING) == 0;
        limit.active = pause.active = active;
        limit.setMessage(tr("target", value(TARGET)));
        limit.tooltip(tr("adjust"));
        pause.setMessage(tr(value(STOP) == 1 ? "resume" : "pause"));
        take.active = value(STOCK) > 0;
        feed.enable();
        if (!active || value(FUEL) >= Production.CAP || !inventory.contains(new ItemStack(fuel())))
            feed.disable(tr("boost", fuel().getDescription(), Production.FAST));
        else feed.tooltip(tr("boost", fuel().getDescription(), Production.FAST));
    }

    @Override public void render(GuiGraphics g, int mx, int my, float pt) {
        if (!repair()) controls();
        super.render(g, mx, my, pt);
        if (menu.getCarried().isEmpty() && hoveredSlot != null && hoveredSlot.hasItem())
            ui.itemTooltip(hoveredSlot.getItem(), List.of());
        ui.render(g, mx, my);
    }

    @Override protected void renderBg(GuiGraphics g, float pt, int mx, int my) {
        int x = leftPos, y = topPos;
        g.fill(x, y, x + imageWidth, y + imageHeight, 0xff253d43);
        g.renderOutline(x, y, imageWidth, imageHeight, 0xffcbad7b);
        if (!repair() && page == Page.RUN) {
            g.fill(x + 10 + slot * 73, y + 41, x + 79 + slot * 73, y + 43, CYAN);
            g.fill(x + 10, y + 45, x + 302, y + 86, SHADE);
        } else g.fill(x + 10, y + 22, x + 302, y + 106, SHADE);
        g.fill(x + 10, y + 134, x + 302, y + 135, 0xff647272);
        for (var s : menu.slots) {
            if (repair() && s.getContainerSlot() == value(ELAPSED))
                g.fill(x + s.x - 2, y + s.y - 2, x + s.x + 18, y + s.y + 18, CYAN);
            UiDraw.sprite(g, s == hoveredSlot ? UiSprites.SLOT_HOVER : UiSprites.SLOT, x + s.x - 1, y + s.y - 1, 18, 18);
        }
    }

    private void label(GuiGraphics g, Component text, int x, int y, int width, int color) {
        g.drawString(font, font.substrByWidth(text, width).getString(), x, y, color, false);
    }

    @Override protected void renderLabels(GuiGraphics g, int mx, int my) {
        label(g, title, 12, 8, 198, IVORY);
        int stock = value(STOCK), target = value(TARGET), elapsed = value(ELAPSED);
        if (repair()) {
            ItemStack piece = menu.slots.get(27 + elapsed).getItem();
            g.renderItem(piece, 17, 29);
            label(g, stock < 0 ? tr("insert") : piece.getHoverName(), 40, 33, 243, CYAN);
            if (stock >= 0) {
                label(g, tr("wear", stock / 10.0, target / 10.0), 17, 50, 274, IVORY);
                bar(g, stock, 1000, target);
            } else label(g, tr("tools"), 17, 51, 275, IVORY);
            label(g, tr("apply"), 17, 89, 276, GOLD);
            return;
        }
        label(g, tr("tier", menu.sheet.tier(), menu.sheet.slots()), 216, 8, 87, GOLD);
        if (page == Page.BILL) {
            bill(g);
            return;
        }
        if (page == Page.SELECT_PRODUCT) {
            catalog(g);
            return;
        }
        var p = menu.selected(slot);
        if (p == null) {
            label(g, tr("assign"), 17, 61, 275, CYAN);
        } else {
            int fuel = value(FUEL), rate = fuel > 0 ? Production.FAST : 1;
            boolean missing = value(MISSING) == 1;
            Component state = missing ? tr("missing") : value(STOP) == 1 ? tr("paused")
                    : stock >= target ? tr("full") : tr("eta", (p.seconds() - elapsed + rate - 1) / rate);
            g.renderItem(sample(p), 15, 50);
            label(g, name(p), 36, 52, 100, IVORY);
            label(g, tr("stock", stock, target), 136, 52, 88, CYAN);
            label(g, state, 228, 52, 71, GOLD);
            label(g, tr("rate", p.batch(), (p.seconds() + rate - 1) / rate), 36, 65, 134, IVORY);
            label(g, tr("charges", fuel, Production.CAP), 180, 65, 110, GOLD);
            bar(g, missing ? 0 : stock >= target ? p.seconds() : elapsed, p.seconds(), p.seconds());
        }
        for (int i = 0; i < menu.sheet.slots(); i++) {
            var choice = menu.selected(i);
            int x = 13 + i * 98;
            if (choice != null) g.renderItem(sample(choice), x, 113);
            label(g, choice == null ? tr("idle") : Component.literal(menu.read(i, STOCK) + " / " + menu.read(i, TARGET)),
                    x + 20, 117, 72, i == slot ? CYAN : IVORY);
        }
    }

    private void catalog(GuiGraphics g) {
        var choices = menu.sheet.choices();
        for (int i = 0; i < 4 && i + offset < choices.size(); i++) {
            var c = choices.get(i + offset);
            int y = 27 + i * 20;
            g.renderItem(sample(c), 14, y);
            label(g, name(c), 34, y + 4, 80, c.unlocked(menu.sheet.tier()) ? IVORY : GOLD);
            label(g, tr("preview", c.batch(), c.seconds(), c.capacity()), 116, y + 4, 109, CYAN);
        }
        label(g, Component.literal((offset / 4 + 1) + " / " + ((choices.size() + 3) / 4)), 61, 116, 35, IVORY);
        label(g, tr("slot", slot + 1), 156, 116, 65, GOLD);
    }

    private void bill(GuiGraphics g) {
        int tier = menu.sheet.tier() + 1;
        label(g, tr("upgrade_to", tier, (tier + 1) / 2), 15, 28, 280, GOLD);
        int i = 0;
        for (var entry : menu.sheet.bill().entrySet()) {
            int have = Production.held(inventory, entry.getKey());
            int x = 15 + (i % 2) * 143, y = 44 + (i / 2) * 19;
            var stack = new ItemStack(BuiltInRegistries.ITEM.get(entry.getKey()));
            g.renderItem(stack, x, y);
            label(g, stack.isEmpty() ? Component.literal(entry.getKey().toString()) : stack.getHoverName(), x + 18, y + 4, 72, IVORY);
            label(g, Component.literal(have + "/" + entry.getValue()), x + 92, y + 4, 47, have < entry.getValue() ? GOLD : CYAN);
            i++;
        }
    }

    private void bar(GuiGraphics g, int progress, int max, int ceiling) {
        g.fill(16, 77, 296, 82, 0xff0c1c21);
        g.fill(16, 77, 16 + 280 * ceiling / max, 82, 0xff43666a);
        g.fill(16, 77, 16 + 280 * Math.min(progress, max) / max, 82, CYAN);
    }

    @EventBusSubscriber(modid = ApocArk.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    static final class Register {
        @SubscribeEvent static void screens(RegisterMenuScreensEvent event) {
            event.register(WorkshopMenu.TYPE.get(), WorkshopScreen::new);
        }
    }
}

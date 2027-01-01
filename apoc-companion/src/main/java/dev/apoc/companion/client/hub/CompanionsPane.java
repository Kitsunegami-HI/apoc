package dev.apoc.companion.client.hub;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Outfit;
import dev.apoc.companion.hub.HubActions;
import dev.apoc.companion.hub.HubView;
import dev.apoc.companion.hub.HubPayloads;
import dev.apoc.ui.client.Rect;
import dev.apoc.ui.client.ScrollList;
import dev.apoc.ui.client.UiButton;
import dev.apoc.ui.client.UiDraw;
import dev.apoc.ui.client.UiLayer;
import dev.apoc.ui.client.UiSkin;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.Entity;

/**
 * The companions tab: the player's companions, listed on the left, the one picked on the right: her figure where his
 * client has her (a plain card otherwise), her name and specialty, how she is and her health, on duty or off, what she
 * holds and what kind of gun it is, the rounds in it and those she carries for it, the medicine she carries, where she is
 * (with him, so far that way, in another dimension, or where she was last seen), her order and what she wears; waiting to
 * be rescued, what that means; in the infirmary, her revival fee; resting, how long is left. Buttons: her outfits, to pick
 * one from, on or off duty, her equipment screen when she is near; giving up her rescue (while she waits for it) and paying her revival
 * fee (while she lies in the infirmary for it, and he can pay), each greyed with why otherwise. Under the list, her journal
 * ({@link BondPage}) and her skills ({@link SkillPage}).
 */
final class CompanionsPane {
    private static final int LINE = 10;

    private final HubScreen screen;
    private @Nullable UUID selected;
    private @Nullable ScrollList<HubView.Mate> list;
    private @Nullable UiButton outfit, duty, equipment, giveUp, revive;
    private @Nullable Rect figure, info, empty;
    private final RecallQuestion recall = new RecallQuestion();
    private boolean journal, reserve;
    private @Nullable BondPage page;
    /** Her skills in the place of her figure and the rest, as the journal is (one of them at a time). */
    private boolean skills;
    private @Nullable SkillPage skillPage;

    CompanionsPane(HubScreen screen) {
        this.screen = screen;
    }

    void layout(Rect area) {
        UiSkin skin = UiSkin.get();
        int bh = skin.buttonHeight(), gap = skin.gap();
        HubView v = HubClient.view();
        list = null;
        page = null;
        skillPage = null;
        outfit = duty = equipment = giveUp = revive = null;
        figure = info = null;
        recall.drop();
        empty = area;
        if (v == null || v.mates().isEmpty()) {
            screen.draw((g, mouseX, mouseY, partialTick) -> drawEmpty(g));
            return;
        }
        empty = null;
        int listWidth = Math.max(70, Math.min(110, area.width() / 3));
        Rect left = area.left(listWidth), right = area.withoutLeft(listWidth + gap);
        reserve = dev.apoc.companion.character.Reserves.is(v.mates().stream().filter(m -> m.id().equals(selected))
                .findFirst().orElse(v.mates().getFirst()).who());
        if (reserve) journal = false;
        if (!reserve && HubClient.book() != null) {
            screen.add(new UiButton(left.bottom(bh), Component.translatable(journal ? "apoc_companion.bond.back" : "apoc_companion.bond.open"), b -> {
                journal = !journal;
                skills = false;
                screen.outfits().shut();
                screen.relayout();
            }));
            left = left.withoutBottom(bh + gap);
        }
        if (HubClient.skills() != null) {
            screen.add(new UiButton(left.bottom(bh), Component.translatable(skills ? "apoc_companion.bond.back" : "apoc_companion.skills.open"), b -> {
                skills = !skills;
                journal = false;
                screen.outfits().shut();
                screen.relayout();
            }));
            left = left.withoutBottom(bh + gap);
        }
        list = screen.add(new ScrollList<HubView.Mate>(left).header(false)
                .columns(List.of(ScrollList.Column.text(Component.empty(), 1, CompanionsPane::listName)))
                .dimmed(m -> !m.onDuty() && !m.visit().present() || m.state() == HubView.State.AWAY)
                .onSelect(m -> {
                    if (!m.id().equals(selected)) recall.drop();
                    selected = m.id();
                    screen.outfits().shut();
                    refresh();
                }));
        Rect later = right.bottom(bh), now = right.withoutBottom(bh + gap).bottom(bh);
        Rect top = right.withoutBottom(2 * (bh + gap));
        figure = top.left(Math.min(64, top.width() / 3));
        info = top.withoutLeft(figure.width() + gap);
        Rect[] three = SquadPane.row(now, 3, gap), two = SquadPane.row(later, 2, gap);
        // Where it opens upwards, beside her figure, so she is seen.
        int above = info.x();
        outfit = screen.add(new UiButton(three[0], Component.translatable("apoc_companion.outfit"), b -> {
            HubView.Mate m = mate();
            if (m == null) return;
            CompanionEntity her = seen(m);
            screen.outfits().toggle(three[0], above, her != null ? her.character() : ApocCompanion.id(m.who()), () -> worn(m), o -> HubClient.wear(m.id(), o));
        })
                .tooltip(Component.translatable("apoc_companion.outfit.tooltip")));
        duty = screen.add(new UiButton(three[1], Component.translatable("apoc_companion.hub.duty.on"), b -> {
            HubView.Mate m = mate();
            if (m != null) recall.press(m);
            refresh();
        }));
        equipment = screen.add(new UiButton(three[2], Component.translatable("apoc_companion.hub.equipment"), b -> act(HubActions.Kind.EQUIPMENT)));
        giveUp = screen.add(new UiButton(two[0], Component.translatable("apoc_companion.hub.give_up"), b -> nurse())
                .tooltip(Component.translatable("apoc_companion.hub.give_up.desc")));
        revive = screen.add(new UiButton(two[1], Component.translatable("apoc_companion.hub.revive"), b -> pay())
                .tooltip(Component.translatable("apoc_companion.hub.revive.desc")));
        if (journal && HubClient.book() != null) page = new BondPage(screen, top);
        else if (skills && HubClient.skills() != null) skillPage = new SkillPage(screen, top);
        else screen.draw(this::drawDetail);
        update();
    }

    private long paying, amount, opened;
    private void pay() {
        var m = mate();
        if (m == null) return;
        if (!m.visit().available()) {
            act(HubActions.Kind.REVIVE);
            return;
        }
        long now = net.minecraft.Util.getMillis();
        if (paying != m.visit().episode() || amount != m.fee() || now - opened > 6000) {
            paying = m.visit().episode();
            amount = m.fee();
            opened = now;
            HubClient.notice(new HubPayloads.Notice(false, care("confirm", amount, HubText.clock(m.restLeft()))));
        } else if (now - opened >= 400) {
            HubClient.visit(HubActions.Kind.EXPEDITE, m, amount);
            paying = 0;
        }
        refresh();
    }

    private void nurse() {
        var m = mate();
        if (m == null) return;
        if (!m.visit().available()) act(HubActions.Kind.GIVE_UP);
        else HubClient.visit(HubActions.Kind.NURSE, m, 2L * m.visit().stage() + (m.visit().attending() ? 1 : 0));
    }

    private static Component care(String key, Object... args) {
        return Component.translatable("apoc_companion.care." + key, args);
    }

    private void act(HubActions.Kind kind) {
        HubView.Mate m = mate();
        if (m != null) HubClient.act(kind, m.id());
    }

    /** The server sent a new view: the list, the pick kept by who she is (the first if none), the buttons. */
    void update() {
        HubView v = HubClient.view();
        if (list == null) {
            // Companions came (or went) since this was laid out: lay it out again.
            if (v != null && !v.mates().isEmpty()) screen.relayout();
            return;
        }
        if (v == null || v.mates().isEmpty()) {
            screen.relayout();
            return;
        }
        list.rows(v.mates());
        HubView.Mate pick = list.rows().stream().filter(m -> m.id().equals(selected)).findFirst().orElse(list.rows().getFirst());
        list.select(pick);
        if (!pick.id().equals(selected)) {
            screen.outfits().shut();
            recall.drop();
        }
        selected = pick.id();
        refresh();
    }

    /** What {@code m} wears as the last view has it. */
    private static Outfit worn(HubView.Mate m) {
        HubView v = HubClient.view();
        return v == null ? m.outfit() : v.mate(m.id()).orElse(m).outfit();
    }

    private @Nullable HubView.Mate mate() {
        return list == null ? null : list.selected();
    }

    private void refresh() {
        HubView.Mate m = mate();
        HubView v = HubClient.view();
        if (m == null || v == null || outfit == null || duty == null || equipment == null || giveUp == null || revive == null) return;
        if (reserve != dev.apoc.companion.character.Reserves.is(m.who())) {
            screen.relayout();
            return;
        }
        if (page != null) page.update(m);
        if (skillPage != null) skillPage.update(m);
        Component cannot = m.state() == HubView.State.RESTING ? Component.translatable("apoc_companion.duty.resting", m.name(), HubText.clock(m.restLeft()))
                : !m.canAct() ? Component.translatable(m.state() == HubView.State.AWAY ? "apoc_companion.duty.away" : "apoc_companion.duty.cannot_act", m.name())
                : null;
        if (paying != m.visit().episode() || amount != m.fee() || net.minecraft.Util.getMillis() - opened > 6000) paying = 0;
        if (m.visit().available()) {
            var visit = m.visit();
            giveUp.setMessage(care(visit.attending() ? "pause" : "stage." + visit.stage()));
            giveUp.tooltip(care("hint." + visit.stage()));
            giveUp.enabledUnless(!visit.present() ? care("first_bed") : !visit.near() ? care("closer") : null);
            revive.setMessage(care(paying != 0 ? "confirm_button" : "quick", m.fee()));
            revive.tooltip(care("confirm", m.fee(), HubText.clock(m.restLeft())));
            revive.enabledUnless(m.fee() <= 0 ? care("unavailable") : !m.canPay() ? care("short") : null);
            outfit.enabledUnless(cannot);
            equipment.enabledUnless(m.inReach() ? null : Component.translatable("apoc_companion.hub.equipment.far", m.name()));
            screen.outfits().shut();
            recall.label(duty, m);
            duty.enabledUnless(null);
            return;
        }
        giveUp.setMessage(Component.translatable("apoc_companion.hub.give_up"));
        giveUp.tooltip(Component.translatable("apoc_companion.hub.give_up.desc"));
        revive.setMessage(Component.translatable("apoc_companion.hub.revive"));
        revive.tooltip(Component.translatable("apoc_companion.hub.revive.desc"));
        giveUp.enabledUnless(m.state() == HubView.State.AWAITING ? null : Component.translatable("apoc_companion.hub.give_up.not_awaiting"));
        revive.enabledUnless(m.state() != HubView.State.INFIRMARY ? Component.translatable("apoc_companion.hub.revive.not_dead")
                : m.canPay() ? null : Component.translatable("apoc_companion.hub.revive.poor", m.fee()));
        outfit.enabledUnless(cannot);
        if (cannot != null) screen.outfits().shut();
        recall.label(duty, m, Component.translatable("apoc_companion.hub.duty.desc"));
        boolean recallable = m.state().inRoster() || m.state() == HubView.State.DISTANT;
        duty.enabledUnless(cannot != null && !recallable ? cannot : !m.onDuty() && v.room() == 0 ? Component.translatable("apoc_companion.duty.full", m.name()) : null);
        equipment.enabledUnless(m.inReach() ? null : Component.translatable("apoc_companion.hub.equipment.far", m.name()));
    }

    private static Component listName(HubView.Mate m) {
        if (m.visit().available()) return care(m.visit().present() ? "in_bed" : "off", m.name());
        Component name = dev.apoc.companion.character.Reserves.is(m.who())
                ? dev.apoc.companion.character.Reserves.givenName(m.id()) : m.name();
        return m.onDuty() ? name : Component.translatable("apoc_companion.hub.mate.off", name);
    }

    private void drawEmpty(GuiGraphics g) {
        if (empty == null) return;
        UiSkin skin = UiSkin.get();
        HubView v = HubClient.view();
        Component text = Component.translatable(v == null ? "apoc_companion.hub.loading" : "apoc_companion.hub.mates.none");
        int y = empty.y() + empty.height() / 3;
        for (FormattedCharSequence line : UiDraw.wrap(text, empty.width() - 16)) {
            UiDraw.text(g, line, empty.centreX() - UiDraw.font().width(line) / 2, y, skin.colour(UiSkin.MUTED));
            y += LINE;
        }
    }

    private void drawDetail(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        HubView.Mate m = mate();
        if (m == null || figure == null || info == null) return;
        UiSkin skin = UiSkin.get();
        UiDraw.inset(g, figure);
        CompanionEntity her = seen(m);
        Rect inside = figure.inset(2);
        if (her != null) {
            InventoryScreen.renderEntityInInventoryFollowsMouse(g, inside.x(), inside.y(), inside.right(), inside.bottom(),
                    Math.max(16, her.bed() == null ? inside.height() / 2 : (int)(inside.height() * .45f)),
                    her.bed() == null ? .0625f : .94f - her.getBbHeight() / 2, screen.pointerX(), screen.pointerY(), her);
        } else {
            // A plain card: her name, and that she is not here to see.
            UiDraw.textIn(g, m.name(), new Rect(inside.x(), inside.centreY() - LINE, inside.width(), LINE), skin.colour(UiSkin.TITLE), UiDraw.Align.CENTRE);
            UiDraw.textIn(g, Component.translatable("apoc_companion.hub.mate.unseen"), new Rect(inside.x(), inside.centreY() + 1, inside.width(), LINE),
                    skin.colour(UiSkin.MUTED), UiDraw.Align.CENTRE);
        }
        int y = info.y();
        for (Line line : lines(m)) {
            if (y + LINE > info.bottom()) break;
            Rect box = new Rect(info.x(), y, info.width(), LINE);
            boolean cut = UiDraw.textIn(g, line.text(), box, line.colour());
            if (cut && box.contains(mouseX, mouseY)) {
                UiLayer ui = UiLayer.current();
                if (ui != null) ui.tooltip(line.text());
            }
            y += LINE;
        }
    }

    /** Her, as this client has her: in the player's dimension, near enough to be tracked; null otherwise. */
    private static @Nullable CompanionEntity seen(HubView.Mate m) {
        Minecraft mc = Minecraft.getInstance();
        if (m.entity() < 0 || mc.level == null) return null;
        Entity e = mc.level.getEntity(m.entity());
        return e instanceof CompanionEntity her && her.getUUID().equals(m.id()) ? her : null;
    }

    private record Line(Component text, int colour) {}

    /** What is said of her beside her figure. */
    private static List<Line> lines(HubView.Mate m) {
        UiSkin skin = UiSkin.get();
        int body = skin.colour(UiSkin.BODY);
        List<Line> out = new ArrayList<>();
        Component name = m.specialty().isEmpty() || dev.apoc.companion.character.Reserves.is(m.who()) ? m.name()
                : Component.translatable("apoc_companion.hub.mate.title", m.name(), Component.translatable("apoc_companion.hub.specialty." + m.specialty()));
        out.add(new Line(name, skin.colour(UiSkin.TITLE)));
        Component state = m.health() < 0 ? HubText.state(m.state(), false)
                : Component.translatable("apoc_companion.hub.mate.state_health", HubText.state(m.state(), false), HubText.health(m.health()));
        out.add(new Line(Component.translatable("apoc_companion.hub.mate.state", state), HubText.stateColour(m.state())));
        switch (m.state()) {
            case AWAITING -> out.add(new Line(Component.translatable("apoc_companion.hub.mate.awaiting"), skin.colour(UiSkin.WARNING)));
            case INFIRMARY -> out.add(new Line(Component.translatable("apoc_companion.hub.mate.fee", m.fee()), m.canPay() ? body : skin.colour(UiSkin.NEGATIVE)));
            case RESTING -> out.add(new Line(Component.translatable("apoc_companion.hub.mate.rest", HubText.clock(m.restLeft())), body));
            default -> {}
        }
        if (m.visit().available()) {
            var visit = m.visit();
            out.add(new Line(care("progress", visit.stage() + 1, care("stage." + visit.stage()), HubText.clock(visit.seconds())), body));
            out.add(new Line(care(!visit.present() ? "first_bed" : visit.attending() ? (visit.near() ? "running" : "away") : "hint." + visit.stage()), body));
            if (visit.attending()) out.add(new Line(care("hint." + visit.stage()), body));
            if (visit.unstable()) out.add(new Line(care("unstable"), skin.colour(UiSkin.WARNING)));
            if (visit.present()) out.add(new Line(Component.translatable("apoc_companion.hub.mate.where", HubText.where(m.spot(), false)), body));
            if (m.fee() > 0) out.add(new Line(care("price", m.fee()), body));
            return out;
        }
        if (m.state().inRoster()) {
            out.add(new Line(Component.translatable(m.onDuty() ? "apoc_companion.hub.duty.pending"
                    : "apoc_companion.hub.duty.off_duty.desc"), body));
            return out;
        }
        // Waiting to be rescued, in the infirmary or resting she is off duty whatever the switch says.
        boolean paused = m.state() == HubView.State.AWAITING || m.state() == HubView.State.INFIRMARY || m.state() == HubView.State.RESTING;
        out.add(new Line(Component.translatable("apoc_companion.hub.mate.duty", Component.translatable(paused ? "apoc_companion.hub.duty.paused"
                : m.onDuty() ? "apoc_companion.hub.duty.on_duty" : "apoc_companion.hub.duty.off_duty")), body));
        if (m.state() != HubView.State.AWAY && m.state() != HubView.State.DISTANT) {
            Component held = m.held().isEmpty() ? Component.translatable("apoc_companion.hub.mate.nothing")
                    // A crossbow is its own kind: no need to say it twice.
                    : m.gunClass().isEmpty() || m.gunClass().equals("crossbow") ? m.held().getHoverName()
                    : Component.translatable("apoc_companion.hub.mate.gun", m.held().getHoverName(), HubText.gunClass(m.gunClass()));
            out.add(new Line(Component.translatable("apoc_companion.hub.mate.held", held), body));
            if (m.loaded() >= 0 || m.carried() >= 0) {
                out.add(new Line(Component.translatable("apoc_companion.hub.mate.rounds", HubText.count(m.loaded()), HubText.count(m.carried())), body));
            }
            out.add(new Line(Component.translatable("apoc_companion.hub.mate.medicine", HubText.count(m.medicine())), body));
        }
        out.add(new Line(Component.translatable("apoc_companion.hub.mate.where", HubText.where(m.spot(), false)), body));
        out.add(new Line(Component.translatable("apoc_companion.hub.mate.order", HubText.order(m.order())), body));
        if (m.state() != HubView.State.AWAY && m.state() != HubView.State.DISTANT) {
            out.add(new Line(Component.translatable("apoc_companion.hub.mate.outfit", m.outfit().label(m.who())), body));
        }
        return out;
    }
}

package dev.apoc.companion.client.hub;

import dev.apoc.companion.hub.HubActions;
import dev.apoc.companion.hub.HubView;
import dev.apoc.ui.client.Rect;
import dev.apoc.ui.client.ScrollList;
import dev.apoc.ui.client.UiButton;
import dev.apoc.ui.client.UiDraw;
import dev.apoc.ui.client.UiSkin;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * The squad tab: everyone in the player's squad, players (online or not, the leader starred) and their companions on
 * duty (his own off duty too, greyed), with how each is, their health, where they are from him, and a companion's order
 * and rule of engagement. Under it: ask a player in (a list of the online players in no squad), leave, put the selected
 * player out (the leader), and put the selected companion of his on duty or off. Over it, the invitation he holds, to
 * take up or turn down, or else how many places the squad has left. The server decides each button again; a button that
 * cannot work now is greyed with the reason.
 */
final class SquadPane {
    private final HubScreen screen;
    /** Whether the list of whom to invite shows instead of the squad. */
    private boolean inviting;
    private @Nullable UUID selected, invitee;
    private @Nullable ScrollList<HubView.Member> members;
    private @Nullable ScrollList<HubView.Candidate> candidates;
    private @Nullable UiButton invite, leave, kick, duty, accept, decline, send;
    private @Nullable Rect info;
    private final RecallQuestion recall = new RecallQuestion();

    SquadPane(HubScreen screen) {
        this.screen = screen;
    }

    void layout(Rect area) {
        recall.drop();
        UiSkin skin = UiSkin.get();
        int bh = skin.buttonHeight(), gap = skin.gap();
        info = area.top(bh);
        Rect bottom = area.bottom(bh), middle = area.withoutTop(bh + gap).withoutBottom(bh + gap);
        int answer = Math.min(64, (info.width() - gap) / 4);
        decline = screen.add(new UiButton(info.right(answer), Component.translatable("apoc_companion.hub.squad.decline"), b -> act(HubActions.Kind.DECLINE, null)));
        accept = screen.add(new UiButton(info.withoutRight(answer + gap).right(answer), Component.translatable("apoc_companion.hub.squad.accept"),
                b -> act(HubActions.Kind.ACCEPT, null)));
        members = null;
        candidates = null;
        if (inviting) {
            candidates = screen.add(new ScrollList<HubView.Candidate>(middle)
                    .columns(List.of(ScrollList.Column.text(Component.translatable("apoc_companion.hub.squad.candidates"), 1, c -> Component.literal(c.name()))))
                    .emptyText(Component.translatable("apoc_companion.hub.squad.no_candidates"))
                    .onSelect(c -> {
                        invitee = c.id();
                        refresh();
                    })
                    .onActivate(c -> sendInvite(c.id())));
            Rect[] cells = row(bottom, 2, gap);
            send = screen.add(new UiButton(cells[0], Component.translatable("apoc_companion.hub.squad.send"), b -> sendInvite(invitee)));
            screen.add(new UiButton(cells[1], Component.translatable("apoc_companion.hub.squad.back"), b -> {
                inviting = false;
                screen.relayout();
            }));
        } else {
            members = screen.add(new ScrollList<HubView.Member>(middle)
                    .columns(List.of(
                            ScrollList.Column.custom(Component.translatable("apoc_companion.hub.squad.name"), 0, 3, SquadPane::nameCell),
                            ScrollList.Column.custom(Component.translatable("apoc_companion.hub.squad.state"), 50, 0, SquadPane::stateCell),
                            ScrollList.Column.fixed(Component.translatable("apoc_companion.hub.squad.health"), 34, UiDraw.Align.RIGHT, m -> HubText.health(m.health())),
                            ScrollList.Column.text(Component.translatable("apoc_companion.hub.squad.where"), 2, m -> HubText.where(m.spot(), true)),
                            ScrollList.Column.text(Component.translatable("apoc_companion.hub.squad.orders"), 2, m -> HubText.orders(m.order(), m.engagement()))))
                    .dimmed(m -> !m.onDuty() || m.state() == HubView.State.AWAY || m.state() == HubView.State.DEAD)
                    .tooltip(SquadPane::tooltip)
                    .emptyText(Component.translatable("apoc_companion.hub.loading"))
                    .onSelect(m -> {
                        if (!m.id().equals(selected)) recall.drop();
                        selected = m.id();
                        refresh();
                    }));
            Rect[] cells = row(bottom, 4, gap);
            invite = screen.add(new UiButton(cells[0], Component.translatable("apoc_companion.hub.squad.invite"), b -> {
                inviting = true;
                invitee = null;
                screen.relayout();
            }));
            leave = screen.add(new UiButton(cells[1], Component.translatable("apoc_companion.hub.squad.leave"), b -> act(HubActions.Kind.LEAVE, null)));
            kick = screen.add(new UiButton(cells[2], Component.translatable("apoc_companion.hub.squad.kick"), b -> act(HubActions.Kind.KICK, selected)));
            duty = screen.add(new UiButton(cells[3], Component.translatable("apoc_companion.hub.duty.on"), b -> {
                HubView.Mate m = mate(selectedMember());
                if (m != null) recall.press(m);
                refresh();
            }));
        }
        screen.draw((g, mouseX, mouseY, partialTick) -> drawInfo(g));
        update();
    }

    /** Development scenes only: the list of whom to invite, as its button shows it. */
    void stageInviting() {
        inviting = true;
        screen.relayout();
    }

    /** Development scenes only: the row of {@code id} picked. */
    void stagePick(UUID id) {
        selected = id;
        update();
    }

    /** {@code n} equal cells across {@code r}, {@code gap} apart. */
    static Rect[] row(Rect r, int n, int gap) {
        Rect[] out = new Rect[n];
        int w = (r.width() - (n - 1) * gap) / n;
        for (int i = 0; i < n; i++) out[i] = new Rect(r.x() + i * (w + gap), r.y(), i == n - 1 ? r.right() - (r.x() + i * (w + gap)) : w, r.height());
        return out;
    }

    private void sendInvite(@Nullable UUID to) {
        if (to == null) return;
        act(HubActions.Kind.INVITE, to);
        inviting = false;
        screen.relayout();
    }

    private static void act(HubActions.Kind kind, @Nullable UUID target) {
        HubClient.act(kind, target);
    }

    /** The server sent a new view: the rows, the selection kept by who it was, the buttons. */
    void update() {
        HubView v = HubClient.view();
        if (members != null) {
            members.rows(v == null ? List.of() : v.squad());
            members.select(members.rows().stream().filter(m -> m.id().equals(selected)).findFirst().orElse(null));
            if (members.selected() == null) selected = null;
        }
        if (candidates != null) {
            candidates.rows(v == null ? List.of() : v.candidates());
            candidates.select(candidates.rows().stream().filter(c -> c.id().equals(invitee)).findFirst().orElse(null));
            if (candidates.selected() == null) invitee = null;
        }
        refresh();
    }

    private @Nullable HubView.Member selectedMember() {
        return members == null ? null : members.selected();
    }

    /** Each button greyed with its reason where it cannot work now. */
    private void refresh() {
        HubView v = HubClient.view();
        boolean invited = v != null && v.invitation().isPresent();
        if (accept != null) accept.visible = invited;
        if (decline != null) decline.visible = invited;
        if (send != null) send.enabledUnless(invitee == null ? Component.translatable("apoc_companion.hub.squad.pick_candidate") : null);
        if (v == null) return;
        boolean inSquad = v.squad().stream().anyMatch(HubView.Member::leader);
        if (invite != null) {
            invite.enabledUnless(!v.squads() ? Component.translatable("apoc_companion.hub.squad.no_squads")
                    : v.room() == 0 ? Component.translatable("apoc_companion.hub.squad.full") : null);
        }
        if (leave != null) leave.enabledUnless(!v.squads() || !inSquad ? Component.translatable("apoc_companion.hub.squad.not_in") : null);
        HubView.Member m = selectedMember();
        UUID me = Minecraft.getInstance().player != null ? Minecraft.getInstance().player.getUUID() : null;
        if (kick != null) {
            kick.enabledUnless(!v.leads() ? Component.translatable("apoc_companion.hub.squad.not_leader")
                    : m == null || !m.player() || m.id().equals(me) ? Component.translatable("apoc_companion.hub.squad.pick_member") : null);
        }
        if (duty != null) {
            recall.label(duty, mate(m));
            duty.enabledUnless(dutyRefusal(m, v.room()));
        }
    }

    /** His own companion of the row {@code m}, as the companions' tab has her; null for anyone else. */
    private static @Nullable HubView.Mate mate(@Nullable HubView.Member m) {
        HubView v = HubClient.view();
        return m == null || !m.mine() || v == null ? null : v.mate(m.id()).orElse(null);
    }

    /** Why the duty button cannot work for {@code m}, as the server would say; null if it can. */
    static @Nullable Component dutyRefusal(@Nullable HubView.Member m, int room) {
        if (m == null || !m.mine()) return Component.translatable("apoc_companion.hub.squad.pick_companion");
        if (m.state() == HubView.State.RESTING && mate(m) != null && mate(m).visit().available()) return null;
        if (m.state() == HubView.State.AWAY) return Component.translatable("apoc_companion.duty.away", m.name());
        if (m.state() != HubView.State.FINE && !m.state().inRoster() && m.state() != HubView.State.DISTANT) return Component.translatable("apoc_companion.duty.cannot_act", m.name());
        if (!m.onDuty() && room == 0) return Component.translatable("apoc_companion.duty.full", m.name());
        return null;
    }

    /** Over the list: the invitation he holds (the answer buttons beside it), or the places left. */
    private void drawInfo(GuiGraphics g) {
        HubView v = HubClient.view();
        if (info == null || v == null) return;
        UiSkin skin = UiSkin.get();
        Component text;
        int colour;
        Rect box = info;
        if (v.invitation().isPresent()) {
            HubView.Invite i = v.invitation().get();
            text = Component.translatable("apoc_companion.hub.squad.invited", i.from(), i.seconds());
            colour = skin.colour(UiSkin.WARNING);
            if (accept != null) box = info.withoutRight(info.right() - accept.getX() + skin.gap());
        } else if (!v.squads()) {
            text = Component.translatable("apoc_companion.hub.squad.team");
            colour = skin.colour(UiSkin.MUTED);
        } else if (inviting) {
            text = Component.translatable("apoc_companion.hub.squad.inviting");
            colour = skin.colour(UiSkin.BODY);
        } else {
            text = v.room() < 0 ? Component.empty() : Component.translatable("apoc_companion.hub.squad.room", v.room());
            colour = skin.colour(v.room() == 0 ? UiSkin.WARNING : UiSkin.BODY);
        }
        UiDraw.textIn(g, text, box, colour);
    }

    /** A player's name, starred if he leads; a companion's under her owner's, set in, with whose she is. */
    private static boolean nameCell(GuiGraphics g, HubView.Member m, Rect cell, ScrollList.RowState state) {
        return UiDraw.textIn(g, name(m), cell.inset(2, 0), state.textColour());
    }

    static Component name(HubView.Member m) {
        if (m.player()) return m.leader() ? Component.translatable("apoc_companion.hub.squad.leader", m.name()) : m.name();
        return m.mine() ? Component.translatable("apoc_companion.hub.squad.companion", m.name())
                : Component.translatable("apoc_companion.hub.squad.companion_of", m.name(), m.owner().orElse(Component.empty()));
    }

    /** How one is, coloured; a companion of his off duty, that (but waiting to be rescued, in the infirmary or resting, that). */
    private static boolean stateCell(GuiGraphics g, HubView.Member m, Rect cell, ScrollList.RowState state) {
        boolean off = !m.player() && !m.onDuty() && !outOfIt(m.state());
        Component text = off ? Component.translatable("apoc_companion.hub.duty.off_duty") : HubText.state(m.state(), m.player());
        int colour = off ? UiSkin.get().colour(UiSkin.MUTED) : HubText.stateColour(m.state());
        return UiDraw.textIn(g, text, cell.inset(2, 0), colour);
    }

    /** Waiting to be rescued, in the infirmary or resting: off duty whatever her switch says. */
    private static boolean outOfIt(HubView.State state) {
        return state == HubView.State.AWAITING || state == HubView.State.INFIRMARY || state == HubView.State.RESTING;
    }

    private static List<Component> tooltip(HubView.Member m) {
        List<Component> lines = new ArrayList<>();
        lines.add(name(m));
        lines.add(HubText.where(m.spot(), false));
        if (!m.player() && !m.onDuty() && !outOfIt(m.state())) lines.add(Component.translatable("apoc_companion.hub.duty.off_duty.desc"));
        return lines.stream().filter(Objects::nonNull).toList();
    }
}

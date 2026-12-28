package dev.apoc.companion.client.hub;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.bond.Bond;
import dev.apoc.companion.bond.Disposition;
import dev.apoc.companion.hub.HubView;
import dev.apoc.ui.client.Rect;
import dev.apoc.ui.client.ScrollList;
import dev.apoc.ui.client.UiDraw;
import dev.apoc.ui.client.UiLayer;
import dev.apoc.ui.client.UiSkin;
import dev.apoc.ui.client.UiSprites;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** A journal for the selected hire. The entire page is read-only, including the memories of a recalled companion. */
final class BondPage {
    private final ScrollList<Bond.Memory> rows;
    private final Rect box;
    private HubView.Mate mate;
    private Bond bond = Bond.NEW;

    BondPage(HubScreen screen, Rect area) {
        box = area;
        rows = screen.add(new ScrollList<Bond.Memory>(area.withoutTop(46)).header(false)
                .columns(List.of(
                        ScrollList.Column.fixed(Component.empty(), 62, UiDraw.Align.LEFT, m -> text("event." + m.event().key())),
                        ScrollList.Column.text(Component.empty(), 1, this::story),
                        ScrollList.Column.fixed(Component.empty(), 28, UiDraw.Align.RIGHT, m -> Component.literal("×" + m.times()))))
                .tooltip(this::details).emptyText(text("empty")));
        screen.draw(this::draw);
    }

    void update(HubView.Mate selected) {
        mate = selected;
        var book = HubClient.book();
        bond = book == null ? Bond.NEW : book.entries().getOrDefault(mate.id(), Bond.NEW);
        rows.rows(bond.recent());
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("apoc_companion.bond." + key, args);
    }

    private Component story(Bond.Memory m) {
        return Component.translatable(Disposition.words(ApocCompanion.id(mate.who()), m.event().key()));
    }

    private List<Component> details(Bond.Memory m) {
        var p = m.place();
        return List.of(text("event." + m.event().key()), story(m),
                text("days", m.first() / 24000 + 1, m.last() / 24000 + 1, m.times()),
                text("place", Component.translatableWithFallback("apoc_companion.bond.world." + m.dimension().toLanguageKey(),
                        m.dimension().toString()), p.getX(), p.getY(), p.getZ()));
    }

    private void draw(GuiGraphics g, int x, int y, float tick) {
        if (mate == null || Minecraft.getInstance().level == null) return;
        long now = Minecraft.getInstance().level.getGameTime();
        int feeling = bond.mood(now);
        UiSkin skin = UiSkin.get();
        UiDraw.textIn(g, text("title", mate.name(), text("rapport." + bond.rapport().key())), box.top(11), skin.colour(UiSkin.TITLE));
        Rect[] cells = SquadPane.row(box.withoutTop(13).top(17), 3, 4);
        gauge(g, cells[0], text("affection", bond.affection()), bond.affection(), UiSkin.TITLE, "affection", x, y);
        gauge(g, cells[1], text("trust", bond.trust()), bond.trust(), UiSkin.POSITIVE, "trust", x, y);
        String tone = feeling >= 20 ? "bright" : feeling > 0 ? "good" : feeling <= -15 ? "low" : feeling < 0 ? "uneasy" : "calm";
        gauge(g, cells[2], text("mood", text("tone." + tone)), feeling + 50,
                feeling < 0 ? UiSkin.WARNING : UiSkin.TITLE, "mood", x, y);
        UiDraw.textIn(g, text("recent"), box.withoutTop(33).top(11), skin.colour(UiSkin.HEADER));
    }

    private static void gauge(GuiGraphics g, Rect r, Component label, int value, String colour, String tip, int x, int y) {
        UiSkin skin = UiSkin.get();
        UiDraw.textIn(g, label, r.top(11), skin.colour(UiSkin.BODY));
        Rect track = r.bottom(4);
        UiDraw.sprite(g, UiSprites.ROW_ALT, track);
        int left = tip.equals("mood") ? track.centreX() : track.x();
        int right = track.x() + Math.round(track.width() * value / 100F);
        if (left != right) g.fill(Math.min(left, right), track.y(), Math.max(left, right), track.bottom(), skin.colour(colour));
        if (tip.equals("mood")) g.fill(left, track.y(), left + 1, track.bottom(), skin.colour(UiSkin.MUTED));
        if (r.contains(x, y) && UiLayer.current() != null) {
            Component caption = tip.equals("mood") ? text("feeling", label, value - 50) : label;
            UiLayer.current().tooltip(List.of(caption, text("hint." + tip)));
        }
    }
}

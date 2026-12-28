package dev.apoc.companion.client.hub;

import dev.apoc.companion.hub.HubView;
import dev.apoc.companion.hub.SkillReport;
import dev.apoc.lib.service.Skills;
import dev.apoc.ui.client.Rect;
import dev.apoc.ui.client.ScrollList;
import dev.apoc.ui.client.UiDraw;
import dev.apoc.ui.client.UiSkin;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** What the companion picked is good at: each skill she has a level in, and what it gives her, in numbers (all of them under the mouse). */
final class SkillPage {
    private static final int TITLE = 13, NAME = 54, LEVEL = 30;

    private final ScrollList<SkillReport.Entry> rows;
    private final Rect box;
    private Component name = Component.empty();

    SkillPage(HubScreen screen, Rect area) {
        box = area;
        rows = screen.add(new ScrollList<SkillReport.Entry>(area.withoutTop(TITLE)).header(false)
                .columns(List.of(
                        ScrollList.Column.fixed(Component.empty(), NAME, UiDraw.Align.LEFT, e -> Component.translatable(Skills.name(e.skill()))),
                        ScrollList.Column.fixed(Component.empty(), LEVEL, UiDraw.Align.LEFT, SkillPage::level),
                        ScrollList.Column.text(Component.empty(), 1, SkillPage::gives)))
                .tooltip(SkillPage::all).emptyText(Component.translatable("apoc_companion.skills.empty")));
        screen.draw(this::draw);
    }

    void update(HubView.Mate mate) {
        name = mate.name();
        SkillReport report = HubClient.skills();
        rows.rows(report == null ? List.of() : report.of().getOrDefault(mate.id(), List.of()));
    }

    private static Component level(SkillReport.Entry e) {
        return Component.translatable("apoc_companion.skills.level", e.level());
    }

    private static Component one(SkillReport.Gives gives) {
        long percent = Math.round((gives.times() - 1) * 100);
        return Component.translatable("apoc_companion.skills.gives", Component.translatable(Skills.name(gives.what())), (percent < 0 ? "−" : "+") + Math.abs(percent) + "%");
    }

    private static Component gives(SkillReport.Entry e) {
        MutableComponent line = Component.empty();
        for (int i = 0; i < e.gives().size(); i++) {
            if (i > 0) line.append("  ");
            line.append(one(e.gives().get(i)));
        }
        return line;
    }

    private static List<Component> all(SkillReport.Entry e) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.empty().append(Component.translatable(Skills.name(e.skill()))).append(" ").append(level(e)));
        for (SkillReport.Gives gives : e.gives()) lines.add(one(gives));
        return lines;
    }

    private void draw(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        UiDraw.textIn(g, Component.translatable("apoc_companion.skills.title", name), box.top(TITLE - 2), UiSkin.get().colour(UiSkin.TITLE));
    }
}

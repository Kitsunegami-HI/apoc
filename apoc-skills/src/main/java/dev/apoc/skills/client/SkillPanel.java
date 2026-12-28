package dev.apoc.skills.client;

import dev.apoc.lib.client.StatusPanel;
import dev.apoc.lib.event.StatusPanelsEvent;
import dev.apoc.lib.service.Skills;
import dev.apoc.skills.ApocSkills;
import dev.apoc.skills.Course;
import dev.apoc.skills.Mine;
import dev.apoc.ui.client.Rect;
import dev.apoc.ui.client.UiDraw;
import dev.apoc.ui.client.UiLayer;
import dev.apoc.ui.client.UiSkin;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;

/**
 * The player's skills on the integrated screen's status tab (lib 1.25.0 {@link StatusPanel}): each with its level and how
 * much more practice the next takes, and under one with a level what it gives now, in numbers. Nothing until the server has
 * told of them.
 */
@EventBusSubscriber(modid = ApocSkills.MODID, value = Dist.CLIENT)
public final class SkillPanel implements StatusPanel {
    /** Right after the body (medical's): the two tallest side by side, where there are two columns, and the short ones under them. */
    static final int ORDER = 150;
    private static final int LINE = 10, INDENT = 6, GAP = 8;

    @SubscribeEvent
    static void add(StatusPanelsEvent event) {
        event.add(new SkillPanel());
    }

    @SubscribeEvent
    static void loggedOut(ClientPlayerNetworkEvent.LoggingOut event) {
        Mine.clear();
    }

    @Override
    public int order() {
        return ORDER;
    }

    @Override
    public Component title() {
        return Component.translatable("apoc_skills.panel.title");
    }

    /** The skills players learn: the lib's in their order, then any other the data has. */
    private static List<ResourceLocation> skills() {
        List<ResourceLocation> all = new ArrayList<>(Skills.ALL);
        all.retainAll(Mine.courses().keySet());
        Mine.courses().keySet().stream().filter(id -> !Skills.ALL.contains(id)).sorted().forEach(all::add);
        return all;
    }

    @Override
    public int height(int width) {
        int lines = 0;
        for (ResourceLocation skill : skills()) lines += Mine.level(skill) > 0 ? 2 : 1;
        return lines * LINE;
    }

    @Override
    public void render(GuiGraphics g, int x, int y, int width, int height, int mouseX, int mouseY, float partialTick) {
        UiSkin skin = UiSkin.get();
        for (ResourceLocation skill : skills()) {
            int level = Mine.level(skill);
            Rect row = new Rect(x, y, width, LINE);
            Component name = Component.translatable("apoc_skills.panel.level", Component.translatable(Skills.name(skill)), level);
            UiDraw.textIn(g, name, row, skin.colour(level > 0 ? UiSkin.TITLE : UiSkin.BODY));
            line(g, left(skill), row.withoutLeft(UiDraw.font().width(name) + GAP), skin.colour(UiSkin.MUTED), UiDraw.Align.RIGHT, mouseX, mouseY);
            y += LINE;
            if (level == 0) continue;
            line(g, gives(Mine.courses().get(skill), level), new Rect(x + INDENT, y, width - INDENT, LINE), skin.colour(UiSkin.POSITIVE), UiDraw.Align.LEFT, mouseX, mouseY);
            y += LINE;
        }
    }

    /** One too long for its place says all of it to the mouse. */
    private static void line(GuiGraphics g, Component text, Rect in, int colour, UiDraw.Align align, int mouseX, int mouseY) {
        UiLayer ui = UiLayer.current();
        if (UiDraw.textIn(g, text, in, colour, align) && in.contains(mouseX, mouseY) && ui != null) ui.tooltip(text);
    }

    private static Component left(ResourceLocation skill) {
        double left = Mine.left(skill);
        return left <= 0 ? Component.translatable("apoc_skills.panel.highest") : Component.translatable(skill.toLanguageKey("apoc_skills.left"), (long) Math.ceil(left));
    }

    /** What {@code course} gives at {@code level}: each number it changes, by how many per cent. */
    private static Component gives(Course course, int level) {
        MutableComponent all = Component.empty();
        List<ResourceLocation> what = new ArrayList<>(course.times().keySet());
        what.sort(java.util.Comparator.comparingInt(Skills.WHAT::indexOf));
        for (int i = 0; i < what.size(); i++) {
            long percent = Math.round((course.times(level, what.get(i)) - 1) * 100);
            if (i > 0) all.append("  ");
            all.append(Component.translatable("apoc_skills.panel.gives", Component.translatable(Skills.name(what.get(i))), (percent < 0 ? "−" : "+") + Math.abs(percent) + "%"));
        }
        return all;
    }
}

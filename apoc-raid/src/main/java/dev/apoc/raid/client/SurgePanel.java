package dev.apoc.raid.client;

import dev.apoc.lib.client.StatusPanel;
import dev.apoc.lib.event.StatusPanelsEvent;
import dev.apoc.lib.region.SurgePhase;
import dev.apoc.raid.ApocRaid;
import dev.apoc.ui.client.Rect;
import dev.apoc.ui.client.UiDraw;
import dev.apoc.ui.client.UiSkin;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * The surge on the integrated screen's status tab (lib 1.25.0 {@link StatusPanel}): where the clock stands, as the
 * server told this client for its fog ({@link SurgeSky}), and how long until the next step: the next surge, its waves,
 * the ebb, the map's refresh (as the aftermath begins), the calm. Only the phase this client was told of is timed; how
 * long the later ones last the server decides when they come. Nothing before the server has said.
 */
@EventBusSubscriber(modid = ApocRaid.MODID, value = Dist.CLIENT)
public final class SurgePanel implements StatusPanel {
    /** After the body's (medical's) and the account's (trade's). */
    static final int ORDER = 300;
    private static final int LINE = 10;

    @SubscribeEvent
    static void add(StatusPanelsEvent event) {
        event.add(new SurgePanel());
    }

    @Override
    public int order() {
        return ORDER;
    }

    @Override
    public Component title() {
        return Component.translatable("apoc_raid.panel.surge");
    }

    @Override
    public int height(int width) {
        SurgeSky.Clock clock = SurgeSky.clock();
        return clock == null ? 0 : lines(clock).size() * LINE;
    }

    @Override
    public void render(GuiGraphics g, int x, int y, int width, int height, int mouseX, int mouseY, float partialTick) {
        SurgeSky.Clock clock = SurgeSky.clock();
        if (clock == null) return;
        UiSkin skin = UiSkin.get();
        List<Component> lines = lines(clock);
        for (int i = 0; i < lines.size(); i++) {
            int colour = skin.colour(i == 0 ? colourKey(clock.phase()) : i == 1 ? UiSkin.BODY : UiSkin.MUTED);
            UiDraw.textIn(g, lines.get(i), new Rect(x, y + i * LINE, width, LINE), colour);
        }
    }

    /** The phase; how long until the next step, if the clock runs; how far the season is; whether the surge does not reach the player. */
    static List<Component> lines(SurgeSky.Clock clock) {
        List<Component> out = new ArrayList<>(4);
        String phase = clock.peace() ? "peace" : clock.phase().name().toLowerCase(Locale.ROOT);
        out.add(Component.translatable("apoc_raid.panel.surge." + phase));
        if (clock.ticksLeft() > 0) out.add(Component.translatable("apoc_raid.panel.surge.next." + phase, duration(clock.ticksLeft())));
        if (clock.season() > 0 && !clock.peace()) {
            out.add(Component.translatable("apoc_raid.panel.surge.season" + (clock.phase() == SurgePhase.CALM ? ".calm" : ""), clock.inSeason(), clock.season()));
        }
        if (!clock.here()) out.add(Component.translatable("apoc_raid.panel.surge.not_here"));
        return out;
    }

    private static String colourKey(SurgePhase phase) {
        return switch (phase) {
            case CALM -> UiSkin.POSITIVE;
            case WARNING, EBB -> UiSkin.WARNING;
            case WAVE -> UiSkin.NEGATIVE;
            case AFTERMATH -> UiSkin.BODY;
        };
    }

    /** {@code ticks} in words: hours and minutes from an hour on, whole minutes (rounded up) from a minute on, else seconds. */
    static Component duration(long ticks) {
        long seconds = (ticks + 19) / 20;
        if (seconds < 60) return Component.translatable("apoc_raid.panel.time.seconds", seconds);
        long minutes = (seconds + 59) / 60;
        if (minutes < 60) return Component.translatable("apoc_raid.panel.time.minutes", minutes);
        return Component.translatable("apoc_raid.panel.time.hours", minutes / 60, minutes % 60);
    }
}

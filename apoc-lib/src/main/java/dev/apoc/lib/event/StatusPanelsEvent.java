package dev.apoc.lib.event;

import dev.apoc.lib.client.StatusPanel;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import net.neoforged.bus.api.Event;

/**
 * Posted on the game bus, on the client, as a screen that gathers the player's status opens (apoc-companion's integrated
 * screen): each mod adds the panels it draws ({@link StatusPanel}), new ones each time, and the screen shows them in
 * their order. So the screen needs none of the mods whose status it shows, and a mod that is not there adds nothing.
 * Lib 1.25.0.
 */
public final class StatusPanelsEvent extends Event {
    private final List<StatusPanel> panels = new ArrayList<>();

    public void add(StatusPanel panel) {
        panels.add(Objects.requireNonNull(panel, "panel"));
    }

    /** The panels added, lowest order first; those of one order as they were added. */
    public List<StatusPanel> panels() {
        List<StatusPanel> sorted = new ArrayList<>(panels);
        sorted.sort(Comparator.comparingInt(StatusPanel::order));
        return List.copyOf(sorted);
    }
}

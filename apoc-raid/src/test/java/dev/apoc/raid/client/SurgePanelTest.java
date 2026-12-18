package dev.apoc.raid.client;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.apoc.lib.region.SurgePhase;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.Test;

class SurgePanelTest {
    private static TranslatableContents words(Component c) {
        return (TranslatableContents) c.getContents();
    }

    private static void says(Component c, String key, Object... args) {
        assertEquals(key, words(c).getKey());
        assertArrayEquals(args, words(c).getArgs());
    }

    @Test
    void timeIsInSecondsUnderAMinuteThenWholeMinutesRoundedUpThenHours() {
        says(SurgePanel.duration(1), "apoc_raid.panel.time.seconds", 1L);
        says(SurgePanel.duration(59 * 20), "apoc_raid.panel.time.seconds", 59L);
        says(SurgePanel.duration(60 * 20), "apoc_raid.panel.time.minutes", 1L);
        says(SurgePanel.duration(61 * 20), "apoc_raid.panel.time.minutes", 2L);
        says(SurgePanel.duration(59 * 60 * 20), "apoc_raid.panel.time.minutes", 59L);
        says(SurgePanel.duration((100 * 60 + 1) * 20), "apoc_raid.panel.time.hours", 1L, 41L);
    }

    @Test
    void eachPhaseSaysWhatComesNextAndWhetherItReachesHere() {
        List<Component> calm = SurgePanel.lines(new SurgeSky.Clock(SurgePhase.CALM, 20 * 60 * 30, true));
        assertEquals(2, calm.size());
        says(calm.get(0), "apoc_raid.panel.surge.calm");
        assertEquals("apoc_raid.panel.surge.next.calm", words(calm.get(1)).getKey());
        List<Component> ebb = SurgePanel.lines(new SurgeSky.Clock(SurgePhase.EBB, 20 * 30, false));
        assertEquals("apoc_raid.panel.surge.next.ebb", words(ebb.get(1)).getKey());
        says(ebb.get(2), "apoc_raid.panel.surge.not_here");
        // The clock stopped (the surge switched off): the phase alone.
        assertEquals(1, SurgePanel.lines(new SurgeSky.Clock(SurgePhase.CALM, 0, true)).size());
    }
}

package dev.apoc.companion.client.hub;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import dev.apoc.companion.hub.HubView;
import dev.apoc.ui.client.Rect;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.Test;

/** The integrated screen's layout and button rules that need no game running. */
class HubLayoutTest {
    @Test
    void panelsGoUnderTheShorterColumnInTheirOrder() {
        // Body 120 tall, account 20, surge 30, in two columns 4 apart: the body left, the account right, the surge under it.
        int[][] at = StatusPane.lay(new int[] {120, 20, 30}, 2, 4);
        assertArrayEquals(new int[] {0, 0}, at[0]);
        assertArrayEquals(new int[] {1, 0}, at[1]);
        assertArrayEquals(new int[] {1, 24}, at[2]);
        assertEquals(120, at[3][0]);
        // One left out (nothing to show yet), in one column.
        int[][] one = StatusPane.lay(new int[] {50, 0, 30}, 1, 4);
        assertArrayEquals(new int[] {0, 0}, one[0]);
        assertNull(one[1]);
        assertArrayEquals(new int[] {0, 54}, one[2]);
        assertEquals(84, one[3][0]);
        assertEquals(0, StatusPane.lay(new int[] {0, 0}, 2, 4)[2][0]);
    }

    @Test
    void aRowOfButtonsFillsItsWidth() {
        Rect[] cells = SquadPane.row(new Rect(10, 5, 100, 16), 3, 4);
        assertEquals(10, cells[0].x());
        assertEquals(30, cells[0].width());
        assertEquals(44, cells[1].x());
        assertEquals(78, cells[2].x());
        assertEquals(110, cells[2].right());
    }

    private static HubView.Member companion(boolean mine, boolean onDuty, HubView.State state) {
        return new HubView.Member(UUID.randomUUID(), false, Component.literal("her"), Optional.empty(), false, mine, onDuty, state, 1, Optional.empty(),
                Optional.empty(), Optional.empty());
    }

    private static String why(Component c) {
        return c == null ? null : ((TranslatableContents) c.getContents()).getKey();
    }

    @Test
    void theDutyButtonIsForHisOwnCompanionWhileSheCanActAndOnOnlyWithAPlace() {
        assertEquals("apoc_companion.hub.squad.pick_companion", why(SquadPane.dutyRefusal(null, 2)));
        assertEquals("apoc_companion.hub.squad.pick_companion", why(SquadPane.dutyRefusal(companion(false, true, HubView.State.FINE), 2)));
        assertEquals("apoc_companion.duty.away", why(SquadPane.dutyRefusal(companion(true, true, HubView.State.AWAY), 2)));
        assertEquals("apoc_companion.duty.cannot_act", why(SquadPane.dutyRefusal(companion(true, true, HubView.State.DOWNED), 2)));
        assertEquals("apoc_companion.duty.cannot_act", why(SquadPane.dutyRefusal(companion(true, true, HubView.State.OUT), 2)));
        assertEquals("apoc_companion.duty.full", why(SquadPane.dutyRefusal(companion(true, false, HubView.State.FINE), 0)));
        assertNull(SquadPane.dutyRefusal(companion(true, true, HubView.State.FINE), 0));
        assertNull(SquadPane.dutyRefusal(companion(true, false, HubView.State.FINE), 1));
        // No cap (no squads): there is always room.
        assertNull(SquadPane.dutyRefusal(companion(true, false, HubView.State.FINE), -1));
    }
}

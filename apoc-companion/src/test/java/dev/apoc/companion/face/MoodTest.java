package dev.apoc.companion.face;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import dev.apoc.companion.Lines;
import org.junit.jupiter.api.Test;

/** Which face she wears: the order of what she goes through, and the faces of what she says and does, and for how long. */
class MoodTest {
    private static Mood.Seen seen(boolean out, boolean flashed, boolean down, boolean hurt, Face cue, boolean fighting, boolean ownerBadlyHurt,
                                  boolean sleepy, Face moment) {
        return new Mood.Seen(out, flashed, down, hurt, cue, fighting, ownerBadlyHurt, sleepy, moment);
    }

    @Test
    void akariRecoversFromSurpriseButIsAlreadyFocusedAtTheDoor() {
        Mood g = new Mood();
        g.akariSaid(Lines.CONTACT, 60, 10);
        assertEquals(Face.STARTLED, g.cue(10));
        assertEquals(Face.FOCUS, g.cue(10 + Mood.FIRST));
        g.akariSaid(Lines.ACK_STACK, 50, 80);
        assertEquals(Face.LISTEN, g.cue(80));
        g.akariSaid(Lines.CHARGE_SET, 50, 89);
        assertEquals(Face.FOCUS, g.cue(89));
        g.akariSaid(Lines.ROOM_CLEAR, 50, 150);
        assertEquals(Face.CONTENT, g.cue(150));
        assertEquals(Face.HAPPY, g.cue(150 + Mood.FIRST));
        g.said(Lines.CONTACT, 60, 300);
        assertEquals(Face.ALERT, g.cue(300));
    }

    @Test
    void haruLetsHerEarsFallThenListensAndCelebratesOnlyAfterTheFight() {
        Mood mood = new Mood();
        mood.haruSaid(Lines.ACK_HOLD, 60, 0);
        assertEquals(Face.WAIT, mood.cue(1));
        assertEquals(Face.LISTEN, mood.cue(Mood.FIRST));
        mood.haruSaid(Lines.TRAIL, 60, 61);
        assertEquals(Face.ALERT, mood.cue(61));
        assertEquals(Face.FOCUS, mood.cue(61 + Mood.FIRST));
        mood.haruSaid(Lines.FIGHT_OVER, 60, 131);
        assertEquals(Face.PRAISE, mood.cue(131 + Mood.FIRST));
        mood.haruSaid(Lines.HOMECOMING, 60, 220);
        assertEquals(Face.WELCOME, mood.cue(220));
        assertEquals(Face.HAPPY, Face.WELCOME.fallback());
        assertEquals(Face.SAD, Face.WAIT.fallback());
    }

    @Test
    void theFirstThatHoldsWins() {
        // Everything at once: out cold comes first, and each after it once those before it are gone.
        assertEquals(Face.OUT, Mood.choose(seen(true, true, true, true, Face.HAPPY, true, true, true, Face.CONTENT)));
        assertEquals(Face.FLASHED, Mood.choose(seen(false, true, true, true, Face.HAPPY, true, true, true, Face.CONTENT)));
        assertEquals(Face.PAIN, Mood.choose(seen(false, false, true, false, Face.HAPPY, true, true, true, Face.CONTENT)), "down but awake");
        assertEquals(Face.PAIN, Mood.choose(seen(false, false, false, true, Face.HAPPY, true, true, true, Face.CONTENT)), "just hurt");
        assertEquals(Face.HAPPY, Mood.choose(seen(false, false, false, false, Face.HAPPY, true, true, true, Face.CONTENT)), "a line's face");
        assertEquals(Face.FOCUS, Mood.choose(seen(false, false, false, false, null, true, true, true, Face.CONTENT)));
        assertEquals(Face.SAD, Mood.choose(seen(false, false, false, false, null, false, true, true, Face.CONTENT)));
        assertEquals(Face.SLEEPY, Mood.choose(seen(false, false, false, false, null, false, false, true, Face.CONTENT)));
        assertEquals(Face.CONTENT, Mood.choose(seen(false, false, false, false, null, false, false, false, Face.CONTENT)));
        assertEquals(Face.DEFAULT, Mood.choose(seen(false, false, false, false, null, false, false, false, null)));
    }

    @Test
    void aLinesFaceShowsTwoOrThreeSeconds() {
        Mood m = new Mood();
        m.said(Lines.CONTACT, 60, 100);
        assertEquals(Face.ALERT, m.cue(100));
        assertEquals(Face.ALERT, m.cue(159));
        assertNull(m.cue(160));
        // A short line still shows its face two seconds; a long one no more than three.
        m.said(Lines.ROOM_CLEAR, 10, 200);
        assertEquals(Face.SMUG, m.cue(239));
        assertNull(m.cue(240));
        m.said(Lines.REST_CHAT, 110, 300);
        assertEquals(Face.CONTENT, m.cue(359));
        assertNull(m.cue(360));
        // A line with no face of its own leaves her face to the rest; an order's answer has none.
        Mood n = new Mood();
        n.said(Lines.ACK_MOVE, 50, 100);
        assertNull(n.cue(110));
        n.said("apoc_companion.some.plain.line", 60, 100);
        assertNull(n.cue(110));
    }

    @Test
    void aPlayerDownIsAlarmThenWorry() {
        Mood m = new Mood();
        m.said(Lines.PLAYER_DOWNED, 50, 0);
        assertEquals(Face.ALERT, m.cue(0));
        assertEquals(Face.ALERT, m.cue(Mood.FIRST - 1));
        assertEquals(Face.WORRIED, m.cue(Mood.FIRST));
        assertEquals(Face.WORRIED, m.cue(49));
        assertNull(m.cue(50));
    }

    @Test
    void whatSheDoesComesBeforeWhatSheSays() {
        // Taken on: the money in her hand (coins in her eyes) while she reacts and a little after, then glad.
        Mood m = new Mood();
        m.acted("act_greedy", 35, 0);
        m.said(Lines.RECRUITED, 80, 0);
        assertEquals(Face.GREEDY, m.cue(0));
        assertEquals(Face.GREEDY, m.cue(35 + Mood.AFTER_ACTION - 1));
        assertEquals(Face.HAPPY, m.cue(35 + Mood.AFTER_ACTION));
        assertEquals(Face.HAPPY, m.cue(35 + Mood.AFTER_ACTION + Mood.LINE_MOST - 1));
        assertNull(m.cue(35 + Mood.AFTER_ACTION + Mood.LINE_MOST));
        // A greeting at her stall; an action with no face of its own changes nothing.
        Mood g = new Mood();
        g.acted("act_greet", 30, 10);
        assertEquals(Face.HAPPY, g.cue(10));
        g.acted("act_throw", 16, 20);
        assertEquals(Face.HAPPY, g.cue(20));
    }

    @Test
    void hurtBySomeoneSheIsCrossWithThem() {
        Mood m = new Mood();
        m.hurt(100, true);
        // In pain first (the order above), and cross after it, a while.
        assertEquals(Face.ANGRY, m.cue(100 + Mood.PAIN));
        assertNull(m.cue(100 + Mood.ANGRY));
        Mood n = new Mood();
        n.hurt(100, false);
        assertNull(n.cue(101), "cross with no one for a fall");
        // Her owner hurt: cross, but not every time he is hit.
        Mood o = new Mood();
        o.ownerHurt(0);
        assertEquals(Face.ANGRY, o.cue(1));
        o.ownerHurt(Mood.ANGRY_AT_OWNER + 10);
        assertNull(o.cue(Mood.ANGRY_AT_OWNER + 11));
        o.ownerHurt(Mood.ANGRY_AGAIN);
        assertEquals(Face.ANGRY, o.cue(Mood.ANGRY_AGAIN + 1));
    }

    @Test
    void everyLineAndActionFaceIsOneOfHers() {
        for (var e : Mood.LINES.entrySet()) {
            assertEquals(true, Lines.count(e.getKey(), false) > 0, "no lines for " + e.getKey());
        }
    }
}

package dev.apoc.companion;

import dev.apoc.companion.bond.Bond;
import dev.apoc.companion.bond.Closeness;
import dev.apoc.companion.bond.Closeness.Reply;
import dev.apoc.companion.bond.Together.Pose;
import dev.apoc.companion.bond.Together;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ClosenessTest {
    @Test void pairedGesturesRespectHerBoundariesAndSurvivePacking() {
        var b = new Bond(21, 14, 1, 0, Map.of());
        assertTrue(Together.readyFor(Pose.CHEEK, b, Closeness.MAKINO_HARU, 1));
        assertFalse(Together.readyFor(Pose.CHEEK, b, Closeness.NEKOYASHIKI, 1));
        for (var pose : new Pose[]{Pose.CHEEK, Pose.CUP, Pose.NEST}) {
            assertEquals(pose, Together.part(Together.stamp(73, pose, Reply.GENTLE)));
            for (var style : Closeness.values()) {
                assertFalse(Together.readyFor(pose, Bond.NEW, style, 0));
                assertFalse(Together.readyFor(pose, new Bond(40, 40, -6, 0, Map.of()), style, 0));
                assertTrue(Together.readyFor(pose, new Bond(30, 30, 5, 0, Map.of()), style, 0));
            }
        }
    }

    @Test void sharedExperienceChangesTheInvitationWithoutChangingScores() {
        assertEquals(Bond.Rapport.NEW, Bond.NEW.rapport());
        var story = new Bond.Memory(Bond.Event.POINT, 10, 10, 1, net.minecraft.resources.ResourceLocation.parse("minecraft:overworld"),
                net.minecraft.core.BlockPos.ZERO);
        var events = Map.of(Bond.Event.POINT, story);
        assertEquals(Bond.Rapport.FAMILIAR, new Bond(2, 1, 0, 10, events).rapport());
        var b = new Bond(24, 18, 0, 10, events);
        assertEquals(Bond.Rapport.TRUSTED, b.rapport());
        assertEquals(Pose.HAND, Closeness.HAIBARA_YUI.proposal(b, 300));
        assertEquals(Pose.PAT, Closeness.HAIBARA_YUI.proposal(b, 6010));
        assertEquals(Pose.NONE, Closeness.SENRYOU.recollection(b, 300));
    }

    @Test void aBoundaryIsNotBoughtWithAffection() {
        for (var c : Closeness.values()) {
            for (Pose part : new Pose[]{Pose.EAR, Pose.TAIL}) {
                assertEquals(Reply.STARTLED, c.respond(part, new Bond(99, 0, 30, 0, Map.of()), 0));
                assertEquals(Reply.DECLINE, c.respond(part, new Bond(99, 99, -9, 0, Map.of()), 0));
                assertEquals(Reply.GENTLE, c.respond(part, new Bond(30, 40, 0, 0, Map.of()), 0));
                assertEquals(Reply.PLAYFUL, c.respond(part, new Bond(30, 40, 10, 0, Map.of()), 0));
            }
            assertEquals(Pose.NONE, c.proposal(Bond.NEW, 0));
        }
        var b = new Bond(20, 16, 0, 0, Map.of());
        assertTrue(Closeness.UZUKI_AKARI.respond(Pose.TAIL, b, 0).accepts());
        assertFalse(Closeness.UZUKI_AKARI.respond(Pose.EAR, b, 0).accepts());
        assertTrue(Closeness.HAIBARA_YUI.respond(Pose.EAR, b, 0).accepts());
        assertFalse(Closeness.HAIBARA_YUI.respond(Pose.TAIL, b, 0).accepts());
    }
}

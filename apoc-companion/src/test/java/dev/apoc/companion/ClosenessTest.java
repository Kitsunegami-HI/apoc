package dev.apoc.companion;

import dev.apoc.companion.bond.Bond;
import dev.apoc.companion.bond.Closeness;
import dev.apoc.companion.bond.Closeness.Reply;
import dev.apoc.companion.bond.Together.Pose;
import dev.apoc.companion.bond.Together;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ClosenessTest {
    @Test void allSevenCanProposeEitherDuetButCannotSkipTrust() {
        for (var role : Closeness.values()) {
            if (role == Closeness.OTHER) continue;
            var ideas = java.util.EnumSet.noneOf(Pose.class);
            var warm = new Bond(42,40,8,0,Map.of());
            for (int i=0;i<7;i++) {
                long now=i*1800L;
                ideas.add(role.duet(warm,now));
                assertEquals(Pose.NONE,role.duet(Bond.NEW,now));
            }
            for (Pose action : List.of(Pose.DANCE,Pose.SNUG)) {
                assertTrue(ideas.contains(action));
                assertFalse(Together.readyFor(action,new Bond(100,2,8,0,Map.of()),role,0));
                assertFalse(Together.readyFor(action,new Bond(100,100,-4,0,Map.of()),role,0));
            }
        }
    }

    @Test void voluntaryContactKeepsBothEarAndTailBoundaries() {
        for (var actor : Closeness.values()) {
            if (actor == Closeness.OTHER) continue;
            var warm = new Bond(42, 36, 7, 0, Map.of());
            var unsettled = new Bond(42, 36, -6, 0, Map.of());
            boolean invited = false;
            for (int step = 0; step < 5; step++) {
                long now = step * 1200L;
                var pose = actor.affection(warm, now);
                assertEquals(Pose.NONE, actor.affection(Bond.NEW, now));
                if (pose == Pose.NONE) continue;
                assertTrue(pose.tender() && Together.readyFor(pose, warm, actor, now));
                invited = true;
            }
            assertTrue(invited);
            for (var pose : List.of(Pose.PILLOW, Pose.RUB, Pose.CURL)) {
                assertFalse(Together.readyFor(pose, unsettled, actor, 0));
                long stamp = Together.stamp(1234, pose, Reply.INVITE);
                assertFalse(Together.opposite(stamp));
                assertEquals(pose, Together.part(stamp));
            }
        }
        var hesitant = new Bond(27, 23, 5, 0, Map.of());
        assertFalse(Together.readyFor(Pose.CURL, hesitant, Closeness.NEKOYASHIKI, 0));
        assertTrue(Together.readyFor(Pose.CURL, hesitant, Closeness.MAKINO_HARU, 0));
    }

    @Test void everyCompanionCanAskAndEachPoseRoundTripsItsVariant() {
        var b = new Bond(40, 35, 4, 0, Map.of());
        for (var style : Closeness.values()) {
            if (style == Closeness.OTHER) continue;
            boolean asked = false;
            for (int i = 0; i < 4; i++) {
                var request = style.request(b, 1200L * i);
                if (request == Pose.NONE) continue;
                assertTrue(request.company());
                assertTrue(Together.readyFor(request, b, style, 1200L * i));
                asked = true;
            }
            assertTrue(asked);
            assertEquals(Pose.NONE, style.request(Bond.NEW, 20));
        }
        for (var pose : Pose.values()) {
            long stamp = Together.stamp(100000, pose, Reply.GENTLE) | 256;
            assertEquals(pose, Together.part(stamp));
            assertEquals(120, Together.age(stamp, 100120));
            assertTrue(Together.opposite(stamp));
        }
    }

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

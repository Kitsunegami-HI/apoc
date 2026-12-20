package dev.apoc.companion.gametest;

import static dev.apoc.companion.gametest.CombatGameTests.clean;
import static dev.apoc.companion.gametest.Squaddies.FIELD;
import static dev.apoc.companion.gametest.Squaddies.companion;
import static dev.apoc.companion.gametest.Squaddies.discard;
import static dev.apoc.companion.gametest.Squaddies.leave;
import static dev.apoc.companion.gametest.Squaddies.player;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Lines;
import dev.apoc.companion.brain.WeaponClass;
import dev.apoc.companion.character.Persona;
import dev.apoc.companion.speech.LineSpoken;
import dev.apoc.companion.speech.Reactions;
import dev.apoc.companion.speech.Speech;
import dev.apoc.companion.speech.VoiceTable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The companions' voices (design doc: companions, 配音; speech.Speech, speech.Reactions): 千两's recorded line said in
 * her voice, shown as long as it runs and holding the squad's turn up to its cap; her voice kept a while after, the
 * event's other lines shown meanwhile; groans when hit, the hits close together as one, a hard one heard over a light
 * one; a groan going down, the effort getting up, a breath out going out cold; a character without a voice silent. In
 * the 40 × 8 × 40 field, apoc-medical stood in for by {@link TestMedical}; each in a batch of its own, as the field's
 * clean-up clears the mobs about it.
 */
@GameTestHolder(ApocCompanion.MODID)
@PrefixGameTestTemplate(false)
public final class VoiceGameTests {
    private VoiceGameTests() {}

    /**
     * Taken on, she says her recorded line in her voice: shown as long as it runs, a little more; her squad's turn to
     * speak held that long, but no more than the cap past the line's own time (read off the squad's turn, so that
     * whatever else she says meanwhile, a word on halting, does not count).
     */
    @GameTest(template = FIELD, batch = "voice_line", timeoutTicks = 200)
    public static void herRecordedLineHoldsTheTurn(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = player(h, 20.5, 10.5, 0);
        CompanionEntity her = companion(h, 22.5, 10.5, owner, null, WeaponClass.RIFLE);
        int runs = VoiceTable.of(Persona.SENRYOU).lineTicks(Lines.RECRUITED, false, 1);
        long[] at = {0};
        List<LineSpoken> said = new ArrayList<>();
        h.startSequence()
                .thenIdle(20)
                .thenExecute(() -> {
                    h.assertTrue(runs > 100, "千两's recruited line is not recorded: " + runs);
                    SpeechLog.forget(her);
                    at[0] = h.getLevel().getGameTime();
                    h.assertTrue(Speech.say(her, Lines.RECRUITED, Map.of()), "she did not take the line");
                    // Ordered in, it shows at once: the turn is hers from now.
                    long held = Speech.heldUntil(her) - at[0];
                    h.assertTrue(held == Math.min(runs + 10, 80 + 100), "the turn is held " + held + " ticks, the recording runs " + runs);
                })
                .thenExecute(() -> {
                    said.addAll(SpeechLog.take(her));
                    try {
                        LineSpoken l = said.stream().filter(s -> s.event().equals(Lines.RECRUITED)).findFirst().orElse(null);
                        h.assertTrue(l != null, "she said nothing: " + said);
                        h.assertTrue(l.voice() != null && l.voice().equals(VoiceTable.lineSound(Persona.SENRYOU, Lines.RECRUITED, false, 1)),
                                "not her recorded line: " + l.key() + " " + l.voice());
                        h.assertTrue(l.ticks() == runs + 10, "shown " + l.ticks() + " ticks, the recording runs " + runs);
                        h.assertTrue(her.talking(), "her mouth does not move");
                    } finally {
                        leave(owner);
                        discard(her);
                    }
                })
                .thenSucceed();
    }

    /**
     * Told to follow twice running: the first answer in her voice (the event's one recorded line), the second shown
     * only, one of its other lines, her voice kept for a while.
     */
    @GameTest(template = FIELD, batch = "voice_rest", timeoutTicks = 200)
    public static void herVoiceRestsAfterALine(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = player(h, 20.5, 10.5, 0);
        CompanionEntity her = companion(h, 22.5, 10.5, owner, null, WeaponClass.RIFLE);
        List<LineSpoken> said = new ArrayList<>();
        h.startSequence()
                .thenIdle(20)
                .thenExecute(() -> {
                    SpeechLog.forget(her);
                    said.clear();
                    Speech.say(her, Lines.ACK_FOLLOW, Map.of());
                })
                .thenIdle(5)
                .thenExecute(() -> Speech.say(her, Lines.ACK_FOLLOW, Map.of()))
                .thenIdle(2)
                .thenExecute(() -> {
                    said.addAll(SpeechLog.take(her));
                    try {
                        List<LineSpoken> acks = said.stream().filter(s -> s.event().equals(Lines.ACK_FOLLOW)).toList();
                        h.assertTrue(acks.size() == 2, "she did not answer twice: " + acks.size());
                        h.assertTrue(acks.get(0).voice() != null && acks.get(0).key().endsWith(".ack_follow.4"),
                                "the first answer was not her recorded line: " + acks.get(0).key() + " " + acks.get(0).voice());
                        h.assertTrue(acks.get(1).voice() == null, "the second answer was in her voice too: " + acks.get(1).voice());
                        h.assertFalse(acks.get(1).key().endsWith(".ack_follow.4"), "the second answer was the recorded line, silent: " + acks.get(1).key());
                    } finally {
                        leave(owner);
                        discard(her);
                    }
                })
                .thenSucceed();
    }

    /** Hit: a groan; hit again at once, lightly, nothing more; hard, a harder groan over it. */
    @GameTest(template = FIELD, batch = "voice_hit", timeoutTicks = 200)
    public static void hitsCloseTogetherAreOneGroan(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = player(h, 20.5, 10.5, 0);
        CompanionEntity her = companion(h, 22.5, 10.5, owner, null, WeaponClass.RIFLE);
        h.startSequence()
                .thenIdle(20)
                .thenExecute(() -> hit(h, her, 1))
                .thenExecute(() -> h.assertTrue(Reactions.madeWithin(her, Reactions.HURT, 2), "hit, she made no sound"))
                .thenIdle(10)
                .thenExecute(() -> hit(h, her, 1))
                .thenExecute(() -> h.assertFalse(Reactions.madeWithin(her, Reactions.HURT, 2), "a second hit at once was a second groan"))
                .thenIdle(5)
                .thenExecute(() -> hit(h, her, 5))
                .thenExecute(() -> {
                    try {
                        h.assertTrue(Reactions.madeWithin(her, Reactions.HURT_HARD, 2), "a hard hit after a light one was not heard");
                    } finally {
                        leave(owner);
                        discard(her);
                    }
                })
                .thenSucceed();
    }

    /** Down awake: a groan as she falls; up again: the effort of it; out cold: one breath out. */
    @GameTest(template = FIELD, batch = "voice_down", timeoutTicks = 300)
    public static void downUpAndOutAreHeard(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = player(h, 20.5, 10.5, 0);
        CompanionEntity her = companion(h, 22.5, 10.5, owner, null, WeaponClass.RIFLE);
        h.startSequence()
                .thenIdle(20)
                .thenExecute(() -> TestMedical.down(her, true))
                .thenWaitUntil(() -> h.assertTrue(Reactions.madeWithin(her, Reactions.FALL, 5), "down, she made no sound"))
                .thenExecute(() -> TestMedical.down(her, false))
                .thenWaitUntil(() -> h.assertTrue(Reactions.madeWithin(her, Reactions.GOT_UP, 5), "up again, she made no sound"))
                .thenExecute(() -> {
                    TestMedical.down(her, true);
                    TestMedical.out(her, true);
                })
                .thenWaitUntil(() -> h.assertTrue(Reactions.madeWithin(her, Reactions.OUT, 5), "out cold, she made no sound"))
                .thenExecute(() -> {
                    TestMedical.out(her, false);
                    TestMedical.down(her, false);
                    leave(owner);
                    discard(her);
                })
                .thenSucceed();
    }

    /** One of a character without a voice: her lines shown only, no sound when hit. */
    @GameTest(template = FIELD, batch = "voice_silent", timeoutTicks = 200)
    public static void aCharacterWithoutAVoiceIsSilent(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = player(h, 20.5, 10.5, 0);
        CompanionEntity her = companion(h, 22.5, 10.5, owner, "gametest/assault", WeaponClass.RIFLE);
        List<LineSpoken> said = new ArrayList<>();
        h.startSequence()
                .thenIdle(20)
                .thenExecute(() -> {
                    SpeechLog.forget(her);
                    said.clear();
                    Speech.say(her, Lines.ACK_FOLLOW, Map.of());
                    hit(h, her, 1);
                })
                .thenIdle(2)
                .thenExecute(() -> {
                    said.addAll(SpeechLog.take(her));
                    try {
                        h.assertTrue(!said.isEmpty() && said.stream().allMatch(l -> l.voice() == null), "a line of hers was voiced: " + said);
                        h.assertFalse(Reactions.madeWithin(her, Reactions.HURT, 5), "hit, she made a sound she has none of");
                    } finally {
                        leave(owner);
                        discard(her);
                    }
                })
                .thenSucceed();
    }

    private static void hit(GameTestHelper h, CompanionEntity her, float amount) {
        her.invulnerableTime = 0;
        her.hurt(h.getLevel().damageSources().generic(), amount);
    }
}

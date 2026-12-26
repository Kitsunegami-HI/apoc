package dev.apoc.companion.gametest;

import static dev.apoc.companion.gametest.Squaddies.companion;
import static dev.apoc.companion.gametest.Squaddies.discard;
import static dev.apoc.companion.gametest.Squaddies.leave;
import static dev.apoc.companion.gametest.Squaddies.player;
import static dev.apoc.companion.gametest.Squaddies.sky;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Lines;
import dev.apoc.companion.brain.WeaponClass;
import dev.apoc.companion.recruit.Hires;
import dev.apoc.companion.speech.LineSpoken;
import dev.apoc.companion.squad.Squads;
import dev.apoc.companion.squad.WheelEntry;
import dev.apoc.lib.data.Condition;
import dev.apoc.lib.data.Reward;
import java.util.List;
import java.util.Map;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** What a story written as data can ask of a player's companion, and have her say ({@code story.StoryTypes}). */
@GameTestHolder(ApocCompanion.MODID)
@PrefixGameTestTemplate(false)
public final class StoryGameTests {
    private StoryGameTests() {}

    private static boolean with(ServerPlayer player, String who, String more) {
        return Condition.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("{\"type\": \"apoc_companion:companion\", \"who\": \"apoc_companion:" + who + "\"" + more + "}")).getOrThrow().test(player);
    }

    private static void say(ServerPlayer player, String who, String line, String more) {
        Reward.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("{\"type\": \"apoc_companion:say\", \"who\": \"apoc_companion:" + who + "\", \"line\": \"" + line + "\"" + more + "}"))
                .getOrThrow().grant(player);
    }

    /** Whether he has her, wherever she is; and, asked for more, whether she is there, up, near and following him. Only his own, and only her. */
    @GameTest(template = Squaddies.FIELD, batch = "story", timeoutTicks = 200)
    public static void whetherSheIsWithHim(GameTestHelper h) {
        ServerPlayer owner = player(h, 20.5, 10.5, 0), other = player(h, 10.5, 10.5, 0);
        CompanionEntity her = companion(h, 20.5, 7.5, owner, "kotoba", WeaponClass.RIFLE);
        Hires hires = Hires.of(h.getLevel().getServer());
        h.startSequence().thenIdle(5).thenExecute(() -> {
            try {
                h.assertFalse(with(owner, "kotoba", ""), "he has her before he has taken her on");
                hires.note(her.getUUID(), owner.getUUID(), "kotoba");
                h.assertTrue(with(owner, "kotoba", "") && !with(owner, "nekoyashiki", "") && !with(other, "kotoba", ""), "she is not his, or another is, or she is another's");
                h.assertTrue(with(owner, "kotoba", ", \"up\": true, \"within\": 8, \"follows\": true"), "beside him she is not with him");
                h.assertFalse(with(owner, "kotoba", ", \"up\": false") || with(owner, "kotoba", ", \"within\": 1") || with(owner, "kotoba", ", \"follows\": false"), "she is down, or no step away, or told to stay");
                Squads.wheel(owner, sky(), WheelEntry.HOLD_HERE);
                h.assertTrue(with(owner, "kotoba", ", \"follows\": false") && !with(owner, "kotoba", ", \"follows\": true"), "told to stay she follows");
                TestMedical.out(her, true);
                h.assertTrue(with(owner, "kotoba", ", \"up\": false") && !with(owner, "kotoba", ", \"up\": true"), "out cold she is up");
                her.discard();
                h.assertTrue(with(owner, "kotoba", "") && !with(owner, "kotoba", ", \"within\": 512") && !with(owner, "kotoba", ", \"up\": false"), "gone from there she is there, or not his any more");
            } finally {
                TestMedical.out(her, false);
                hires.forget(her.getUUID());
                leave(owner, other);
                discard(her);
            }
        }).thenSucceed();
    }

    /** She says the story's line at once, over what she was saying, for as long as it says; out cold she says nothing. */
    @GameTest(template = Squaddies.FIELD, batch = "story", timeoutTicks = 200)
    public static void sheSaysTheStorysLine(GameTestHelper h) {
        ServerPlayer owner = player(h, 20.5, 10.5, 0);
        CompanionEntity her = companion(h, 20.5, 7.5, owner, "kotoba", WeaponClass.RIFLE);
        Hires hires = Hires.of(h.getLevel().getServer());
        hires.note(her.getUUID(), owner.getUUID(), "kotoba");
        h.startSequence().thenIdle(5).thenExecute(() -> {
            try {
                SpeechLog.forget(her);
                dev.apoc.companion.speech.Speech.say(her, Lines.FIGHT_OVER, Map.of());
                say(owner, "kotoba", "gametest.one", ", \"seconds\": 2.5");
                say(owner, "kotoba", "gametest.two", "");
                List<LineSpoken> said = SpeechLog.take(her).stream().filter(line -> line.key().startsWith("gametest")).toList();
                h.assertTrue(said.stream().map(LineSpoken::key).toList().equals(List.of("gametest.one", "gametest.two")), "she said " + said.stream().map(LineSpoken::key).toList());
                h.assertTrue(said.get(0).ticks() == 50 && said.get(1).ticks() == 80 && said.get(0).heard().equals(List.of(owner)), "it stands there for " + said.get(0).ticks() + " and " + said.get(1).ticks());
                TestMedical.out(her, true);
                say(owner, "kotoba", "gametest.three", "");
                h.assertTrue(SpeechLog.take(her).stream().noneMatch(line -> line.key().startsWith("gametest")), "out cold she talks");
            } finally {
                TestMedical.out(her, false);
                hires.forget(her.getUUID());
                leave(owner);
                discard(her);
            }
        }).thenSucceed();
    }
}

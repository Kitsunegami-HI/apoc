package dev.apoc.companion.gametest;

import static dev.apoc.companion.gametest.Squaddies.companion;
import static dev.apoc.companion.gametest.Squaddies.discard;
import static dev.apoc.companion.gametest.Squaddies.leave;
import static dev.apoc.companion.gametest.Squaddies.player;
import static dev.apoc.companion.gametest.Squaddies.sky;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.Carried;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Lines;
import dev.apoc.companion.brain.Job;
import dev.apoc.companion.brain.SquadBrains;
import dev.apoc.companion.brain.WeaponClass;
import dev.apoc.companion.recruit.Hires;
import dev.apoc.companion.speech.LineSpoken;
import dev.apoc.companion.squad.Squads;
import dev.apoc.companion.squad.WheelEntry;
import dev.apoc.companion.story.HandsOff;
import dev.apoc.gear.ApocGear;
import dev.apoc.gear.Gear;
import dev.apoc.gear.GearSlot;
import dev.apoc.lib.data.Condition;
import dev.apoc.lib.data.Reward;
import dev.apoc.lib.service.Belongings;
import java.util.List;
import java.util.Map;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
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
                Reward.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("{\"type\": \"apoc_companion:follow\", \"who\": \"apoc_companion:kotoba\"}")).getOrThrow().grant(owner);
                h.assertTrue(with(owner, "kotoba", ", \"follows\": true"), "called back by a story she stays");
                h.assertTrue(with(owner, "kotoba", ", \"on_duty\": true") && !with(owner, "kotoba", ", \"on_duty\": false"), "taken on she is off duty");
                hires.setOnDuty(her.getUUID(), false);
                h.assertTrue(with(owner, "kotoba", ", \"on_duty\": false, \"within\": 8") && !with(owner, "kotoba", ", \"on_duty\": true"), "off duty she is on it");
                hires.setOnDuty(her.getUUID(), true);
                TestMedical.out(her, true);
                h.assertTrue(with(owner, "kotoba", ", \"up\": false") && !with(owner, "kotoba", ", \"up\": true"), "out cold she is up");
                her.discard();
                h.assertTrue(with(owner, "kotoba", "") && !with(owner, "kotoba", ", \"within\": 512") && !with(owner, "kotoba", ", \"up\": false"), "gone from there she is there, or not his any more");
                h.assertTrue(with(owner, "kotoba", ", \"on_duty\": true") && !with(owner, "kotoba", ", \"on_duty\": true, \"within\": 512") && !with(owner, "nekoyashiki", ", \"on_duty\": true"), "in no world she is off duty, or there, or another is on it");
            } finally {
                TestMedical.out(her, false);
                hires.forget(her.getUUID());
                leave(owner, other);
                discard(her);
            }
        }).thenSucceed();
    }

    /**
     * Told to leave his wounds to him, she does not go to him though she has what they want; allowed again she does. It holds
     * only in the dimension he was in, and through his death.
     */
    @GameTest(template = Squaddies.FIELD, batch = "story", timeoutTicks = 600)
    public static void sheLeavesHisWoundsToHim(GameTestHelper h) {
        ServerPlayer owner = player(h, 20.5, 10.5, 0);
        CompanionEntity her = companion(h, 20.5, 7.5, owner, "kotoba", WeaponClass.RIFLE);
        Carried.put(her, new ItemStack(Items.PAPER, 2));
        handsOff(owner, true);
        TestMedical.hurt(owner, true);
        h.startSequence().thenIdle(120).thenExecute(() -> {
            h.assertTrue(TestMedical.hurt(owner) && SquadBrains.job(her).kind() != Job.Kind.TREAT, "told to leave him be, she treats him");
            h.assertTrue(HandsOff.on(owner), "it is off by itself");
            handsOff(owner, false);
        }).thenWaitUntil(() -> h.assertFalse(TestMedical.hurt(owner), "allowed again, she has not treated him")).thenExecute(() -> {
            handsOff(owner, true);
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerChangedDimensionEvent(owner, Level.OVERWORLD, Level.NETHER));
            h.assertFalse(HandsOff.on(owner), "in another dimension it holds still");
            leave(owner);
            discard(her);
        }).thenSucceed();
    }

    private static void handsOff(ServerPlayer player, boolean on) {
        Reward.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("{\"type\": \"apoc_companion:hands_off\", \"on\": " + on + "}")).getOrThrow().grant(player);
    }

    /** {@code recruit ... bare}: one who is nobody's is his, where she is and with what she has on her; without the word she gets her kit. */
    @GameTest(template = Squaddies.FIELD, batch = "story", timeoutTicks = 200)
    public static void takenOnWithNothing(GameTestHelper h) {
        ServerPlayer owner = player(h, 20.5, 10.5, 0);
        CompanionEntity bare = companion(h, 20.5, 7.5, null, "kotoba", WeaponClass.NONE), kitted = companion(h, 22.5, 7.5, null, "nekoyashiki", WeaponClass.NONE);
        Hires hires = Hires.of(h.getLevel().getServer());
        h.startSequence().thenIdle(2).thenExecute(() -> {
            try {
                var commands = owner.server.getCommands();
                commands.performPrefixedCommand(owner.createCommandSourceStack().withPermission(2), "apoc_companion recruit " + bare.getStringUUID() + " @s bare");
                commands.performPrefixedCommand(owner.createCommandSourceStack().withPermission(2), "apoc_companion recruit " + kitted.getStringUUID() + " @s");
                h.assertTrue(with(owner, "kotoba", ", \"within\": 8") && with(owner, "nekoyashiki", ", \"within\": 8"), "they are not his");
                h.assertTrue(Belongings.of(bare).isEmpty() && Gear.of(bare).get(GearSlot.BACKPACK).isEmpty(), "she was given " + Belongings.of(bare) + " in " + Gear.of(bare).get(GearSlot.BACKPACK));
                // Of the kit there is only the pack here: no gun, so no rounds for it, and no apoc-medical.
                h.assertFalse(Gear.of(kitted).get(GearSlot.BACKPACK).isEmpty(), "the other was given nothing");
            } finally {
                hires.forget(bare.getUUID());
                hires.forget(kitted.getUUID());
                leave(owner);
                discard(bare, kitted);
            }
        }).thenSucceed();
    }

    /** What she had still to say when she was knocked out cold is not said by her lying there; one who is not says it in her turn. */
    @GameTest(template = Squaddies.FIELD, batch = "story", timeoutTicks = 400)
    public static void outColdSheSaysNothingMore(GameTestHelper h) {
        ServerPlayer owner = player(h, 20.5, 10.5, 0);
        CompanionEntity her = companion(h, 20.5, 7.5, owner, "kotoba", WeaponClass.RIFLE);
        Hires.of(h.getLevel().getServer()).note(her.getUUID(), owner.getUUID(), "kotoba");
        h.startSequence().thenIdle(5).thenExecute(() -> {
            say(owner, "kotoba", "gametest.one", ", \"seconds\": 2");
            h.assertTrue(dev.apoc.companion.speech.Speech.say(her, Lines.LOW_AMMO, Map.of()), "her line is not taken");
            SpeechLog.forget(her);
        }).thenWaitUntil(() -> h.assertTrue(saidLow(her), "up, she has not said it in her turn")).thenIdle(60).thenExecute(() -> {
            say(owner, "kotoba", "gametest.two", ", \"seconds\": 2");
            h.assertTrue(dev.apoc.companion.speech.Speech.say(her, Lines.LOW_MEDS, Map.of()), "her line is not taken");
            SpeechLog.forget(her);
            TestMedical.out(her, true);
        }).thenIdle(100).thenExecute(() -> {
            try {
                List<LineSpoken> said = SpeechLog.take(her);
                h.assertTrue(said.isEmpty(), "out cold she says " + said.stream().map(LineSpoken::key).toList());
            } finally {
                TestMedical.out(her, false);
                Hires.of(h.getLevel().getServer()).forget(her.getUUID());
                leave(owner);
                discard(her);
            }
        }).thenSucceed();
    }

    private static boolean saidLow(CompanionEntity her) {
        return SpeechLog.take(her).stream().anyMatch(line -> line.event().equals(Lines.LOW_AMMO));
    }

    /** What a story gives her goes where she keeps such a thing: the rig on her, the bow in her empty hand, the rest in the rig, and a second bow with it; what there is no room for lies at her feet. */
    @GameTest(template = Squaddies.FIELD, batch = "story", timeoutTicks = 200)
    public static void sheIsGivenThings(GameTestHelper h) {
        ServerPlayer owner = player(h, 20.5, 10.5, 0);
        CompanionEntity her = companion(h, 20.5, 7.5, owner, "kotoba", WeaponClass.NONE);
        h.startSequence().thenIdle(2).thenExecute(() -> {
            Hires.of(h.getLevel().getServer()).note(her.getUUID(), owner.getUUID(), "kotoba");
            try {
                give(owner, "nekoyashiki", "{\"id\": \"minecraft:apple\"}");
                h.assertTrue(Belongings.of(her).isEmpty(), "what was for another she has");
                give(owner, "kotoba", "{\"id\": \"apoc_gear:police_rig\"}, {\"id\": \"minecraft:crossbow\"}, {\"id\": \"minecraft:crossbow\"}, {\"id\": \"minecraft:arrow\", \"count\": 20}");
                h.assertTrue(Gear.of(her).get(GearSlot.RIG).is(ApocGear.POLICE_RIG.get()) && her.getMainHandItem().is(Items.CROSSBOW), "she wears " + Gear.of(her).get(GearSlot.RIG) + " and holds " + her.getMainHandItem());
                h.assertTrue(Carried.count(her, new ItemStack(Items.ARROW)) == 20 && Carried.count(her, new ItemStack(Items.CROSSBOW)) == 1, "in the rig are " + Belongings.of(her));
                give(owner, "kotoba", String.join(", ", java.util.Collections.nCopies(Carried.of(her).getSlots(), "{\"id\": \"minecraft:apple\", \"count\": 64}")));
                h.assertTrue(h.getLevel().getEntitiesOfClass(ItemEntity.class, her.getBoundingBox().inflate(2), e -> e.getItem().is(Items.APPLE)).size() == 2, "what there was no room for does not lie there");
            } finally {
                Hires.of(h.getLevel().getServer()).forget(her.getUUID());
                leave(owner);
                discard(her);
            }
        }).thenSucceed();
    }

    private static void give(ServerPlayer player, String who, String items) {
        Reward.CODEC.parse(RegistryOps.create(JsonOps.INSTANCE, player.registryAccess()), JsonParser.parseString("{\"type\": \"apoc_companion:give\", \"who\": \"apoc_companion:" + who + "\", \"items\": [" + items + "]}")).getOrThrow().grant(player);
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

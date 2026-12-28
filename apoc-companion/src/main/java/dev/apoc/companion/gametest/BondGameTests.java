package dev.apoc.companion.gametest;

import static dev.apoc.companion.gametest.Squaddies.*;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Doing;
import dev.apoc.companion.Lines;
import dev.apoc.companion.bond.Bond;
import dev.apoc.companion.bond.Bond.Event;
import dev.apoc.companion.brain.WeaponClass;
import dev.apoc.companion.hub.BondReport;
import dev.apoc.companion.recruit.Hires;
import dev.apoc.companion.recruit.Recruiting;
import dev.apoc.companion.recruit.Roster;
import dev.apoc.companion.squad.Squads;
import dev.apoc.companion.squad.WheelEntry;
import dev.apoc.lib.event.DownedEvent;
import dev.apoc.companion.speech.SubtitlePayload;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.neoforged.neoforge.network.registration.ChannelAttributes;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(ApocCompanion.MODID)
@PrefixGameTestTemplate(false)
public final class BondGameTests {
    private BondGameTests() {}

    private static ServerPlayer owner(GameTestHelper h) {
        CombatGameTests.clean(h);
        RecruitGameTests.noHires(h);
        return player(h, 20.5, 8.5, 0);
    }

    private static CompanionEntity hire(GameTestHelper h, ServerPlayer p, String who, int x) {
        var c = companion(h, x + .5, 9.5, p, who, WeaponClass.NONE);
        Recruiting.join(c, p.getUUID());
        return c;
    }

    private static Bond bond(ServerPlayer owner, CompanionEntity c) {
        return Hires.of(owner.server).bond(owner.getUUID(), c.getUUID());
    }

    private static void end(GameTestHelper h, ServerPlayer... players) {
        for (var p : players) Squads.forget(p.getUUID());
        leave(players);
        CombatGameTests.clean(h);
        RecruitGameTests.noHires(h);
    }

    @GameTest(template = FIELD, batch = "bond_owners")
    public static void twoOwnersAndOneName(GameTestHelper h) {
        var a = owner(h);
        var b = player(h, 22.5, 8.5, 0);
        var first = hire(h, a, "nekoyashiki", 18);
        var second = hire(h, b, "nekoyashiki", 23);
        try {
            var id = first.getUUID();
            h.assertTrue(!first.rapport().record(b, Event.MEAL), "wrong player");
            NeoForge.EVENT_BUS.post(new DownedEvent.Revive(first, null));
            NeoForge.EVENT_BUS.post(new DownedEvent.Revive(first, b));
            h.assertTrue(bond(a, first).equals(Bond.NEW), "gave credit for someone else's rescue");
            NeoForge.EVENT_BUS.post(new DownedEvent.Revive(first, a));
            Bond original = bond(a, first);
            h.assertTrue(original.trust() == 15 && original.confides(), "rescue not remembered");
            h.assertTrue(bond(b, first) == Bond.NEW && bond(b, second) == Bond.NEW, "wrong copy");
            var payload = BondReport.of(a);
            h.assertTrue(payload.entries().size() == 1 && !BondReport.of(b).entries().containsKey(id), "leaked to another owner");
            var buf = new FriendlyByteBuf(Unpooled.buffer());
            try {
                BondReport.CODEC.encode(buf, payload);
                h.assertTrue(BondReport.CODEC.decode(buf).equals(payload) && buf.readableBytes() == 0, "book wire format");
            } finally {
                buf.release();
            }
            Hires hires = Hires.of(a.server);
            h.assertTrue(Roster.park(hires, hires.of(id).orElseThrow(), first), "recall");
            var saved = hires.save(new CompoundTag(), h.getLevel().registryAccess());
            var loaded = Hires.read(saved, h.getLevel().registryAccess());
            h.assertTrue(loaded.bond(a.getUUID(), id).equals(original), "world reload");
            loaded.note(id, b.getUUID(), "nekoyashiki");
            h.assertTrue(loaded.bond(b.getUUID(), id).equals(Bond.NEW), "transferred history");
            var back = Roster.putBack(a, hires.of(id).orElseThrow());
            h.assertTrue(back != null && !back.rapport().record(a, Event.RESCUE) && bond(a, back).equals(original), "recall reset cooldown");
            hires.forget(id);
            h.assertTrue(!BondReport.of(a).entries().containsKey(id), "stale journal");
            discard(back);
        } finally {
            discard(first, second);
            end(h, a, b);
        }
        h.succeed();
    }

    @GameTest(template = FIELD, batch = "bond_actions")
    public static void foodMustActuallyChangeHandsAndCareHasDirection(GameTestHelper h) {
        var p = owner(h);
        var c = hire(h, p, "senryou", 18);
        var medic = hire(h, p, "kotoba", 22);
        try {
            c.setSatiety(20);
            p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
            Squads.wheel(p, at(c), WheelEntry.OFFER_FOOD);
            h.assertTrue(bond(p, c) == Bond.NEW, "failed gift");
            p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BREAD, 3));
            Squads.wheel(p, at(c), WheelEntry.OFFER_FOOD);
            Squads.wheel(p, at(c), WheelEntry.OFFER_FOOD);
            h.assertTrue(bond(p, c).affection() == 5 && bond(p, c).memories().get(Event.FOOD).times() == 1, "ration spam");
            NeoForge.EVENT_BUS.post(new DownedEvent.Revive(p, medic));
            h.assertTrue(bond(p, medic).memories().containsKey(Event.AID) && !bond(p, medic).memories().containsKey(Event.RESCUE), "reversed care");
        } finally {
            discard(c, medic);
            end(h, p);
        }
        h.succeed();
    }

    @GameTest(template = FIELD, batch = "bond_company", timeoutTicks = 460)
    public static void stayTogetherThenLookAtTheSameMark(GameTestHelper h) {
        var p = owner(h);
        var c = hire(h, p, "nekoyashiki", 18);
        c.setSatiety(95);
        h.startSequence().thenIdle(25).thenExecute(() -> Squads.wheel(p, sky(), WheelEntry.DOWNTIME))
                .thenWaitUntil(() -> h.assertTrue(c.relaxed() && c.stance() == Doing.Stance.SIT, "not settled " + c.body().describe()))
                .thenExecuteFor(95, () -> {
                    p.setShiftKeyDown(true);
                    face(p, c.getEyePosition());
                }).thenExecute(() -> {
                    h.assertTrue(bond(p, c).affection() == 7, "quiet company " + bond(p, c) + " " + c.body().describe());
                    p.setShiftKeyDown(false);
                    Squads.wheel(p, ground(h, 20, 14), WheelEntry.MARK);
                    h.assertTrue(!bond(p, c).memories().containsKey(Event.POINT), "instant credit");
                }).thenWaitUntil(() -> h.assertTrue(bond(p, c).memories().containsKey(Event.POINT), "did not look at mark"))
                .thenExecute(() -> {
                    h.assertTrue(bond(p, c).affection() == 11, "wrong response");
                    discard(c);
                    end(h, p);
                }).thenSucceed();
    }

    @GameTest(template = FIELD, batch = "akari_company", timeoutTicks = 500)
    public static void akariWarmsUpAndListensToAPoint(GameTestHelper h) {
        var p = owner(h);
        var c = hire(h, p, "uzuki_akari", 18);
        c.setSatiety(95);
        h.assertTrue(c.rapport().record(p, Event.FOOD) && c.rapport().record(p, Event.MEAL)
                && c.rapport().record(p, Event.RESCUE) && bond(p, c).close(), "not familiar");
        h.startSequence().thenIdle(25).thenExecute(() -> Squads.wheel(p, sky(), WheelEntry.DOWNTIME))
                .thenWaitUntil(() -> h.assertTrue(c.relaxed() && c.stance() == Doing.Stance.SIT, "not seated"))
                .thenExecuteFor(95, () -> {
                    p.setShiftKeyDown(true);
                    face(p, c.getEyePosition());
                }).thenExecute(() -> {
                    h.assertTrue(bond(p, c).memories().containsKey(Event.COMPANY) && c.action().equals("act_thanks"), "no shy thanks");
                    p.setShiftKeyDown(false);
                }).thenIdle(50).thenExecute(() -> Squads.wheel(p, ground(h, 20, 14), WheelEntry.MARK))
                .thenWaitUntil(() -> h.assertTrue(bond(p, c).memories().containsKey(Event.POINT), "did not listen"))
                .thenExecute(() -> {
                    h.assertTrue(c.action().equals("act_listen") && bond(p, c).trust() == 26, "wrong response to mark");
                    discard(c);
                    end(h, p);
                }).thenSucceed();
    }

    @GameTest(template = FIELD, batch = "haru_company", timeoutTicks = 520)
    public static void haruLeansInThenListensToHerCaptain(GameTestHelper h) {
        var p = owner(h);
        var c = hire(h, p, "makino_haru", 18);
        c.setSatiety(95);
        h.assertTrue(c.rapport().record(p, Event.FOOD) && c.rapport().record(p, Event.MEAL)
                && c.rapport().record(p, Event.RESCUE) && bond(p, c).close(), "not familiar");
        h.startSequence().thenIdle(25).thenExecute(() -> Squads.wheel(p, sky(), WheelEntry.DOWNTIME))
                .thenWaitUntil(() -> h.assertTrue(c.relaxed() && c.stance() == Doing.Stance.SIT, "not seated"))
                .thenExecuteFor(95, () -> {
                    p.setShiftKeyDown(true);
                    face(p, c.getEyePosition());
                }).thenExecute(() -> {
                    h.assertTrue(bond(p, c).memories().containsKey(Event.COMPANY) && c.action().equals("act_thanks"), "no happy ears");
                    p.setShiftKeyDown(false);
                }).thenIdle(50).thenExecute(() -> Squads.wheel(p, ground(h, 20, 14), WheelEntry.MARK))
                .thenWaitUntil(() -> h.assertTrue(bond(p, c).memories().containsKey(Event.POINT), "did not listen"))
                .thenExecute(() -> {
                    h.assertTrue(c.action().equals("act_listen") && bond(p, c).trust() == 25, "wrong response to mark");
                    discard(c);
                    end(h, p);
                }).thenSucceed();
    }

    @GameTest(template = FIELD, batch = "yui_company", timeoutTicks = 520)
    public static void yuiHugsHerTailThenChecksAMark(GameTestHelper h) {
        var p = owner(h);
        var c = hire(h, p, "haibara_yui", 18);
        c.setSatiety(95);
        h.assertTrue(c.rapport().record(p, Event.FOOD) && c.rapport().record(p, Event.MEAL)
                && c.rapport().record(p, Event.RESCUE) && bond(p, c).close(), "not familiar");
        h.startSequence().thenIdle(25).thenExecute(() -> Squads.wheel(p, sky(), WheelEntry.DOWNTIME))
                .thenWaitUntil(() -> h.assertTrue(c.relaxed() && c.stance() == Doing.Stance.SIT, "not seated"))
                .thenExecuteFor(95, () -> {
                    p.setShiftKeyDown(true);
                    face(p, c.getEyePosition());
                }).thenExecute(() -> {
                    h.assertTrue(bond(p, c).memories().containsKey(Event.COMPANY) && c.action().equals("act_tail_hug"), "missing tail hug");
                    p.setShiftKeyDown(false);
                }).thenIdle(110).thenExecute(() -> Squads.wheel(p, ground(h, 20, 14), WheelEntry.MARK))
                .thenWaitUntil(() -> h.assertTrue(bond(p, c).memories().containsKey(Event.POINT), "did not listen"))
                .thenExecute(() -> {
                    h.assertTrue(c.action().equals("act_listen") && bond(p, c).trust() == 27, "wrong response to mark");
                    discard(c);
                    end(h, p);
                }).thenSucceed();
    }

    @GameTest(template = FIELD, batch = "haru_return", timeoutTicks = 450)
    public static void haruWaitsUntilReleasedThenWelcomesHerCaptain(GameTestHelper h) {
        var p = owner(h);
        var c = hire(h, p, "makino_haru", 18);
        c.setSatiety(95);
        h.startSequence().thenIdle(30).thenExecute(() -> Squads.wheel(p, sky(), WheelEntry.DOWNTIME))
                .thenIdle(20).thenExecute(() -> Squads.wheel(p, sky(), WheelEntry.HOLD_HERE))
                .thenWaitUntil(() -> h.assertTrue(job(c).kind() == dev.apoc.companion.brain.Job.Kind.HOLD, "not holding"))
                .thenExecute(() -> p.teleportTo(p.getX() + 13, p.getY(), p.getZ()))
                .thenWaitUntil(() -> h.assertTrue(c.action().equals("act_wait_captain"), "no wait gesture"))
                .thenExecute(() -> {
                    h.assertTrue(c.distanceToSqr(p) > 100, "left the post");
                    Squads.wheel(p, sky(), WheelEntry.FOLLOW);
                }).thenWaitUntil(() -> h.assertTrue(c.action().equals("act_welcome") || Lines.HOMECOMING.equals(c.lastLine()),
                        "no reunion: " + c.action() + " " + c.lastLine() + " " + job(c).kind()))
                .thenExecute(() -> {
                    discard(c);
                    end(h, p);
                }).thenSucceed();
    }

    @GameTest(template = FIELD, batch = "haru_rescue")
    public static void onlyASharedRescueCreatesAMemory(GameTestHelper h) {
        var p = owner(h);
        var other = player(h, 25.5, 8.5, 0);
        var scout = hire(h, p, "makino_haru", 18);
        var patient = hire(h, p, "kotoba", 21);
        var stranger = hire(h, other, "makino_haru", 22);
        try {
            NeoForge.EVENT_BUS.post(new DownedEvent.Revive(patient, p));
            h.assertFalse(bond(p, scout).memories().containsKey(Event.JOINT_RESCUE), "remembered an unseen rescue");
            TestMedical.DOWN.add(patient);
            long now = h.getLevel().getGameTime();
            h.assertFalse(stranger.rapport().sight(patient, now), "tracked another player's casualty");
            h.assertTrue(scout.rapport().sight(patient, now), "missed nearby casualty");
            TestMedical.DOWN.remove(patient);
            NeoForge.EVENT_BUS.post(new DownedEvent.Revive(patient, p));
            var together = bond(p, scout);
            h.assertTrue(together.trust() == 12 && together.confides()
                    && Bond.load(together.save()).memories().containsKey(Event.JOINT_RESCUE), "lost joint rescue");
            NeoForge.EVENT_BUS.post(new DownedEvent.Revive(patient, scout));
            h.assertTrue(together.equals(bond(p, scout)) && bond(other, stranger).memories().isEmpty(), "double credit or shared memory");
        } finally {
            TestMedical.DOWN.remove(patient);
            discard(scout, patient, stranger);
            end(h, p, other);
        }
        h.succeed();
    }

    private static boolean heard(ServerPlayer player, String key) {
        EmbeddedChannel channel = (EmbeddedChannel) player.connection.getConnection().channel();
        channel.runPendingTasks();
        channel.flushOutbound();
        boolean found = false;
        for (Object o; (o = channel.readOutbound()) != null; ) {
            if (o instanceof ClientboundCustomPayloadPacket packet && packet.payload() instanceof SubtitlePayload s && s.key().equals(key)) found = true;
        }
        return found;
    }

    @GameTest(template = FIELD, batch = "bond_story", timeoutTicks = 340)
    public static void remembersHerRescuerOnlyWhenItIsQuiet(GameTestHelper h) {
        var p = owner(h);
        var friend = player(h, 23.5, 8.5, 0);
        var c = hire(h, p, "nekoyashiki", 18);
        var team = squad(h, p, friend);
        for (var viewer : java.util.List.of(p, friend)) {
            ChannelAttributes.getOrCreateAdHocChannels(viewer.connection.getConnection()).add(BondReport.TYPE.id());
        }
        NeoForge.EVENT_BUS.post(new DownedEvent.Revive(c, p));
        h.startSequence().thenIdle(201).thenExecute(() -> {
            Squads.wheel(p, sky(), WheelEntry.HOLD_FIRE);
            h.assertTrue(!c.rapport().chat(now(h)), "broke silence");
            Squads.orders(p).engage(dev.apoc.companion.squad.Engagement.DEFAULT);
        }).thenWaitUntil(() -> h.assertTrue(c.rapport().chat(now(h)), "no recollection"))
                .thenIdle(2).thenExecute(() -> {
                    String line = "apoc_companion.bond.nekoyashiki.rescue";
                    boolean ownerGot = heard(p, line), otherGot = heard(friend, line);
                    var log = SpeechLog.take(c).stream().filter(l -> l.key().equals(line)).toList();
                    h.assertTrue(log.size() == 1 && log.getFirst().heard().equals(java.util.List.of(p)), "personal line audience");
                    h.assertTrue(ownerGot && !otherGot, "personal line owner=" + ownerGot + " other=" + otherGot);
                    h.assertTrue(!c.rapport().chat(now(h)), "repeated story");
                    h.getLevel().getScoreboard().removePlayerTeam(team);
                    discard(c);
                    end(h, p, friend);
                }).thenSucceed();
    }

    @GameTest(template = FIELD, batch = "bond_cover")
    public static void coveringIsSpecificToTheAttacker(GameTestHelper h) {
        var p = owner(h);
        var her = hire(h, p, "kosaka_akane", 18);
        var attacker = CombatGameTests.standing(h, 18.5, 13);
        var other = CombatGameTests.standing(h, 24.5, 13);
        try {
            her.hurt(her.damageSources().mobAttack(attacker), 3);
            NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.entity.living.LivingDeathEvent(other, p.damageSources().playerAttack(p)));
            h.assertTrue(bond(p, her) == Bond.NEW, "unrelated kill rewarded");
            NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.entity.living.LivingDeathEvent(attacker, p.damageSources().playerAttack(p)));
            h.assertTrue(bond(p, her).trust() == 9, "missed cover");
        } finally {
            discard(her, attacker, other);
            end(h, p);
        }
        h.succeed();
    }
}

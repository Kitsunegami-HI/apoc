package dev.apoc.companion.gametest;

import static dev.apoc.companion.gametest.CasualtyGameTests.events;
import static dev.apoc.companion.gametest.CasualtyGameTests.on;
import static dev.apoc.companion.gametest.CasualtyGameTests.paper;
import static dev.apoc.companion.gametest.CasualtyGameTests.said;
import static dev.apoc.companion.gametest.CasualtyGameTests.what;
import static dev.apoc.companion.gametest.CombatGameTests.key;
import static dev.apoc.companion.gametest.CombatGameTests.sees;
import static dev.apoc.companion.gametest.CombatGameTests.shooter;
import static dev.apoc.companion.gametest.Squaddies.FIELD;
import static dev.apoc.companion.gametest.Squaddies.at;
import static dev.apoc.companion.gametest.Squaddies.companion;
import static dev.apoc.companion.gametest.Squaddies.discard;
import static dev.apoc.companion.gametest.Squaddies.ground;
import static dev.apoc.companion.gametest.Squaddies.leave;
import static dev.apoc.companion.gametest.Squaddies.player;
import static dev.apoc.companion.gametest.Squaddies.sky;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.Carried;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Lines;
import dev.apoc.companion.brain.Job;
import dev.apoc.companion.brain.SquadBrains;
import dev.apoc.companion.brain.WeaponClass;
import dev.apoc.companion.recruit.Hires;
import dev.apoc.companion.recruit.Recruiting;
import dev.apoc.companion.rescue.Plight;
import dev.apoc.companion.speech.LineSpoken;
import dev.apoc.companion.squad.Squads;
import dev.apoc.companion.squad.WheelEntry;
import dev.apoc.lib.event.DownedEvent;
import dev.apoc.mobs.bandit.Bandit;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * One of the squad held (待救) brought round with a surgery kit by one of them (design doc: companions, 倒下、待救和复活;
 * 小队 AI, 实际做法：救治), only while she lies on a surgery bed (lib 1.31.0; off one: one says she has to be laid on one,
 * and nobody goes, on order or not): on his order, whatever the rule, one who carries a kit goes (none: one says so, and nobody goes);
 * under free fire they go on their own at a quiet moment (not while an enemy sees her, not one kept down, not from afar
 * nor out of a retreat), a medic first, after anyone living down; under his lead, only on his order. Up again, she is well, back on duty, and her wounds are treated.
 *
 * <p>In the 40 × 8 × 40 field. The test server has none of the other mods: apoc-medical is stood in for by
 * {@link TestMedical} (shears are the surgery kit, which take {@link TestMedical#KIT_TICKS}; paper the bandage), and the
 * tests post {@code DownedEvent.Dying} as it does, holding her when it is called off. She is taken on for it (her 待救 is
 * her hire's), and hires are the world's: each test is a batch of its own and begins and ends with nobody taken on.
 */
@GameTestHolder(ApocCompanion.MODID)
@PrefixGameTestTemplate(false)
public final class KitRescueGameTests {
    private KitRescueGameTests() {}

    private static void clean(GameTestHelper h) {
        CombatGameTests.clean(h);
        RecruitGameTests.noHires(h);
        TestMedical.DOWN.clear();
        TestMedical.OUT.clear();
        TestMedical.HELD.clear();
        TestMedical.HURT.clear();
        TestMedical.HELPED.clear();
        TestMedical.KIT_HELD.clear();
        TestMedical.KITTED.clear();
        TestMedical.TREATED.clear();
        TestMedical.BED.clear();
        TestRescue.reset();
    }

    /** {@code owner}'s companion at {@code x, z}, taken on (her hire is what 待救 is kept in). */
    private static CompanionEntity hired(GameTestHelper h, double x, double z, ServerPlayer owner) {
        CompanionEntity her = companion(h, x, z, owner, "gametest/assault", WeaponClass.RIFLE);
        Recruiting.join(her, owner.getUUID());
        return her;
    }

    /**
     * {@code her} about to die, as apoc-medical asks first: her death called off, she waits to be rescued, held; and laid on
     * a surgery bed where she lies (as one who carries her does), where a kit brings her round.
     */
    private static void fall(GameTestHelper h, CompanionEntity her) {
        fall(h, her, true);
    }

    private static void fall(GameTestHelper h, CompanionEntity her, boolean onBed) {
        boolean off = NeoForge.EVENT_BUS.post(new DownedEvent.Dying(her, h.getLevel().damageSources().generic())).isCanceled();
        h.assertTrue(off, "her death was not called off");
        TestMedical.hold(her);
        if (onBed) TestMedical.BED.add(her);
    }

    /** Whether {@code her} waits to be rescued: held, 待救 by her hire, out of the squad's brain. */
    private static boolean waits(GameTestHelper h, CompanionEntity her) {
        return TestMedical.HELD.contains(her) && Hires.of(h.getLevel().getServer()).plight(her.getUUID()) == Plight.AWAITING && SquadBrains.of(her) == null;
    }

    /** Gives {@code c} the stand-in's surgery kit (shears) among what she carries. */
    private static void kit(CompanionEntity c) {
        Carried.put(c, new ItemStack(Items.SHEARS));
    }

    /** The charges spent of the kit {@code c} carries; -1 for none on her. */
    private static int spent(CompanionEntity c) {
        var carried = Carried.of(c);
        for (int i = 0; i < carried.getSlots(); i++) if (carried.getStackInSlot(i).is(Items.SHEARS)) return carried.getStackInSlot(i).getDamageValue();
        return -1;
    }

    /** Whether the one who brought {@code held} round was {@code by}, and only {@code by}, once. */
    private static boolean broughtRoundBy(LivingEntity by, LivingEntity held) {
        List<LivingEntity[]> kitted = TestMedical.KITTED.stream().filter(k -> k[1] == held).toList();
        return kitted.size() == 1 && kitted.getFirst()[0] == by;
    }

    /** Whether any of {@code all} is sent to bring {@code held} round now. */
    private static boolean anyRescuing(LivingEntity held, CompanionEntity... all) {
        for (CompanionEntity c : all) if (on(c, Job.Kind.RESCUE, held)) return true;
        return false;
    }

    // --- on his order

    /**
     * Holding fire, one of them waits to be rescued close by: nobody goes on their own. He orders it (a ping on her): the
     * medic, who carries a kit, answers with her name, goes, kneels at her with the kit's motion, and brings her round, a
     * charge of her kit spent. She is well again and back on duty, and the medic then treats her wounds with a bandage.
     */
    @GameTest(template = FIELD, batch = "kit_ordered", timeoutTicks = 1000)
    public static void anOrderedRescueBringsHerRoundEvenHoldingFire(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = player(h, 20.5, 6.5, 0);
        CompanionEntity medic = companion(h, 15.5, 7.5, owner, "kotoba", WeaponClass.RIFLE);
        CompanionEntity her = hired(h, 22.5, 12.5, owner);
        kit(medic);
        paper(medic, 1);
        boolean[] early = {false}, ordered = {false};
        List<LineSpoken> said = new ArrayList<>();
        h.onEachTick(() -> {
            if (!ordered[0] && on(medic, Job.Kind.RESCUE, her)) early[0] = true;
            said.addAll(SpeechLog.take(medic, her));
        });
        h.startSequence()
                .thenExecute(() -> Squads.wheel(owner, sky(), WheelEntry.HOLD_FIRE))
                .thenIdle(10)
                .thenExecute(() -> fall(h, her))
                .thenWaitUntil(() -> h.assertTrue(waits(h, her), "she does not wait to be rescued"))
                .thenIdle(60)
                .thenExecute(() -> {
                    h.assertFalse(early[0], "holding fire, the medic went to her unordered");
                    h.assertTrue(TestMedical.HELD.contains(her), "she was brought round unordered");
                    said.clear();
                    ordered[0] = true;
                    Squads.ping(owner, at(her));
                    h.assertTrue(Squads.orders(owner).help(medic.getUUID()) != null, "pinging her gave no order to help her");
                })
                .thenWaitUntil(() -> h.assertTrue(on(medic, Job.Kind.RESCUE, her), "the medic is not sent to her: " + what(medic)))
                .thenWaitUntil(() -> h.assertFalse(TestMedical.HELD.contains(her), "she is not brought round: " + what(medic) + " " + medic.body().describe()))
                .thenExecute(() -> {
                    h.assertTrue(broughtRoundBy(medic, her), "the medic did not bring her round, once");
                    h.assertTrue(spent(medic) == 1, "not a charge of the medic's kit spent: " + spent(medic));
                    h.assertTrue(medic.action().equals("act_med_kit"), "the medic did not play the kit: " + medic.action());
                    LineSpoken answer = said(said, medic, Lines.REVIVING);
                    h.assertTrue(answer != null && answer.fills().get("name") != null && answer.fills().get("name").getString().equals(her.getDisplayName().getString()),
                            "the medic did not answer with her name: " + events(said));
                })
                .thenWaitUntil(() -> h.assertTrue(Hires.of(h.getLevel().getServer()).plight(her.getUUID()) == Plight.FINE && SquadBrains.of(her) != null,
                        "up again, she is not well and on duty"))
                .thenWaitUntil(() -> h.assertFalse(TestMedical.HURT.contains(her), "her wounds are not treated: " + what(medic, her)))
                .thenExecute(() -> {
                    try {
                        h.assertTrue(CasualtyGameTests.treatedOnceBy(medic, her), "the medic did not treat her wounds, once");
                    } finally {
                        leave(owner);
                        discard(medic, her);
                        clean(h);
                    }
                })
                .thenSucceed();
    }

    /**
     * He orders her rescued and none of them carries a kit: nobody goes, and one of them says she has no surgery kit, once.
     * Given a kit, one of them goes on the order still standing and brings her round.
     */
    @GameTest(template = FIELD, batch = "kit_none", timeoutTicks = 1000)
    public static void orderedWithNoKitNobodyGoesAndOneSaysSo(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = player(h, 20.5, 6.5, 0);
        CompanionEntity a = companion(h, 15.5, 7.5, owner, null, WeaponClass.RIFLE);
        CompanionEntity b = companion(h, 25.5, 7.5, owner, "gametest/support", WeaponClass.MG);
        CompanionEntity her = hired(h, 20.5, 12.5, owner);
        boolean[] armed = {false}, went = {false};
        List<LineSpoken> said = new ArrayList<>();
        h.onEachTick(() -> {
            if (!armed[0]) {
                for (CompanionEntity c : List.of(a, b)) {
                    Job j = SquadBrains.job(c);
                    if (her.getUUID().equals(j.about()) && (j.kind() == Job.Kind.RESCUE || j.kind() == Job.Kind.HELP_UP)) went[0] = true;
                }
            }
            said.addAll(SpeechLog.take(a, b, her));
        });
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> fall(h, her))
                .thenWaitUntil(() -> h.assertTrue(waits(h, her), "she does not wait to be rescued"))
                .thenExecute(() -> {
                    said.clear();
                    Squads.ping(owner, at(her));
                })
                .thenIdle(100)
                .thenExecute(() -> {
                    h.assertFalse(went[0], "with no kit among them, one went to her: " + what(a, b));
                    h.assertTrue(TestMedical.HELD.contains(her), "she was brought round with no kit");
                    List<LineSpoken> none = said.stream().filter(l -> l.event().equals(Lines.NO_ITEM)).toList();
                    h.assertTrue(none.size() == 1 && (none.getFirst().her() == a || none.getFirst().her() == b), "not one of them said she has no kit: " + events(said));
                    h.assertTrue(key(none.getFirst().fills().get("item")).equals("apoc_companion.squad.item.surgery_kit"), "not the surgery kit that is missing");
                    h.assertTrue(said(said, a, Lines.REVIVING) == null && said(said, b, Lines.REVIVING) == null, "one said she is coming: " + events(said));
                    armed[0] = true;
                    kit(b);
                })
                .thenWaitUntil(() -> h.assertFalse(TestMedical.HELD.contains(her), "given a kit, no one brought her round: " + what(a, b)))
                .thenExecute(() -> {
                    try {
                        h.assertTrue(broughtRoundBy(b, her), "the one given the kit did not bring her round");
                        h.assertTrue(spent(b) == 1, "not a charge of her kit spent: " + spent(b));
                    } finally {
                        leave(owner);
                        discard(a, b, her);
                        clean(h);
                    }
                })
                .thenSucceed();
    }

    /**
     * He orders her rescued while she does not lie on a surgery bed: nobody goes, though the medic carries a kit; one of them
     * says she has to be laid on a surgery bed first, with her name, once, and nobody says she is coming. Under free fire
     * meanwhile nobody goes on their own either. Laid on a bed, the medic goes on the order still standing and brings her
     * round.
     */
    @GameTest(template = FIELD, batch = "kit_off_bed", timeoutTicks = 1000)
    public static void orderedOffABedOneSaysSoAndTheyGoOnceSheIsOnOne(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = player(h, 20.5, 6.5, 0);
        CompanionEntity medic = companion(h, 15.5, 7.5, owner, "kotoba", WeaponClass.RIFLE);
        CompanionEntity b = companion(h, 25.5, 7.5, owner, "gametest/support", WeaponClass.MG);
        CompanionEntity her = hired(h, 20.5, 12.5, owner);
        kit(medic);
        boolean[] bedded = {false}, went = {false};
        List<LineSpoken> said = new ArrayList<>();
        h.onEachTick(() -> {
            if (!bedded[0]) {
                for (CompanionEntity c : List.of(medic, b)) {
                    Job j = SquadBrains.job(c);
                    if (her.getUUID().equals(j.about()) && (j.kind() == Job.Kind.RESCUE || j.kind() == Job.Kind.HELP_UP)) went[0] = true;
                }
            }
            said.addAll(SpeechLog.take(medic, b, her));
        });
        h.startSequence()
                .thenExecute(() -> Squads.wheel(owner, sky(), WheelEntry.FREE_FIRE))
                .thenIdle(10)
                .thenExecute(() -> fall(h, her, false))
                .thenWaitUntil(() -> h.assertTrue(waits(h, her), "she does not wait to be rescued"))
                .thenIdle(60)
                .thenExecute(() -> {
                    h.assertFalse(went[0], "off a bed, one went to her on their own: " + what(medic, b));
                    said.clear();
                    Squads.ping(owner, at(her));
                })
                .thenIdle(100)
                .thenExecute(() -> {
                    h.assertFalse(went[0], "off a bed, one went to her on his order: " + what(medic, b));
                    h.assertTrue(TestMedical.HELD.contains(her), "she was brought round off a bed");
                    List<LineSpoken> bed = said.stream().filter(l -> l.event().equals(Lines.NEEDS_BED)).toList();
                    h.assertTrue(bed.size() == 1 && (bed.getFirst().her() == medic || bed.getFirst().her() == b), "not one of them said she needs a bed: " + events(said));
                    h.assertTrue(bed.getFirst().fills().get("name") != null && bed.getFirst().fills().get("name").getString().equals(her.getDisplayName().getString()),
                            "not with her name: " + bed.getFirst().fills());
                    h.assertTrue(said(said, medic, Lines.REVIVING) == null && said(said, b, Lines.REVIVING) == null
                            && said.stream().noneMatch(l -> l.event().equals(Lines.NO_ITEM)), "one said she is coming, or has no kit: " + events(said));
                    bedded[0] = true;
                    TestMedical.BED.add(her);
                })
                .thenWaitUntil(() -> h.assertFalse(TestMedical.HELD.contains(her), "on a bed, no one brought her round: " + what(medic, b)))
                .thenExecute(() -> {
                    try {
                        h.assertTrue(broughtRoundBy(medic, her), "the medic did not bring her round");
                        h.assertTrue(spent(medic) == 1, "not a charge of her kit spent: " + spent(medic));
                    } finally {
                        leave(owner);
                        discard(medic, b, her);
                        clean(h);
                    }
                })
                .thenSucceed();
    }

    // --- on their own

    /**
     * Free fire, a bandit in the open sees where she waits: the medic, who carries a kit, does not go to her while it does.
     * It gone, the medic goes on her own, says she is coming with her name, and brings her round.
     */
    @GameTest(template = FIELD, batch = "kit_free_fire", timeoutTicks = 1400)
    public static void freeFireTheyGoOnTheirOwnOnceNoEnemySeesHer(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = player(h, 20.5, 6.5, 0);
        CompanionEntity medic = companion(h, 16.5, 8.5, owner, "kotoba", WeaponClass.RIFLE);
        CompanionEntity her = hired(h, 20.5, 14.5, owner);
        kit(medic);
        Bandit[] it = {null};
        boolean[] seenAndWent = {false};
        List<LineSpoken> said = new ArrayList<>();
        h.onEachTick(() -> {
            if (it[0] != null && it[0].isAlive() && on(medic, Job.Kind.RESCUE, her)) seenAndWent[0] = true;
            said.addAll(SpeechLog.take(medic));
        });
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    Squads.wheel(owner, sky(), WheelEntry.FREE_FIRE);
                    it[0] = shooter(h, 20.5, 30.5);
                })
                .thenWaitUntil(() -> h.assertTrue(SquadBrains.of(medic) != null && SquadBrains.of(medic).board().anyKnown(), "the bandit is not known"))
                .thenExecute(() -> {
                    fall(h, her);
                    h.assertTrue(sees(h, it[0], her.position().add(0, 0.3, 0)), "the bandit does not see where she waits");
                })
                .thenWaitUntil(() -> h.assertTrue(waits(h, her), "she does not wait to be rescued"))
                .thenIdle(100)
                .thenExecute(() -> {
                    h.assertFalse(seenAndWent[0], "the medic went to her while the bandit saw her: " + what(medic));
                    h.assertTrue(TestMedical.HELD.contains(her), "she was brought round while the bandit saw her");
                    said.clear();
                    it[0].discard();
                })
                .thenWaitUntil(() -> h.assertTrue(on(medic, Job.Kind.RESCUE, her), "with the bandit gone, the medic does not go to her: " + what(medic)))
                .thenWaitUntil(() -> h.assertFalse(TestMedical.HELD.contains(her), "she is not brought round: " + what(medic) + " " + medic.body().describe()))
                .thenExecute(() -> {
                    try {
                        h.assertFalse(seenAndWent[0], "the medic went to her while the bandit saw her");
                        h.assertTrue(broughtRoundBy(medic, her), "the medic did not bring her round");
                        h.assertTrue(spent(medic) == 1, "not a charge of her kit spent: " + spent(medic));
                        LineSpoken coming = said(said, medic, Lines.REVIVING);
                        h.assertTrue(coming != null && coming.fills().get("name") != null && coming.fills().get("name").getString().equals(her.getDisplayName().getString()),
                                "going on her own, she did not say she is coming, with her name: " + events(said));
                    } finally {
                        leave(owner);
                        discard(medic, her, it[0]);
                        clean(h);
                    }
                })
                .thenSucceed();
    }

    /**
     * On his lead (the default), calm, the medic with a kit close by: nobody goes to her on their own. He switches to free
     * fire: then the medic goes and brings her round.
     */
    @GameTest(template = FIELD, batch = "kit_on_lead", timeoutTicks = 900)
    public static void onHisLeadNobodyGoesOnTheirOwn(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = player(h, 20.5, 6.5, 0);
        CompanionEntity medic = companion(h, 16.5, 8.5, owner, "kotoba", WeaponClass.RIFLE);
        CompanionEntity her = hired(h, 18.5, 11.5, owner);
        kit(medic);
        boolean[] free = {false}, went = {false};
        h.onEachTick(() -> {
            if (!free[0] && on(medic, Job.Kind.RESCUE, her)) went[0] = true;
        });
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> fall(h, her))
                .thenWaitUntil(() -> h.assertTrue(waits(h, her), "she does not wait to be rescued"))
                .thenIdle(150)
                .thenExecute(() -> {
                    h.assertFalse(went[0], "on his lead, the medic went to her unordered: " + what(medic));
                    h.assertTrue(TestMedical.HELD.contains(her), "on his lead, she was brought round unordered");
                    free[0] = true;
                    Squads.wheel(owner, sky(), WheelEntry.FREE_FIRE);
                })
                .thenWaitUntil(() -> h.assertFalse(TestMedical.HELD.contains(her), "free fire, she is not brought round: " + what(medic)))
                .thenExecute(() -> {
                    try {
                        h.assertTrue(broughtRoundBy(medic, her), "the medic did not bring her round");
                    } finally {
                        leave(owner);
                        discard(medic, her);
                        clean(h);
                    }
                })
                .thenSucceed();
    }

    /**
     * Free fire, calm, the medic with a kit close by, but kept down (as by fire, held there five seconds): she does not go
     * to her. Let up, she goes and brings her round.
     */
    @GameTest(template = FIELD, batch = "kit_pinned", timeoutTicks = 900)
    public static void freeFireNotWhileSheIsKeptDown(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = player(h, 20.5, 6.5, 0);
        CompanionEntity medic = companion(h, 16.5, 8.5, owner, "kotoba", WeaponClass.RIFLE);
        CompanionEntity her = hired(h, 18.5, 11.5, owner);
        kit(medic);
        boolean[] down = {true}, went = {false};
        h.onEachTick(() -> {
            if (!down[0]) return;
            medic.awareness().setSuppression(1);
            if (on(medic, Job.Kind.RESCUE, her)) went[0] = true;
        });
        h.startSequence()
                .thenExecute(() -> Squads.wheel(owner, sky(), WheelEntry.FREE_FIRE))
                .thenIdle(10)
                .thenExecute(() -> fall(h, her))
                .thenWaitUntil(() -> h.assertTrue(waits(h, her), "she does not wait to be rescued"))
                .thenIdle(100)
                .thenExecute(() -> {
                    h.assertFalse(went[0], "kept down, the medic went to her: " + what(medic));
                    h.assertTrue(TestMedical.HELD.contains(her), "she was brought round by one kept down");
                    down[0] = false;
                })
                .thenWaitUntil(() -> h.assertFalse(TestMedical.HELD.contains(her), "let up, the medic did not bring her round: " + what(medic)))
                .thenExecute(() -> {
                    try {
                        h.assertTrue(broughtRoundBy(medic, her), "the medic did not bring her round");
                    } finally {
                        leave(owner);
                        discard(medic, her);
                        clean(h);
                    }
                })
                .thenSucceed();
    }

    /**
     * Free fire, calm, the medic with a kit holding a point 22 blocks from her: too far to go on her own. Sent back in a
     * retreat to 4 blocks from her: not in a retreat either. Told to hold there: she goes and brings her round.
     */
    @GameTest(template = FIELD, batch = "kit_far", timeoutTicks = 1200)
    public static void freeFireNotFromAfarNorInARetreat(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = player(h, 20.5, 6.5, 0);
        CompanionEntity medic = companion(h, 20.5, 8.5, owner, "kotoba", WeaponClass.RIFLE);
        CompanionEntity her = hired(h, 20.5, 30.5, owner);
        kit(medic);
        boolean[] free = {false}, went = {false};
        h.onEachTick(() -> {
            if (!free[0] && on(medic, Job.Kind.RESCUE, her)) went[0] = true;
        });
        h.startSequence()
                .thenExecute(() -> {
                    Squads.wheel(owner, sky(), WheelEntry.FREE_FIRE);
                    Squads.wheel(owner, sky(), WheelEntry.HOLD_HERE);
                })
                .thenIdle(10)
                .thenExecute(() -> fall(h, her))
                .thenWaitUntil(() -> h.assertTrue(waits(h, her), "she does not wait to be rescued"))
                .thenIdle(100)
                .thenExecute(() -> {
                    h.assertFalse(went[0], "22 blocks off, the medic went to her: " + what(medic));
                    Squads.wheel(owner, ground(h, 20, 26), WheelEntry.RETREAT);
                })
                .thenWaitUntil(() -> h.assertTrue(medic.distanceTo(her) < 8 && medic.getNavigation().isDone(), "the medic did not fall back near her: " + what(medic)))
                .thenIdle(100)
                .thenExecute(() -> {
                    h.assertFalse(went[0], "in a retreat, the medic went to her: " + what(medic));
                    h.assertTrue(TestMedical.HELD.contains(her), "she was brought round unasked");
                    free[0] = true;
                    Squads.wheel(owner, sky(), WheelEntry.HOLD_HERE);
                })
                .thenWaitUntil(() -> h.assertFalse(TestMedical.HELD.contains(her), "holding near her, the medic did not bring her round: " + what(medic)))
                .thenExecute(() -> {
                    try {
                        h.assertTrue(broughtRoundBy(medic, her), "the medic did not bring her round");
                    } finally {
                        leave(owner);
                        discard(medic, her);
                        clean(h);
                    }
                })
                .thenSucceed();
    }

    /**
     * Free fire, calm, two with kits, each holding where she stands: the medic 4 blocks further from her than the other goes
     * (a medic first, unless much further); the other never does. One goes, never two.
     */
    @GameTest(template = FIELD, batch = "kit_medic", timeoutTicks = 900)
    public static void theMedicWithAKitGoesBeforeANearerOne(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = player(h, 20.5, 6.5, 0);
        CompanionEntity near = companion(h, 20.5, 13.5, owner, "gametest/support", WeaponClass.RIFLE);
        CompanionEntity medic = companion(h, 20.5, 9.5, owner, "kotoba", WeaponClass.RIFLE);
        CompanionEntity her = hired(h, 20.5, 16.5, owner);
        kit(near);
        kit(medic);
        boolean[] nearWent = {false}, two = {false};
        h.onEachTick(() -> {
            nearWent[0] |= on(near, Job.Kind.RESCUE, her);
            two[0] |= on(near, Job.Kind.RESCUE, her) && on(medic, Job.Kind.RESCUE, her);
        });
        h.startSequence()
                .thenExecute(() -> {
                    Squads.wheel(owner, sky(), WheelEntry.FREE_FIRE);
                    Squads.wheel(owner, sky(), WheelEntry.HOLD_HERE);
                })
                .thenIdle(10)
                .thenExecute(() -> fall(h, her))
                .thenWaitUntil(() -> h.assertTrue(waits(h, her), "she does not wait to be rescued"))
                .thenWaitUntil(() -> h.assertTrue(anyRescuing(her, near, medic), "no one goes to her: " + what(near, medic)))
                .thenExecute(() -> h.assertTrue(on(medic, Job.Kind.RESCUE, her), "the medic, 4 blocks further, did not go: " + what(near, medic)))
                .thenWaitUntil(() -> h.assertFalse(TestMedical.HELD.contains(her), "she is not brought round: " + what(near, medic)))
                .thenExecute(() -> {
                    try {
                        h.assertFalse(nearWent[0], "the nearer one went to her");
                        h.assertFalse(two[0], "two went to her");
                        h.assertTrue(broughtRoundBy(medic, her), "the medic did not bring her round");
                        h.assertTrue(spent(medic) == 1 && spent(near) == 0, "not one charge of the medic's kit spent: " + spent(medic) + ", " + spent(near));
                    } finally {
                        leave(owner);
                        discard(near, medic, her);
                        clean(h);
                    }
                })
                .thenSucceed();
    }

    /**
     * Free fire, calm: he goes down as she falls beside the medic, who carries a kit, he further off. The medic helps him up
     * first, and only once he is up brings her round: anyone living before one held.
     */
    @GameTest(template = FIELD, batch = "kit_player_first", timeoutTicks = 1000)
    public static void aPlayerDownIsHelpedBeforeOneHeld(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = player(h, 26.5, 10.5, 0);
        CompanionEntity medic = companion(h, 12.5, 10.5, owner, "kotoba", WeaponClass.RIFLE);
        CompanionEntity her = hired(h, 15.5, 10.5, owner);
        kit(medic);
        boolean[] herFirst = {false};
        h.onEachTick(() -> {
            if (TestMedical.DOWN.contains(owner) && on(medic, Job.Kind.RESCUE, her)) herFirst[0] = true;
        });
        h.startSequence()
                .thenExecute(() -> Squads.wheel(owner, sky(), WheelEntry.FREE_FIRE))
                .thenIdle(10)
                .thenExecute(() -> {
                    fall(h, her);
                    TestMedical.DOWN.add(owner);
                })
                .thenWaitUntil(() -> h.assertTrue(on(medic, Job.Kind.HELP_UP, owner), "she is not going to him: " + what(medic)))
                .thenWaitUntil(() -> h.assertFalse(TestMedical.DOWN.contains(owner), "he is still down: " + what(medic)))
                .thenExecute(() -> {
                    h.assertFalse(herFirst[0], "she went to the one held while he was down");
                    h.assertTrue(TestMedical.HELD.contains(her), "the one held was brought round before he was up");
                })
                .thenWaitUntil(() -> h.assertTrue(on(medic, Job.Kind.RESCUE, her), "she is not going to the one held: " + what(medic)))
                .thenWaitUntil(() -> h.assertFalse(TestMedical.HELD.contains(her), "the one held is not brought round: " + what(medic)))
                .thenExecute(() -> {
                    try {
                        h.assertTrue(broughtRoundBy(medic, her), "the medic did not bring her round");
                    } finally {
                        TestMedical.DOWN.remove(owner);
                        leave(owner);
                        discard(medic, her);
                        clean(h);
                    }
                })
                .thenSucceed();
    }
}

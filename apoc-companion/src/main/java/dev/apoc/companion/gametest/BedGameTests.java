package dev.apoc.companion.gametest;

import static dev.apoc.companion.gametest.CasualtyGameTests.events;
import static dev.apoc.companion.gametest.CasualtyGameTests.on;
import static dev.apoc.companion.gametest.CasualtyGameTests.said;
import static dev.apoc.companion.gametest.CasualtyGameTests.what;
import static dev.apoc.companion.gametest.Squaddies.FIELD;
import static dev.apoc.companion.gametest.Squaddies.at;
import static dev.apoc.companion.gametest.Squaddies.block;
import static dev.apoc.companion.gametest.Squaddies.companion;
import static dev.apoc.companion.gametest.Squaddies.discard;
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
import dev.apoc.companion.face.Face;
import dev.apoc.companion.hub.Duty;
import dev.apoc.companion.recruit.Recruiting;
import dev.apoc.companion.speech.LineSpoken;
import dev.apoc.companion.squad.OrderKind;
import dev.apoc.companion.squad.Orders;
import dev.apoc.companion.squad.Squads;
import dev.apoc.companion.squad.WheelEntry;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Sent to lie down in a bed (the lead, 2026-12-19; design doc: companions, squad AI, 躺上去), and whom orders are for (Alt
 * and the mouse wheel): the one selected goes to a surgery bed and lies on it awake; for the whole squad, the one who needs
 * surgery most goes, else the nearest; she gets up once nothing is left that surgery mends, on her player's next order to
 * her, and when hit; a medic with a kit mends her there; a bed taken, she says so; whom orders are for steps through the
 * whole squad and each of his companions, and an order then reaches only her.
 *
 * <p>In the 40 × 8 × 40 field. The test server has no apoc-medical: {@link TestMedical} stands in (a block of light grey
 * glazed terracotta is a surgery bed; {@link TestMedical#DISABLED} has a part at zero; shears are the surgery kit). Each
 * test is a batch of its own and begins and ends with nobody taken on.
 */
@GameTestHolder(ApocCompanion.MODID)
@PrefixGameTestTemplate(false)
public final class BedGameTests {
    /** The stand-in surgery bed, and an ordinary bed's head and foot (along +z), of the test. */
    private static final BlockPos SURGERY = new BlockPos(20, 0, 16), BED_HEAD = new BlockPos(14, 0, 2), BED_FOOT = new BlockPos(14, 0, 1);

    private BedGameTests() {}

    private static void clean(GameTestHelper h) {
        CombatGameTests.clean(h);
        RecruitGameTests.noHires(h);
        TestMedical.DOWN.clear();
        TestMedical.OUT.clear();
        TestMedical.HELD.clear();
        TestMedical.HURT.clear();
        TestMedical.TREATED.clear();
        TestMedical.BED.clear();
        TestMedical.SEATS.clear();
        TestMedical.DISABLED.clear();
    }

    /** {@code owner}'s companion at {@code x, z}, taken on (in that order: whom his orders are for steps through them so). */
    private static CompanionEntity hired(GameTestHelper h, double x, double z, ServerPlayer owner, String character) {
        CompanionEntity her = companion(h, x, z, owner, character, WeaponClass.RIFLE);
        Recruiting.join(her, owner.getUUID());
        return her;
    }

    /** The stand-in surgery bed at {@link #SURGERY}, its head to the south. */
    private static void surgeryBed(GameTestHelper h) {
        h.setBlock(SURGERY, TestMedical.SURGERY_BED.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, Direction.SOUTH));
    }

    /** An ordinary bed, its foot at {@link #BED_FOOT} and its head at {@link #BED_HEAD}. */
    private static void ordinaryBed(GameTestHelper h) {
        BlockState bed = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.SOUTH);
        h.setBlock(BED_FOOT, bed.setValue(BedBlock.PART, BedPart.FOOT));
        h.setBlock(BED_HEAD, bed.setValue(BedBlock.PART, BedPart.HEAD));
    }

    /** Whether {@code her} lies on the stand-in surgery bed, awake: on it, up and able to act, no ragdoll, eyes open. */
    private static boolean onSurgeryBed(GameTestHelper h, CompanionEntity her) {
        CompanionEntity.InBed in = her.bed();
        return in != null && in.head().equals(h.absolutePos(SURGERY)) && her.lyingAwake() && !her.limp() && her.face() != Face.OUT;
    }

    private static boolean inOrdinaryBed(GameTestHelper h, CompanionEntity her) {
        CompanionEntity.InBed in = her.bed();
        return in != null && in.head().equals(h.absolutePos(BED_HEAD)) && her.isSleeping() && her.lyingAwake();
    }

    private static Orders orders(ServerPlayer owner) {
        return Squads.orders(owner);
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

    /**
     * He selects one of them (a ping on her) and pings the surgery bed: the order is to lie down there, hers alone, though
     * the other, as hurt, is nearer. She answers it, walks there and lies on it, awake (up, able to act, no ragdoll, her
     * eyes open), takes no job there, and the order is done; with a part at zero and nobody to mend it, she stays. The other
     * never goes.
     */
    @GameTest(template = FIELD, batch = "bed_selected", timeoutTicks = 600)
    public static void oneSelectedOrderedToASurgeryBedLiesThereAwake(GameTestHelper h) {
        clean(h);
        surgeryBed(h);
        ServerPlayer owner = player(h, 20.5, 6.5, 0);
        CompanionEntity a = hired(h, 15.5, 7.5, owner, "gametest/assault"), b = hired(h, 22.5, 12.5, owner, "gametest/support");
        TestMedical.DISABLED.add(a);
        TestMedical.DISABLED.add(b);
        boolean[] otherWent = {false};
        List<LineSpoken> said = new ArrayList<>();
        h.onEachTick(() -> {
            if (SquadBrains.job(b).kind() == Job.Kind.BED || b.bed() != null) otherWent[0] = true;
            said.addAll(SpeechLog.take(a, b));
        });
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    Squads.ping(owner, at(a));
                    h.assertTrue(a.getUUID().equals(orders(owner).selected()), "a ping on her did not select her");
                    Squads.ping(owner, block(h, SURGERY, Direction.UP));
                    var bed = orders(owner).bed(a.getUUID());
                    h.assertTrue(bed != null && bed.kind() == OrderKind.LIE_DOWN && a.getUUID().equals(bed.to()), "no order to her to lie down: " + bed);
                    h.assertTrue(orders(owner).bed(b.getUUID()) == null && orders(owner).standing(b.getUUID()).kind() == OrderKind.FOLLOW, "the other was ordered too");
                })
                .thenWaitUntil(() -> h.assertTrue(onSurgeryBed(h, a), "she does not lie on the bed awake: " + what(a) + " " + a.body().describe()))
                .thenIdle(40)
                .thenExecute(() -> {
                    h.assertTrue(onSurgeryBed(h, a), "with a part at zero and nobody to mend it, she got up");
                    h.assertTrue(Duty.canAct(a) && !Duty.free(a) && SquadBrains.of(a) != null, "lying there, she is not one of them able to act, laid up");
                    h.assertTrue(SquadBrains.job(a).kind() == Job.Kind.STAY, "lying there, she has a job: " + what(a));
                    h.assertTrue(orders(owner).bed(a.getUUID()) == null, "lying there, the order to lie down still stands");
                    h.assertTrue(said(said, a, Lines.ACK_BED) != null, "she did not answer the order: " + events(said));
                    h.assertFalse(otherWent[0], "the other went to a bed");
                    leave(owner);
                    a.stopRiding();
                    discard(a, b);
                    clean(h);
                })
                .thenSucceed();
    }

    /**
     * Ordered for the whole squad, a surgery bed takes the one with a part at zero, though the other is nearer. Then an
     * ordinary bed, for the whole squad, takes the nearest (she lies in it as one sleeps, awake), and the one on the surgery
     * bed, whom the order did not reach, stays there.
     */
    @GameTest(template = FIELD, batch = "bed_squad", timeoutTicks = 800)
    public static void forTheSquadTheOneWhoNeedsSurgeryGoesElseTheNearest(GameTestHelper h) {
        clean(h);
        surgeryBed(h);
        ordinaryBed(h);
        ServerPlayer owner = player(h, 20.5, 6.5, 0);
        CompanionEntity near = hired(h, 19.5, 12.5, owner, "gametest/assault"), hurt = hired(h, 28.5, 8.5, owner, "gametest/support");
        TestMedical.DISABLED.add(hurt);
        boolean[] nearWentToSurgery = {false};
        h.onEachTick(() -> {
            CompanionEntity.InBed in = near.bed();
            if (in != null && in.head().equals(h.absolutePos(SURGERY))) nearWentToSurgery[0] = true;
        });
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    h.assertTrue(orders(owner).selected() == null, "one selected");
                    Squads.ping(owner, block(h, SURGERY, Direction.UP));
                    h.assertTrue(orders(owner).bed(hurt.getUUID()) != null && orders(owner).bed(near.getUUID()) == null,
                            "the surgery bed did not go to the one with a part at zero");
                })
                .thenWaitUntil(() -> h.assertTrue(onSurgeryBed(h, hurt), "she does not lie on the surgery bed: " + what(hurt) + " " + hurt.body().describe()))
                .thenIdle(5)
                .thenExecute(() -> {
                    h.assertTrue(orders(owner).bed(hurt.getUUID()) == null, "lying on the surgery bed, her order to lie there still stands");
                    Squads.ping(owner, block(h, BED_FOOT, Direction.UP));
                    h.assertTrue(orders(owner).bed(near.getUUID()) != null && orders(owner).bed(hurt.getUUID()) == null,
                            "the ordinary bed did not go to the nearest: hers " + orders(owner).bed(near.getUUID()) + " at " + near.position()
                                    + ", the other's " + orders(owner).bed(hurt.getUUID()) + " at " + hurt.position() + "; his " + Squads.recipients(owner).stream()
                                    .map(e -> e.getUUID() + (e == near ? " (near)" : e == hurt ? " (hurt)" : "") + " can act " + Duty.canAct((CompanionEntity) e)
                                            + " carried " + (((CompanionEntity) e).isPassenger() && ((CompanionEntity) e).bed() == null)).toList());
                })
                .thenWaitUntil(() -> h.assertTrue(inOrdinaryBed(h, near), "she does not lie in the ordinary bed: " + what(near) + " " + near.body().describe()))
                .thenIdle(20)
                .thenExecute(() -> {
                    h.assertTrue(onSurgeryBed(h, hurt), "an order to the other got her off the surgery bed");
                    h.assertTrue(inOrdinaryBed(h, near), "she got out of the ordinary bed");
                    h.assertFalse(nearWentToSurgery[0], "the nearer one went to the surgery bed");
                    leave(owner);
                    hurt.stopRiding();
                    near.stopSleeping();
                    discard(near, hurt);
                    clean(h);
                })
                .thenSucceed();
    }

    /**
     * On the surgery bed, mended (her part at zero no more), she gets up by herself and thanks them, and goes back to
     * following. In an ordinary bed she stays until his next order reaches her (follow, to the whole squad): up at once.
     * On the surgery bed again (a part at zero again), hit, she is up at once.
     */
    @GameTest(template = FIELD, batch = "bed_up", timeoutTicks = 1200)
    public static void sheGetsUpWhenMendedOnAnOrderAndWhenHit(GameTestHelper h) {
        clean(h);
        surgeryBed(h);
        ordinaryBed(h);
        ServerPlayer owner = player(h, 20.5, 6.5, 0);
        CompanionEntity her = hired(h, 15.5, 7.5, owner, "gametest/assault");
        TestMedical.DISABLED.add(her);
        List<LineSpoken> said = new ArrayList<>();
        h.onEachTick(() -> said.addAll(SpeechLog.take(her)));
        long[] mendedAt = {-1};
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    Squads.ping(owner, at(her));
                    Squads.ping(owner, block(h, SURGERY, Direction.UP));
                })
                .thenWaitUntil(() -> h.assertTrue(onSurgeryBed(h, her), "she does not lie on the surgery bed: " + what(her)))
                .thenIdle(30)
                .thenExecute(() -> {
                    h.assertTrue(onSurgeryBed(h, her), "she got up with a part at zero");
                    h.assertTrue(orders(owner).bed(her.getUUID()) == null, "lying there, her order to lie there still stands");
                    said.clear();
                    TestMedical.DISABLED.remove(her);
                    mendedAt[0] = h.getTick();
                })
                .thenWaitUntil(() -> h.assertTrue(her.bed() == null && !her.isPassenger(), "mended, she is still on the bed"))
                .thenExecute(() -> {
                    h.assertTrue(h.getTick() - mendedAt[0] >= 300 && h.getTick() - mendedAt[0] <= 322, "mended, she took " + (h.getTick() - mendedAt[0]) + " ticks to get up");
                    h.assertTrue(said(said, her, Lines.REVIVED_THANKS) != null, "mended, she did not thank them: " + events(said));
                })
                .thenWaitUntil(() -> h.assertTrue(SquadBrains.job(her).kind() == Job.Kind.FORMATION, "up, she does not follow again: " + what(her)))
                .thenExecute(() -> Squads.ping(owner, block(h, BED_FOOT, Direction.UP)))
                .thenWaitUntil(() -> h.assertTrue(inOrdinaryBed(h, her), "she does not lie in the ordinary bed: " + what(her)))
                .thenIdle(40)
                .thenExecute(() -> {
                    h.assertTrue(inOrdinaryBed(h, her), "in an ordinary bed, she got up by herself");
                    Squads.ping(owner, at(her));
                    h.assertTrue(orders(owner).selected() == null, "a second ping on her did not let her go");
                    h.assertTrue(inOrdinaryBed(h, her), "selecting her (no order) got her up");
                    Squads.wheel(owner, sky(), WheelEntry.FOLLOW);
                })
                .thenIdle(2)
                .thenExecute(() -> {
                    h.assertTrue(!her.isSleeping() && her.bed() == null, "his order to the squad did not get her up");
                    TestMedical.DISABLED.add(her);
                    Squads.ping(owner, at(her));
                    Squads.ping(owner, block(h, SURGERY, Direction.UP));
                })
                .thenWaitUntil(() -> h.assertTrue(onSurgeryBed(h, her), "she does not lie on the surgery bed again: " + what(her)))
                .thenIdle(5)
                .thenExecute(() -> {
                    her.invulnerableTime = 0;
                    her.hurt(h.getLevel().damageSources().generic(), 1);
                    h.assertTrue(!her.isPassenger() && her.bed() == null, "hit, she is still on the bed");
                    leave(owner);
                    discard(her);
                    clean(h);
                })
                .thenSucceed();
    }

    /**
     * One lies on the surgery bed with a part at zero; another, carrying the kit (shears), goes to her of her own accord as
     * to anyone hurt, uses it on her there with the kit's motion, a charge of it spent (not the kit); mended, she gets up.
     */
    @GameTest(template = FIELD, batch = "bed_medic", timeoutTicks = 1000)
    public static void aMedicWithAKitMendsHerOnTheBed(GameTestHelper h) {
        clean(h);
        surgeryBed(h);
        ServerPlayer owner = player(h, 20.5, 6.5, 0);
        CompanionEntity her = hired(h, 15.5, 7.5, owner, "gametest/assault"), medic = hired(h, 25.5, 7.5, owner, null);
        TestMedical.DISABLED.add(her);
        boolean[] mendedBy = {false};
        h.onEachTick(() -> {
            if (on(medic, Job.Kind.TREAT, her)) mendedBy[0] = true;
        });
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    Squads.ping(owner, at(her));
                    Squads.ping(owner, block(h, SURGERY, Direction.UP));
                })
                .thenWaitUntil(() -> h.assertTrue(onSurgeryBed(h, her), "she does not lie on the surgery bed: " + what(her)))
                .thenIdle(40)
                .thenExecute(() -> {
                    h.assertTrue(TestMedical.DISABLED.contains(her), "mended with no kit about");
                    h.assertTrue(TestMedical.TREATED.stream().noneMatch(t -> t[1] == her), "treated with no kit about");
                    kit(medic);
                })
                .thenWaitUntil(() -> h.assertFalse(TestMedical.DISABLED.contains(her), "the medic did not mend her: " + what(medic) + " " + medic.body().describe()))
                .thenExecute(() -> {
                    h.assertTrue(mendedBy[0], "she was not mended by the medic's treating job");
                    h.assertTrue(CasualtyGameTests.treatedOnceBy(medic, her), "the medic did not mend her, once");
                    h.assertTrue(medic.action().equals("act_med_kit"), "the medic did not play the kit: " + medic.action());
                    h.assertTrue(spent(medic) == 1, "not one charge of the medic's kit spent: " + spent(medic));
                })
                .thenWaitUntil(() -> h.assertTrue(her.bed() == null, "mended, she is still on the bed"))
                .thenExecute(() -> {
                    leave(owner);
                    discard(her, medic);
                    clean(h);
                })
                .thenSucceed();
    }

    /**
     * One lies on the surgery bed with a part at zero; a medic with the kit (shears) operates on her there, tending her as
     * she does (lib 1.38.0 {@code MedicalApi#tend}). Hit while the medic is at her, she stays on the bed (the lead,
     * 2026-12-19: a hit breaks off no treatment) and the surgery is done; mended, she gets up by herself.
     */
    @GameTest(template = FIELD, batch = "bed_hit_treated", timeoutTicks = 1000)
    public static void hitAsSheIsOperatedOnSheStays(GameTestHelper h) {
        clean(h);
        surgeryBed(h);
        ServerPlayer owner = player(h, 20.5, 6.5, 0);
        CompanionEntity her = hired(h, 15.5, 7.5, owner, "gametest/assault"), medic = hired(h, 25.5, 7.5, owner, null);
        TestMedical.DISABLED.add(her);
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    Squads.ping(owner, at(her));
                    Squads.ping(owner, block(h, SURGERY, Direction.UP));
                })
                .thenWaitUntil(() -> h.assertTrue(onSurgeryBed(h, her), "she does not lie on the surgery bed: " + what(her)))
                .thenExecute(() -> kit(medic))
                .thenWaitUntil(() -> h.assertTrue(TestMedical.tendedBy(her) == medic && TestMedical.DISABLED.contains(her),
                        "the medic is not at her: " + what(medic) + " " + medic.body().describe()))
                .thenExecute(() -> {
                    her.invulnerableTime = 0;
                    h.assertTrue(her.hurt(h.getLevel().damageSources().generic(), 1), "the hit did not land");
                    h.assertTrue(onSurgeryBed(h, her), "hit as the medic operated on her, she got up");
                })
                .thenWaitUntil(() -> h.assertFalse(TestMedical.DISABLED.contains(her), "the medic did not mend her: " + what(medic) + " " + medic.body().describe()))
                .thenExecute(() -> h.assertTrue(CasualtyGameTests.treatedOnceBy(medic, her) && spent(medic) == 1, "the medic did not mend her, once, a charge spent"))
                .thenWaitUntil(() -> h.assertTrue(her.bed() == null, "mended, she is still on the bed"))
                .thenExecute(() -> {
                    leave(owner);
                    discard(her, medic);
                    clean(h);
                })
                .thenSucceed();
    }

    /**
     * Sent to a bed somebody else lies in (the other, sleeping in it): she says it is taken, once, does not go, and the
     * order is over; she did not answer it otherwise.
     */
    @GameTest(template = FIELD, batch = "bed_taken", timeoutTicks = 400)
    public static void aBedTakenSheSaysSo(GameTestHelper h) {
        clean(h);
        ordinaryBed(h);
        ServerPlayer owner = player(h, 20.5, 6.5, 0);
        CompanionEntity her = hired(h, 15.5, 7.5, owner, "gametest/assault"), other = hired(h, 8.5, 8.5, owner, "gametest/support");
        boolean[] went = {false};
        List<LineSpoken> said = new ArrayList<>();
        h.onEachTick(() -> {
            if (SquadBrains.job(her).kind() == Job.Kind.BED) went[0] = true;
            said.addAll(SpeechLog.take(her, other));
        });
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    other.startSleeping(h.absolutePos(BED_HEAD));
                    h.assertTrue(other.isSleeping(), "the other is not in the bed");
                    said.clear();
                    Squads.ping(owner, at(her));
                    Squads.ping(owner, block(h, BED_FOOT, Direction.UP));
                })
                .thenIdle(60)
                .thenExecute(() -> {
                    List<LineSpoken> taken = said.stream().filter(l -> l.event().equals(Lines.BED_TAKEN)).toList();
                    h.assertTrue(taken.size() == 1 && taken.getFirst().her() == her, "she did not say the bed is taken, once: " + events(said));
                    h.assertTrue(said(said, her, Lines.ACK_BED) == null, "she answered the order as if she went: " + events(said));
                    h.assertFalse(went[0], "she went to a bed taken");
                    h.assertTrue(orders(owner).bed(her.getUUID()) == null, "the order to a bed taken still stands");
                    leave(owner);
                    other.stopSleeping();
                    discard(her, other);
                    clean(h);
                })
                .thenSucceed();
    }

    /**
     * Whom his orders are for steps, a notch of the mouse wheel at a time, from the whole squad to each of his companions in
     * the order he took them on and round again, and back the other way; an order then reaches her alone.
     */
    @GameTest(template = FIELD, batch = "bed_recipient", timeoutTicks = 200)
    public static void whomOrdersAreForStepsRoundAndTheyReachHerAlone(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = player(h, 20.5, 6.5, 0);
        CompanionEntity a = hired(h, 15.5, 7.5, owner, "gametest/assault"), b = hired(h, 25.5, 7.5, owner, "gametest/support");
        h.startSequence()
                .thenIdle(5)
                .thenExecute(() -> {
                    Orders o = orders(owner);
                    h.assertTrue(o.selected() == null, "one selected at first");
                    Squads.step(owner, 1);
                    h.assertTrue(a.getUUID().equals(o.selected()), "one notch down is not the first he took on");
                    Squads.step(owner, 1);
                    h.assertTrue(b.getUUID().equals(o.selected()), "two notches down is not the second");
                    Squads.step(owner, 1);
                    h.assertTrue(o.selected() == null, "three notches down is not the whole squad again");
                    Squads.step(owner, -1);
                    h.assertTrue(b.getUUID().equals(o.selected()), "a notch up from the whole squad is not the last");
                    Squads.wheel(owner, sky(), WheelEntry.HOLD_HERE);
                    h.assertTrue(o.standing(b.getUUID()).kind() == OrderKind.HOLD, "the order did not reach her");
                    h.assertTrue(o.standing(a.getUUID()).kind() == OrderKind.FOLLOW, "the order reached the other");
                    Squads.step(owner, 1);
                    h.assertTrue(o.selected() == null, "past the last is not the whole squad");
                    Squads.wheel(owner, sky(), WheelEntry.REGROUP);
                    h.assertTrue(o.standing(a.getUUID()).kind() == OrderKind.REGROUP && o.standing(b.getUUID()).kind() == OrderKind.REGROUP,
                            "an order to the whole squad did not reach them both");
                    leave(owner);
                    discard(a, b);
                    clean(h);
                })
                .thenSucceed();
    }

    @GameTest(template = FIELD, batch = "bed_rest", timeoutTicks = 800)
    public static void voluntaryRestPersistsUntilTheOwnerReallyLeaves(GameTestHelper h) {
        clean(h);
        surgeryBed(h);
        var owner = player(h, 20.5, 6.5, 0);
        var her = hired(h, 15.5, 7.5, owner, "gametest/assault");
        h.startSequence().thenIdle(10).thenExecute(() -> {
            Squads.ping(owner, at(her));
            Squads.ping(owner, block(h, SURGERY, Direction.UP));
        }).thenWaitUntil(() -> h.assertTrue(onSurgeryBed(h, her), "not in bed"))
          .thenIdle(60).thenExecute(() -> {
              h.assertTrue(onSurgeryBed(h, her), "no surgical need woke her");
              owner.moveTo(her.getX() + 18, her.getY(), her.getZ(), 0, 0);
          }).thenIdle(100).thenExecute(() -> {
              h.assertTrue(onSurgeryBed(h, her), "short absence");
              owner.moveTo(her.getX() - 2, her.getY(), her.getZ(), 0, 0);
          }).thenIdle(20).thenExecute(() -> owner.moveTo(her.getX() - 18, her.getY(), her.getZ(), 0, 0))
          .thenIdle(140).thenExecute(() -> h.assertTrue(onSurgeryBed(h, her), "did not reset the absence"))
          .thenIdle(85).thenExecute(() -> {
              h.assertTrue(her.bed() == null, "did not leave after ten seconds");
              leave(owner);
              discard(her);
              clean(h);
          }).thenSucceed();
    }
}

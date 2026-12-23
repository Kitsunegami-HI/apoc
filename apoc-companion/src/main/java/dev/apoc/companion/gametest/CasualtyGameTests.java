package dev.apoc.companion.gametest;

import static dev.apoc.companion.gametest.CombatGameTests.clean;
import static dev.apoc.companion.gametest.CombatGameTests.fight;
import static dev.apoc.companion.gametest.CombatGameTests.key;
import static dev.apoc.companion.gametest.CombatGameTests.sees;
import static dev.apoc.companion.gametest.CombatGameTests.shooter;
import static dev.apoc.companion.gametest.Squaddies.FIELD;
import static dev.apoc.companion.gametest.Squaddies.companion;
import static dev.apoc.companion.gametest.Squaddies.discard;
import static dev.apoc.companion.gametest.Squaddies.job;
import static dev.apoc.companion.gametest.Squaddies.leave;
import static dev.apoc.companion.gametest.Squaddies.player;
import static dev.apoc.companion.gametest.Squaddies.sky;
import static dev.apoc.companion.gametest.Squaddies.wall;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.Carried;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Lines;
import dev.apoc.companion.brain.Job;
import dev.apoc.companion.brain.SquadBrain;
import dev.apoc.companion.brain.SquadBrains;
import dev.apoc.companion.brain.WeaponClass;
import dev.apoc.companion.speech.LineSpoken;
import dev.apoc.companion.squad.Squads;
import dev.apoc.companion.squad.WheelEntry;
import dev.apoc.mobs.bandit.Bandit;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The squad's casualties (design doc: companions, squad AI, 实际做法：救治; the squad AI plan, 六: 包扎和救人：大脑统一派): the
 * brain lists one job for each of the squad who needs care and gives it to one. She treats herself in cover and another
 * takes her way; a medic goes to one down while another covers; a medic over a nearer one only when she is not much
 * further; the player first; one down in sight of those who shoot dragged into cover first; holding fire, no one goes to
 * one an enemy sees; never two on one, nor another on one treating herself; nothing without medicine; and their lines.
 * In the 40 × 8 × 40 field; apoc-medical stood in for by {@link TestMedical} (paper is the bandage); bandits standing,
 * not to be hurt.
 */
@GameTestHolder(ApocCompanion.MODID)
@PrefixGameTestTemplate(false)
public final class CasualtyGameTests {
    private CasualtyGameTests() {}

    /** Gives her {@code n} paper (the stand-in's bandage) among what she carries. */
    static void paper(CompanionEntity her, int n) {
        Carried.put(her, new ItemStack(Items.PAPER, n));
    }

    static int papers(CompanionEntity her) {
        return Carried.count(her, new ItemStack(Items.PAPER));
    }

    /** Whether {@code her} job (as she does it now) is {@code kind}, about {@code who}. */
    static boolean on(CompanionEntity her, Job.Kind kind, LivingEntity who) {
        Job j = SquadBrains.job(her);
        return j.kind() == kind && who.getUUID().equals(j.about());
    }

    /** Of {@code all}, how many are at {@code kind} about {@code who} now. */
    static int at(Job.Kind kind, LivingEntity who, CompanionEntity... all) {
        int n = 0;
        for (CompanionEntity c : all) if (on(c, kind, who)) n++;
        return n;
    }

    /** Whether the one who treated {@code patient} was {@code by}, and only {@code by}, and once. */
    static boolean treatedOnceBy(LivingEntity by, LivingEntity patient) {
        List<LivingEntity[]> uses = TestMedical.TREATED.stream().filter(t -> t[1] == patient).toList();
        return uses.size() == 1 && uses.getFirst()[0] == by;
    }

    static String what(CompanionEntity... all) {
        StringBuilder out = new StringBuilder();
        for (CompanionEntity c : all) {
            Job j = SquadBrains.job(c);
            out.append(c.getId()).append(": ").append(j.kind()).append(' ').append(j.key()).append("; ");
        }
        return out.toString();
    }

    static List<String> events(List<LineSpoken> said) {
        return said.stream().map(LineSpoken::event).toList();
    }

    static @Nullable LineSpoken said(List<LineSpoken> said, CompanionEntity who, String event) {
        for (LineSpoken l : said) if (l.her() == who && l.event().equals(event)) return l;
        return null;
    }

    static void forgetUses() {
        TestMedical.TREATED.clear();
    }

    // --- treating herself

    /**
     * On his lead, a bandit with a gun beyond low walls. She is hurt as the fight begins, standing where it sees her, and
     * carries a bandage: she gets into cover first and treats herself there (never where it sees her), says to watch her
     * way (ahead of him: {@code {sector}}), and the other leaves her place to cover her, watching that way; then both go
     * back to the fight.
     */
    @GameTest(template = FIELD, batch = "casualty_self", timeoutTicks = 800)
    public static void sheTreatsHerselfInCoverAndAnotherTakesHerWay(GameTestHelper h) {
        clean(h);
        forgetUses();
        wall(h, 11, 12, 13, 12, 1);
        wall(h, 18, 12, 22, 12, 1);
        wall(h, 27, 12, 29, 12, 1);
        ServerPlayer owner = player(h, 20.5, 6.5, 0);
        CompanionEntity a = companion(h, 18.5, 5.5, owner, "gametest/assault", WeaponClass.RIFLE);
        CompanionEntity b = companion(h, 22.5, 5.5, owner, "gametest/support", WeaponClass.MG);
        paper(a, 2);
        Bandit[] it = {null};
        float[] way = {0};
        boolean[] covered = {false}, inSight = {false};
        List<LineSpoken> said = new ArrayList<>();
        h.onEachTick(() -> {
            if (it[0] == null) return;
            if (!on(a, Job.Kind.TREAT, a)) way[0] = SquadBrains.job(a).yaw();
            if (on(a, Job.Kind.TREAT, a) && (sees(h, it[0], a.position().add(0, 0.3, 0)) || sees(h, it[0], a.position().add(0, 0.85, 0)))) inSight[0] = true;
            Job jb = SquadBrains.job(b);
            if (on(a, Job.Kind.TREAT, a) && jb.kind() == Job.Kind.COVER && a.getUUID().equals(jb.about())
                    && Math.abs(net.minecraft.util.Mth.wrapDegrees(jb.yaw() - way[0])) < 30) covered[0] = true;
        });
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> it[0] = shooter(h, 20.5, 30.5))
                // Hurt as the fight begins, before she has got into cover (the bandit sees her standing where she is).
                .thenWaitUntil(() -> h.assertTrue(SquadBrains.of(a) != null && SquadBrains.of(a).board().anyKnown(), "not in a fight"))
                .thenExecute(() -> {
                    SpeechLog.forget(a, b);
                    TestMedical.HURT.add(a);
                })
                .thenWaitUntil(() -> {
                    said.addAll(SpeechLog.take(a, b));
                    h.assertFalse(TestMedical.HURT.contains(a), "she has not treated herself: " + what(a, b));
                })
                .thenWaitUntil(() -> h.assertTrue(job(a).kind() == Job.Kind.FIGHT && job(b).kind() == Job.Kind.FIGHT, "not both back in the fight: " + what(a, b)))
                .thenExecute(() -> {
                    h.assertTrue(treatedOnceBy(a, a), "she was not treated once, by herself: " + TestMedical.TREATED.size());
                    h.assertTrue(papers(a) == 1, "her bandage is not used: " + papers(a));
                    h.assertFalse(inSight[0], "she treated herself where the bandit saw her");
                    h.assertTrue(covered[0], "the other did not take her way while she treated herself");
                })
                // Her line waits its turn behind what was being said (the contact called out and answered).
                .thenWaitUntil(() -> {
                    said.addAll(SpeechLog.take(a, b));
                    h.assertTrue(said(said, a, Lines.COVER_ME) != null, "she did not ask to have her way watched: " + events(said));
                })
                .thenExecute(() -> {
                    try {
                        LineSpoken cover = said(said, a, Lines.COVER_ME);
                        h.assertTrue(key(cover.fills().get("sector")).equals("apoc_companion.squad.sector.front"), "her way is not ahead of him: " + key(cover.fills().get("sector")));
                    } finally {
                        TestMedical.HURT.remove(a);
                        leave(owner);
                        discard(a, b, it[0]);
                    }
                })
                .thenSucceed();
    }

    // --- one down

    /**
     * On his lead, a bandit beyond low walls; one of the three goes down behind the wall (out of its sight): the medic goes
     * to help her up, and the support gunner covers her, between her and the bandit. She is up again.
     */
    @GameTest(template = FIELD, batch = "casualty_down", timeoutTicks = 800)
    public static void aMedicGoesToOneDownWhileAnotherCovers(GameTestHelper h) {
        clean(h);
        wall(h, 10, 14, 30, 14, 1);
        ServerPlayer owner = player(h, 20.5, 6.5, 0);
        CompanionEntity medic = companion(h, 15.5, 7.5, owner, "kotoba", WeaponClass.RIFLE);
        CompanionEntity gunner = companion(h, 25.5, 7.5, owner, "senryou", WeaponClass.MG);
        CompanionEntity down = companion(h, 20.5, 12.5, owner, "gametest/assault", WeaponClass.RIFLE);
        Bandit[] it = {null};
        boolean[] helped = {false}, covered = {false}, between = {false};
        h.onEachTick(() -> {
            if (it[0] == null || !TestMedical.DOWN.contains(down)) return;
            helped[0] |= on(medic, Job.Kind.HELP_UP, down);
            Job jg = SquadBrains.job(gunner);
            if (jg.kind() == Job.Kind.COVER && down.getUUID().equals(jg.about())) {
                covered[0] = true;
                between[0] |= jg.anchor().z > down.getZ() + 1;
            }
            h.assertTrue(at(Job.Kind.HELP_UP, down, medic, gunner) <= 1, "two helping her up: " + what(medic, gunner));
        });
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> it[0] = shooter(h, 20.5, 32.5))
                .thenWaitUntil(() -> h.assertTrue(SquadBrains.of(medic) != null && SquadBrains.of(medic).board().anyKnown(), "not in a fight"))
                .thenExecute(() -> {
                    Vec3 behind = h.absoluteVec(new Vec3(20.5, 0, 12.5));
                    down.teleportTo(behind.x, behind.y, behind.z);
                    TestMedical.DOWN.add(down);
                })
                .thenWaitUntil(() -> h.assertFalse(TestMedical.DOWN.contains(down), "she is still down: " + what(medic, gunner, down)))
                .thenExecute(() -> {
                    try {
                        h.assertTrue(helped[0], "the medic did not go to her");
                        h.assertTrue(covered[0], "the support gunner did not cover her: " + what(medic, gunner));
                        h.assertTrue(between[0], "the cover was not between her and the bandit");
                        h.assertTrue(medic.action().equals("act_revive"), "the medic did not play the rescue: " + medic.action());
                    } finally {
                        TestMedical.DOWN.remove(down);
                        leave(owner);
                        discard(medic, gunner, down, it[0]);
                    }
                })
                .thenSucceed();
    }

    /**
     * Calm; one of them down and bleeding (the stand-in: down, hurt and bleeding), the medic with a bandage (paper): she
     * stops the bleeding first (lib 1.38.0 {@code MedicalApi#stopsBleeding}; the lead, 2026-12-19: got up bleeding, one
     * bleeds out in moments), tending her as she does it ({@code MedicalApi#tend}), and only then helps her up; she is
     * never at helping her up while she bleeds. With nothing on her that stops it, she helps one bleeding up at once.
     */
    @GameTest(template = FIELD, batch = "casualty_staunch", timeoutTicks = 900)
    public static void bleedingSheIsStaunchedBeforeSheIsHelpedUp(GameTestHelper h) {
        clean(h);
        forgetUses();
        ServerPlayer owner = player(h, 20.5, 6.5, 0);
        CompanionEntity medic = companion(h, 15.5, 7.5, owner, "kotoba", WeaponClass.RIFLE);
        CompanionEntity down = companion(h, 20.5, 12.5, owner, "gametest/assault", WeaponClass.RIFLE);
        paper(medic, 2);
        boolean[] helpedBleeding = {false}, staunched = {false}, tended = {false};
        h.onEachTick(() -> {
            if (!TestMedical.DOWN.contains(down)) return;
            if (TestMedical.BLEEDING.contains(down) && on(medic, Job.Kind.HELP_UP, down)) helpedBleeding[0] = true;
            if (on(medic, Job.Kind.TREAT, down)) staunched[0] = true;
            if (TestMedical.tendedBy(down) == medic) tended[0] = true;
        });
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    TestMedical.DOWN.add(down);
                    TestMedical.HURT.add(down);
                    TestMedical.BLEEDING.add(down);
                })
                .thenWaitUntil(() -> h.assertFalse(TestMedical.BLEEDING.contains(down), "her bleeding was not stopped: " + what(medic)))
                .thenWaitUntil(() -> h.assertFalse(TestMedical.DOWN.contains(down), "she is still down: " + what(medic)))
                .thenExecute(() -> {
                    h.assertTrue(staunched[0] && !helpedBleeding[0], "the medic did not stop her bleeding before helping her up");
                    h.assertTrue(treatedOnceBy(medic, down) && papers(medic) == 1, "the medic did not use one bandage on her, once");
                    h.assertTrue(tended[0], "the medic did not tend her as she bandaged her");
                    // Bleeding again, and nothing on the medic that stops it: helped up at once.
                    var carried = Carried.of(medic);
                    for (int i = 0; i < carried.getSlots(); i++) if (carried.getStackInSlot(i).is(Items.PAPER)) carried.setStackInSlot(i, ItemStack.EMPTY);
                    Carried.flush(medic);
                    TestMedical.DOWN.add(down);
                    TestMedical.HURT.add(down);
                    TestMedical.BLEEDING.add(down);
                    staunched[0] = false;
                })
                .thenWaitUntil(() -> h.assertFalse(TestMedical.DOWN.contains(down), "with nothing to stop it, she is not helped up: " + what(medic)))
                .thenExecute(() -> {
                    try {
                        h.assertFalse(staunched[0], "with nothing on her that stops it, the medic went to treat her");
                    } finally {
                        TestMedical.DOWN.remove(down);
                        TestMedical.HURT.remove(down);
                        TestMedical.BLEEDING.remove(down);
                        leave(owner);
                        discard(medic, down);
                    }
                })
                .thenSucceed();
    }

    /**
     * Calm, a wall at their backs; one of them down, the medic helping her up, another beside them. A pig far off in the
     * open hits both (anyone who hits them does): the other's reflex is to get behind the wall, out of its sight, as ever;
     * the medic's is not (the lead, 2026-12-19: a hit breaks off no treatment), and she keeps at it until the one down is
     * up: knocked back a little by the hit, she never goes behind the wall, and stays at helping her up.
     */
    @GameTest(template = FIELD, batch = "casualty_hit", timeoutTicks = 600)
    public static void hitInTheOpenSheKeepsHelpingUp(GameTestHelper h) {
        clean(h);
        wall(h, 6, 3, 34, 3, 3);
        ServerPlayer owner = player(h, 20.5, 5.5, 0);
        CompanionEntity medic = companion(h, 19.5, 8.5, owner, "kotoba", WeaponClass.RIFLE);
        CompanionEntity other = companion(h, 24.5, 7.5, owner, "gametest/assault", WeaponClass.RIFLE);
        CompanionEntity down = companion(h, 20.5, 9.5, owner, "gametest/support", WeaponClass.RIFLE);
        net.minecraft.world.entity.animal.Pig pig = h.spawn(net.minecraft.world.entity.EntityType.PIG, new Vec3(20.5, 0, 24.5));
        pig.setNoAi(true);
        pig.setInvulnerable(true);
        double[] nearestTheWall = {Double.MAX_VALUE};
        boolean[] hit = {false}, leftHer = {false};
        h.onEachTick(() -> {
            if (!hit[0] || !TestMedical.DOWN.contains(down)) return;
            nearestTheWall[0] = Math.min(nearestTheWall[0], h.relativeVec(medic.position()).z);
            if (!on(medic, Job.Kind.HELP_UP, down)) leftHer[0] = true;
        });
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> TestMedical.DOWN.add(down))
                .thenWaitUntil(() -> h.assertTrue(medic.body().tending() && TestMedical.HELPED.getOrDefault(down, 0) > 10, "the medic is not helping her up: " + what(medic, other)))
                .thenExecute(() -> {
                    for (CompanionEntity c : List.of(medic, other)) {
                        c.invulnerableTime = 0;
                        c.hurt(c.damageSources().mobAttack(pig), 0.5f);
                    }
                    h.assertTrue(medic.hitBy() == pig && other.hitBy() == pig, "the pig's hits did not land");
                    h.assertFalse(new dev.apoc.companion.body.ReflexGoal(medic).canUse(), "hit in the open, the medic would break off to take cover");
                    // Cover is looked for at 20 random spots, and again as long as the hit is fresh: one look alone can find none.
                    boolean covers = false;
                    for (int look = 0; look < 12 && !covers; look++) covers = new dev.apoc.companion.body.ReflexGoal(other).canUse();
                    h.assertTrue(covers, "hit in the open, the other would not take cover");
                    hit[0] = true;
                })
                .thenWaitUntil(() -> h.assertFalse(TestMedical.DOWN.contains(down), "she is still down: " + what(medic, other)))
                .thenExecute(() -> {
                    try {
                        h.assertTrue(nearestTheWall[0] > 4.5, "the medic went behind the wall, to z " + nearestTheWall[0]);
                        h.assertFalse(leftHer[0], "the medic left off helping her up once hit: " + what(medic, other));
                    } finally {
                        TestMedical.DOWN.remove(down);
                        leave(owner);
                        discard(medic, other, down, pig);
                    }
                })
                .thenSucceed();
    }

    /**
     * The rule: a medic goes to one down over a nearer one who is not, unless she is more than 8 blocks further. Two squads,
     * calm, each with one down: in the one the medic is 5 blocks further than the other, and goes; in the other 12, and the
     * nearer one goes. The other covers.
     */
    @GameTest(template = FIELD, batch = "casualty_medic", timeoutTicks = 200)
    public static void theMedicOverANearerOneOnlyWhenNotMuchFurther(GameTestHelper h) {
        clean(h);
        ServerPlayer one = player(h, 4.5, 4.5, 0), two = player(h, 36.5, 4.5, 0);
        CompanionEntity down1 = companion(h, 8.5, 4.5, one, "gametest/support", WeaponClass.RIFLE);
        CompanionEntity near1 = companion(h, 8.5, 8.5, one, "gametest/assault", WeaponClass.RIFLE);
        CompanionEntity medic1 = companion(h, 8.5, 13.5, one, "kotoba", WeaponClass.RIFLE);
        CompanionEntity down2 = companion(h, 30.5, 4.5, two, "gametest/support", WeaponClass.RIFLE);
        CompanionEntity near2 = companion(h, 30.5, 8.5, two, "gametest/assault", WeaponClass.RIFLE);
        CompanionEntity medic2 = companion(h, 30.5, 20.5, two, "kotoba", WeaponClass.RIFLE);
        TestMedical.DOWN.add(down1);
        TestMedical.DOWN.add(down2);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(on(medic1, Job.Kind.HELP_UP, down1) || on(near1, Job.Kind.HELP_UP, down1), "no one goes to the first: " + what(near1, medic1)))
                .thenWaitUntil(() -> h.assertTrue(on(medic2, Job.Kind.HELP_UP, down2) || on(near2, Job.Kind.HELP_UP, down2), "no one goes to the second: " + what(near2, medic2)))
                .thenExecute(() -> {
                    try {
                        h.assertTrue(on(medic1, Job.Kind.HELP_UP, down1), "5 blocks further, the medic did not go: " + what(near1, medic1));
                        h.assertTrue(on(near1, Job.Kind.COVER, down1), "5 blocks further, the nearer one does not cover: " + what(near1, medic1));
                        h.assertTrue(on(near2, Job.Kind.HELP_UP, down2), "12 blocks further, the medic went: " + what(near2, medic2));
                        h.assertTrue(on(medic2, Job.Kind.COVER, down2), "12 blocks further, the medic does not cover: " + what(near2, medic2));
                    } finally {
                        TestMedical.DOWN.remove(down1);
                        TestMedical.DOWN.remove(down2);
                        leave(one, two);
                        discard(down1, near1, medic1, down2, near2, medic2);
                    }
                })
                .thenSucceed();
    }

    /**
     * He and one of them go down together, the other nearer to her: she goes to him first, and only once he is up to her.
     */
    @GameTest(template = FIELD, batch = "casualty_player_first", timeoutTicks = 800)
    public static void thePlayerIsHelpedFirst(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = player(h, 24.5, 10.5, 0);
        CompanionEntity medic = companion(h, 12.5, 10.5, owner, "kotoba", WeaponClass.RIFLE);
        CompanionEntity down = companion(h, 16.5, 10.5, owner, "gametest/assault", WeaponClass.RIFLE);
        boolean[] herFirst = {false};
        h.onEachTick(() -> {
            if (TestMedical.DOWN.contains(owner) && on(medic, Job.Kind.HELP_UP, down)) herFirst[0] = true;
        });
        h.startSequence()
                .thenIdle(20)
                .thenExecute(() -> {
                    TestMedical.DOWN.add(owner);
                    TestMedical.DOWN.add(down);
                })
                .thenWaitUntil(() -> h.assertTrue(on(medic, Job.Kind.HELP_UP, owner), "she is not going to him: " + what(medic)))
                .thenWaitUntil(() -> h.assertFalse(TestMedical.DOWN.contains(owner), "he is still down: " + what(medic)))
                .thenWaitUntil(() -> h.assertTrue(on(medic, Job.Kind.HELP_UP, down), "she is not going to the other: " + what(medic)))
                .thenWaitUntil(() -> h.assertFalse(TestMedical.DOWN.contains(down), "the other is still down: " + what(medic)))
                .thenExecute(() -> {
                    try {
                        h.assertFalse(herFirst[0], "she went to the other while he was down");
                    } finally {
                        TestMedical.DOWN.remove(owner);
                        TestMedical.DOWN.remove(down);
                        leave(owner);
                        discard(medic, down);
                    }
                })
                .thenSucceed();
    }

    /**
     * Free fire, a bandit with a gun in the open, no smoke among them: one goes down where it sees her, a high wall a little
     * aside. She is dragged out of its sight first, and helped up there.
     */
    @GameTest(template = FIELD, batch = "casualty_drag", timeoutTicks = 1000)
    public static void inSightOfThemSheIsDraggedToCoverFirst(GameTestHelper h) {
        clean(h);
        wall(h, 22, 16, 25, 16, 2);
        ServerPlayer owner = player(h, 20.5, 6.5, 0);
        CompanionEntity medic = companion(h, 16.5, 8.5, owner, "kotoba", WeaponClass.RIFLE);
        CompanionEntity down = companion(h, 20.5, 14.5, owner, "gametest/assault", WeaponClass.RIFLE);
        Bandit[] it = {null};
        boolean[] dragged = {false}, helpedInSight = {false};
        h.onEachTick(() -> {
            if (it[0] == null || !TestMedical.DOWN.contains(down)) return;
            dragged[0] |= on(medic, Job.Kind.DRAG, down) && fight(medic).dragging();
            boolean seen = sees(h, it[0], down.position().add(0, 0.3, 0)) || sees(h, it[0], down.position().add(0, 0.85, 0));
            if (seen && TestMedical.HELPED.getOrDefault(down, 0) > 0) helpedInSight[0] = true;
        });
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    Squads.wheel(owner, sky(), WheelEntry.FREE_FIRE);
                    it[0] = shooter(h, 20.5, 34.5);
                })
                .thenWaitUntil(() -> h.assertTrue(SquadBrains.of(medic) != null && SquadBrains.of(medic).board().anyKnown(), "not in a fight"))
                .thenExecute(() -> {
                    Vec3 open = h.absoluteVec(new Vec3(20.5, 0, 14.5));
                    down.teleportTo(open.x, open.y, open.z);
                    h.assertTrue(sees(h, it[0], down.position().add(0, 0.3, 0)), "the bandit does not see where she goes down");
                    TestMedical.DOWN.add(down);
                })
                .thenWaitUntil(() -> h.assertFalse(TestMedical.DOWN.contains(down), "she is still down: " + what(medic) + " " + fight(medic).describe()))
                .thenExecute(() -> {
                    try {
                        h.assertTrue(dragged[0], "she was not dragged");
                        h.assertFalse(helpedInSight[0], "she was helped up where the bandit saw her");
                        h.assertFalse(sees(h, it[0], down.position().add(0, 0.3, 0)), "she was not brought out of its sight");
                    } finally {
                        TestMedical.DOWN.remove(down);
                        leave(owner);
                        discard(medic, down, it[0]);
                    }
                })
                .thenSucceed();
    }

    /**
     * Holding fire, one goes down where a bandit sees her: no one goes to her, none covers her, nothing is done for five
     * seconds. A wall goes up between: then one goes and helps her up.
     */
    @GameTest(template = FIELD, batch = "casualty_hold", timeoutTicks = 900)
    public static void holdingFireNoOneGoesWhileSheIsSeen(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = player(h, 20.5, 6.5, 0);
        CompanionEntity medic = companion(h, 16.5, 8.5, owner, "kotoba", WeaponClass.RIFLE);
        CompanionEntity other = companion(h, 24.5, 8.5, owner, "gametest/support", WeaponClass.MG);
        CompanionEntity down = companion(h, 20.5, 14.5, owner, "gametest/assault", WeaponClass.RIFLE);
        Bandit[] it = {null};
        boolean[] walled = {false}, wentToHer = {false};
        h.onEachTick(() -> {
            if (it[0] == null || !TestMedical.DOWN.contains(down) || walled[0]) return;
            for (CompanionEntity c : List.of(medic, other)) {
                Job j = SquadBrains.job(c);
                if (down.getUUID().equals(j.about()) && (j.kind() == Job.Kind.HELP_UP || j.kind() == Job.Kind.DRAG || j.kind() == Job.Kind.COVER)) wentToHer[0] = true;
            }
        });
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    Squads.wheel(owner, sky(), WheelEntry.HOLD_FIRE);
                    it[0] = shooter(h, 20.5, 30.5);
                })
                .thenWaitUntil(() -> h.assertTrue(SquadBrains.of(medic) != null && SquadBrains.of(medic).board().anyKnown(), "the bandit is not known"))
                .thenExecute(() -> {
                    Vec3 open = h.absoluteVec(new Vec3(20.5, 0, 14.5));
                    down.teleportTo(open.x, open.y, open.z);
                    h.assertTrue(sees(h, it[0], down.position().add(0, 0.3, 0)), "the bandit does not see where she goes down");
                    TestMedical.DOWN.add(down);
                })
                .thenIdle(100)
                .thenExecute(() -> {
                    h.assertFalse(wentToHer[0], "holding fire, one went to her in the bandit's sight");
                    h.assertTrue(TestMedical.HELPED.getOrDefault(down, 0) == 0, "holding fire, she was helped where the bandit saw her");
                    wall(h, 17, 17, 24, 17, 2);
                    walled[0] = true;
                })
                .thenWaitUntil(() -> h.assertFalse(TestMedical.DOWN.contains(down), "out of its sight, she is still down: " + what(medic, other)))
                .thenExecute(() -> {
                    TestMedical.DOWN.remove(down);
                    leave(owner);
                    discard(medic, other, down, it[0]);
                })
                .thenSucceed();
    }

    // --- one job each

    /**
     * Three, all with bandages, calm. Each tick, never two at treating the same one, nor another at one treating herself.
     * One hurt treats herself; one hurt with none of her own is treated by one of the others, holding still for it; each
     * treated once.
     */
    @GameTest(template = FIELD, batch = "casualty_once", timeoutTicks = 800)
    public static void neverTwoOnOne(GameTestHelper h) {
        clean(h);
        forgetUses();
        ServerPlayer owner = player(h, 20.5, 10.5, 0);
        CompanionEntity a = companion(h, 16.5, 8.5, owner, null, WeaponClass.RIFLE);
        CompanionEntity b = companion(h, 24.5, 8.5, owner, "gametest/assault", WeaponClass.RIFLE);
        CompanionEntity c = companion(h, 20.5, 6.5, owner, "gametest/support", WeaponClass.MG);
        paper(a, 3);
        paper(b, 3);
        CompanionEntity[] all = {a, b, c};
        List<String> wrong = new ArrayList<>();
        h.onEachTick(() -> {
            for (CompanionEntity x : all) {
                int jobs = at(Job.Kind.TREAT, x, all);
                if (jobs > 1) wrong.add(h.getTick() + ": " + jobs + " at treating " + x.getId() + ": " + what(all));
                int hands = 0;
                for (CompanionEntity y : all) if (y.body().treating() == x) hands++;
                if (hands > 1) wrong.add(h.getTick() + ": " + hands + " putting something on " + x.getId());
                if (on(x, Job.Kind.TREAT, x) && at(Job.Kind.TREAT, x, all) > 1) wrong.add(h.getTick() + ": " + x.getId() + " treats herself and is treated");
            }
        });
        h.startSequence()
                .thenIdle(20)
                .thenExecute(() -> TestMedical.HURT.add(b))
                .thenWaitUntil(() -> h.assertFalse(TestMedical.HURT.contains(b), "she has not been treated: " + what(all)))
                .thenExecute(() -> {
                    h.assertTrue(treatedOnceBy(b, b), "one with bandages of her own was not treated once, by herself");
                    TestMedical.HURT.add(c);
                })
                .thenWaitUntil(() -> h.assertFalse(TestMedical.HURT.contains(c), "the one with none has not been treated: " + what(all)))
                .thenExecute(() -> {
                    try {
                        h.assertTrue(wrong.isEmpty(), "two on one: " + wrong);
                        List<LivingEntity[]> onC = TestMedical.TREATED.stream().filter(t -> t[1] == c).toList();
                        h.assertTrue(onC.size() == 1 && onC.getFirst()[0] != c, "the one with none was not treated once, by another: " + onC.size());
                    } finally {
                        TestMedical.HURT.remove(b);
                        TestMedical.HURT.remove(c);
                        leave(owner);
                        discard(a, b, c);
                    }
                })
                .thenSucceed();
    }

    /**
     * Hurt, and none of them carries anything that treats her: no one is sent to treat her, and she is not treated. Given
     * a bandage, the medic goes to her, treats her with it, and, it being her last, says her medicine runs low; while she
     * treats her she says so.
     */
    @GameTest(template = FIELD, batch = "casualty_none", timeoutTicks = 600)
    public static void noMedicineNoTreatment(GameTestHelper h) {
        clean(h);
        forgetUses();
        ServerPlayer owner = player(h, 20.5, 10.5, 0);
        CompanionEntity medic = companion(h, 16.5, 8.5, owner, "kotoba", WeaponClass.RIFLE);
        CompanionEntity hurt = companion(h, 24.5, 8.5, owner, "gametest/assault", WeaponClass.RIFLE);
        boolean[] sent = {false};
        List<LineSpoken> said = new ArrayList<>();
        h.onEachTick(() -> {
            if (papers(medic) == 0 && TestMedical.HURT.contains(hurt) && (at(Job.Kind.TREAT, hurt, medic, hurt) > 0)) sent[0] = true;
        });
        h.startSequence()
                .thenIdle(20)
                .thenExecute(() -> TestMedical.HURT.add(hurt))
                .thenIdle(100)
                .thenExecute(() -> {
                    h.assertFalse(sent[0], "with nothing to treat her, one was sent to: " + what(medic, hurt));
                    h.assertTrue(TestMedical.HURT.contains(hurt) && TestMedical.TREATED.isEmpty(), "she was treated with nothing");
                    SpeechLog.forget(medic, hurt);
                    paper(medic, 1);
                })
                .thenWaitUntil(() -> {
                    said.addAll(SpeechLog.take(medic, hurt));
                    h.assertFalse(TestMedical.HURT.contains(hurt), "given a bandage, the medic did not treat her: " + what(medic, hurt));
                })
                .thenExecute(() -> {
                    h.assertTrue(treatedOnceBy(medic, hurt), "the medic did not treat her, once");
                    h.assertTrue(papers(medic) == 0, "the bandage is not used");
                })
                .thenWaitUntil(() -> {
                    said.addAll(SpeechLog.take(medic, hurt));
                    h.assertTrue(said(said, medic, Lines.HEALING_OTHER) != null, "treating her, she did not say so: " + events(said));
                    h.assertTrue(said(said, medic, Lines.LOW_MEDS) != null, "her last bandage used, she did not say her medicine runs low: " + events(said));
                })
                .thenExecute(() -> {
                    try {
                        h.assertTrue(TestMedical.TREATED.size() == 1, "more than one use: " + TestMedical.TREATED.size());
                    } finally {
                        TestMedical.HURT.remove(hurt);
                        leave(owner);
                        discard(medic, hurt);
                    }
                })
                .thenSucceed();
    }

    // --- their lines

    /**
     * Their lines: hit by an enemy, she says so; down, she says so, and the one going to her says she is coming, with her
     * name; helped up, she thanks them; he down, the one going to him says so.
     */
    @GameTest(template = FIELD, batch = "casualty_lines", timeoutTicks = 1000)
    public static void theirLines(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = player(h, 20.5, 10.5, 0);
        CompanionEntity medic = companion(h, 16.5, 8.5, owner, "kotoba", WeaponClass.RIFLE);
        CompanionEntity her = companion(h, 24.5, 8.5, owner, "gametest/assault", WeaponClass.RIFLE);
        Bandit[] it = {null};
        List<LineSpoken> said = new ArrayList<>();
        h.onEachTick(() -> said.addAll(SpeechLog.take(medic, her)));
        h.startSequence()
                .thenIdle(20)
                .thenExecute(() -> {
                    SpeechLog.forget(medic, her);
                    it[0] = shooter(h, 36.5, 36.5);
                    her.hurt(h.getLevel().damageSources().mobAttack(it[0]), 1);
                })
                .thenWaitUntil(() -> h.assertTrue(said(said, her, Lines.HURT) != null, "hit, she did not say so: " + events(said)))
                .thenExecute(() -> {
                    it[0].discard();
                    TestMedical.DOWN.add(her);
                })
                .thenWaitUntil(() -> h.assertTrue(said(said, her, Lines.DOWNED) != null, "down, she did not say so: " + events(said)))
                .thenWaitUntil(() -> {
                    LineSpoken coming = said(said, medic, Lines.REVIVING);
                    h.assertTrue(coming != null, "the medic did not say she is coming: " + events(said));
                    h.assertTrue(coming.fills().get("name") != null && coming.fills().get("name").getString().equals(her.getDisplayName().getString()),
                            "she did not say whom she is coming to: " + coming.fills());
                })
                .thenWaitUntil(() -> h.assertFalse(TestMedical.DOWN.contains(her), "she is still down: " + what(medic)))
                .thenWaitUntil(() -> h.assertTrue(said(said, her, Lines.REVIVED_THANKS) != null, "up again, she did not thank her: " + events(said)))
                .thenExecute(() -> TestMedical.DOWN.add(owner))
                .thenWaitUntil(() -> h.assertTrue(said.stream().anyMatch(l -> l.event().equals(Lines.PLAYER_DOWNED)), "he down, no one said so: " + events(said)))
                .thenExecute(() -> {
                    try {
                        LineSpoken down = said.stream().filter(l -> l.event().equals(Lines.PLAYER_DOWNED)).findFirst().orElseThrow();
                        h.assertTrue(on(down.her(), Job.Kind.HELP_UP, owner), "the one who said he is down is not going to him: " + what(medic, her));
                    } finally {
                        TestMedical.DOWN.remove(owner);
                        TestMedical.DOWN.remove(her);
                        leave(owner);
                        discard(medic, her, it[0]);
                    }
                })
                .thenSucceed();
    }
}

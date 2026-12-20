package dev.apoc.companion.gametest;

import static dev.apoc.companion.gametest.CasualtyGameTests.events;
import static dev.apoc.companion.gametest.CasualtyGameTests.said;
import static dev.apoc.companion.gametest.CasualtyGameTests.what;
import static dev.apoc.companion.gametest.CombatGameTests.clean;
import static dev.apoc.companion.gametest.CombatGameTests.fight;
import static dev.apoc.companion.gametest.CombatGameTests.loaded;
import static dev.apoc.companion.gametest.CombatGameTests.sees;
import static dev.apoc.companion.gametest.CombatGameTests.settled;
import static dev.apoc.companion.gametest.CombatGameTests.shooter;
import static dev.apoc.companion.gametest.Squaddies.FIELD;
import static dev.apoc.companion.gametest.Squaddies.companion;
import static dev.apoc.companion.gametest.Squaddies.discard;
import static dev.apoc.companion.gametest.Squaddies.leave;
import static dev.apoc.companion.gametest.Squaddies.player;
import static dev.apoc.companion.gametest.Squaddies.sky;
import static dev.apoc.companion.gametest.Squaddies.wall;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.Carried;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Doing;
import dev.apoc.companion.Lines;
import dev.apoc.companion.brain.Jams;
import dev.apoc.companion.brain.Job;
import dev.apoc.companion.brain.SquadBrains;
import dev.apoc.companion.brain.WeaponClass;
import dev.apoc.companion.speech.LineSpoken;
import dev.apoc.companion.squad.Squads;
import dev.apoc.companion.squad.WheelEntry;
import dev.apoc.mobs.bandit.Bandit;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Guns that jam (design doc: companions, squad AI, 卡壳; the lead, 2026-12-19): hers jammed in a fight, she calls it, gets
 * out of the enemy's sight and clears it there in a player's time, then back to her fight, and another covers her
 * meanwhile; her player's jammed, one covers him till it is cleared; out of a fight, she clears it where she stands, saying
 * nothing, and none covers her; cut short (moved, hit hard, ordered), it begins again. In the 40 × 8 × 40 field; apoc-guns
 * stood in for by {@link TestGunWear} (a jam a mark on the gun, cleared in {@link TestGunWear#CLEARING} ticks, an arrow
 * back).
 */
@GameTestHolder(ApocCompanion.MODID)
@PrefixGameTestTemplate(false)
public final class JamGameTests {
    private JamGameTests() {}

    static boolean jammed(LivingEntity who) {
        return Jams.jammed(who);
    }

    /** Whether {@code her} job (as she does it now) is the cover of {@code who}'s jam. */
    static boolean covering(CompanionEntity her, LivingEntity who) {
        Job j = SquadBrains.job(her);
        return j.kind() == Job.Kind.COVER && j.key().equals("cover|jam|" + who.getUUID()) && who.getUUID().equals(j.about());
    }

    static int arrows(CompanionEntity her) {
        return Carried.count(her, new ItemStack(Items.ARROW));
    }

    /** What is seen of her clearing her gun: each time she began (game time), and when it was cleared (-1 till then). */
    static final class Watch {
        final CompanionEntity her;
        final List<Long> began = new ArrayList<>();
        long cleared = -1;
        int actions;
        boolean was;

        Watch(CompanionEntity her) {
            this.her = her;
            actions = her.actions();
        }

        void tick(GameTestHelper h) {
            long now = h.getLevel().getGameTime();
            if (her.actions() != actions) {
                actions = her.actions();
                if (her.action().equals(Jams.CLIP)) began.add(now);
            }
            boolean is = jammed(her);
            if (was && !is) cleared = now;
            was = is;
        }

        /** Jams her gun now, as apoc-guns does at a shot: what is seen of clearing it begins anew. */
        void jam() {
            TestGunWear.jam(her.getMainHandItem());
            began.clear();
            cleared = -1;
            was = true;
        }

        long last() {
            return began.isEmpty() ? -1 : began.getLast();
        }
    }

    // --- in a fight

    /**
     * Free fire, a bandit with a gun beyond a low wall; her gun (a magazine of 8) jams as the fight begins, while the
     * bandit sees her where she stands, six blocks short of the wall: she says so at once, and fires no more; she gets
     * behind the wall and clears it there, crouched, working at it with her hands, never where the bandit sees her; it
     * takes her the player's 1.5 s from when she began; the round in the way goes into her pack. Meanwhile she is given
     * nothing to fire at, and the support gunner leaves his place to cover her (says so). Then she fires again, and he
     * goes back to his fight.
     */
    @GameTest(template = FIELD, batch = "jam_fight", timeoutTicks = 900)
    public static void inAFightSheClearsItInCoverWhileAnotherCoversHer(GameTestHelper h) {
        clean(h);
        wall(h, 14, 12, 26, 12, 1);
        ServerPlayer owner = player(h, 20.5, 2.5, 0);
        CompanionEntity her = loaded(companion(h, 20.5, 5.5, owner, "gametest/assault", WeaponClass.RIFLE), WeaponClass.RIFLE);
        CompanionEntity him = loaded(companion(h, 25.5, 4.5, owner, "gametest/support", WeaponClass.MG), WeaponClass.MG);
        Bandit[] it = {null};
        Watch w = new Watch(her);
        boolean[] seenClearing = {false}, coveredHer = {false}, standing = {false}, seenJammed = {false};
        Vec3[] jammedWhere = {null}, clearedWhere = {null};
        long[] jammedAt = {-1};
        int[] shotsJammed = {0}, shots = {0}, firedBefore = {0}, arrowsBefore = {0}, arrowsAfter = {-1}, targeted = {0};
        List<LineSpoken> said = new ArrayList<>();
        h.onEachTick(() -> {
            if (it[0] == null) return;
            w.tick(h);
            if (jammed(her)) arrowsBefore[0] = arrows(her);
            else if (w.cleared >= 0 && arrowsAfter[0] < 0) arrowsAfter[0] = arrows(her);
            if (her.shots() != shots[0]) {
                shots[0] = her.shots();
                if (jammed(her)) shotsJammed[0]++;
            }
            if (fight(her).clearing()) {
                clearedWhere[0] = her.position();
                if (sees(h, it[0], her.position().add(0, 0.3, 0)) || sees(h, it[0], her.position().add(0, 0.85, 0))) seenClearing[0] = true;
                if (her.stance() != Doing.Stance.CROUCH) standing[0] = true;
            }
            if (jammed(her) && covering(him, her)) coveredHer[0] = true;
            // A round of the brain's after it jammed, what she fired at is no longer hers.
            if (jammed(her) && jammedAt[0] >= 0 && h.getLevel().getGameTime() - jammedAt[0] >= 10 && SquadBrains.of(her).board().target(her.getUUID()) != null) targeted[0]++;
            said.addAll(SpeechLog.take(her, him));
        });
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    Squads.wheel(owner, sky(), WheelEntry.FREE_FIRE);
                    it[0] = shooter(h, 20.5, 26.5);
                })
                .thenWaitUntil(() -> h.assertTrue(SquadBrains.of(her) != null && SquadBrains.of(her).board().anyKnown(), "not in a fight"))
                .thenExecute(() -> {
                    seenJammed[0] = sees(h, it[0], her.position().add(0, 0.85, 0));
                    jammedWhere[0] = her.position();
                    SpeechLog.forget(her, him);
                    said.clear();
                    shots[0] = her.shots();
                    jammedAt[0] = h.getLevel().getGameTime();
                    w.jam();
                })
                .thenWaitUntil(() -> h.assertTrue(w.cleared >= 0, "her gun was not cleared: " + fight(her).describe()))
                .thenExecute(() -> {
                    LineSpoken call = said(said, her, Lines.JAMMED);
                    h.assertTrue(call != null && call.at() - jammedAt[0] <= 5, "she did not call her jam at once: " + events(said));
                    h.assertTrue(shotsJammed[0] == 0, "she fired " + shotsJammed[0] + " rounds jammed");
                    h.assertTrue(targeted[0] == 0, "jammed, she was given something to fire at for " + targeted[0] + " ticks");
                    h.assertTrue(seenJammed[0], "the bandit did not see her where her gun jammed: " + jammedWhere[0] + " " + fight(her).describe());
                    h.assertTrue(clearedWhere[0] != null && clearedWhere[0].distanceTo(jammedWhere[0]) > 2, "she did not get into cover to clear it: " + jammedWhere[0]
                            + " to " + clearedWhere[0]);
                    h.assertFalse(seenClearing[0], "she cleared it where the bandit saw her");
                    h.assertFalse(standing[0], "she cleared it standing");
                    h.assertTrue(!w.began.isEmpty() && w.cleared - w.last() == TestGunWear.CLEARING,
                            "cleared " + (w.cleared - w.last()) + " ticks after she began, not " + TestGunWear.CLEARING + ": " + w.began);
                    h.assertTrue(arrowsAfter[0] == arrowsBefore[0] + 1, "the round did not go into her pack: " + arrowsBefore[0] + " then " + arrowsAfter[0]);
                    h.assertTrue(coveredHer[0], "he did not cover her: " + what(her, him));
                    firedBefore[0] = her.shots();
                })
                .thenWaitUntil(() -> h.assertTrue(said(said, him, Lines.COVERING) != null, "he did not say he covered her: " + events(said)))
                .thenWaitUntil(() -> h.assertTrue(her.shots() > firedBefore[0], "she did not fire again: " + fight(her).describe()))
                .thenWaitUntil(() -> h.assertTrue(SquadBrains.job(him).kind() == Job.Kind.FIGHT && SquadBrains.job(her).kind() == Job.Kind.FIGHT,
                        "not both back at their fight: " + what(her, him)))
                .thenExecute(() -> {
                    leave(owner);
                    discard(her, him, it[0]);
                })
                .thenSucceed();
    }

    /**
     * Her player's gun jammed: out of a fight no one covers him; in one (free fire, a bandit beyond a low wall), one of his
     * companions leaves her place to cover him and says so, until he has cleared it; then she goes back to her fight.
     */
    @GameTest(template = FIELD, batch = "jam_player", timeoutTicks = 900)
    public static void herPlayersJamGetsHimACover(GameTestHelper h) {
        clean(h);
        wall(h, 14, 12, 26, 12, 1);
        ServerPlayer owner = player(h, 20.5, 4.5, 0);
        CompanionEntity a = loaded(companion(h, 17.5, 6.5, owner, null, WeaponClass.RIFLE), WeaponClass.RIFLE);
        CompanionEntity b = loaded(companion(h, 23.5, 6.5, owner, "gametest/support", WeaponClass.MG), WeaponClass.MG);
        owner.setItemInHand(InteractionHand.MAIN_HAND, TestWeapons.of(WeaponClass.RIFLE));
        Bandit[] it = {null};
        boolean[] quietCover = {false};
        List<LineSpoken> said = new ArrayList<>();
        h.onEachTick(() -> said.addAll(SpeechLog.take(a, b)));
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    Squads.wheel(owner, sky(), WheelEntry.FREE_FIRE);
                    TestGunWear.jam(owner.getMainHandItem());
                })
                .thenExecuteFor(40, () -> quietCover[0] |= covering(a, owner) || covering(b, owner))
                .thenExecute(() -> {
                    h.assertFalse(quietCover[0], "out of a fight one covered him: " + what(a, b));
                    it[0] = shooter(h, 20.5, 26.5);
                })
                .thenWaitUntil(() -> h.assertTrue(covering(a, owner) || covering(b, owner), "no one covers him: " + what(a, b)))
                .thenExecute(() -> h.assertFalse(covering(a, owner) && covering(b, owner), "both cover him"))
                .thenWaitUntil(() -> h.assertTrue(said.stream().anyMatch(l -> l.event().equals(Lines.COVERING)), "she did not say she covered him: " + events(said)))
                .thenExecute(() -> CustomData.update(DataComponents.CUSTOM_DATA, owner.getMainHandItem(), tag -> tag.remove("gametest_jammed")))
                .thenWaitUntil(() -> h.assertTrue(SquadBrains.job(a).kind() == Job.Kind.FIGHT && SquadBrains.job(b).kind() == Job.Kind.FIGHT,
                        "not both back at their fight once he cleared it: " + what(a, b)))
                .thenExecute(() -> {
                    leave(owner);
                    discard(a, b, it[0]);
                })
                .thenSucceed();
    }

    // --- out of a fight

    /**
     * Following him, calm, her gun jams: she clears it where she stands (she does not move), her gun to hand, working at it,
     * in the player's 1.5 s; the round goes into her pack; she says nothing, and no one covers her. Then back to her place.
     */
    @GameTest(template = FIELD, batch = "jam_quiet", timeoutTicks = 600)
    public static void outOfAFightSheClearsItWhereSheStands(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = player(h, 20.5, 6.5, 0);
        CompanionEntity her = companion(h, 20.5, 9.5, owner, null, WeaponClass.RIFLE);
        CompanionEntity other = companion(h, 23.5, 9.5, owner, "gametest/support", WeaponClass.MG);
        Watch w = new Watch(her);
        Vec3[] at = {null};
        boolean[] moved = {false}, covered = {false};
        int[] arrowsBefore = {0};
        List<LineSpoken> said = new ArrayList<>();
        h.onEachTick(() -> {
            w.tick(h);
            if (at[0] == null && !w.began.isEmpty()) at[0] = her.position();
            if (at[0] != null && jammed(her) && Math.hypot(her.getX() - at[0].x, her.getZ() - at[0].z) > 0.3) moved[0] = true;
            Job j = SquadBrains.job(other);
            if (j.kind() == Job.Kind.COVER) covered[0] = true;
            said.addAll(SpeechLog.take(her, other));
        });
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(SquadBrains.job(her).kind() == Job.Kind.FORMATION && her.getNavigation().isDone(), "not at her place: " + what(her)))
                .thenIdle(20)
                .thenExecute(() -> {
                    SpeechLog.forget(her, other);
                    said.clear();
                    arrowsBefore[0] = arrows(her);
                    w.jam();
                })
                .thenWaitUntil(() -> h.assertTrue(w.cleared >= 0, "her gun was not cleared: " + what(her)))
                .thenExecute(() -> {
                    h.assertTrue(!w.began.isEmpty() && w.cleared - w.last() == TestGunWear.CLEARING,
                            "cleared " + (w.cleared - w.last()) + " ticks after she began, not " + TestGunWear.CLEARING + ": " + w.began);
                    h.assertFalse(moved[0], "she moved as she cleared it");
                    h.assertTrue(arrows(her) == arrowsBefore[0] + 1, "the round did not go into her pack: " + arrowsBefore[0] + " then " + arrows(her));
                    h.assertFalse(covered[0], "out of a fight the other covered her");
                    h.assertTrue(said.stream().noneMatch(l -> l.event().equals(Lines.JAMMED) || l.event().equals(Lines.COVERING)), "out of a fight: " + events(said));
                })
                .thenWaitUntil(() -> h.assertTrue(SquadBrains.job(her).kind() == Job.Kind.FORMATION, "she did not go back to her place: " + what(her)))
                .thenExecute(() -> {
                    leave(owner);
                    discard(her, other);
                })
                .thenSucceed();
    }

    // --- cut short

    /**
     * In a fight, behind a low wall, her gun jammed three times; each time she is cut short partway through and begins
     * again, and it is cleared only a full 1.5 s after she last began: pushed two blocks off (she goes back first); hit
     * hard (a light hit before it does not cut it short); ordered to hold where she stands (another job).
     */
    @GameTest(template = FIELD, batch = "jam_cut", timeoutTicks = 1600)
    public static void cutShortItBeginsAgain(GameTestHelper h) {
        clean(h);
        wall(h, 14, 12, 26, 12, 1);
        ServerPlayer owner = player(h, 20.5, 4.5, 0);
        CompanionEntity her = loaded(companion(h, 20.5, 7.5, owner, "gametest/assault", WeaponClass.RIFLE), WeaponClass.RIFLE);
        Bandit[] it = {null};
        Watch w = new Watch(her);
        long[] cut = {-1};
        h.onEachTick(() -> {
            if (it[0] != null) w.tick(h);
        });
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    Squads.wheel(owner, sky(), WheelEntry.FREE_FIRE);
                    it[0] = shooter(h, 20.5, 26.5);
                })
                .thenWaitUntil(() -> h.assertTrue(settled(her), "not in cover: " + fight(her).describe()))
                // Pushed off.
                .thenExecute(w::jam)
                .thenWaitUntil(() -> h.assertTrue(w.began.size() == 1 && h.getLevel().getGameTime() - w.last() >= 10, "she did not begin: " + fight(her).describe()))
                .thenExecute(() -> {
                    cut[0] = h.getLevel().getGameTime();
                    her.teleportTo(her.getX(), her.getY(), her.getZ() - 2);
                })
                .thenWaitUntil(() -> h.assertTrue(w.cleared >= 0, "pushed off, her gun was not cleared: " + fight(her).describe()))
                .thenExecute(() -> {
                    h.assertTrue(w.began.size() >= 2 && w.last() > cut[0], "pushed off, she did not begin again: " + w.began + ", pushed at " + cut[0]);
                    h.assertTrue(w.cleared - w.last() == TestGunWear.CLEARING, "pushed off, cleared " + (w.cleared - w.last()) + " ticks after she began again");
                })
                .thenWaitUntil(() -> h.assertTrue(settled(her) && !fight(her).clearing(), "not back in cover: " + fight(her).describe()))
                // Hit hard (a light hit first).
                .thenExecute(w::jam)
                .thenWaitUntil(() -> h.assertTrue(w.began.size() == 1 && h.getLevel().getGameTime() - w.last() >= 3, "she did not begin: " + fight(her).describe()))
                .thenExecute(() -> hit(h, her, Jams.HIT_HARD / 2))
                .thenIdle(14)
                .thenExecute(() -> {
                    h.assertTrue(w.began.size() == 1 && w.cleared < 0, "a light hit cut it short: " + w.began);
                    cut[0] = h.getLevel().getGameTime();
                    hit(h, her, Jams.HIT_HARD + 1);
                })
                .thenWaitUntil(() -> h.assertTrue(w.cleared >= 0, "hit hard, her gun was not cleared: " + fight(her).describe()))
                .thenExecute(() -> {
                    h.assertTrue(w.began.size() == 2 && w.last() >= cut[0], "hit hard, she did not begin again: " + w.began + ", hit at " + cut[0]);
                    h.assertTrue(w.cleared - w.last() == TestGunWear.CLEARING, "hit hard, cleared " + (w.cleared - w.last()) + " ticks after she began again");
                })
                .thenWaitUntil(() -> h.assertTrue(settled(her) && !fight(her).clearing(), "not back in cover: " + fight(her).describe()))
                // Ordered to hold where she stands.
                .thenExecute(w::jam)
                .thenWaitUntil(() -> h.assertTrue(w.began.size() == 1 && h.getLevel().getGameTime() - w.last() >= 3, "she did not begin: " + fight(her).describe()))
                .thenExecute(() -> {
                    cut[0] = h.getLevel().getGameTime();
                    Squads.wheel(owner, sky(), WheelEntry.HOLD_HERE);
                })
                .thenWaitUntil(() -> h.assertTrue(w.cleared >= 0, "ordered, her gun was not cleared: " + fight(her).describe()))
                .thenExecute(() -> {
                    try {
                        h.assertTrue(w.began.size() >= 2 && w.last() > cut[0], "ordered to hold, she did not begin again: " + w.began + ", ordered at " + cut[0]);
                        h.assertTrue(w.cleared - w.last() == TestGunWear.CLEARING, "ordered, cleared " + (w.cleared - w.last()) + " ticks after she began again");
                    } finally {
                        leave(owner);
                        discard(her, it[0]);
                    }
                })
                .thenSucceed();
    }

    /** {@code her} is hit for {@code amount}, from nowhere (no knock), whatever hit her lately; she is at full health first. */
    private static void hit(GameTestHelper h, CompanionEntity her, float amount) {
        her.setHealth(her.getMaxHealth());
        her.invulnerableTime = 0;
        h.assertTrue(her.hurt(h.getLevel().damageSources().generic(), amount), "she was not hurt");
    }
}

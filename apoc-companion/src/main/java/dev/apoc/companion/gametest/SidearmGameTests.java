package dev.apoc.companion.gametest;

import static dev.apoc.companion.gametest.CasualtyGameTests.events;
import static dev.apoc.companion.gametest.CasualtyGameTests.said;
import static dev.apoc.companion.gametest.CasualtyGameTests.what;
import static dev.apoc.companion.gametest.CombatGameTests.clean;
import static dev.apoc.companion.gametest.CombatGameTests.fight;
import static dev.apoc.companion.gametest.CombatGameTests.shooter;
import static dev.apoc.companion.gametest.CombatGameTests.standing;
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
import dev.apoc.companion.Lines;
import dev.apoc.companion.body.Holster;
import dev.apoc.companion.brain.Guns;
import dev.apoc.companion.brain.Jams;
import dev.apoc.companion.brain.Job;
import dev.apoc.companion.brain.Sidearms;
import dev.apoc.companion.brain.SquadBrain;
import dev.apoc.companion.brain.SquadBrains;
import dev.apoc.companion.brain.TopOff;
import dev.apoc.companion.brain.WeaponClass;
import dev.apoc.companion.brain.Weapons;
import dev.apoc.companion.speech.LineSpoken;
import dev.apoc.lib.service.GunWear;
import dev.apoc.companion.squad.Squads;
import dev.apoc.companion.squad.WheelEntry;
import dev.apoc.mobs.bandit.Bandit;
import dev.apoc.mobs.entity.Infected;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Her sidearm (design doc: companions, squad AI, 副武器; the lead, 2026-12-19): her rifle empty or jammed with one of them
 * close, or a hit on her, she calls it and draws her pistol from her pack, and fires it; once the threat has eased she puts
 * it back where it was, takes her rifle back and reloads or clears it. Far off, she reloads her rifle as ever; with no
 * sidearm, the same close up. Her rifle worn out, she says so at once and draws her pistol for good; with none, she says so
 * and fires nothing. After a fight each tops off her gun once, one after another, and none while an enemy is still known.
 * In the 40 × 8 × 40 field; guns stood in for by {@link TestMagazine} (8 rounds of arrows), apoc-guns by
 * {@link TestGunWear}.
 */
@GameTestHolder(ApocCompanion.MODID)
@PrefixGameTestTemplate(false)
public final class SidearmGameTests {
    private SidearmGameTests() {}

    /** Arms her with an empty rifle (arrows for it in her pack) and, if {@code pistol}, a loaded pistol in her pack. The pistol's slot, or -1. */
    static int arm(CompanionEntity her, ItemStack rifle, boolean pistol) {
        her.setItemSlot(EquipmentSlot.MAINHAND, rifle);
        if (!pistol) return -1;
        Carried.put(her, TestMagazine.loaded(WeaponClass.PISTOL));
        return slotOf(her, WeaponClass.PISTOL);
    }

    /** The slot of what she carries that holds a gun of {@code kind}; -1 for none. */
    static int slotOf(CompanionEntity her, WeaponClass kind) {
        var carried = Carried.of(her);
        for (int i = 0; i < carried.getSlots(); i++) if (Weapons.of(carried.getStackInSlot(i)) == kind) return i;
        return -1;
    }

    static WeaponClass held(CompanionEntity her) {
        return Weapons.of(her.getMainHandItem());
    }

    static int rounds(CompanionEntity her) {
        return TestMagazine.rounds(her.getMainHandItem());
    }

    static Holster holster(CompanionEntity her) {
        return her.body().holster();
    }

    static String state(CompanionEntity her) {
        SquadBrain brain = SquadBrains.of(her);
        StringBuilder known = new StringBuilder();
        if (brain != null) for (var k : brain.board().known()) known.append(String.format(" %.1f", k.at().distanceTo(her.position())));
        return "at " + her.level().getGameTime() + " holding " + held(her) + " (" + rounds(her) + "), arrows " + JamGameTests.arrows(her) + ", known at" + known
                + ", urgent " + (brain != null && Sidearms.urgent(her, brain.board().known(), her.level().getGameTime())) + "; " + fight(her).describe();
    }

    /** Arrows for her guns: 64 in all (she is given 16 with her pack). */
    static void arrows(CompanionEntity her) {
        Carried.put(her, new ItemStack(net.minecraft.world.item.Items.ARROW, 48));
    }

    /**
     * One of the infected (standing, not to be hurt) that keeps five blocks north of her while {@link #on}, as one on her
     * would, and stays where it is put once not; she holds where she stood, by her player's order, so that going from it
     * she keeps to the field, south of the test's edge (beyond the field nothing ticks). And when things were last urgent
     * for her, as the rule tells it; and what she was about each tick, for messages.
     */
    static final class OnHer {
        final CompanionEntity her;
        @Nullable Infected it;
        boolean on = true;
        long urgentAt = -1;
        final List<String> trace = new ArrayList<>();

        OnHer(CompanionEntity her) {
            this.her = her;
        }

        /** Her player has her hold where she stands; it comes, five blocks north of her ({@code x, z} of the test). */
        void come(GameTestHelper h, ServerPlayer owner, double x, double z) {
            Squads.wheel(owner, sky(), WheelEntry.HOLD_HERE);
            it = standing(h, x, z - 5);
        }

        void tick(GameTestHelper h) {
            if (it == null) return;
            if (on) it.teleportTo(her.getX(), her.getY(), her.getZ() - 5);
            SquadBrain brain = SquadBrains.of(her);
            long now = h.getLevel().getGameTime();
            boolean urgent = brain != null && brain.fighting() && Sidearms.urgent(her, brain.board().known(), now);
            if (urgent) urgentAt = now;
            trace.add(now + " " + held(her) + (urgent ? " urgent " : " ") + her.goalsRunning() + " " + SquadBrains.job(her).kind());
            if (trace.size() > 12) trace.removeFirst();
        }

        /** It goes off 18 blocks south of her, into the field, and stays there. */
        void off() {
            on = false;
            it.teleportTo(her.getX(), her.getY(), her.getZ() + 18);
        }
    }

    /** What is seen of her guns each tick: when she drew her pistol and put it back, the clips she played, her shots with each. */
    static final class Watch {
        final CompanionEntity her;
        final List<String> clips = new ArrayList<>();
        final List<LineSpoken> said = new ArrayList<>();
        long drew = -1, back = -1;
        int actions, shots, pistolShots, rifleShots, rifleRoundsAtDraw = -1;
        boolean began, cleared;
        WeaponClass was;

        Watch(CompanionEntity her) {
            this.her = her;
            actions = her.actions();
            shots = her.shots();
            was = held(her);
        }

        void tick(GameTestHelper h) {
            long now = h.getLevel().getGameTime();
            if (her.actions() != actions) {
                actions = her.actions();
                clips.add(her.action());
                if (her.action().equals(Jams.CLIP)) began = true;
            }
            WeaponClass is = held(her);
            if (was != WeaponClass.PISTOL && is == WeaponClass.PISTOL && drew < 0) {
                drew = now;
                rifleRoundsAtDraw = TestMagazine.rounds(Carried.of(her).getStackInSlot(Math.max(0, slotOf(her, WeaponClass.RIFLE))));
            }
            if (was == WeaponClass.PISTOL && is == WeaponClass.RIFLE && back < 0) back = now;
            was = is;
            if (her.shots() != shots) {
                int n = her.shots() - shots;
                shots = her.shots();
                if (is == WeaponClass.PISTOL) pistolShots += n;
                else rifleShots += n;
            }
            said.addAll(SpeechLog.take(her));
        }

        long count(String event) {
            return said.stream().filter(l -> l.event().equals(event)).count();
        }
    }

    // --- empty, or jammed, with them on her

    /**
     * Free fire, one of the infected five blocks from her, she holding where she stands ({@link OnHer}); her rifle is empty
     * (arrows for it in her pack), a loaded pistol in her pack: she calls it at once and draws the pistol (its draw clip),
     * the rifle still empty, put where the pistol was, and fires the pistol. The infected put 18 blocks off: once nothing
     * has been urgent for 3 s (not before, nor long after), she puts the pistol away (its holster clip) back where it was,
     * takes the rifle (its draw clip), reloads it and fires it.
     */
    @GameTest(template = FIELD, batch = "sidearm_close", timeoutTicks = 900)
    public static void emptyWithOneCloseSheDrawsHerSidearm(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = player(h, 8.5, 14.5, -90);
        CompanionEntity her = companion(h, 20.5, 14.5, owner, "gametest/assault", WeaponClass.RIFLE);
        int pistolAt = arm(her, TestMagazine.of(WeaponClass.RIFLE), true);
        arrows(her);
        OnHer on = new OnHer(her);
        Watch w = new Watch(her);
        h.onEachTick(() -> {
            if (on.it == null) return;
            on.tick(h);
            w.tick(h);
        });
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    h.assertTrue(pistolAt >= 0, "no pistol in her pack");
                    Squads.wheel(owner, sky(), WheelEntry.FREE_FIRE);
                    SpeechLog.forget(her);
                    on.come(h, owner, 20.5, 14.5);
                })
                .thenWaitUntil(() -> h.assertTrue(w.drew >= 0, "she did not draw her pistol: " + state(her)))
                .thenExecute(() -> {
                    LineSpoken call = said(w.said, her, Lines.SIDEARM);
                    h.assertTrue(call != null && Math.abs(call.at() - w.drew) <= 2, "she did not call it as she drew it: " + events(w.said));
                    h.assertTrue(w.clips.contains(Sidearms.DRAW + "pistol"), "no draw clip of a pistol: " + w.clips);
                    h.assertTrue(w.rifleRoundsAtDraw == 0, "her rifle was reloaded before she drew: " + w.rifleRoundsAtDraw);
                    h.assertTrue(slotOf(her, WeaponClass.RIFLE) == pistolAt, "her rifle did not go where the pistol was: " + slotOf(her, WeaponClass.RIFLE));
                    h.assertTrue(holster(her).onSidearm(), "not on her sidearm: " + holster(her).describe());
                })
                .thenWaitUntil(() -> h.assertTrue(w.pistolShots > 0, "she did not fire her pistol: " + state(her)))
                .thenExecute(on::off)
                .thenWaitUntil(() -> h.assertTrue(w.back >= 0, "she did not take her rifle back: " + state(her)))
                .thenExecute(() -> {
                    h.assertTrue(w.back - on.urgentAt >= Sidearms.EASED, "she took her rifle back " + (w.back - on.urgentAt) + " ticks after things were last urgent");
                    h.assertTrue(w.back - on.urgentAt <= Sidearms.EASED + Sidearms.PISTOL_TICKS + 10, "she took her rifle back only " + (w.back - on.urgentAt)
                            + " ticks after things were last urgent");
                    h.assertTrue(slotOf(her, WeaponClass.PISTOL) == pistolAt, "the pistol did not go back where it was: " + slotOf(her, WeaponClass.PISTOL));
                    h.assertTrue(w.clips.contains(Sidearms.HOLSTER + "pistol") && w.clips.getLast().equals(Sidearms.DRAW + "rifle"), "not holstered, then the rifle drawn: " + w.clips);
                    h.assertFalse(holster(her).onSidearm(), "on her sidearm still");
                })
                .thenWaitUntil(() -> h.assertTrue(held(her) == WeaponClass.RIFLE && rounds(her) > 0 && w.rifleShots > 0, "her rifle not reloaded and fired: " + state(her)))
                .thenExecute(() -> {
                    h.assertTrue(w.count(Lines.SIDEARM) == 1, "she called her sidearm " + w.count(Lines.SIDEARM) + " times: " + events(w.said));
                    leave(owner);
                    discard(her, on.it);
                })
                .thenSucceed();
    }

    /**
     * Free fire, a bandit 21 blocks off beyond a low wall: her rifle is empty, a pistol in her pack. Nothing is urgent: she
     * reloads her rifle as ever and fires it, never drawing the pistol.
     */
    @GameTest(template = FIELD, batch = "sidearm_far", timeoutTicks = 900)
    public static void emptyWithThemFarSheReloads(GameTestHelper h) {
        clean(h);
        wall(h, 14, 12, 26, 12, 1);
        ServerPlayer owner = player(h, 20.5, 2.5, 0);
        CompanionEntity her = companion(h, 20.5, 5.5, owner, "gametest/assault", WeaponClass.RIFLE);
        arm(her, TestMagazine.of(WeaponClass.RIFLE), true);
        Bandit[] it = {null};
        Watch w = new Watch(her);
        boolean[] drew = {false};
        h.onEachTick(() -> {
            if (it[0] == null) return;
            w.tick(h);
            drew[0] |= held(her) != WeaponClass.RIFLE || holster(her).onSidearm() || holster(her).switching();
        });
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    Squads.wheel(owner, sky(), WheelEntry.FREE_FIRE);
                    SpeechLog.forget(her);
                    it[0] = shooter(h, 20.5, 26.5);
                })
                .thenWaitUntil(() -> h.assertTrue(rounds(her) > 0 && w.rifleShots > 0, "her rifle not reloaded and fired: " + state(her)))
                .thenExecute(() -> {
                    h.assertFalse(drew[0], "she drew her pistol with nothing urgent: " + w.clips);
                    h.assertTrue(w.count(Lines.SIDEARM) == 0, "she called a sidearm: " + events(w.said));
                    leave(owner);
                    discard(her, it[0]);
                })
                .thenSucceed();
    }

    /**
     * Her rifle empty, a bandit far off beyond a low wall, she is reloading it when the bandit hits her: she draws her
     * pistol at once, the reload cut short (nothing loaded into the rifle), and calls it.
     */
    @GameTest(template = FIELD, batch = "sidearm_hit", timeoutTicks = 900)
    public static void hitAsSheReloadsSheDrawsIt(GameTestHelper h) {
        clean(h);
        wall(h, 14, 12, 26, 12, 1);
        ServerPlayer owner = player(h, 20.5, 2.5, 0);
        CompanionEntity her = companion(h, 20.5, 5.5, owner, "gametest/assault", WeaponClass.RIFLE);
        arm(her, TestMagazine.of(WeaponClass.RIFLE), true);
        Bandit[] it = {null};
        Watch w = new Watch(her);
        long[] hit = {-1};
        h.onEachTick(() -> {
            if (it[0] != null) w.tick(h);
        });
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    Squads.wheel(owner, sky(), WheelEntry.FREE_FIRE);
                    SpeechLog.forget(her);
                    it[0] = shooter(h, 20.5, 26.5);
                })
                .thenWaitUntil(() -> h.assertTrue(fight(her).reloadingNow(), "she did not begin to reload: " + state(her)))
                .thenExecute(() -> {
                    h.assertTrue(w.drew < 0, "she drew before she was hit: " + w.clips);
                    hit[0] = h.getLevel().getGameTime();
                    her.invulnerableTime = 0;
                    h.assertTrue(her.hurt(h.getLevel().damageSources().mobAttack(it[0]), 1), "she was not hurt");
                })
                .thenWaitUntil(() -> h.assertTrue(w.drew >= 0, "hit, she did not draw her pistol: " + state(her)))
                .thenExecute(() -> {
                    h.assertTrue(w.drew - hit[0] <= SquadBrain.EVERY, "she drew " + (w.drew - hit[0]) + " ticks after she was hit");
                    h.assertTrue(w.rifleRoundsAtDraw == 0, "the reload went on: her rifle has " + w.rifleRoundsAtDraw);
                    h.assertFalse(fight(her).reloadingNow(), "still reloading");
                    h.assertTrue(said(w.said, her, Lines.SIDEARM) != null, "she did not call it: " + events(w.said));
                    leave(owner);
                    discard(her, it[0]);
                })
                .thenSucceed();
    }

    /**
     * Free fire, one of the infected five blocks from her, she holding where she stands ({@link OnHer}); her rifle jams as she
     * fires: she draws her pistol at once instead of clearing it (no clearing begun while it is close), calls it, and fires
     * it. The infected put far off, she takes her rifle back once nothing has been urgent for 3 s, clears it there, and
     * fires it again.
     */
    @GameTest(template = FIELD, batch = "sidearm_jam", timeoutTicks = 1200)
    public static void jammedWithOneCloseSheDrawsItThenClearsHers(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = player(h, 8.5, 14.5, -90);
        CompanionEntity her = companion(h, 20.5, 14.5, owner, "gametest/assault", WeaponClass.RIFLE);
        arm(her, TestMagazine.loaded(WeaponClass.RIFLE), true);
        arrows(her);
        OnHer on = new OnHer(her);
        Watch w = new Watch(her);
        boolean[] clearedClose = {false};
        long[] jammedAt = {-1};
        h.onEachTick(() -> {
            if (on.it == null) return;
            on.tick(h);
            w.tick(h);
            if (w.back < 0) clearedClose[0] |= w.began;
        });
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    Squads.wheel(owner, sky(), WheelEntry.FREE_FIRE);
                    SpeechLog.forget(her);
                    on.come(h, owner, 20.5, 14.5);
                })
                .thenWaitUntil(() -> h.assertTrue(w.rifleShots > 0, "she did not fire her rifle: " + state(her)))
                .thenExecute(() -> {
                    TestGunWear.jam(her.getMainHandItem());
                    jammedAt[0] = h.getLevel().getGameTime();
                })
                .thenWaitUntil(() -> h.assertTrue(w.drew >= 0, "jammed, she did not draw her pistol: " + state(her)))
                .thenExecute(() -> {
                    h.assertTrue(w.drew - jammedAt[0] <= SquadBrain.EVERY, "she drew " + (w.drew - jammedAt[0]) + " ticks after it jammed: " + on.trace);
                    h.assertTrue(said(w.said, her, Lines.SIDEARM) != null, "she did not call it: " + events(w.said));
                    h.assertTrue(GunWear.get().jammed(Carried.of(her).getStackInSlot(slotOf(her, WeaponClass.RIFLE))), "the rifle in her pack is not jammed");
                })
                .thenWaitUntil(() -> h.assertTrue(w.pistolShots > 0, "she did not fire her pistol: " + state(her)))
                .thenExecute(on::off)
                .thenWaitUntil(() -> h.assertTrue(w.back >= 0, "she did not take her rifle back: " + state(her)))
                .thenExecute(() -> h.assertTrue(w.back - on.urgentAt >= Sidearms.EASED, "she took her rifle back " + (w.back - on.urgentAt) + " ticks after things were last urgent"))
                .thenWaitUntil(() -> h.assertTrue(w.began && !Jams.jammed(her), "her rifle was not cleared: " + state(her)))
                .thenExecute(() -> w.rifleShots = 0)
                .thenWaitUntil(() -> h.assertTrue(w.rifleShots > 0, "she did not fire her rifle again: " + state(her)))
                .thenExecute(() -> {
                    h.assertFalse(clearedClose[0], "she began clearing it with the infected close: " + w.clips);
                    leave(owner);
                    discard(her, on.it);
                })
                .thenSucceed();
    }

    /** Free fire, one of the infected five blocks from her (held where she stands), her rifle empty and no sidearm: she reloads it as ever and fires it. */
    @GameTest(template = FIELD, batch = "sidearm_none", timeoutTicks = 900)
    public static void noSidearmSheReloadsAsEver(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = player(h, 8.5, 14.5, -90);
        CompanionEntity her = companion(h, 20.5, 14.5, owner, "gametest/assault", WeaponClass.RIFLE);
        arm(her, TestMagazine.of(WeaponClass.RIFLE), false);
        OnHer on = new OnHer(her);
        Watch w = new Watch(her);
        boolean[] urgentReload = {false};
        h.onEachTick(() -> {
            if (on.it == null) return;
            on.tick(h);
            w.tick(h);
            urgentReload[0] |= fight(her).reloadingNow() && on.urgentAt == h.getLevel().getGameTime();
        });
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    Squads.wheel(owner, sky(), WheelEntry.FREE_FIRE);
                    SpeechLog.forget(her);
                    on.come(h, owner, 20.5, 14.5);
                })
                .thenWaitUntil(() -> h.assertTrue(rounds(her) > 0 && w.rifleShots > 0, "her rifle not reloaded and fired: " + state(her)))
                .thenExecute(() -> {
                    h.assertTrue(urgentReload[0], "she did not reload with it on her");
                    h.assertTrue(w.count(Lines.SIDEARM) == 0 && !holster(her).onSidearm(), "with no sidearm she called one: " + events(w.said));
                    leave(owner);
                    discard(her, on.it);
                })
                .thenSucceed();
    }

    /**
     * Calm, following him: she has her pistol out (drawn as she would) and it jams. She does not put it away jammed, where
     * she would never clear it: she clears it where she stands first, then puts it back where it was and takes her rifle;
     * the pistol in her pack is not jammed.
     */
    @GameTest(template = FIELD, batch = "sidearm_jammed", timeoutTicks = 900)
    public static void herSidearmJammedSheClearsItBeforeSheStowsIt(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = player(h, 20.5, 6.5, 0);
        CompanionEntity her = companion(h, 20.5, 9.5, owner, null, WeaponClass.RIFLE);
        int pistolAt = arm(her, TestMagazine.loaded(WeaponClass.RIFLE), true);
        arrows(her);
        Watch w = new Watch(her);
        boolean[] watching = {false};
        h.onEachTick(() -> {
            if (watching[0]) w.tick(h);
        });
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(SquadBrains.job(her).kind() == Job.Kind.FORMATION && her.getNavigation().isDone(), "not at her place: " + what(her)))
                .thenIdle(20)
                .thenExecute(() -> {
                    h.assertTrue(pistolAt >= 0, "no pistol in her pack");
                    watching[0] = true;
                    h.assertTrue(holster(her).draw(h.getLevel().getGameTime()), "she could not draw her pistol");
                    TestGunWear.jam(her.getMainHandItem());
                })
                .thenWaitUntil(() -> h.assertTrue(w.back >= 0, "she did not take her rifle back: " + state(her)))
                .thenExecute(() -> {
                    h.assertTrue(w.began, "she put her pistol away jammed: " + w.clips);
                    h.assertTrue(w.clips.indexOf(Jams.CLIP) < w.clips.indexOf(Sidearms.HOLSTER + "pistol"), "put away before it was cleared: " + w.clips);
                    ItemStack pistol = Carried.of(her).getStackInSlot(pistolAt);
                    h.assertTrue(Weapons.of(pistol) == WeaponClass.PISTOL, "the pistol is not back where it was");
                    h.assertFalse(GunWear.get().jammed(pistol), "the pistol in her pack is jammed");
                    leave(owner);
                    discard(her);
                })
                .thenSucceed();
    }

    // --- worn out

    /**
     * Calm, both rifles wear out (as apoc-guns does at a shot): each says so at once, once. The one with a pistol in her pack
     * draws it at once and keeps it for good, through a fight (a bandit beyond a low wall, free fire: she fires it) well past
     * the threat easing, and after it. The one without fires nothing and is given nothing to fire at.
     */
    @GameTest(template = FIELD, batch = "sidearm_worn", timeoutTicks = 2000)
    public static void wornOutSheSaysSoAndDrawsHerSidearmForGood(GameTestHelper h) {
        clean(h);
        wall(h, 14, 12, 26, 12, 1);
        ServerPlayer owner = player(h, 20.5, 2.5, 0);
        CompanionEntity a = companion(h, 18.5, 5.5, owner, "gametest/assault", WeaponClass.RIFLE);
        CompanionEntity b = companion(h, 22.5, 5.5, owner, "gametest/support", WeaponClass.RIFLE);
        arm(a, TestMagazine.loaded(WeaponClass.RIFLE), true);
        arm(b, TestMagazine.loaded(WeaponClass.RIFLE), false);
        Bandit[] it = {null};
        Watch wa = new Watch(a), wb = new Watch(b);
        long[] worn = {-1}, gone = {-1};
        int[] targeted = {0};
        boolean[] watching = {false}, gaveUp = {false};
        h.onEachTick(() -> {
            if (!watching[0]) return;
            wa.tick(h);
            wb.tick(h);
            SquadBrain brain = SquadBrains.of(b);
            if (it[0] != null && brain != null && brain.board().target(b.getUUID()) != null) targeted[0]++;
            if (wa.drew >= 0 && (held(a) != WeaponClass.PISTOL || holster(a).onSidearm())) gaveUp[0] = true;
        });
        h.startSequence()
                .thenIdle(20)
                .thenExecute(() -> {
                    watching[0] = true;
                    SpeechLog.forget(a, b);
                    TestGunWear.worn(a.getMainHandItem(), 0, 1);
                    TestGunWear.worn(b.getMainHandItem(), 0, 1);
                    worn[0] = h.getLevel().getGameTime();
                })
                .thenWaitUntil(() -> h.assertTrue(wa.drew >= 0, "she did not draw her pistol: " + state(a)))
                .thenExecute(() -> {
                    LineSpoken sa = said(wa.said, a, Lines.GUN_BROKEN), sb = said(wb.said, b, Lines.GUN_BROKEN);
                    h.assertTrue(sa != null && sa.at() - worn[0] <= 3, "she did not say at once her rifle was done for: " + events(wa.said));
                    h.assertTrue(wa.drew - worn[0] <= Holster.LOOK + 2, "she drew " + (wa.drew - worn[0]) + " ticks after it wore out");
                    h.assertFalse(holster(a).onSidearm(), "her pistol is not hers for good: " + holster(a).describe());
                    h.assertTrue(slotOf(a, WeaponClass.RIFLE) >= 0, "her worn rifle is not in her pack");
                    h.assertTrue(Guns.wornOut(b.getMainHandItem()) && held(b) == WeaponClass.RIFLE, "the other's rifle changed");
                    Squads.wheel(owner, sky(), WheelEntry.FREE_FIRE);
                    it[0] = shooter(h, 20.5, 26.5);
                })
                .thenWaitUntil(() -> h.assertTrue(said(wb.said, b, Lines.GUN_BROKEN) != null, "the other did not say her rifle was done for: " + events(wb.said)))
                .thenWaitUntil(() -> h.assertTrue(wa.pistolShots > 0, "she did not fire her pistol: " + state(a)))
                .thenIdle(Sidearms.EASED + 40)
                .thenExecute(() -> {
                    discard(it[0]);
                    gone[0] = h.getLevel().getGameTime();
                })
                .thenWaitUntil(() -> h.assertTrue(!SquadBrains.of(a).fighting() && h.getLevel().getGameTime() - gone[0] >= SquadBrain.FIGHT_OVER + 40,
                        "the fight is not over: " + what(a, b)))
                .thenExecute(() -> {
                    h.assertFalse(gaveUp[0], "she went back to her worn rifle: " + wa.clips);
                    h.assertTrue(held(a) == WeaponClass.PISTOL, "not holding her pistol: " + state(a));
                    h.assertTrue(wb.shots == b.shots() && wb.rifleShots == 0 && wb.pistolShots == 0, "the other fired her worn rifle");
                    h.assertTrue(targeted[0] == 0, "the other was given something to fire at for " + targeted[0] + " ticks");
                    h.assertTrue(wa.count(Lines.GUN_BROKEN) == 1 && wb.count(Lines.GUN_BROKEN) == 1,
                            "not said once each: " + events(wa.said) + " / " + events(wb.said));
                    leave(owner);
                    discard(a, b);
                })
                .thenSucceed();
    }

    // --- after a fight

    /**
     * Holding fire, one of the infected standing in the open 14 blocks off: two with half their rounds (4 of 8), one full
     * (well into the field: one that went north of its edge in the fight stopped ticking, and never topped off).
     * While it is known no one reloads. Once it is gone and the fight over, the two top off where they stand, each once, one
     * at least {@link TopOff#APART} after the other, not a dry reload and nothing said of it; the full one does not.
     */
    @GameTest(template = FIELD, batch = "sidearm_topoff", timeoutTicks = 2000)
    public static void afterAFightTheyTopOffInTurn(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = player(h, 20.5, 10.5, 0);
        CompanionEntity a = companion(h, 17.5, 13.5, owner, "gametest/assault", WeaponClass.RIFLE);
        CompanionEntity b = companion(h, 20.5, 13.5, owner, "gametest/support", WeaponClass.RIFLE);
        CompanionEntity c = companion(h, 23.5, 13.5, owner, null, WeaponClass.RIFLE);
        arm(a, TestMagazine.holding(WeaponClass.RIFLE, 4), false);
        arm(b, TestMagazine.holding(WeaponClass.RIFLE, 4), false);
        arm(c, TestMagazine.loaded(WeaponClass.RIFLE), false);
        CompanionEntity[] all = {a, b, c};
        Infected[] it = {null};
        long[] gone = {-1};
        long[][] began = {{-1, -1, -1}};
        int[] reloads = {a.reloads(), b.reloads(), c.reloads()}, starts = {0, 0, 0};
        boolean[] dry = {false}, duringFight = {false};
        List<LineSpoken> said = new ArrayList<>();
        h.onEachTick(() -> {
            if (it[0] == null && gone[0] < 0) return;
            for (int i = 0; i < 3; i++) {
                CompanionEntity x = all[i];
                if (x.reloads() != reloads[i]) {
                    reloads[i] = x.reloads();
                    starts[i]++;
                    if (began[0][i] < 0) began[0][i] = h.getLevel().getGameTime();
                    dry[0] |= x.reloadDry();
                    if (gone[0] < 0) duringFight[0] = true;
                }
                if (gone[0] < 0 && SquadBrains.job(x).kind() == Job.Kind.RELOAD) duringFight[0] = true;
            }
            said.addAll(SpeechLog.take(a, b, c));
        });
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    Squads.wheel(owner, sky(), WheelEntry.HOLD_FIRE);
                    it[0] = standing(h, 20.5, 27.5);
                })
                .thenWaitUntil(() -> h.assertTrue(SquadBrains.of(a) != null && SquadBrains.of(a).fighting(), "not in a fight"))
                .thenIdle(80)
                .thenExecute(() -> {
                    h.assertFalse(duringFight[0], "one reloaded with the bandit known: " + what(all));
                    h.assertTrue(rounds(a) == 4 && rounds(b) == 4, "their rounds changed in the fight: " + rounds(a) + ", " + rounds(b));
                    SpeechLog.forget(a, b, c);
                    said.clear();
                    discard(it[0]);
                    it[0] = null;
                    gone[0] = h.getLevel().getGameTime();
                })
                .thenWaitUntil(() -> h.assertTrue(rounds(a) == TestMagazine.SIZE && rounds(b) == TestMagazine.SIZE, "not both topped off: " + rounds(a) + ", "
                        + rounds(b) + " " + what(all) + " queued " + SquadBrains.of(a).toppingOff(a.getUUID()) + "/" + SquadBrains.of(a).toppingOff(b.getUUID())
                        + ", began " + starts[0] + "/" + starts[1] + " at " + began[0][0] + "/" + began[0][1] + ", gone " + gone[0] + "; a " + a.goalsRunning() + " "
                        + a.body().describe() + "; b " + b.goalsRunning() + " " + b.body().describe()))
                .thenIdle(60)
                .thenExecute(() -> {
                    long ga = began[0][0] - gone[0], gb = began[0][1] - gone[0];
                    h.assertTrue(ga >= SquadBrain.FIGHT_OVER && gb >= SquadBrain.FIGHT_OVER, "topped off before the fight was over: " + ga + ", " + gb);
                    h.assertTrue(Math.abs(began[0][0] - began[0][1]) >= TopOff.APART - 5, "not one after the other: " + ga + ", " + gb);
                    h.assertTrue(starts[0] == 1 && starts[1] == 1, "not once each: " + starts[0] + ", " + starts[1]);
                    h.assertTrue(starts[2] == 0 && rounds(c) == TestMagazine.SIZE, "the full one reloaded");
                    h.assertFalse(dry[0], "a dry reload");
                    h.assertTrue(said.stream().noneMatch(l -> l.event().equals(Lines.RELOADING)), "said: " + events(said));
                    for (CompanionEntity x : all) h.assertTrue(SquadBrains.job(x).kind() != Job.Kind.RELOAD, "still at it: " + what(all));
                    leave(owner);
                    discard(a, b, c);
                })
                .thenSucceed();
    }
}

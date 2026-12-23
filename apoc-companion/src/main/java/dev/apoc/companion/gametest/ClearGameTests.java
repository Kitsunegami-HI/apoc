package dev.apoc.companion.gametest;

import static dev.apoc.companion.gametest.BreachGameTests.DOOR;
import static dev.apoc.companion.gametest.BreachGameTests.breach;
import static dev.apoc.companion.gametest.BreachGameTests.bodies;
import static dev.apoc.companion.gametest.BreachGameTests.brain;
import static dev.apoc.companion.gametest.BreachGameTests.door;
import static dev.apoc.companion.gametest.BreachGameTests.key;
import static dev.apoc.companion.gametest.BreachGameTests.room;
import static dev.apoc.companion.gametest.BreachGameTests.tap;
import static dev.apoc.companion.gametest.BreachGameTests.three;
import static dev.apoc.companion.gametest.BreachGameTests.waitPhase;
import static dev.apoc.companion.gametest.BreachGameTests.wheel;
import static dev.apoc.companion.gametest.Squaddies.FIELD;
import static dev.apoc.companion.gametest.Squaddies.SOUTH;
import static dev.apoc.companion.gametest.Squaddies.companion;
import static dev.apoc.companion.gametest.Squaddies.discard;
import static dev.apoc.companion.gametest.Squaddies.fill;
import static dev.apoc.companion.gametest.Squaddies.leave;
import static dev.apoc.companion.gametest.Squaddies.off;
import static dev.apoc.companion.gametest.Squaddies.player;
import static dev.apoc.companion.gametest.Squaddies.step;
import static dev.apoc.companion.gametest.Squaddies.wall;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.Carried;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Lines;
import dev.apoc.companion.body.Signals;
import dev.apoc.companion.brain.Breach;
import dev.apoc.companion.brain.SquadBrain;
import dev.apoc.companion.brain.WeaponClass;
import dev.apoc.companion.speech.LineSpoken;
import dev.apoc.companion.squad.Squads;
import dev.apoc.companion.squad.WheelEntry;
import dev.apoc.gear.ordnance.Ordnance;
import dev.apoc.mobs.entity.Infected;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Clearing a room and moving indoors (design doc: companions, squad AI, 实际做法：突入, the second half): in, each calls her
 * side clear and then the room; inside they fire freely at what is there, whatever the rule, and once it is clear the
 * rule is theirs again; a watcher on the room's other door, the submachine gun first; through a doorway after the player
 * one at a time, the last watching the rear, the first slicing the pie with little of her shown; along a corridor, by
 * bounds.
 */
@GameTestHolder(ApocCompanion.MODID)
@PrefixGameTestTemplate(false)
public final class ClearGameTests {
    private ClearGameTests() {}

    private static int sticks(CompanionEntity[] team) {
        int count = 0;
        for (var her : team) {
            var bag = Carried.of(her);
            for (int i = 0; i < bag.getSlots(); i++) {
                var stack = bag.getStackInSlot(i);
                if (stack.is(Ordnance.CHEMLIGHT_GREEN.get())) count += stack.getCount();
            }
        }
        return count;
    }

    @GameTest(template = FIELD, batch = "breach_green", timeoutTicks = 900)
    public static void aSingleGreenLightInsideAfterClear(GameTestHelper h) {
        room(h);
        var owner = player(h, 20.5, 12.5, 0);
        var team = three(h, owner);
        for (var her : team) Carried.put(her, Ordnance.CHEMLIGHT_GREEN.toStack(2));
        h.startSequence().thenIdle(20).thenExecute(() -> wheel(h, owner, WheelEntry.GO))
                .thenWaitUntil(() -> waitPhase(h, owner, Breach.Phase.IN, team))
                .thenExecute(() -> h.assertTrue(sticks(team) == 6, "spent a light before clear"))
                .thenWaitUntil(() -> h.assertTrue(breach(h, owner).clear(), "not clear yet"))
                .thenIdle(80).thenExecute(() -> {
                    try {
                        h.assertTrue(sticks(team) == 5, "one light per room, not per entrant");
                        int found = 0;
                        for (int x = 15; x <= 25; x++) for (int z = 21; z <= 29; z++) {
                            if (h.getBlockState(new BlockPos(x, 0, z)).is(Ordnance.CHEMLIGHT_GREEN_BLOCK.get())) found++;
                        }
                        h.assertTrue(found == 1, "expected one lit green stick on the room floor, got " + found);
                    } finally {
                        leave(owner);
                        discard(team);
                    }
                }).thenSucceed();
    }

    /**
     * Holding fire, the first in signals that the room is clear, and another of them throws the light, so that the signal is
     * seen: all three carry one.
     */
    @GameTest(template = FIELD, batch = "breach_green", timeoutTicks = 900)
    public static void theOneWhoSignalsLeavesTheLightToAnother(GameTestHelper h) {
        room(h);
        var owner = player(h, 20.5, 12.5, 0);
        var team = three(h, owner);
        for (var her : team) Carried.put(her, Ordnance.CHEMLIGHT_GREEN.toStack());
        h.startSequence().thenIdle(20).thenExecute(() -> {
                    Squads.wheel(owner, Squaddies.sky(), WheelEntry.HOLD_FIRE);
                    wheel(h, owner, WheelEntry.GO);
                })
                .thenWaitUntil(() -> h.assertTrue(breach(h, owner) != null && breach(h, owner).clear(), "not clear yet"))
                .thenExecute(() -> {
                    try {
                        var first = team[0];
                        h.assertTrue(breach(h, owner).in().getFirst().equals(first.getUUID()), "she was not the first in");
                        h.assertTrue(first.action().equals(Signals.Signal.REGROUP.clip), "her signal was cut short by " + first.action());
                        h.assertTrue(sticks(team) == 2 && sticks(new CompanionEntity[] {first}) == 1, "the light was not another's");
                    } finally {
                        leave(owner);
                        discard(team);
                    }
                }).thenSucceed();
    }

    /** The one who stays outside with her long gun keeps her green light, and one who goes in keeps her red one. */
    @GameTest(template = FIELD, batch = "breach_green", timeoutTicks = 900)
    public static void onlyAGreenLightAndOnlyFromOneWhoWentIn(GameTestHelper h) {
        room(h);
        var owner = player(h, 20.5, 12.5, 0);
        var team = new CompanionEntity[] {
            companion(h, 17.5, 10.5, owner, "gametest/assault", WeaponClass.SMG),
            companion(h, 20.5, 9.5, owner, "gametest/breacher", WeaponClass.RIFLE),
            companion(h, 23.5, 10.5, owner, "kotoba", WeaponClass.MARKSMAN)};
        Carried.put(team[0], Ordnance.CHEMLIGHT_RED.toStack());
        Carried.put(team[2], Ordnance.CHEMLIGHT_GREEN.toStack());
        h.startSequence().thenIdle(20).thenExecute(() -> wheel(h, owner, WheelEntry.GO))
                .thenWaitUntil(() -> h.assertTrue(breach(h, owner) != null && breach(h, owner).clear(), "not clear yet"))
                .thenIdle(10).thenExecute(() -> {
                    try {
                        h.assertFalse(breach(h, owner).in().contains(team[2].getUUID()), "the marksman went in");
                        h.assertTrue(sticks(team) == 1, "the one outside threw hers");
                        h.assertTrue(Carried.count(team[0], Ordnance.CHEMLIGHT_RED.toStack()) == 1, "a red light was thrown");
                    } finally {
                        leave(owner);
                        discard(team);
                    }
                }).thenSucceed();
    }

    /** An empty room: in, the two in the corners call their sides (left and right), then one calls the room clear, once. */
    @GameTest(template = FIELD, batch = "breach_clear", timeoutTicks = 900)
    public static void anEmptyRoomIsCalledClear(GameTestHelper h) {
        room(h);
        ServerPlayer owner = player(h, 20.5, 12.5, 0);
        CompanionEntity[] c = three(h, owner);
        List<LineSpoken> heard = new ArrayList<>();
        h.startSequence()
                .thenIdle(20)
                .thenExecute(() -> wheel(h, owner, WheelEntry.GO))
                .thenWaitUntil(() -> waitPhase(h, owner, Breach.Phase.IN, c))
                .thenExecute(() -> SpeechLog.forget(c))
                .thenWaitUntil(() -> {
                    heard.addAll(SpeechLog.take(c));
                    h.assertTrue(breach(h, owner).clear(), "not called clear: " + heard.stream().map(LineSpoken::event).toList() + "; " + bodies(h, owner, c));
                })
                .thenIdle(140)
                .thenExecute(() -> {
                    try {
                        heard.addAll(SpeechLog.take(c));
                        List<LineSpoken> sides = heard.stream().filter(l -> l.event().equals(Lines.CLEAR_SIDE)).toList();
                        h.assertTrue(sides.size() == 2 && sides.get(0).her() != sides.get(1).her(), "not each side once: " + heard.stream().map(LineSpoken::event).toList());
                        List<String> which = sides.stream().map(l -> key(l.fills().get("sector"))).sorted().toList();
                        h.assertTrue(which.equals(List.of("apoc_companion.squad.sector.left", "apoc_companion.squad.sector.right")), "not left and right: " + which);
                        List<LineSpoken> room = heard.stream().filter(l -> l.event().equals(Lines.ROOM_CLEAR)).toList();
                        h.assertTrue(room.size() == 1, "the room not called clear once: " + room.size());
                        h.assertTrue(heard.indexOf(room.getFirst()) > heard.indexOf(sides.getLast()), "the room called before its sides");
                        SquadBrain brain = brain(h, owner);
                        for (CompanionEntity her : c) h.assertTrue(!brain.clearing(her.getUUID()), "still clearing once it is clear");
                    } catch (RuntimeException e) {
                        leave(owner);
                        discard(c);
                        throw e;
                    }
                })
                // Clear, the rule is theirs again: holding fire, one of the infected comes into sight in the room, unshot.
                .thenExecute(() -> Squads.wheel(owner, Squaddies.sky(), WheelEntry.HOLD_FIRE))
                .thenExecute(() -> unshotAfterClear(h, c))
                .thenIdle(60)
                .thenExecute(() -> {
                    try {
                        assertUnshot(h, c);
                    } finally {
                        leave(owner);
                        discard(c);
                    }
                })
                .thenSucceed();
    }

    /** Shots each had fired when one of the infected was put in the room after it was called clear; and it. */
    private static final Map<GameTestHelper, int[]> SHOTS = new java.util.WeakHashMap<>();
    private static final Map<GameTestHelper, Infected> PUT = new java.util.WeakHashMap<>();

    /** One of the infected put in the room's far corner, in their sight, out of point-blank reach; what each has fired so far. */
    static void unshotAfterClear(GameTestHelper h, CompanionEntity[] c) {
        PUT.put(h, CombatGameTests.standing(h, 16.5, 28.5));
        int[] shots = new int[c.length];
        for (int i = 0; i < c.length; i++) shots[i] = c[i].shots();
        SHOTS.put(h, shots);
    }

    /** None fired on it; and it is gone (it would outlast the test, persistent, and trouble the next run's tests). */
    static void assertUnshot(GameTestHelper h, CompanionEntity[] c) {
        Infected put = PUT.remove(h);
        if (put != null) put.discard();
        int[] shots = SHOTS.get(h);
        for (int i = 0; i < c.length; i++) h.assertTrue(c[i].shots() == shots[i], "she fired on it, the room clear and the rule hers again");
    }

    /**
     * One of the infected stands in the room: on his lead (he never fires), going in they fire at it all the same; while it
     * is there the room is not called clear; gone, it is; and the rule is theirs again.
     */
    @GameTest(template = FIELD, batch = "breach_clear", timeoutTicks = 1000)
    public static void insideTheyFireFreelyThenTheRuleIsTheirsAgain(GameTestHelper h) {
        room(h);
        ServerPlayer owner = player(h, 20.5, 12.5, 0);
        CompanionEntity[] c = three(h, owner);
        // In the far corner, out of reach of point-blank fire (which any rule allows) from where they go in to.
        Infected one = CombatGameTests.standing(h, 16.5, 28.5);
        int[] shots = new int[3];
        h.startSequence()
                .thenIdle(20)
                .thenExecute(() -> {
                    for (int i = 0; i < 3; i++) shots[i] = c[i].shots();
                    wheel(h, owner, WheelEntry.GO);
                })
                .thenWaitUntil(() -> {
                    int fired = 0;
                    for (int i = 0; i < 3; i++) fired += c[i].shots() - shots[i];
                    h.assertTrue(fired > 0, "no one fired at it inside: " + bodies(h, owner, c));
                })
                .thenIdle(40)
                .thenExecute(() -> {
                    h.assertTrue(!breach(h, owner).clear(), "called clear with one of the infected in it");
                    SpeechLog.forget(c);
                    one.discard();
                })
                .thenWaitUntil(() -> h.assertTrue(breach(h, owner).clear(), "not called clear once it was gone"))
                // Clear, the rule is theirs again: on his lead (he has not fired), another of the infected in sight is not shot.
                .thenExecute(() -> unshotAfterClear(h, c))
                .thenIdle(60)
                .thenExecute(() -> {
                    try {
                        assertUnshot(h, c);
                    } finally {
                        leave(owner);
                        discard(c);
                    }
                })
                .thenSucceed();
    }

    /** A second door in the room: one of them watches it from inside, off its line, facing it; the submachine gun first. */
    @GameTest(template = FIELD, batch = "breach_clear", timeoutTicks = 900)
    public static void aWatcherOnTheSecondDoor(GameTestHelper h) {
        room(h);
        BlockPos second = new BlockPos(26, 0, 25);
        door(h, second, Blocks.SPRUCE_DOOR);
        ServerPlayer owner = player(h, 20.5, 12.5, 0);
        CompanionEntity[] c = three(h, owner);
        h.startSequence()
                .thenIdle(20)
                .thenExecute(() -> wheel(h, owner, WheelEntry.GO))
                .thenWaitUntil(() -> waitPhase(h, owner, Breach.Phase.IN, c))
                .thenWaitUntil(() -> {
                    Breach b = breach(h, owner);
                    h.assertTrue(b.watching(c[0].getUUID()) != null, "the submachine gun does not watch the second door: " + b.describe());
                    Vec3 at = Vec3.atBottomCenterOf(h.absolutePos(second));
                    h.assertTrue(c[0].position().distanceTo(at) <= 3.2 && c[0].position().distanceTo(at) >= 1.5, "she is not by it: " + c[0].position().distanceTo(at));
                    float toward = (float) Math.toDegrees(Math.atan2(-(at.x - c[0].getX()), at.z - c[0].getZ()));
                    h.assertTrue(off(c[0], toward) <= 60, "she does not face it");
                })
                .thenExecute(() -> {
                    leave(owner);
                    discard(c);
                })
                .thenSucceed();
    }

    /**
     * Something keeps them off both corners along the door's wall (here: whoever comes within 2 of one is put back in the
     * room's middle), so no corner is held and no side called; quiet a while, the room is called clear all the same, and
     * the free fire of the entry is over. It is marked with one green light all the same.
     */
    @GameTest(template = FIELD, batch = "breach_clear", timeoutTicks = 1200)
    public static void cornersNoOneCanHoldTheRoomIsCalledClearAllTheSame(GameTestHelper h) {
        room(h);
        ServerPlayer owner = player(h, 20.5, 12.5, 0);
        CompanionEntity[] c = three(h, owner);
        for (CompanionEntity her : c) Carried.put(her, Ordnance.CHEMLIGHT_GREEN.toStack());
        long[] in = {0};
        Vec3[] corners = {h.absoluteVec(new Vec3(15.5, 0, 21.5)), h.absoluteVec(new Vec3(25.5, 0, 21.5))};
        Vec3 middle = h.absoluteVec(new Vec3(20.5, 0, 26.5));
        h.onEachTick(() -> {
            for (CompanionEntity her : c) {
                for (Vec3 corner : corners) {
                    if (Math.hypot(her.getX() - corner.x, her.getZ() - corner.z) < 2) her.teleportTo(middle.x, middle.y, middle.z);
                }
            }
        });
        h.startSequence()
                .thenIdle(20)
                .thenExecute(() -> wheel(h, owner, WheelEntry.GO))
                .thenWaitUntil(() -> waitPhase(h, owner, Breach.Phase.IN, c))
                .thenExecute(() -> in[0] = h.getLevel().getGameTime())
                .thenWaitUntil(() -> h.assertTrue(breach(h, owner).clear(), "never called clear: " + bodies(h, owner, c)))
                .thenExecute(() -> {
                    try {
                        h.assertTrue(h.getLevel().getGameTime() - in[0] <= Breaches_QUIET + 60, "called clear late");
                        h.assertTrue(sticks(c) == 2, "not marked with one light: " + sticks(c) + " left of 3");
                        SquadBrain brain = brain(h, owner);
                        for (CompanionEntity her : c) h.assertTrue(!brain.clearing(her.getUUID()), "still firing freely");
                    } finally {
                        leave(owner);
                        discard(c);
                    }
                })
                .thenSucceed();
    }

    /**
     * Powder snow in each corner along the door's wall and round it (in the room, but no one stands in it): they go to the
     * nearest cell back along the wall they can stand on and hold the corner from there. Both sides are called, and the room before it is
     * called clear for being quiet long enough.
     */
    @GameTest(template = FIELD, batch = "breach_clear", timeoutTicks = 1200)
    public static void aCornerHeldFromBesideIt(GameTestHelper h) {
        room(h);
        for (int[] at : new int[][] {{15, 21}, {16, 21}, {15, 22}, {25, 21}, {24, 21}, {25, 22}}) h.setBlock(new BlockPos(at[0], 0, at[1]), Blocks.POWDER_SNOW);
        ServerPlayer owner = player(h, 20.5, 12.5, 0);
        CompanionEntity[] c = three(h, owner);
        List<LineSpoken> heard = new ArrayList<>();
        long[] in = {0};
        h.startSequence()
                .thenIdle(20)
                .thenExecute(() -> {
                    SpeechLog.forget(c);
                    wheel(h, owner, WheelEntry.GO);
                })
                .thenWaitUntil(() -> waitPhase(h, owner, Breach.Phase.IN, c))
                .thenExecute(() -> in[0] = h.getLevel().getGameTime())
                .thenWaitUntil(() -> h.assertTrue(breach(h, owner).clear(), "never called clear: " + bodies(h, owner, c)))
                .thenExecute(() -> {
                    h.assertTrue(h.getLevel().getGameTime() - in[0] < Breaches_QUIET, "called clear only once quiet long enough");
                })
                // What they say is said in turn: all of it heard a while after.
                .thenIdle(140)
                .thenExecute(() -> {
                    try {
                        heard.addAll(SpeechLog.take(c));
                        long sides = heard.stream().filter(l -> l.event().equals(Lines.CLEAR_SIDE)).count();
                        StringBuilder where = new StringBuilder();
                        for (CompanionEntity her : c) where.append(String.format(" (%.2f, %.2f)", her.getX() - h.absoluteVec(Vec3.ZERO).x, her.getZ() - h.absoluteVec(Vec3.ZERO).z));
                        h.assertTrue(sides == 2, "not both sides called: " + heard.stream().map(LineSpoken::event).toList() + "; at" + where);
                    } finally {
                        leave(owner);
                        discard(c);
                    }
                })
                .thenSucceed();
    }

    /** How long a quiet room waits for its corners before it is called clear all the same (ticks): Breaches' 200. */
    static final int Breaches_QUIET = 200;

    /** One of the infected standing on a chest in the room (not on its floor): while it is there the room is not called clear. */
    @GameTest(template = FIELD, batch = "breach_clear", timeoutTicks = 1200)
    public static void oneOnAChestKeepsTheRoomFromClear(GameTestHelper h) {
        room(h);
        h.setBlock(new BlockPos(17, 0, 28), Blocks.CHEST);
        ServerPlayer owner = player(h, 20.5, 12.5, 0);
        CompanionEntity[] c = three(h, owner);
        Infected[] one = {null};
        h.startSequence()
                .thenExecute(() -> {
                    one[0] = CombatGameTests.standing(h, 17.5, 28.5);
                    one[0].teleportTo(one[0].getX(), one[0].getY() + 1, one[0].getZ());
                })
                .thenIdle(20)
                .thenExecute(() -> wheel(h, owner, WheelEntry.GO))
                .thenWaitUntil(() -> waitPhase(h, owner, Breach.Phase.IN, c))
                .thenIdle(120)
                .thenExecute(() -> {
                    h.assertTrue(!breach(h, owner).clear(), "called clear with one on a chest in the room");
                    one[0].discard();
                })
                .thenWaitUntil(() -> h.assertTrue(breach(h, owner).clear(), "not called clear once it was gone"))
                .thenExecute(() -> {
                    leave(owner);
                    discard(c);
                })
                .thenSucceed();
    }

    /**
     * The room is being found again as they come in (a block of it changes every tick): once it is known again, the second
     * door still gets its watcher.
     */
    @GameTest(template = FIELD, batch = "breach_clear", timeoutTicks = 1200)
    public static void aWatcherOnceTheRoomIsKnownAgain(GameTestHelper h) {
        room(h);
        BlockPos second = new BlockPos(26, 0, 25);
        door(h, second, Blocks.SPRUCE_DOOR);
        ServerPlayer owner = player(h, 20.5, 12.5, 0);
        CompanionEntity[] c = three(h, owner);
        boolean[] churn = {false};
        BlockPos top = new BlockPos(14, 2, 28);
        h.onEachTick(() -> {
            if (!churn[0]) return;
            h.setBlock(top, h.getBlockState(top).isAir() ? Blocks.STONE_BRICKS : Blocks.AIR);
        });
        h.startSequence()
                .thenIdle(20)
                .thenExecute(() -> wheel(h, owner, WheelEntry.GO))
                .thenWaitUntil(() -> h.assertTrue(BreachGameTests.inside(h, c[0]), "the first is not in"))
                .thenExecute(() -> churn[0] = true)
                .thenWaitUntil(() -> waitPhase(h, owner, Breach.Phase.IN, c))
                .thenIdle(20)
                .thenExecute(() -> {
                    churn[0] = false;
                    h.setBlock(top, Blocks.STONE_BRICKS);
                })
                .thenWaitUntil(() -> h.assertTrue(breach(h, owner).watching(c[0].getUUID()) != null, "no one watches the second door: " + breach(h, owner).describe()))
                .thenExecute(() -> {
                    leave(owner);
                    discard(c);
                })
                .thenSucceed();
    }

    // --- moving indoors

    /**
     * Two rooms under a glass roof, a doorway one wide between them (x 20, z 15). The player in the first, his three
     * following; he walks through into the second.
     */
    static void rooms(GameTestHelper h) {
        wall(h, 12, 4, 28, 4, 3);
        wall(h, 12, 26, 28, 26, 3);
        wall(h, 12, 4, 12, 26, 3);
        wall(h, 28, 4, 28, 26, 3);
        wall(h, 12, 15, 28, 15, 3);
        h.setBlock(new BlockPos(20, 0, 15), Blocks.AIR);
        h.setBlock(new BlockPos(20, 1, 15), Blocks.AIR);
        fill(h, 12, 3, 4, 28, 3, 26, Blocks.GLASS);
    }

    /**
     * Through the doorway after him one at a time (each well after the one before), the last of them watching back the way
     * they came while the others go; the first slicing the pie: before she goes through she looks from two or more steps
     * back from it and to the side, still and facing it, and when she first sees the far side of the next room, little of
     * her shows to it.
     */
    @GameTest(template = FIELD, batch = "breach_indoor", timeoutTicks = 1000)
    public static void intoTheNextRoomOneAtATimeTheFirstSlicingThePie(GameTestHelper h) {
        rooms(h);
        ServerPlayer owner = player(h, 20.5, 10.5, 0);
        CompanionEntity[] c = {
            companion(h, 18.5, 6.5, owner, "gametest/assault", WeaponClass.SMG),
            companion(h, 20.5, 6.5, owner, "gametest/breacher", WeaponClass.RIFLE),
            companion(h, 22.5, 6.5, owner, null, WeaponClass.RIFLE)};
        Map<CompanionEntity, Long> through = new HashMap<>();
        Map<CompanionEntity, List<Vec3>> stills = new HashMap<>();
        Map<CompanionEntity, Integer> stillFor = new HashMap<>();
        Vec3 gap = h.absoluteVec(new Vec3(20.5, 0, 15.5));
        StringBuilder log = new StringBuilder();
        timeline(h, owner, c, log);
        // Off to either side in the next room, seen through the doorway only from well to the other side of its line.
        Vec3 far = h.absoluteVec(new Vec3(18.0, 1.0, 21.0)), farOther = h.absoluteVec(new Vec3(23.0, 1.0, 21.0));
        Map<CompanionEntity, Double> shown = new HashMap<>();
        Map<CompanionEntity, List<Double>> seenBy = new HashMap<>();
        Map<CompanionEntity, List<Float>> looks = new HashMap<>();
        CompanionEntity[] first = {null};
        long[] start = {Long.MAX_VALUE};
        float[] lastFaced = {Float.NaN};
        h.onEachTick(() -> {
            long now = h.getLevel().getGameTime();
            if (now < start[0]) return;
            for (CompanionEntity her : c) {
                var job = Squaddies.job(her);
                if (first[0] == null && job != null && job.kind() == dev.apoc.companion.brain.Job.Kind.PIE) first[0] = her;
                if (!through.containsKey(her) && her.getZ() > gap.z + 0.6) {
                    through.put(her, now);
                    // As the second goes through, the last, still waiting, watches back the way they came (north).
                    if (through.size() == 2) for (CompanionEntity o : c) if (!through.containsKey(o)) lastFaced[0] = off(o, 180);
                }
                if (through.containsKey(her)) continue;
                boolean slicing = job != null && job.kind() == dev.apoc.companion.brain.Job.Kind.PIE;
                boolean still = slicing && her.stance() == dev.apoc.companion.Doing.Stance.CROUCH && her.getDeltaMovement().horizontalDistance() < 0.02
                        && her.position().distanceTo(gap) < 3.6 && her.getZ() < gap.z;
                int n = still ? stillFor.getOrDefault(her, 0) + 1 : 0;
                stillFor.put(her, n);
                if (n == 8) {
                    stills.computeIfAbsent(her, k -> new ArrayList<>()).add(her.position());
                    seenBy.computeIfAbsent(her, k -> new ArrayList<>()).add(seenFrom(h, her));
                    looks.computeIfAbsent(her, k -> new ArrayList<>()).add(off(her, yaw(her.position(), gap)));
                }
                // The first time she sees the far side, how much of her it sees.
                if (!shown.containsKey(her) && her.getZ() < gap.z) {
                    for (Vec3 t : new Vec3[] {far, farOther}) {
                        if (sees(h, her.getEyePosition(), t)) shown.put(her, exposure(h, her, t));
                    }
                }
            }
        });
        h.startSequence()
                .thenIdle(30)
                .thenExecute(() -> start[0] = h.getLevel().getGameTime())
                .thenExecuteFor(70, () -> step(owner, SOUTH, 0.15))
                .thenWaitUntil(() -> h.assertTrue(through.size() == 3, "not all through: " + through.size() + "; " + c[0].body().describe() + "; " + c[1].body().describe() + "; "
                        + c[2].body().describe()))
                .thenExecute(() -> {
                    try {
                        List<Long> at = through.values().stream().sorted().toList();
                        h.assertTrue(at.get(1) - at.get(0) >= 8 && at.get(2) - at.get(1) >= 8, "not one at a time: " + at + log);
                        CompanionEntity f = first[0];
                        List<Vec3> looked = stills.getOrDefault(f, List.of());
                        h.assertTrue(f != null, "none sliced the pie" + log);
                        h.assertTrue(looked.size() >= 2 && looked.getFirst().distanceTo(looked.getLast()) >= 0.6, "she did not slice the pie from two steps: " + looked);
                        // A little at a time: from her first step only a slice of the next room sees her, and more from her last.
                        List<Double> slices = seenBy.getOrDefault(f, List.of());
                        h.assertTrue(slices.size() >= 2 && slices.getFirst() <= 0.35 && slices.getLast() > slices.getFirst(),
                                "not shown a slice at a time: " + slices + " (first seen side on: " + shown.get(f) + ")");
                        h.assertTrue(lastFaced[0] <= 60, "the last did not watch the rear: " + lastFaced[0]);
                        // From each step she looks through the doorway's middle, not at the wall beside it.
                        h.assertTrue(looks.getOrDefault(f, List.of()).stream().allMatch(a -> a <= 20), "she did not look through the doorway: " + looks.get(f));
                    } finally {
                        leave(owner);
                        discard(c);
                    }
                })
                .thenSucceed();
    }

    /**
     * The first step she is to slice from is shut in (glass round it, as soon as she has her steps): she cannot get to it,
     * gives it up after a few tries and slices from the others, and is through well before they would give up on the
     * doorway.
     */
    @GameTest(template = FIELD, batch = "breach_indoor", timeoutTicks = 800)
    public static void aStepSheCannotGetToSheGivesUp(GameTestHelper h) {
        rooms(h);
        ServerPlayer owner = player(h, 20.5, 10.5, 0);
        CompanionEntity[] c = behind(h, owner);
        StringBuilder log = new StringBuilder();
        timeline(h, owner, c, log);
        Vec3 gap = h.absoluteVec(new Vec3(20.5, 0, 15.5));
        CompanionEntity[] slicer = {null};
        long[] pie = {0}, through = {0};
        boolean[] shut = {false};
        h.onEachTick(() -> {
            long now = h.getLevel().getGameTime();
            for (CompanionEntity her : c) {
                var j = Squaddies.job(her);
                if (slicer[0] == null && j != null && j.kind() == dev.apoc.companion.brain.Job.Kind.PIE) {
                    slicer[0] = her;
                    pie[0] = now;
                    var p = brain(h, owner).pie(her);
                    Vec3 first = p.steps().getFirst();
                    BlockPos cell = BlockPos.containing(first.x, first.y + 0.1, first.z);
                    // Shut in: glass on each open side of it, feet and head (none where one of them stands).
                    shut[0] = !her.blockPosition().equals(cell);
                    for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                        BlockPos n = cell.relative(d);
                        if (!h.getLevel().getBlockState(n).getCollisionShape(h.getLevel(), n).isEmpty()) continue;
                        // One standing there is moved back out of the way first.
                        for (var e : h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, new net.minecraft.world.phys.AABB(n).expandTowards(0, 1, 0))) {
                            e.teleportTo(e.getX(), e.getY(), e.getZ() - 3);
                        }
                        h.getLevel().setBlockAndUpdate(n, Blocks.GLASS.defaultBlockState());
                        h.getLevel().setBlockAndUpdate(n.above(), Blocks.GLASS.defaultBlockState());
                    }
                }
            }
            if (slicer[0] != null && through[0] == 0 && slicer[0].getZ() > gap.z + 0.6) through[0] = now;
        });
        h.startSequence()
                .thenIdle(30)
                // Briskly, so that they are well back when he is through (her steps clear of them, to shut one in).
                .thenExecuteFor(22, () -> step(owner, SOUTH, 0.3))
                .thenWaitUntil(() -> h.assertTrue(through[0] > 0, "the slicer not through" + log))
                .thenExecute(() -> {
                    try {
                        h.assertTrue(shut[0], "her first step was not the shut-in one (the test is no test)" + log);
                        h.assertTrue(through[0] - pie[0] <= 200, "she was long at a step she could not get to: " + (through[0] - pie[0]) + log);
                    } finally {
                        leave(owner);
                        discard(c);
                    }
                })
                .thenSucceed();
    }

    /** She is slicing the pie, leaning, and is hurt: treating herself she leans no more. */
    @GameTest(template = FIELD, batch = "breach_indoor", timeoutTicks = 800)
    public static void sheLeansNoMoreOnceSheTreatsHerself(GameTestHelper h) {
        rooms(h);
        ServerPlayer owner = player(h, 20.5, 10.5, 0);
        CompanionEntity[] c = behind(h, owner);
        StringBuilder log = new StringBuilder();
        timeline(h, owner, c, log);
        CompanionEntity[] slicer = {null};
        int[] treating = {0}, leaning = {0};
        h.onEachTick(() -> {
            for (CompanionEntity her : c) {
                var j = Squaddies.job(her);
                if (slicer[0] == null && j != null && j.kind() == dev.apoc.companion.brain.Job.Kind.PIE && her.lean() != dev.apoc.companion.Doing.Lean.NONE) {
                    slicer[0] = her;
                    CasualtyGameTests.paper(her, 2);
                    TestMedical.hurt(her, true);
                }
            }
            if (slicer[0] == null) return;
            var j = Squaddies.job(slicer[0]);
            if (j != null && j.kind() == dev.apoc.companion.brain.Job.Kind.TREAT) {
                treating[0]++;
                if (treating[0] > 3 && slicer[0].lean() != dev.apoc.companion.Doing.Lean.NONE) leaning[0]++;
            }
        });
        h.startSequence()
                .thenIdle(30)
                .thenExecuteFor(40, () -> step(owner, SOUTH, 0.15))
                .thenWaitUntil(() -> h.assertTrue(treating[0] > 10, "she did not treat herself" + log))
                .thenExecute(() -> {
                    try {
                        h.assertTrue(leaning[0] == 0, "she leant on, treating herself: " + leaning[0] + " ticks");
                    } finally {
                        TestMedical.hurt(slicer[0], false);
                        leave(owner);
                        discard(c);
                    }
                })
                .thenSucceed();
    }

    /**
     * Along a corridor (they bound, one holding while the other moves) and through a doorway at its end: both follow him
     * through it, one at a time, the one holding as well as the one on the move.
     */
    @GameTest(template = FIELD, batch = "breach_indoor", timeoutTicks = 900)
    public static void fromACorridorThroughADoorwayBothFollow(GameTestHelper h) {
        wall(h, 18, 2, 18, 20, 3);
        wall(h, 22, 2, 22, 20, 3);
        wall(h, 12, 20, 28, 20, 3);
        wall(h, 12, 20, 12, 34, 3);
        wall(h, 28, 20, 28, 34, 3);
        wall(h, 12, 34, 28, 34, 3);
        h.setBlock(new BlockPos(20, 0, 20), Blocks.AIR);
        h.setBlock(new BlockPos(20, 1, 20), Blocks.AIR);
        fill(h, 12, 3, 0, 28, 3, 34, Blocks.GLASS);
        ServerPlayer owner = player(h, 20.5, 8.5, 0);
        CompanionEntity a = companion(h, 20.5, 5.5, owner, "gametest/assault", WeaponClass.SMG);
        CompanionEntity b = companion(h, 20.5, 3.5, owner, null, WeaponClass.RIFLE);
        CompanionEntity[] c = {a, b};
        StringBuilder log = new StringBuilder();
        timeline(h, owner, c, log);
        Vec3 gap = h.absoluteVec(new Vec3(20.5, 0, 20.5));
        boolean[] bounded = {false};
        int[] most = {0};
        Map<CompanionEntity, Long> through = new HashMap<>();
        h.onEachTick(() -> {
            SquadBrain brain = brain(h, owner);
            if (brain == null) return;
            if (brain.bounding(owner.getUUID())) bounded[0] = true;
            most[0] = Math.max(most[0], brain.throughQueue(owner.getUUID()).size());
            for (CompanionEntity her : c) if (!through.containsKey(her) && her.getZ() > gap.z + 0.6) through.put(her, h.getLevel().getGameTime());
        });
        h.startSequence()
                .thenIdle(30)
                .thenExecuteFor(110, () -> step(owner, SOUTH, 0.15))
                .thenWaitUntil(() -> h.assertTrue(through.size() == 2, "not both through" + log))
                .thenExecute(() -> {
                    try {
                        h.assertTrue(bounded[0], "they never bounded (the test is no test)");
                        h.assertTrue(most[0] == 2, "not both in the doorway's queue: " + most[0] + log);
                        List<Long> at = through.values().stream().sorted().toList();
                        h.assertTrue(at.get(1) - at.get(0) >= 8, "not one at a time: " + at);
                    } finally {
                        leave(owner);
                        discard(c);
                    }
                })
                .thenSucceed();
    }

    /**
     * The first through is put back before the doorway as the second goes: once through she is through (not in its queue
     * again), so the second goes on, and she waits for no turn.
     */
    @GameTest(template = FIELD, batch = "breach_indoor", timeoutTicks = 800)
    public static void oneThroughPutBackIsNotQueuedAgain(GameTestHelper h) {
        rooms(h);
        ServerPlayer owner = player(h, 20.5, 10.5, 0);
        CompanionEntity[] c = behind(h, owner);
        StringBuilder log = new StringBuilder();
        timeline(h, owner, c, log);
        double line = h.absoluteVec(new Vec3(0, 0, 15.5)).z;
        List<CompanionEntity> order = new ArrayList<>();
        long[] putBack = {0};
        int[] held = {0};
        h.onEachTick(() -> {
            long now = h.getLevel().getGameTime();
            for (CompanionEntity her : c) if (!order.contains(her) && her.getZ() > line + 1.2) order.add(her);
            if (putBack[0] == 0 && order.size() == 1) {
                // The second is on her way: put the first back, beside the doorway's way.
                CompanionEntity second = null;
                for (CompanionEntity her : c) {
                    var j = Squaddies.job(her);
                    if (!order.contains(her) && j != null && j.kind() == dev.apoc.companion.brain.Job.Kind.FORMATION) second = her;
                }
                if (second != null) {
                    Vec3 back = h.absoluteVec(new Vec3(17.5, 0, 13.5));
                    order.getFirst().teleportTo(back.x, back.y, back.z);
                    putBack[0] = now;
                }
            }
            if (putBack[0] > 0 && now - putBack[0] <= 30) {
                for (CompanionEntity her : c) {
                    var j = Squaddies.job(her);
                    if (her != order.getFirst() && j != null && j.kind() == dev.apoc.companion.brain.Job.Kind.HOLD && order.size() < 3 && !order.contains(her)
                            && brain(h, owner).throughQueue(owner.getUUID()).indexOf(her.getUUID()) == 1) held[0]++;
                    if (her == order.getFirst() && j != null && (j.kind() == dev.apoc.companion.brain.Job.Kind.HOLD || j.kind() == dev.apoc.companion.brain.Job.Kind.PIE)) held[0]++;
                }
            }
        });
        h.startSequence()
                .thenIdle(30)
                .thenExecuteFor(40, () -> step(owner, SOUTH, 0.15))
                .thenWaitUntil(() -> h.assertTrue(putBack[0] > 0 && h.getLevel().getGameTime() - putBack[0] > 30, "the first was never put back" + log))
                .thenExecute(() -> {
                    try {
                        h.assertTrue(held[0] == 0, "put back, she was queued again and held one up: " + held[0] + log);
                    } finally {
                        leave(owner);
                        discard(c);
                    }
                })
                .thenSucceed();
    }

    /**
     * Two doorways close one behind the other (a lobby three deep between): he goes through both without stopping; the
     * first through the first doorway still slices the pie at it, from two steps or more before it.
     */
    @GameTest(template = FIELD, batch = "breach_indoor", timeoutTicks = 900)
    public static void twoDoorwaysCloseTheFirstIsNotForgotten(GameTestHelper h) {
        rooms(h);
        wall(h, 12, 19, 28, 19, 3);
        h.setBlock(new BlockPos(20, 0, 19), Blocks.AIR);
        h.setBlock(new BlockPos(20, 1, 19), Blocks.AIR);
        ServerPlayer owner = player(h, 20.5, 10.5, 0);
        CompanionEntity[] c = behind(h, owner);
        StringBuilder log = new StringBuilder();
        timeline(h, owner, c, log);
        Vec3 gap = h.absoluteVec(new Vec3(20.5, 0, 15.5));
        CompanionEntity[] slicer = {null};
        List<Vec3> stills = new ArrayList<>();
        int[] stillFor = {0};
        h.onEachTick(() -> {
            for (CompanionEntity her : c) {
                var j = Squaddies.job(her);
                if (slicer[0] == null && j != null && j.kind() == dev.apoc.companion.brain.Job.Kind.PIE) slicer[0] = her;
            }
            if (slicer[0] == null || slicer[0].getZ() > gap.z) return;
            boolean still = slicer[0].stance() == dev.apoc.companion.Doing.Stance.CROUCH && slicer[0].getDeltaMovement().horizontalDistance() < 0.02;
            stillFor[0] = still ? stillFor[0] + 1 : 0;
            if (stillFor[0] == 8) stills.add(slicer[0].position());
        });
        h.startSequence()
                .thenIdle(30)
                .thenExecuteFor(80, () -> step(owner, SOUTH, 0.15))
                .thenWaitUntil(() -> h.assertTrue(slicer[0] != null && slicer[0].getZ() > gap.z + 0.6, "the slicer not through the first doorway" + log))
                .thenExecute(() -> {
                    try {
                        h.assertTrue(stills.size() >= 2, "she did not slice the pie at the first doorway: " + stills + log);
                    } finally {
                        leave(owner);
                        discard(c);
                    }
                })
                .thenSucceed();
    }

    /**
     * A doorway across a corridor (a wall with a one-wide gap, the corridor going on past it): they bound up to it and
     * follow him through one at a time, and while the others are still to come none of those through holds in the
     * doorway's mouth (bounds wait while they go through).
     */
    @GameTest(template = FIELD, batch = "breach_indoor", timeoutTicks = 900)
    public static void aDoorwayAcrossACorridorNoneHoldsInIt(GameTestHelper h) {
        wall(h, 18, 2, 18, 38, 3);
        wall(h, 22, 2, 22, 38, 3);
        wall(h, 18, 20, 22, 20, 3);
        h.setBlock(new BlockPos(20, 0, 20), Blocks.AIR);
        h.setBlock(new BlockPos(20, 1, 20), Blocks.AIR);
        fill(h, 12, 3, 0, 28, 3, 39, Blocks.GLASS);
        ServerPlayer owner = player(h, 20.5, 8.5, 0);
        CompanionEntity[] c = {
            companion(h, 20.5, 5.5, owner, "gametest/assault", WeaponClass.SMG),
            companion(h, 19.5, 3.5, owner, "gametest/breacher", WeaponClass.RIFLE),
            companion(h, 21.5, 3.5, owner, null, WeaponClass.RIFLE)};
        StringBuilder log = new StringBuilder();
        timeline(h, owner, c, log);
        Vec3 gap = h.absoluteVec(new Vec3(20.5, 0, 20.5));
        Map<CompanionEntity, Long> through = new HashMap<>();
        Map<CompanionEntity, Integer> inMouth = new HashMap<>();
        int[] most = {0};
        h.onEachTick(() -> {
            long now = h.getLevel().getGameTime();
            for (CompanionEntity her : c) if (!through.containsKey(her) && her.getZ() > gap.z + 0.6) through.put(her, now);
            for (CompanionEntity her : c) {
                double past = her.getZ() - gap.z;
                boolean mouth = through.containsKey(her) && through.size() < 3 && past > 0.6 && past < 1.6 && Math.abs(her.getX() - gap.x) < 1.2;
                int n = mouth ? inMouth.getOrDefault(her, 0) + 1 : 0;
                inMouth.put(her, n);
                most[0] = Math.max(most[0], n);
            }
        });
        h.startSequence()
                .thenIdle(30)
                .thenExecuteFor(150, () -> step(owner, SOUTH, 0.12))
                .thenWaitUntil(() -> h.assertTrue(through.size() == 3, "not all through: " + through.size() + log))
                .thenExecute(() -> {
                    try {
                        List<Long> at = through.values().stream().sorted().toList();
                        h.assertTrue(at.get(1) - at.get(0) >= 8 && at.get(2) - at.get(1) >= 8, "not one at a time: " + at + log);
                        h.assertTrue(most[0] <= 30, "one through held in the doorway's mouth with others still to come: " + most[0] + " ticks" + log);
                    } finally {
                        leave(owner);
                        discard(c);
                    }
                })
                .thenSucceed();
    }

    /** A timeline of what the brain makes of a doorway and each one's job, as it changes, for messages. */
    static void timeline(GameTestHelper h, ServerPlayer owner, CompanionEntity[] c, StringBuilder log) {
        String[] last = {""};
        h.onEachTick(() -> {
            SquadBrain brain = brain(h, owner);
            StringBuilder s = new StringBuilder(brain == null ? "-" : brain.indoors(owner.getUUID()));
            for (CompanionEntity her : c) {
                var j = Squaddies.job(her);
                s.append(" [").append(her.getUUID().toString(), 0, 4).append(" ").append(j == null ? "-" : j.kind()).append(" ")
                        .append(String.format("%.1f,%.1f", her.getX() - h.absoluteVec(Vec3.ZERO).x, her.getZ() - h.absoluteVec(Vec3.ZERO).z)).append("]");
            }
            String now = s.toString().replaceAll("\\[(\\w{4}) (\\w+) [^\\]]*]", "[$1 $2]");
            if (!now.equals(last[0])) {
                last[0] = now;
                if (log.length() < 6000) log.append("\n").append(h.getLevel().getGameTime()).append(": ").append(s);
            }
        });
    }

    /** Their following companions, at the first room's south end, facing the doorway. */
    static CompanionEntity[] behind(GameTestHelper h, ServerPlayer owner) {
        return new CompanionEntity[] {
            companion(h, 18.5, 6.5, owner, "gametest/assault", WeaponClass.SMG),
            companion(h, 20.5, 6.5, owner, "gametest/breacher", WeaponClass.RIFLE),
            companion(h, 22.5, 6.5, owner, null, WeaponClass.RIFLE)};
    }

    /**
     * He steps into the doorway and back out: no going through. None of them slices the pie or goes into the next room;
     * they keep following him as before.
     */
    @GameTest(template = FIELD, batch = "breach_indoor", timeoutTicks = 600)
    public static void aLookInAndBackIsNoGoingThrough(GameTestHelper h) {
        rooms(h);
        ServerPlayer owner = player(h, 20.5, 12.5, 0);
        CompanionEntity[] c = behind(h, owner);
        boolean[] went = {false}, sliced = {false}, into = {false};
        boolean[] on = {false};
        h.onEachTick(() -> {
            if (!on[0]) return;
            SquadBrain brain = brain(h, owner);
            if (brain != null && brain.goingThrough(owner.getUUID())) went[0] = true;
            for (CompanionEntity her : c) {
                if (Squaddies.job(her) != null && Squaddies.job(her).kind() == dev.apoc.companion.brain.Job.Kind.PIE) sliced[0] = true;
                if (her.getZ() > h.absoluteVec(new Vec3(0, 0, 16.2)).z) into[0] = true;
            }
        });
        h.startSequence()
                .thenIdle(30)
                .thenExecute(() -> on[0] = true)
                .thenExecuteFor(20, () -> step(owner, SOUTH, 0.15))
                .thenIdle(10)
                // Back out slowly, still facing in (so that the formation behind him stays behind him, this side).
                .thenExecuteFor(75, () -> owner.teleportTo(owner.getX(), owner.getY(), owner.getZ() - 0.04))
                .thenIdle(100)
                .thenExecute(() -> {
                    try {
                        h.assertTrue(!went[0], "a look in and back taken for going through");
                        h.assertTrue(!sliced[0], "one sliced the pie");
                        h.assertTrue(!into[0], "one went into the next room");
                    } finally {
                        leave(owner);
                        discard(c);
                    }
                })
                .thenSucceed();
    }

    /**
     * He goes through and halts just inside: once through, none of them is sent back out or comes back out to the
     * doorway's queue.
     */
    @GameTest(template = FIELD, batch = "breach_indoor", timeoutTicks = 800)
    public static void heHaltsJustInsideAndNoneGoesBack(GameTestHelper h) {
        rooms(h);
        ServerPlayer owner = player(h, 20.5, 10.5, 0);
        CompanionEntity[] c = behind(h, owner);
        double line = h.absoluteVec(new Vec3(0, 0, 15.5)).z;
        Map<CompanionEntity, Boolean> through = new HashMap<>();
        boolean[] back = {false}, on = {false}, halted = {false};
        // How long each has been up against him, and the longest any was (ticks): brushing past him on her way, in the one
        // way into the room he stands before, or as they form their ring round him 8 seconds after he halted, is no walking
        // into him; staying there is. (Where each is at the very last is no measure: one may be passing him then.)
        Map<CompanionEntity, Integer> against = new HashMap<>();
        int[] longest = {0};
        h.onEachTick(() -> {
            if (!on[0]) return;
            for (CompanionEntity her : c) {
                if (her.getZ() > line + 0.6) through.put(her, true);
                if (through.containsKey(her) && her.getZ() < line - 0.6) back[0] = true;
                if (!halted[0]) continue;
                int n = Math.hypot(her.getX() - owner.getX(), her.getZ() - owner.getZ()) < 0.8 ? against.merge(her, 1, Integer::sum) : 0;
                if (n == 0) against.remove(her);
                longest[0] = Math.max(longest[0], n);
            }
        });
        h.startSequence()
                .thenIdle(30)
                .thenExecute(() -> on[0] = true)
                // Two blocks inside, where the slicer once went at the last whoever stood there.
                .thenExecuteFor(47, () -> step(owner, SOUTH, 0.15))
                .thenExecute(() -> halted[0] = true)
                .thenIdle(240)
                .thenExecute(() -> {
                    try {
                        h.assertTrue(!through.isEmpty(), "none went through (the test is no test)");
                        h.assertTrue(!back[0], "one through came back out");
                        h.assertTrue(longest[0] <= 20, "one stayed up against him for " + longest[0] + " ticks");
                    } finally {
                        leave(owner);
                        discard(c);
                    }
                })
                .thenSucceed();
    }

    /**
     * Quickly through: from before the doorway to past it between two of the brain's rounds (never in it at a round): it
     * is seen all the same.
     */
    @GameTest(template = FIELD, batch = "breach_indoor", timeoutTicks = 400)
    public static void aQuickPassThroughIsSeen(GameTestHelper h) {
        rooms(h);
        ServerPlayer owner = player(h, 20.5, 12.5, 0);
        CompanionEntity[] c = behind(h, owner);
        boolean[] went = {false}, on = {false};
        h.onEachTick(() -> {
            SquadBrain brain = brain(h, owner);
            if (on[0] && brain != null && brain.goingThrough(owner.getUUID())) went[0] = true;
        });
        h.startSequence()
                .thenIdle(30)
                .thenExecute(() -> on[0] = true)
                .thenExecute(() -> {
                    Vec3 at = h.absoluteVec(new Vec3(20.5, 0, 13.6));
                    owner.teleportTo(at.x, at.y, at.z);
                })
                .thenIdle(12)
                .thenExecute(() -> {
                    Vec3 at = h.absoluteVec(new Vec3(20.5, 0, 17.6));
                    owner.teleportTo(at.x, at.y, at.z);
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    try {
                        h.assertTrue(went[0], "his quick pass through the doorway was missed");
                    } finally {
                        leave(owner);
                        discard(c);
                    }
                })
                .thenSucceed();
    }

    /**
     * He is put from well before the doorway to past it (teleported, say): he went through no doorway, and they do not
     * follow him through it one at a time.
     */
    @GameTest(template = FIELD, batch = "breach_indoor", timeoutTicks = 400)
    public static void aJumpPastADoorwayIsNoGoingThrough(GameTestHelper h) {
        rooms(h);
        ServerPlayer owner = player(h, 20.5, 8.5, 0);
        CompanionEntity[] c = behind(h, owner);
        boolean[] went = {false}, on = {false};
        h.onEachTick(() -> {
            SquadBrain brain = brain(h, owner);
            if (on[0] && brain != null && brain.goingThrough(owner.getUUID())) went[0] = true;
        });
        h.startSequence()
                .thenIdle(30)
                .thenExecute(() -> on[0] = true)
                .thenExecute(() -> {
                    Vec3 at = h.absoluteVec(new Vec3(20.5, 0, 17.6));
                    owner.teleportTo(at.x, at.y, at.z);
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    try {
                        h.assertTrue(!went[0], "they follow him through a doorway he was put past");
                    } finally {
                        leave(owner);
                        discard(c);
                    }
                })
                .thenSucceed();
    }

    /** No roof over a gap or either side of it: a yard, not a room; going through it is no going into the next room. */
    @GameTest(template = FIELD, batch = "breach_indoor", timeoutTicks = 400)
    public static void aGapOutdoorsIsNoDoorwayToFollowThrough(GameTestHelper h) {
        rooms(h);
        fill(h, 12, 3, 4, 28, 3, 26, Blocks.AIR);
        ServerPlayer owner = player(h, 20.5, 10.5, 0);
        CompanionEntity[] c = behind(h, owner);
        boolean[] went = {false}, on = {false};
        h.onEachTick(() -> {
            SquadBrain brain = brain(h, owner);
            if (on[0] && brain != null && brain.goingThrough(owner.getUUID())) went[0] = true;
        });
        h.startSequence()
                .thenIdle(30)
                .thenExecute(() -> on[0] = true)
                .thenExecuteFor(70, () -> step(owner, SOUTH, 0.15))
                .thenExecute(() -> {
                    try {
                        h.assertTrue(!went[0], "they followed him through a gap in the open as into a room");
                    } finally {
                        leave(owner);
                        discard(c);
                    }
                })
                .thenSucceed();
    }

    /** A carpet or a slab on a doorway's floor is a threshold: a doorway still. */
    @GameTest(template = FIELD, batch = "breach_indoor")
    public static void aDoorwayWithAThresholdIsADoorway(GameTestHelper h) {
        rooms(h);
        BlockPos gap = new BlockPos(20, 0, 15);
        h.setBlock(gap, Blocks.RED_CARPET);
        h.assertTrue(dev.apoc.companion.brain.Terrain.doorway(h.getLevel(), h.absolutePos(gap)), "a carpeted doorway is none");
        h.setBlock(gap, Blocks.OAK_SLAB);
        h.assertTrue(dev.apoc.companion.brain.Terrain.doorway(h.getLevel(), h.absolutePos(gap)), "a doorway with a slab threshold is none");
        h.succeed();
    }

    /**
     * A side door: down a hall along its east wall and into a room off that side (the doorway in the east wall), turning
     * a step before it and going through briskly. The first through slices the pie from steps on the hall's side of the
     * doorway (the doorway's own way through, not his way, which has not yet turned), looking through its middle from each.
     */
    @GameTest(template = FIELD, batch = "breach_indoor", timeoutTicks = 1000)
    public static void intoASideDoorSlicedFromItsOwnSide(GameTestHelper h) {
        wall(h, 12, 4, 12, 30, 3);
        wall(h, 22, 4, 22, 30, 3);
        wall(h, 12, 4, 22, 4, 3);
        wall(h, 12, 30, 34, 30, 3);
        wall(h, 22, 14, 34, 14, 3);
        wall(h, 34, 14, 34, 30, 3);
        h.setBlock(new BlockPos(22, 0, 22), Blocks.AIR);
        h.setBlock(new BlockPos(22, 1, 22), Blocks.AIR);
        fill(h, 12, 3, 4, 34, 3, 30, Blocks.GLASS);
        // Along the hall's east wall, so that he turns into the doorway a step before it (his way still mostly south).
        ServerPlayer owner = player(h, 21.5, 12.5, 0);
        CompanionEntity[] c = {
            companion(h, 17.5, 8.5, owner, "gametest/assault", WeaponClass.SMG),
            companion(h, 19.5, 7.5, owner, "gametest/breacher", WeaponClass.RIFLE),
            companion(h, 21.5, 8.5, owner, "kotoba", WeaponClass.RIFLE)};
        Vec3 gap = h.absoluteVec(new Vec3(22.5, 0, 22.5));
        StringBuilder log = new StringBuilder();
        timeline(h, owner, c, log);
        Map<CompanionEntity, List<Vec3>> stills = new HashMap<>();
        Map<CompanionEntity, List<Float>> looks = new HashMap<>();
        Map<CompanionEntity, Integer> stillFor = new HashMap<>();
        CompanionEntity[] first = {null}, slicer = {null};
        Vec3[] way = {null};
        boolean[] on = {false};
        h.onEachTick(() -> {
            if (!on[0]) return;
            for (CompanionEntity her : c) {
                var j = Squaddies.job(her);
                if (slicer[0] == null && j != null && j.kind() == dev.apoc.companion.brain.Job.Kind.PIE) {
                    slicer[0] = her;
                    way[0] = brain(h, owner).pie(her).way();
                }
                if (her.getX() > gap.x + 0.6) {
                    if (first[0] == null) first[0] = her;
                    continue;
                }
                boolean still = j != null && j.kind() == dev.apoc.companion.brain.Job.Kind.PIE && her.stance() == dev.apoc.companion.Doing.Stance.CROUCH
                        && her.getDeltaMovement().horizontalDistance() < 0.02 && her.position().distanceTo(gap) < 3.6;
                int n = still ? stillFor.getOrDefault(her, 0) + 1 : 0;
                stillFor.put(her, n);
                if (n == 8) {
                    stills.computeIfAbsent(her, k -> new ArrayList<>()).add(her.position());
                    looks.computeIfAbsent(her, k -> new ArrayList<>()).add(off(her, yaw(her.position(), gap)));
                }
            }
        });
        h.startSequence()
                .thenIdle(30)
                .thenExecute(() -> on[0] = true)
                .thenExecuteFor(67, () -> step(owner, SOUTH, 0.15))
                // Briskly through it: through before his way (smoothed, at most 50° a round) has turned east.
                .thenExecuteFor(25, () -> step(owner, Squaddies.EAST, 0.3))
                .thenWaitUntil(() -> h.assertTrue(slicer[0] != null && slicer[0].getX() > gap.x + 0.6, "none sliced the pie and went through the side door" + log))
                .thenExecute(() -> {
                    try {
                        List<Vec3> at = stills.getOrDefault(slicer[0], List.of());
                        // The way through is the doorway's own (east), whatever his way was as he went through.
                        h.assertTrue(Math.abs(way[0].x) > 0.99, "the way through not the doorway's own: " + way[0]);
                        h.assertTrue(at.size() >= 2, "she did not slice the pie from two steps: " + at + log);
                        for (Vec3 p : at) h.assertTrue(p.x < gap.x - 0.5, "she sliced from past the doorway: " + p);
                        h.assertTrue(looks.get(slicer[0]).stream().allMatch(a -> a <= 20), "she did not look through the doorway: " + looks.get(slicer[0]));
                    } finally {
                        leave(owner);
                        discard(c);
                    }
                })
                .thenSucceed();
    }

    /** The yaw from {@code from} toward {@code to}. */
    static float yaw(Vec3 from, Vec3 to) {
        return (float) Math.toDegrees(Math.atan2(-(to.x - from.x), to.z - from.z));
    }

    static boolean sees(GameTestHelper h, Vec3 from, Vec3 to) {
        return h.getLevel().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, net.minecraft.world.phys.shapes.CollisionContext.empty()))
                .getType() == HitResult.Type.MISS;
    }

    /** How much of the next room (points over it, at the height of a head) sees some of {@code her}, from 0 to 1. */
    static double seenFrom(GameTestHelper h, CompanionEntity her) {
        int seen = 0, all = 0;
        for (double x = 13.5; x <= 27.5; x += 2) {
            for (double z = 16.5; z <= 25.5; z += 3) {
                all++;
                if (exposure(h, her, h.absoluteVec(new Vec3(x, 1.5, z))) > 0) seen++;
            }
        }
        return (double) seen / all;
    }

    /** How much of {@code her} (points over her box) {@code from} sees, from 0 to 1. */
    static double exposure(GameTestHelper h, CompanionEntity her, Vec3 from) {
        AABB box = her.getBoundingBox();
        int seen = 0, all = 0;
        for (double fy : new double[] {0.1, 0.5, 0.9}) {
            for (double fx : new double[] {0.1, 0.5, 0.9}) {
                for (double fz : new double[] {0.1, 0.5, 0.9}) {
                    Vec3 p = new Vec3(box.minX + (box.maxX - box.minX) * fx, box.minY + (box.maxY - box.minY) * fy, box.minZ + (box.maxZ - box.minZ) * fz);
                    all++;
                    if (sees(h, from, p)) seen++;
                }
            }
        }
        return (double) seen / all;
    }

    /**
     * Along a corridor (three wide, under a glass roof), his two following bound: never long both on the move, each in turn
     * holding while the other moves up.
     */
    @GameTest(template = FIELD, batch = "breach_indoor", timeoutTicks = 600)
    public static void alongACorridorTheyBound(GameTestHelper h) {
        wall(h, 18, 2, 18, 38, 3);
        wall(h, 22, 2, 22, 38, 3);
        // The roof wide over it, as a corridor in a building is (indoors is read a few blocks round him).
        fill(h, 12, 3, 0, 28, 3, 39, Blocks.GLASS);
        ServerPlayer owner = player(h, 20.5, 8.5, 0);
        CompanionEntity a = companion(h, 20.5, 5.5, owner, "gametest/assault", WeaponClass.SMG);
        CompanionEntity b = companion(h, 20.5, 3.5, owner, null, WeaponClass.RIFLE);
        int[] both = {0}, any = {0}, boundingFor = {0}, fightingFor = {0};
        Map<CompanionEntity, List<Integer>> holds = new HashMap<>();
        Map<CompanionEntity, Integer> run = new HashMap<>();
        boolean[] on = {false}, bounded = {false};
        StringBuilder log = new StringBuilder();
        timeline(h, owner, new CompanionEntity[] {a, b}, log);
        h.onEachTick(() -> {
            if (!on[0]) return;
            SquadBrain brain = brain(h, owner);
            if (brain != null && brain.bounding(owner.getUUID())) {
                bounded[0] = true;
                boundingFor[0]++;
            }
            if (brain != null && brain.fighting()) fightingFor[0]++;
            boolean ma = a.getDeltaMovement().horizontalDistance() > 0.06, mb = b.getDeltaMovement().horizontalDistance() > 0.06;
            if (ma || mb) any[0]++;
            if (ma && mb) both[0]++;
            for (CompanionEntity her : new CompanionEntity[] {a, b}) {
                boolean moving = her == a ? ma : mb;
                int n = moving ? 0 : run.getOrDefault(her, 0) + 1;
                if (moving && run.getOrDefault(her, 0) >= 8) holds.computeIfAbsent(her, k -> new ArrayList<>()).add(run.get(her));
                run.put(her, n);
            }
        });
        h.startSequence()
                .thenIdle(30)
                .thenExecute(() -> on[0] = true)
                .thenExecuteFor(220, () -> step(owner, SOUTH, 0.11))
                .thenExecute(() -> {
                    try {
                        for (CompanionEntity her : new CompanionEntity[] {a, b}) {
                            if (run.getOrDefault(her, 0) >= 8) holds.computeIfAbsent(her, k -> new ArrayList<>()).add(run.get(her));
                        }
                        h.assertTrue(bounded[0], "they never bounded");
                        h.assertTrue(any[0] > 40 && both[0] <= any[0] * 0.35, "both on the move too long: " + both[0] + " of " + any[0]);
                        for (CompanionEntity her : new CompanionEntity[] {a, b}) {
                            h.assertTrue(holds.getOrDefault(her, List.of()).size() >= 2, "she did not hold in turn: " + holds.get(her) + "; bounding " + boundingFor[0]
                                    + ", fighting " + fightingFor[0] + " of 220 ticks; " + holds + log);
                        }
                    } finally {
                        leave(owner);
                        discard(a, b);
                    }
                })
                .thenSucceed();
    }
}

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
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Lines;
import dev.apoc.companion.brain.Breach;
import dev.apoc.companion.brain.SquadBrain;
import dev.apoc.companion.brain.WeaponClass;
import dev.apoc.companion.speech.LineSpoken;
import dev.apoc.companion.squad.WheelEntry;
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
                    } finally {
                        leave(owner);
                        discard(c);
                    }
                })
                .thenSucceed();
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
                .thenExecute(() -> {
                    try {
                        SquadBrain brain = brain(h, owner);
                        for (CompanionEntity her : c) h.assertTrue(!brain.clearing(her.getUUID()), "still firing freely");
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
        // Off to either side in the next room, seen through the doorway only from well to the other side of its line.
        Vec3 far = h.absoluteVec(new Vec3(18.0, 1.0, 21.0)), farOther = h.absoluteVec(new Vec3(23.0, 1.0, 21.0));
        Map<CompanionEntity, Double> shown = new HashMap<>();
        Map<CompanionEntity, List<Double>> seenBy = new HashMap<>();
        CompanionEntity[] first = {null};
        long[] start = {Long.MAX_VALUE};
        float[] lastFaced = {Float.NaN};
        h.onEachTick(() -> {
            long now = h.getLevel().getGameTime();
            if (now < start[0]) return;
            for (CompanionEntity her : c) {
                if (!through.containsKey(her) && her.getZ() > gap.z + 0.6) {
                    through.put(her, now);
                    if (through.size() == 1) first[0] = her;
                    // As the second goes through, the last, still waiting, watches back the way they came (north).
                    if (through.size() == 2) for (CompanionEntity o : c) if (!through.containsKey(o)) lastFaced[0] = off(o, 180);
                }
                if (through.containsKey(her)) continue;
                boolean still = her.getDeltaMovement().horizontalDistance() < 0.02 && her.position().distanceTo(gap) < 3.6 && her.getZ() < gap.z;
                int n = still ? stillFor.getOrDefault(her, 0) + 1 : 0;
                stillFor.put(her, n);
                if (n == 8) {
                    stills.computeIfAbsent(her, k -> new ArrayList<>()).add(her.position());
                    seenBy.computeIfAbsent(her, k -> new ArrayList<>()).add(seenFrom(h, her));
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
                        h.assertTrue(at.get(1) - at.get(0) >= 8 && at.get(2) - at.get(1) >= 8, "not one at a time: " + at);
                        CompanionEntity f = first[0];
                        List<Vec3> looked = stills.getOrDefault(f, List.of());
                        h.assertTrue(looked.size() >= 2 && looked.getFirst().distanceTo(looked.getLast()) >= 0.8, "the first did not slice the pie from two steps: " + looked);
                        // A little at a time: from her first step only a slice of the next room sees her, and more from her last.
                        List<Double> slices = seenBy.getOrDefault(f, List.of());
                        h.assertTrue(slices.size() >= 2 && slices.getFirst() <= 0.35 && slices.getLast() > slices.getFirst(),
                                "not shown a slice at a time: " + slices + " (first seen side on: " + shown.get(f) + ")");
                        h.assertTrue(lastFaced[0] <= 60, "the last did not watch the rear: " + lastFaced[0]);
                    } finally {
                        leave(owner);
                        discard(c);
                    }
                })
                .thenSucceed();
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
        int[] both = {0}, any = {0};
        Map<CompanionEntity, List<Integer>> holds = new HashMap<>();
        Map<CompanionEntity, Integer> run = new HashMap<>();
        boolean[] on = {false}, bounded = {false};
        h.onEachTick(() -> {
            if (!on[0]) return;
            SquadBrain brain = brain(h, owner);
            if (brain != null && brain.bounding(owner.getUUID())) bounded[0] = true;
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
                .thenExecuteFor(160, () -> step(owner, SOUTH, 0.15))
                .thenExecute(() -> {
                    try {
                        h.assertTrue(bounded[0], "they never bounded");
                        h.assertTrue(any[0] > 40 && both[0] <= any[0] * 0.35, "both on the move too long: " + both[0] + " of " + any[0]);
                        for (CompanionEntity her : new CompanionEntity[] {a, b}) {
                            h.assertTrue(holds.getOrDefault(her, List.of()).size() >= 2, "she did not hold in turn: " + holds.get(her));
                        }
                    } finally {
                        leave(owner);
                        discard(a, b);
                    }
                })
                .thenSucceed();
    }
}

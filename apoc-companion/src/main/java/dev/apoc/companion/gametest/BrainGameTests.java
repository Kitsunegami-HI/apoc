package dev.apoc.companion.gametest;

import static dev.apoc.companion.gametest.Squaddies.EAST;
import static dev.apoc.companion.gametest.Squaddies.FIELD;
import static dev.apoc.companion.gametest.Squaddies.NORTH;
import static dev.apoc.companion.gametest.Squaddies.SOUTH;
import static dev.apoc.companion.gametest.Squaddies.WEST;
import static dev.apoc.companion.gametest.Squaddies.companion;
import static dev.apoc.companion.gametest.Squaddies.discard;
import static dev.apoc.companion.gametest.Squaddies.frame;
import static dev.apoc.companion.gametest.Squaddies.job;
import static dev.apoc.companion.gametest.Squaddies.leader;
import static dev.apoc.companion.gametest.Squaddies.leave;
import static dev.apoc.companion.gametest.Squaddies.now;
import static dev.apoc.companion.gametest.Squaddies.off;
import static dev.apoc.companion.gametest.Squaddies.player;
import static dev.apoc.companion.gametest.Squaddies.slot;
import static dev.apoc.companion.gametest.Squaddies.step;
import static dev.apoc.companion.gametest.Squaddies.wall;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Doing;
import dev.apoc.companion.Lines;
import dev.apoc.companion.brain.Formation;
import dev.apoc.companion.brain.Halt;
import dev.apoc.companion.brain.Job;
import dev.apoc.companion.brain.LineOfFire;
import dev.apoc.companion.brain.SlotKind;
import dev.apoc.companion.brain.SquadBrain;
import dev.apoc.companion.brain.Terrain;
import dev.apoc.companion.brain.WeaponClass;
import dev.apoc.companion.speech.LineSpoken;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The squad brain as the companions follow (design doc: companions, squad AI; the squad AI plan, 三 and 五): the
 * formation's shape on open ground, in a narrow way and indoors; the places by what each is good at and by her gun; out
 * of a player's line of fire within a second; never stopping in a doorway; no pushing; the halts at 3, 8 and 30 seconds
 * and getting up one after another; and two companions not swapping places back and forth. In a 40 × 8 × 40 field of air
 * over stone, players moved by the test; guns stood in for by marked crossbows ({@link TestWeapons}).
 */
@GameTestHolder(ApocCompanion.MODID)
@PrefixGameTestTemplate(false)
public final class BrainGameTests {
    private BrainGameTests() {}

    // --- the formation's shape by the ground

    /**
     * On open ground, walking: a staggered wedge. The assault with a shotgun takes the forward flank, 3 or more out to one
     * side and a little behind; the support with a machine gun the other flank; Kotoba, the medic, stays close.
     */
    @GameTest(template = FIELD, batch = "brain_formation", timeoutTicks = 400)
    public static void openGroundIsAStaggeredWedge(GameTestHelper h) {
        ServerPlayer owner = player(h, 20.5, 4.5, 0);
        CompanionEntity medic = companion(h, 18.5, 2.5, owner, "kotoba", WeaponClass.SMG);
        CompanionEntity assault = companion(h, 20.5, 1.5, owner, "gametest/assault", WeaponClass.SHOTGUN);
        CompanionEntity support = companion(h, 22.5, 2.5, owner, "senryou", WeaponClass.MG);
        double[] closest = {99};
        h.startSequence()
                .thenIdle(10)
                .thenExecuteFor(110, () -> step(owner, SOUTH, 0.15))
                .thenExecuteFor(30, () -> closest[0] = Math.min(closest[0],
                        Math.min(medic.distanceTo(assault), Math.min(medic.distanceTo(support), assault.distanceTo(support)))))
                .thenExecute(() -> {
                    try {
                        h.assertTrue(slot(medic) == SlotKind.CLOSE && slot(assault) == SlotKind.FORWARD && slot(support) == SlotKind.WIDE,
                                "places: medic " + slot(medic) + ", assault " + slot(assault) + ", support " + slot(support));
                        h.assertTrue(leader(owner).ground() == Formation.Ground.OPEN, "open ground read as " + leader(owner).ground());
                        Vec3 a = frame(assault, owner.position(), SOUTH), s = frame(support, owner.position(), SOUTH), m = frame(medic, owner.position(), SOUTH);
                        h.assertTrue(Math.abs(a.x) >= 3 && a.z > -1 && a.z < 5, "the assault is not out on the forward flank: " + a);
                        h.assertTrue(Math.abs(s.x) >= 3 && Math.signum(s.x) != Math.signum(a.x), "the support is not on the other flank: " + s);
                        h.assertTrue(m.length() <= 3.8 && m.z > 0, "the medic is not close behind him: " + m);
                        h.assertTrue(closest[0] >= 0.6, "two of them stood in one another, " + closest[0] + " apart");
                    } finally {
                        leave(owner);
                        discard(medic, assault, support);
                    }
                })
                .thenSucceed();
    }

    /** In a corridor three wide: a file behind him, sides alternating, apart. */
    @GameTest(template = FIELD, batch = "brain_formation", timeoutTicks = 400)
    public static void aNarrowWayIsAFile(GameTestHelper h) {
        wall(h, 17, 0, 17, 39, 3);
        wall(h, 21, 0, 21, 39, 3);
        ServerPlayer owner = player(h, 19.5, 6.5, 0);
        CompanionEntity medic = companion(h, 19.5, 3.5, owner, "kotoba", WeaponClass.RIFLE);
        CompanionEntity breacher = companion(h, 18.5, 1.5, owner, "gametest/breacher", WeaponClass.RIFLE);
        h.startSequence()
                .thenIdle(10)
                .thenExecuteFor(110, () -> step(owner, SOUTH, 0.15))
                .thenIdle(30)
                .thenExecute(() -> {
                    try {
                        h.assertTrue(leader(owner).ground() == Formation.Ground.NARROW, "the corridor read as " + leader(owner).ground());
                        Vec3 m = frame(medic, owner.position(), SOUTH), b = frame(breacher, owner.position(), SOUTH);
                        h.assertTrue(m.z >= 1 && b.z >= 1, "not both behind him: " + m + ", " + b);
                        h.assertTrue(Math.abs(m.x) <= 1.6 && Math.abs(b.x) <= 1.6, "not in file: " + m + ", " + b);
                        h.assertTrue(Math.abs(m.z - b.z) >= 1.5, "not apart down the file: " + m + ", " + b);
                        h.assertTrue(slot(breacher) == SlotKind.REAR_GUARD, "the last of the file is not the rear guard: " + slot(breacher));
                    } finally {
                        leave(owner);
                        discard(medic, breacher);
                    }
                })
                .thenSucceed();
    }

    /** Indoors (under a roof): close behind him, and, as he stops, one watching the way they came. */
    @GameTest(template = FIELD, batch = "brain_formation", timeoutTicks = 400)
    public static void indoorsTheyKeepCloseWithOneOnTheRear(GameTestHelper h) {
        wall(h, 10, 4, 30, 4, 4);
        wall(h, 10, 36, 30, 36, 4);
        wall(h, 10, 4, 10, 36, 4);
        wall(h, 30, 4, 30, 36, 4);
        Squaddies.fill(h, 10, 4, 4, 30, 4, 36, Blocks.STONE);
        ServerPlayer owner = player(h, 20.5, 12.5, 0);
        CompanionEntity medic = companion(h, 19.5, 9.5, owner, "kotoba", WeaponClass.SMG);
        CompanionEntity breacher = companion(h, 21.5, 8.5, owner, "gametest/breacher", WeaponClass.RIFLE);
        h.startSequence()
                .thenIdle(10)
                .thenExecuteFor(80, () -> step(owner, SOUTH, 0.12))
                .thenIdle(35)
                .thenExecute(() -> {
                    try {
                        h.assertTrue(leader(owner).ground() == Formation.Ground.INDOOR, "the room read as " + leader(owner).ground());
                        for (CompanionEntity c : List.of(medic, breacher)) {
                            Vec3 f = frame(c, owner.position(), SOUTH);
                            h.assertTrue(f.length() <= 4.5 && f.z > 0, "not close behind him: " + f);
                        }
                        h.assertTrue(slot(breacher) == SlotKind.REAR_GUARD, "no one on the rear: " + slot(breacher));
                        h.assertTrue(off(breacher, Formation.yaw(NORTH)) <= 50, "the rear guard does not face the way they came: " + breacher.yBodyRot);
                    } finally {
                        leave(owner);
                        discard(medic, breacher);
                    }
                })
                .thenSucceed();
    }

    // --- places by what each is good at, and by her gun

    /** Kotoba (the medic) and an assault, both with rifles: the medic close to him, the assault on the forward flank. */
    @GameTest(template = FIELD, batch = "brain_slots", timeoutTicks = 200)
    public static void whatSheIsGoodAtPicksHerPlace(GameTestHelper h) {
        ServerPlayer owner = player(h, 20.5, 20.5, 0);
        CompanionEntity medic = companion(h, 20.5, 15.5, owner, "kotoba", WeaponClass.RIFLE);
        CompanionEntity assault = companion(h, 21.5, 15.5, owner, "gametest/assault", WeaponClass.RIFLE);
        h.startSequence()
                .thenIdle(50)
                .thenExecute(() -> {
                    try {
                        h.assertTrue(slot(medic) == SlotKind.CLOSE && slot(assault) == SlotKind.FORWARD, "medic " + slot(medic) + ", assault " + slot(assault));
                        Vec3 a = frame(assault, owner.position(), SOUTH), m = frame(medic, owner.position(), SOUTH);
                        h.assertTrue(Math.abs(a.x) >= 3.5, "the assault is not out on the flank: " + a);
                        h.assertTrue(m.length() <= 3.5, "the medic is not close: " + m);
                    } finally {
                        leave(owner);
                        discard(medic, assault);
                    }
                })
                .thenSucceed();
    }

    /**
     * Where what she is good at leaves it to her gun (a breacher has no part of the formation of her own): with a sniper
     * rifle she takes the rear, high where there is height (a step behind him); given a shotgun, the forward flank.
     */
    @GameTest(template = FIELD, batch = "brain_slots", timeoutTicks = 300)
    public static void herGunPicksHerPlace(GameTestHelper h) {
        ServerPlayer owner = player(h, 20.5, 22.5, 0);
        // Height behind him, where a marksman's place is: a step a block high.
        Squaddies.fill(h, 19, 0, 11, 23, 0, 16, Blocks.STONE);
        CompanionEntity breacher = companion(h, 20.5, 19.5, owner, "gametest/breacher", WeaponClass.MARKSMAN);
        double floor = h.absoluteVec(Vec3.ZERO).y;
        h.assertTrue(breacher.weapon() == WeaponClass.MARKSMAN, "her stand-in sniper rifle is a " + breacher.weapon());
        h.startSequence()
                .thenIdle(60)
                .thenExecute(() -> {
                    h.assertTrue(slot(breacher) == SlotKind.REAR_HIGH, "with a sniper rifle she is " + slot(breacher));
                    Vec3 f = frame(breacher, owner.position(), SOUTH);
                    h.assertTrue(f.z >= 6, "with a sniper rifle she is not at the rear: " + f);
                    h.assertTrue(breacher.getY() >= floor + 0.9, "with a sniper rifle she is not up on the height: " + (breacher.getY() - floor));
                    breacher.setItemSlot(EquipmentSlot.MAINHAND, TestWeapons.of(WeaponClass.SHOTGUN));
                })
                .thenIdle(70)
                .thenExecute(() -> {
                    try {
                        h.assertTrue(slot(breacher) == SlotKind.FORWARD, "with a shotgun she is " + slot(breacher));
                        Vec3 f = frame(breacher, owner.position(), SOUTH);
                        h.assertTrue(Math.abs(f.x) >= 3.5 && f.z <= 3, "with a shotgun she is not on the forward flank: " + f);
                    } finally {
                        leave(owner);
                        discard(breacher);
                    }
                })
                .thenSucceed();
    }

    /** What she is good at wins: Kotoba with a sniper rifle stays close to him (the lead), but further back in her place. */
    @GameTest(template = FIELD, batch = "brain_slots", timeoutTicks = 200)
    public static void aMedicWithASniperRifleStaysClose(GameTestHelper h) {
        ServerPlayer owner = player(h, 20.5, 20.5, 0);
        CompanionEntity medic = companion(h, 20.5, 15.5, owner, "kotoba", WeaponClass.MARKSMAN);
        CompanionEntity other = companion(h, 14.5, 15.5, null, null, WeaponClass.SMG);
        ServerPlayer elsewhere = player(h, 14.5, 20.5, 0);
        other.setOwnerUUID(elsewhere.getUUID());
        h.startSequence()
                .thenIdle(50)
                .thenExecute(() -> {
                    try {
                        h.assertTrue(slot(medic) == SlotKind.CLOSE, "with a sniper rifle the medic is " + slot(medic));
                        Job sniper = job(medic), smg = job(other);
                        h.assertTrue(frame(medic, owner.position(), SOUTH).length() <= 4.5, "she left him");
                        double sniperBack = -sniper.anchor().subtract(owner.position()).dot(SOUTH), smgBack = -smg.anchor().subtract(elsewhere.position()).dot(SOUTH);
                        h.assertTrue(sniperBack > smgBack + 1, "her sniper rifle did not put her further back in her place: " + sniperBack + " against " + smgBack);
                        h.assertTrue(sniper.high(), "her sniper rifle does not look for height");
                    } finally {
                        leave(owner, elsewhere);
                        discard(medic, other);
                    }
                })
                .thenSucceed();
    }

    // --- at his pace

    /**
     * As he goes, she goes: he sneaks, she crouches as she follows; he walks slowly aiming (a bow drawn), her gun comes up
     * and her place draws in; he sprints, her place spreads out and she runs.
     */
    @GameTest(template = FIELD, batch = "brain_pace", timeoutTicks = 500)
    public static void asHeGoesSheGoes(GameTestHelper h) {
        ServerPlayer owner = player(h, 20.5, 4.5, 0);
        CompanionEntity her = companion(h, 20.5, 1.5, owner, null, WeaponClass.RIFLE);
        int[] moving = {0}, crouched = {0}, ready = {0}, ticks = {0};
        double[] place = {0, 0, 0};
        Vec3[] start = {null};
        Runnable count = () -> {
            if (her.getDeltaMovement().horizontalDistance() > 0.02) {
                moving[0]++;
                if (her.stance() == Doing.Stance.CROUCH) crouched[0]++;
            }
            ticks[0]++;
            if (her.gun() == Doing.Gun.HOLD) ready[0]++;
        };
        h.startSequence()
                .thenIdle(10)
                .thenExecuteFor(40, () -> step(owner, SOUTH, 0.15))
                .thenExecute(() -> place[0] = job(her).anchor().distanceTo(owner.position()))
                .thenExecute(() -> owner.setShiftKeyDown(true))
                .thenExecuteFor(60, () -> {
                    step(owner, SOUTH, 0.065);
                    count.run();
                })
                .thenExecute(() -> {
                    h.assertTrue(moving[0] > 10 && crouched[0] >= moving[0] * 0.7, "he sneaks: of " + moving[0] + " ticks on the move she crouched " + crouched[0]);
                    owner.setShiftKeyDown(false);
                    owner.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
                    owner.startUsingItem(InteractionHand.MAIN_HAND);
                    ticks[0] = 0;
                    ready[0] = 0;
                })
                .thenExecuteFor(50, () -> {
                    step(owner, SOUTH, 0.1);
                    count.run();
                })
                .thenExecute(() -> {
                    place[1] = job(her).anchor().distanceTo(owner.position());
                    h.assertTrue(ready[0] >= ticks[0] / 2, "he aims as he walks: her gun was up " + ready[0] + " of " + ticks[0] + " ticks; aiming "
                            + leader(owner).aiming() + ", " + her.gun() + ", " + her.body().describe() + ", owner at " + owner.blockPosition());
                    h.assertTrue(place[1] < place[0] - 0.4, "he aims as he walks: her place did not draw in, " + place[1] + " against " + place[0]);
                    owner.stopUsingItem();
                    owner.setSprinting(true);
                })
                .thenExecuteFor(20, () -> step(owner, SOUTH, 0.28))
                .thenExecute(() -> start[0] = her.position())
                .thenExecuteFor(40, () -> step(owner, SOUTH, 0.28))
                .thenExecute(() -> {
                    try {
                        place[2] = job(her).anchor().distanceTo(owner.position());
                        h.assertTrue(place[2] > place[0] + 0.4, "he sprints: her place did not spread out, " + place[2] + " against " + place[0]);
                        double pace = her.position().subtract(start[0]).horizontalDistance() / 40;
                        h.assertTrue(pace > 0.22, "he sprints (0.28 a tick) and she keeps " + pace + " a tick: she does not run");
                    } finally {
                        owner.setSprinting(false);
                        leave(owner);
                        discard(her);
                    }
                })
                .thenSucceed();
    }

    // --- out of the way

    /**
     * A player aiming (a bow drawn) at a wall, she put in his line of fire: she is out of it within a second. Not aiming,
     * his bow in hand, put in it again: out of it as soon, and she stays out.
     */
    @GameTest(template = FIELD, batch = "brain_lof", timeoutTicks = 300)
    public static void sheLeavesTheLineOfFireWithinASecond(GameTestHelper h) {
        wall(h, 12, 26, 28, 26, 4);
        ServerPlayer owner = player(h, 20.5, 12.5, 0);
        owner.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
        CompanionEntity her = companion(h, 24.5, 10.5, owner, null, WeaponClass.RIFLE);
        long[] put = {-1}, out = {-1};
        int[] backIn = {0};
        Runnable inTheLine = () -> {
            Vec3 at = owner.getEyePosition().add(owner.getLookAngle().scale(6));
            her.teleportTo(at.x, owner.getY(), at.z);
            her.getNavigation().stop();
            put[0] = now(h);
            out[0] = -1;
        };
        h.onEachTick(() -> {
            if (put[0] < 0 || her.isRemoved()) return;
            boolean in = LineOfFire.in(owner.getEyePosition(), owner.getLookAngle(), her.getBoundingBox());
            if (!in && out[0] < 0) out[0] = now(h);
            if (in && out[0] >= 0) backIn[0]++;
        });
        h.startSequence()
                .thenIdle(20)
                .thenExecute(() -> {
                    owner.startUsingItem(InteractionHand.MAIN_HAND);
                    h.assertTrue(dev.apoc.companion.brain.Aiming.aiming(owner), "drawing a bow is not aiming");
                    inTheLine.run();
                })
                .thenIdle(25)
                .thenExecute(() -> {
                    h.assertTrue(out[0] >= 0 && out[0] - put[0] <= 20, "aimed at, she was still in his line of fire " + (out[0] < 0 ? "after 25" : out[0] - put[0]) + " ticks on");
                    owner.stopUsingItem();
                    inTheLine.run();
                })
                .thenIdle(80)
                .thenExecute(() -> {
                    try {
                        h.assertTrue(out[0] >= 0 && out[0] - put[0] <= 20, "not aimed at, she was still in his line of fire " + (out[0] < 0 ? "after 80" : out[0] - put[0]) + " ticks on");
                        h.assertTrue(backIn[0] == 0, "she went back into his line of fire, " + backIn[0] + " ticks");
                    } finally {
                        leave(owner);
                        discard(her);
                    }
                })
                .thenSucceed();
    }

    /**
     * He walks on past a gap in a wall and stops where her place (close by him, to his right and behind) is the gap
     * itself: she never stops in the doorway, nor stands in it after.
     */
    @GameTest(template = FIELD, batch = "brain_door", timeoutTicks = 400)
    public static void sheNeverStopsInADoorway(GameTestHelper h) {
        wall(h, 8, 20, 19, 20, 3);
        wall(h, 21, 20, 32, 20, 3);
        // Going south, his right hand is to the west: her place, 1.5 to his right and 2 behind, is the gap.
        ServerPlayer owner = player(h, 22.0, 12.5, 0);
        // This geometry assumes the close formation slot.
        CompanionEntity her = companion(h, 20.5, 9.5, owner, "kotoba", WeaponClass.RIFLE);
        BlockPos gap = h.absolutePos(new BlockPos(20, 0, 20));
        int[] run = {0}, most = {0};
        h.onEachTick(() -> {
            if (her.isRemoved()) return;
            run[0] = her.blockPosition().equals(gap) ? run[0] + 1 : 0;
            most[0] = Math.max(most[0], run[0]);
        });
        h.startSequence()
                .thenIdle(10)
                .thenExecuteFor(67, () -> step(owner, SOUTH, 0.15))
                .thenIdle(40)
                .thenExecute(() -> h.assertTrue(job(her).anchor().distanceTo(Vec3.atBottomCenterOf(gap)) <= 0.8,
                        "her place is not the gap but " + job(her).anchor() + " (the test is no test)"))
                .thenIdle(60)
                .thenExecute(() -> {
                    try {
                        h.assertTrue(Terrain.doorway(h.getLevel(), gap), "the gap is not a doorway to her");
                        h.assertTrue(most[0] < 15, "she stood in the doorway " + most[0] + " ticks on end");
                        h.assertFalse(her.blockPosition().equals(gap), "she stopped in the doorway");
                        h.assertTrue(her.body().spot() == null || !her.body().spot().equals(gap), "her spot is the doorway");
                    } finally {
                        leave(owner);
                        discard(her);
                    }
                })
                .thenSucceed();
    }

    /**
     * No pushing: he turns about and walks straight into her: she steps aside, never in him; neither pushes the other (a
     * villager still pushes her).
     */
    @GameTest(template = FIELD, batch = "brain_push", timeoutTicks = 400)
    public static void sheStepsAsideAndNoOnePushes(GameTestHelper h) {
        ServerPlayer owner = player(h, 20.5, 8.5, 0);
        CompanionEntity her = companion(h, 20.5, 5.5, owner, null, WeaponClass.RIFLE);
        Villager villager = h.spawn(EntityType.VILLAGER, new Vec3(5.5, 1, 5.5));
        villager.setNoAi(true);
        double[] nearest = {99};
        boolean[] walking = {false};
        h.onEachTick(() -> {
            if (walking[0] && !her.isRemoved()) nearest[0] = Math.min(nearest[0], Math.hypot(her.getX() - owner.getX(), her.getZ() - owner.getZ()));
        });
        h.startSequence()
                .thenIdle(10)
                .thenExecuteFor(70, () -> step(owner, SOUTH, 0.15))
                .thenIdle(30)
                .thenExecute(() -> {
                    // Pushing: she and he, none; a villager, as ever.
                    Vec3 hers = her.getDeltaMovement(), his = owner.getDeltaMovement();
                    her.push(owner);
                    h.assertTrue(her.getDeltaMovement().equals(hers) && owner.getDeltaMovement().equals(his), "she and her player pushed one another");
                    her.teleportTo(villager.getX() + 0.3, villager.getY(), villager.getZ());
                    Vec3 before = her.getDeltaMovement();
                    her.push(villager);
                    h.assertFalse(her.getDeltaMovement().equals(before), "a villager does not push her");
                    her.teleportTo(owner.getX(), owner.getY(), owner.getZ() - 2.5);
                    walking[0] = true;
                })
                .thenIdle(15)
                .thenExecuteFor(60, () -> step(owner, NORTH, 0.15))
                .thenIdle(20)
                .thenExecute(() -> {
                    try {
                        h.assertTrue(nearest[0] >= 0.7, "he walked into her: " + nearest[0] + " apart");
                    } finally {
                        leave(owner);
                        discard(her, villager);
                    }
                })
                .thenSucceed();
    }

    // --- halts

    /**
     * He stops. After 3 seconds each faces out from a spot of her own; after 8 they crouch in a ring facing out (one says
     * so); after 30, nothing about, they rest by turns: one keeps watch crouched, the other rests, and chats. He moves on:
     * they get up and follow, each a moment after him (0.2-0.6 s and the brain's round), not at once.
     */
    @GameTest(template = FIELD, batch = "brain_halt", timeoutTicks = 1300)
    public static void theHaltsAndGettingUp(GameTestHelper h) {
        ServerPlayer owner = player(h, 20.5, 8.5, 0);
        CompanionEntity medic = companion(h, 20.5, 5.5, owner, "kotoba", WeaponClass.RIFLE);
        CompanionEntity breacher = companion(h, 22.5, 5.5, owner, "gametest/breacher", WeaponClass.RIFLE);
        List<CompanionEntity> both = List.of(medic, breacher);
        long[] stopped = {0}, moved = {0};
        Map<CompanionEntity, Long> up = new HashMap<>();
        h.startSequence()
                .thenIdle(10)
                .thenExecuteFor(50, () -> step(owner, SOUTH, 0.15))
                .thenExecute(() -> {
                    stopped[0] = now(h);
                    SpeechLog.forget(medic, breacher);
                })
                .thenIdle(100)
                .thenExecute(() -> {
                    for (CompanionEntity c : both) {
                        Job j = job(c);
                        h.assertTrue(j.halt() == Halt.WATCH, "3 seconds on, not watching: " + j.halt());
                        h.assertTrue(off(c, j.yaw()) <= 45, "watching, she does not face her side: " + c.yBodyRot + " for " + j.yaw());
                        Vec3 out = c.position().subtract(owner.position());
                        h.assertTrue(Math.abs(Formation.wrap(Formation.yaw(out) - j.yaw())) <= 100, "her side is not away from him");
                    }
                    h.assertTrue(Math.abs(Formation.wrap(job(medic).yaw() - job(breacher).yaw())) >= 90, "they watch the same way");
                })
                .thenIdle(130)
                .thenExecute(() -> {
                    for (CompanionEntity c : both) {
                        h.assertTrue(job(c).halt() == Halt.RING && c.stance() == Doing.Stance.CROUCH, "8 seconds on, not crouched in a ring: " + c.body().describe());
                        Vec3 out = c.position().subtract(owner.position());
                        h.assertTrue(off(c, Formation.yaw(out)) <= 60, "in the ring, she does not face out");
                    }
                    List<LineSpoken> said = SpeechLog.take(medic, breacher);
                    h.assertTrue(said.stream().filter(l -> l.event().equals(Lines.HALT_WATCH)).count() == 1, "crouching to watch, not one said so: " + names(said));
                })
                .thenIdle(410)
                .thenExecute(() -> {
                    long watching = both.stream().filter(c -> Squaddies.assignment(c).rest() == SquadBrain.Rest.WATCH).count();
                    h.assertTrue(job(medic).halt() == Halt.REST, "30 seconds on, not resting: " + job(medic).halt());
                    h.assertTrue(watching == 1, watching + " keep watch");
                    CompanionEntity sentry = both.stream().filter(c -> Squaddies.assignment(c).rest() == SquadBrain.Rest.WATCH).findFirst().orElseThrow();
                    h.assertTrue(sentry.stance() == Doing.Stance.CROUCH, "the watch is not crouched");
                    CompanionEntity resting = sentry == medic ? breacher : medic;
                    h.assertTrue(List.of(SquadBrain.Rest.CHECK_GEAR, SquadBrain.Rest.IDLE).contains(Squaddies.assignment(resting).rest()),
                            "in the open she rests as " + Squaddies.assignment(resting).rest());
                    h.assertTrue(resting.gun() == Doing.Gun.LOWERED, "resting, her gun is up");
                })
                .thenIdle(160)
                .thenExecute(() -> {
                    List<LineSpoken> said = SpeechLog.take(medic, breacher);
                    h.assertTrue(said.stream().anyMatch(l -> l.event().equals(Lines.REST_CHAT)), "no one chatted at rest: " + names(said));
                    moved[0] = now(h);
                })
                .thenExecuteFor(40, () -> {
                    step(owner, SOUTH, 0.2);
                    for (CompanionEntity c : both) {
                        if (!up.containsKey(c) && Squaddies.assignment(c).now(now(h)).halt() == Halt.MOVING) up.put(c, now(h));
                    }
                })
                .thenExecute(() -> {
                    try {
                        h.assertTrue(up.size() == 2, "not both got up: " + up.size());
                        for (Map.Entry<CompanionEntity, Long> e : up.entrySet()) {
                            long after = e.getValue() - moved[0];
                            h.assertTrue(after >= 4 && after <= 24, "she got up " + after + " ticks after he moved");
                        }
                        h.assertTrue(Math.abs(up.get(medic) - up.get(breacher)) >= 2, "they got up together");
                    } finally {
                        leave(owner);
                        discard(medic, breacher);
                    }
                })
                .thenSucceed();
    }

    private static List<String> names(List<LineSpoken> said) {
        List<String> out = new ArrayList<>();
        for (LineSpoken l : said) out.add(l.event());
        return out;
    }

    // --- no flip-flopping

    /**
     * Two companions alike (breachers with rifles) follow him round a square: as the places come round, each keeps hers;
     * at most one swap between them on the way.
     */
    @GameTest(template = FIELD, batch = "brain_flip", timeoutTicks = 500)
    public static void theyDoNotSwapPlacesBackAndForth(GameTestHelper h) {
        ServerPlayer owner = player(h, 12.5, 12.5, 270);
        CompanionEntity a = companion(h, 10.5, 12.5, owner, "gametest/breacher", WeaponClass.RIFLE);
        CompanionEntity b = companion(h, 10.5, 14.5, owner, "gametest/breacher", WeaponClass.RIFLE);
        Map<CompanionEntity, SlotKind> last = new HashMap<>();
        int[] swaps = {0};
        h.onEachTick(() -> {
            for (CompanionEntity c : List.of(a, b)) {
                SlotKind now = slot(c);
                if (now == null) continue;
                SlotKind was = last.put(c, now);
                if (was != null && was != now) swaps[0]++;
            }
        });
        h.startSequence()
                .thenIdle(10)
                .thenExecuteFor(90, () -> step(owner, EAST, 0.15))
                .thenExecuteFor(90, () -> step(owner, SOUTH, 0.15))
                .thenExecuteFor(90, () -> step(owner, WEST, 0.15))
                .thenExecuteFor(90, () -> step(owner, NORTH, 0.15))
                .thenExecute(() -> {
                    try {
                        h.assertTrue(swaps[0] <= 2, "they swapped places " + swaps[0] / 2 + " times");
                    } finally {
                        leave(owner);
                        discard(a, b);
                    }
                })
                .thenSucceed();
    }
}

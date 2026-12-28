package dev.apoc.companion.gametest;

import static dev.apoc.companion.gametest.Squaddies.FIELD;
import static dev.apoc.companion.gametest.Squaddies.SOUTH;
import static dev.apoc.companion.gametest.Squaddies.at;
import static dev.apoc.companion.gametest.Squaddies.block;
import static dev.apoc.companion.gametest.Squaddies.companion;
import static dev.apoc.companion.gametest.Squaddies.discard;
import static dev.apoc.companion.gametest.Squaddies.ground;
import static dev.apoc.companion.gametest.Squaddies.job;
import static dev.apoc.companion.gametest.Squaddies.leave;
import static dev.apoc.companion.gametest.Squaddies.now;
import static dev.apoc.companion.gametest.Squaddies.off;
import static dev.apoc.companion.gametest.Squaddies.player;
import static dev.apoc.companion.gametest.Squaddies.sky;
import static dev.apoc.companion.gametest.Squaddies.squad;
import static dev.apoc.companion.gametest.Squaddies.step;
import static dev.apoc.companion.gametest.Squaddies.wall;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Doing;
import dev.apoc.companion.Lines;
import dev.apoc.companion.body.ReflexGoal;
import dev.apoc.companion.brain.Job;
import dev.apoc.companion.brain.WeaponClass;
import dev.apoc.companion.speech.LineSpoken;
import dev.apoc.companion.squad.Engagement;
import dev.apoc.companion.squad.OrderKind;
import dev.apoc.companion.squad.Squads;
import dev.apoc.companion.squad.WheelEntry;
import dev.apoc.gear.ordnance.HazardZoneEntity;
import dev.apoc.gear.ordnance.Ordnance;
import dev.apoc.gear.ordnance.ThrownOrdnanceEntity;
import dev.apoc.lib.service.CompanionQuery;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.InfectedTypes;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The companions under orders (design doc: companions, squad AI, 交战规则和指令; the squad AI plan, 四): hold here, move to,
 * regroup, follow, retreat, stack on a door, hold a door, help someone up, each carried out and answered by one voice in
 * 0.3-0.8 s; the rule of engagement gating her shots (on his lead: silent until he fires; hold fire: only point blank;
 * free fire), a marked enemy first; one speaker at a time, quiet as he sneaks, heard within 32 blocks; her reflexes (a
 * grenade at her feet, an enemy at arm's length). Orders through the squad key's own way in ({@link Squads#ping},
 * {@link Squads#wheel}). Tests with enemies are batches of their own, so no other test's companions see them.
 */
@GameTestHolder(ApocCompanion.MODID)
@PrefixGameTestTemplate(false)
public final class OrderGameTests {
    private OrderGameTests() {}

    /** The answers to orders (and rules) among what {@code who} said. */
    private static List<LineSpoken> answers(List<LineSpoken> said) {
        return said.stream().filter(l -> l.event().startsWith("ack_") || l.event().equals(Lines.REVIVING)).toList();
    }

    /** After {@code order}, exactly one answer, {@code event}, 0.3-0.8 s on (the brain's round and her reaction). */
    private static void answeredOnce(GameTestHelper h, long given, String event, CompanionEntity... who) {
        List<LineSpoken> said = answers(SpeechLog.take(who));
        h.assertTrue(said.size() == 1, "not one answer to " + event + ": " + said.stream().map(LineSpoken::event).toList());
        LineSpoken answer = said.getFirst();
        h.assertTrue(answer.event().equals(event), "answered " + answer.event() + ", not " + event);
        long after = answer.at() - given;
        h.assertTrue(after >= 4 && after <= 17, "answered " + after + " ticks on");
    }

    // --- where to be

    /**
     * Hold here: she holds where she stood, crouched, as he walks off. Move to (a ping on the ground): she goes there and
     * holds it. Regroup: back by him. Follow (a ping at the sky): with him as he goes. Each answered once.
     */
    @GameTest(template = FIELD, batch = "brain_orders", timeoutTicks = 900)
    public static void holdMoveRegroupFollow(GameTestHelper h) {
        ServerPlayer owner = player(h, 20.5, 10.5, 0);
        // This geometry assumes the close formation slot.
        CompanionEntity her = companion(h, 20.5, 7.5, owner, "kotoba", WeaponClass.RIFLE);
        Vec3[] held = {null};
        long[] given = {0};
        h.startSequence()
                .thenIdle(20)
                .thenExecute(() -> {
                    SpeechLog.forget(her);
                    given[0] = now(h);
                    Squads.wheel(owner, sky(), WheelEntry.HOLD_HERE);
                })
                .thenIdle(25)
                .thenExecute(() -> {
                    answeredOnce(h, given[0], Lines.ACK_HOLD, her);
                    held[0] = her.position();
                    h.assertTrue(job(her).kind() == Job.Kind.HOLD, "not holding: " + job(her).kind());
                })
                .thenExecuteFor(60, () -> step(owner, SOUTH, 0.2))
                .thenIdle(40)
                .thenExecute(() -> {
                    h.assertTrue(her.position().distanceTo(held[0]) <= 1.5, "she left the spot she held: " + her.position().distanceTo(held[0]));
                    h.assertTrue(her.stance() == Doing.Stance.CROUCH, "holding, she is not crouched: " + her.body().describe());
                    SpeechLog.forget(her);
                    given[0] = now(h);
                    Squads.ping(owner, ground(h, 8, 30));
                })
                .thenIdle(25)
                .thenExecute(() -> answeredOnce(h, given[0], Lines.ACK_MOVE, her))
                .thenWaitUntil(() -> h.assertTrue(her.position().distanceTo(h.absoluteVec(new Vec3(8.5, 0, 30.5))) <= 1.6, "she is not where she was sent"))
                .thenIdle(40)
                .thenExecute(() -> {
                    h.assertTrue(her.position().distanceTo(h.absoluteVec(new Vec3(8.5, 0, 30.5))) <= 1.6, "she did not hold where she was sent");
                    SpeechLog.forget(her);
                    given[0] = now(h);
                    Squads.wheel(owner, sky(), WheelEntry.REGROUP);
                })
                .thenIdle(25)
                .thenExecute(() -> answeredOnce(h, given[0], Lines.ACK_REGROUP, her))
                .thenWaitUntil(() -> h.assertTrue(her.distanceTo(owner) <= 3, "regrouped, she is " + her.distanceTo(owner) + " from him"))
                .thenExecute(() -> {
                    SpeechLog.forget(her);
                    given[0] = now(h);
                    Squads.ping(owner, sky());
                })
                .thenIdle(25)
                .thenExecute(() -> answeredOnce(h, given[0], Lines.ACK_FOLLOW, her))
                .thenExecuteFor(50, () -> step(owner, Squaddies.NORTH, 0.15))
                .thenIdle(40)
                .thenExecute(() -> {
                    try {
                        h.assertTrue(job(her).kind() == Job.Kind.FORMATION && her.distanceTo(owner) <= 4.5, "following, she is " + her.distanceTo(owner) + " from him");
                    } finally {
                        leave(owner);
                        discard(her);
                    }
                })
                .thenSucceed();
    }

    /** The other mods' question, whether she is following him ({@code CompanionQuery.follows}): not one told to hold a place. */
    @GameTest(template = FIELD, batch = "brain_orders", timeoutTicks = 100)
    public static void oneToldToHoldIsNotFollowing(GameTestHelper h) {
        ServerPlayer owner = player(h, 20.5, 10.5, 0);
        CompanionEntity her = companion(h, 20.5, 7.5, owner, "kotoba", WeaponClass.RIFLE);
        dev.apoc.companion.recruit.Hires hires = dev.apoc.companion.recruit.Hires.of(h.getLevel().getServer());
        hires.note(her.getUUID(), owner.getUUID(), "gametest");
        CompanionQuery query = CompanionQuery.get();
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    try {
                        h.assertTrue(query.follows(her.getUUID()), "without orders she does not follow");
                        Squads.wheel(owner, sky(), WheelEntry.HOLD_HERE);
                        h.assertFalse(query.follows(her.getUUID()), "told to hold, she follows");
                        Squads.wheel(owner, sky(), WheelEntry.REGROUP);
                        h.assertTrue(query.follows(her.getUUID()), "called back, she does not follow");
                    } finally {
                        hires.forget(her.getUUID());
                        leave(owner);
                        discard(her);
                    }
                })
                .thenSucceed();
    }

    /** Retreat toward a point he aims at: she falls back to it, answered once. */
    @GameTest(template = FIELD, batch = "brain_orders", timeoutTicks = 400)
    public static void retreatFallsBackToThePoint(GameTestHelper h) {
        ServerPlayer owner = player(h, 20.5, 25.5, 180);
        CompanionEntity her = companion(h, 20.5, 28.5, owner, null, WeaponClass.RIFLE);
        long[] given = {0};
        Vec3 to = h.absoluteVec(new Vec3(20.5, 0, 6.5));
        h.startSequence()
                .thenIdle(20)
                .thenExecute(() -> {
                    SpeechLog.forget(her);
                    given[0] = now(h);
                    Squads.wheel(owner, ground(h, 20, 6), WheelEntry.RETREAT);
                })
                .thenIdle(25)
                .thenExecute(() -> answeredOnce(h, given[0], Lines.ACK_RETREAT, her))
                .thenWaitUntil(() -> h.assertTrue(her.position().distanceTo(to) <= 2.6, "she has not fallen back: " + her.position().distanceTo(to)))
                .thenExecute(() -> {
                    try {
                        h.assertTrue(job(her).kind() == Job.Kind.RETREAT, "not retreating: " + job(her).kind());
                    } finally {
                        leave(owner);
                        discard(her);
                    }
                })
                .thenSucceed();
    }

    /** A wall with a door, north of it the player. */
    private static BlockPos door(GameTestHelper h) {
        wall(h, 10, 20, 30, 20, 3);
        BlockPos lower = new BlockPos(20, 0, 20);
        BlockState door = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.NORTH);
        h.setBlock(lower, door.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
        h.setBlock(lower.above(), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        return lower;
    }

    /** A ping on a door: the two of them stack on either side of it, against the wall on his side, facing it; answered once. */
    @GameTest(template = FIELD, batch = "brain_orders", timeoutTicks = 400)
    public static void theyStackOnTheDoor(GameTestHelper h) {
        BlockPos lower = door(h);
        ServerPlayer owner = player(h, 20.5, 12.5, 0);
        CompanionEntity a = companion(h, 18.5, 9.5, owner, null, WeaponClass.RIFLE);
        CompanionEntity b = companion(h, 22.5, 9.5, owner, "gametest/assault", WeaponClass.SHOTGUN);
        long[] given = {0};
        Vec3 left = h.absoluteVec(new Vec3(19.5, 0, 19.5)), right = h.absoluteVec(new Vec3(21.5, 0, 19.5)), middle = h.absoluteVec(new Vec3(20.5, 0, 20.5));
        h.startSequence()
                .thenIdle(20)
                .thenExecute(() -> {
                    SpeechLog.forget(a, b);
                    given[0] = now(h);
                    Squads.ping(owner, block(h, lower.above(), Direction.NORTH));
                })
                .thenIdle(25)
                .thenExecute(() -> answeredOnce(h, given[0], Lines.ACK_STACK, a, b))
                .thenWaitUntil(() -> {
                    boolean one = a.position().distanceTo(left) <= 0.8 && b.position().distanceTo(right) <= 0.8;
                    boolean other = a.position().distanceTo(right) <= 0.8 && b.position().distanceTo(left) <= 0.8;
                    h.assertTrue(one || other, "not stacked either side of the door: " + a.position() + ", " + b.position());
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    try {
                        for (CompanionEntity c : List.of(a, b)) {
                            h.assertTrue(job(c).kind() == Job.Kind.STACK, "not stacking: " + job(c).kind());
                            float toDoor = (float) Math.toDegrees(Math.atan2(-(middle.x - c.getX()), middle.z - c.getZ()));
                            h.assertTrue(off(c, toDoor) <= 60, "stacked, she does not face the door");
                        }
                    } finally {
                        leave(owner);
                        discard(a, b);
                    }
                })
                .thenSucceed();
    }

    /** Hold the door (the wheel): she watches it from off its line, on his side, facing it; answered once. */
    @GameTest(template = FIELD, batch = "brain_orders", timeoutTicks = 400)
    public static void sheHoldsTheDoorFromOffItsLine(GameTestHelper h) {
        BlockPos lower = door(h);
        ServerPlayer owner = player(h, 20.5, 12.5, 0);
        CompanionEntity her = companion(h, 18.5, 9.5, owner, null, WeaponClass.RIFLE);
        long[] given = {0};
        Vec3 middle = h.absoluteVec(new Vec3(20.5, 0, 20.5));
        h.startSequence()
                .thenIdle(20)
                .thenExecute(() -> {
                    SpeechLog.forget(her);
                    given[0] = now(h);
                    Squads.wheel(owner, block(h, lower.above(), Direction.NORTH), WheelEntry.HOLD_DOOR);
                })
                .thenIdle(25)
                .thenExecute(() -> answeredOnce(h, given[0], Lines.ACK_HOLD, her))
                .thenWaitUntil(() -> h.assertTrue(job(her).kind() == Job.Kind.DOOR && her.getNavigation().isDone() && her.position().distanceTo(job(her).anchor()) <= 1.8,
                        "she has not got to the door's watch"))
                .thenIdle(30)
                .thenExecute(() -> {
                    try {
                        h.assertTrue(Math.abs(her.getX() - middle.x) >= 2, "she stands on the door's line");
                        h.assertTrue(her.getZ() < middle.z - 1, "she is not on his side of the door");
                        float toDoor = (float) Math.toDegrees(Math.atan2(-(middle.x - her.getX()), middle.z - her.getZ()));
                        h.assertTrue(off(her, toDoor) <= 60, "she does not watch the door");
                        h.assertTrue(her.stance() == Doing.Stance.CROUCH, "watching the door, she is not crouched");
                    } finally {
                        leave(owner);
                        discard(her);
                    }
                })
                .thenSucceed();
    }

    /** A squad mate down, pinged: she goes and helps him up (the medic's motion), and says so with his name. */
    @GameTest(template = FIELD, batch = "brain_orders", timeoutTicks = 500)
    public static void sheHelpsUpTheOneDown(GameTestHelper h) {
        ServerPlayer owner = player(h, 10.5, 10.5, 0), mate = player(h, 24.5, 24.5, 0);
        PlayerTeam team = squad(h, owner, mate);
        CompanionEntity her = companion(h, 10.5, 7.5, owner, null, WeaponClass.RIFLE);
        long[] given = {0};
        h.startSequence()
                .thenIdle(20)
                .thenExecute(() -> {
                    TestMedical.DOWN.add(mate);
                    SpeechLog.forget(her);
                    given[0] = now(h);
                    Squads.ping(owner, at(mate));
                    h.assertTrue(Squads.orders(owner).help(her.getUUID()) != null, "pinging him gave no order to help him up");
                })
                .thenIdle(25)
                .thenExecute(() -> answeredOnce(h, given[0], Lines.REVIVING, her))
                .thenWaitUntil(() -> h.assertFalse(TestMedical.DOWN.contains(mate), "he is still down"))
                .thenExecute(() -> {
                    try {
                        h.assertTrue(her.action().equals("act_revive"), "she did not play the rescue: " + her.action());
                    } finally {
                        TestMedical.DOWN.remove(mate);
                        h.getLevel().getScoreboard().removePlayerTeam(team);
                        leave(owner, mate);
                        discard(her);
                    }
                })
                .thenSucceed();
    }

    /**
     * Off duty (the companion list's switch) she is in no squad's brain: her owner down across the field, she does not run
     * to help him up, but keeps where she is; an enemy at arm's length she still shoves off (her reflexes stay).
     */
    @GameTest(template = FIELD, batch = "brain_duty", timeoutTicks = 300)
    public static void offDutySheKeepsWhereSheIs(GameTestHelper h) {
        ServerPlayer owner = player(h, 26.5, 26.5, 0);
        CompanionEntity her = companion(h, 10.5, 10.5, owner, null, WeaponClass.RIFLE);
        dev.apoc.companion.recruit.Hires hires = dev.apoc.companion.recruit.Hires.of(h.getLevel().getServer());
        hires.note(her.getUUID(), owner.getUUID(), "gametest");
        hires.setOnDuty(her.getUUID(), false);
        TestMedical.DOWN.add(owner);
        Vec3 start = her.position();
        Infected[] shambler = {null};
        h.startSequence()
                .thenIdle(100)
                .thenExecute(() -> {
                    h.assertTrue(dev.apoc.companion.brain.SquadBrains.of(her) == null, "off duty, she is in a squad's brain");
                    h.assertTrue(her.position().distanceTo(start) < 1.5, "off duty, she went " + her.position().distanceTo(start) + " blocks toward her owner");
                    h.assertTrue(TestMedical.DOWN.contains(owner) && !her.action().equals("act_revive"), "off duty, she helped him up");
                    shambler[0] = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(10.5, 0, 11.7));
                    shambler[0].setInvulnerable(true);
                    shambler[0].getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
                })
                .thenWaitUntil(() -> h.assertTrue(her.action().startsWith("apoc:melee:"), "off duty, she did not shove off what closed in"))
                .thenExecute(() -> {
                    TestMedical.DOWN.remove(owner);
                    hires.forget(her.getUUID());
                    leave(owner);
                    discard(her, shambler[0]);
                })
                .thenSucceed();
    }

    // --- the rule of engagement

    /** One of the infected, standing (it does not move or go for anyone), {@code x, z}, and unhurt by her bolts. */
    private static Infected standing(GameTestHelper h, double x, double z) {
        Infected shambler = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(x, 0, z));
        shambler.setNoAi(true);
        shambler.setInvulnerable(true);
        shambler.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        return shambler;
    }

    /** On his lead (the default): she does not fire first; he fires (an arrow of his), and she does, at what he fired at. */
    @GameTest(template = FIELD, batch = "brain_roe_lead", timeoutTicks = 400)
    public static void onHisLeadSheWaitsForHisShot(GameTestHelper h) {
        ServerPlayer owner = player(h, 20.5, 8.5, 0);
        CompanionEntity her = companion(h, 22.5, 8.5, owner, null, WeaponClass.RIFLE);
        Infected shambler = standing(h, 20.5, 22.5);
        int[] shots = {0};
        List<Object> at = new ArrayList<>();
        h.onEachTick(() -> {
            if (her.shots() != shots[0]) {
                shots[0] = her.shots();
                at.add(her.threat());
            }
        });
        h.startSequence()
                .thenIdle(80)
                .thenExecute(() -> {
                    h.assertTrue(Squads.orders(owner).engagement() == Engagement.ON_MY_LEAD, "the rule is not his lead to begin with");
                    h.assertTrue(her.shots() == 0, "she fired first: " + her.shots());
                    h.assertTrue(dev.apoc.companion.brain.SquadBrains.of(her).board().anyKnown(), "the squad does not know of the shambler in plain sight");
                    Squaddies.face(owner, shambler.getBoundingBox().getCenter());
                    Arrow arrow = new Arrow(h.getLevel(), owner, new ItemStack(net.minecraft.world.item.Items.ARROW), null);
                    arrow.moveTo(owner.getEyePosition());
                    arrow.shootFromRotation(owner, owner.getXRot(), owner.getYRot(), 0, 3, 0);
                    h.getLevel().addFreshEntity(arrow);
                })
                .thenWaitUntil(() -> h.assertTrue(her.shots() > 0, "he fired and she has not"))
                .thenExecute(() -> {
                    try {
                        h.assertTrue(at.stream().allMatch(t -> t == shambler), "she fired at something else: " + at);
                    } finally {
                        leave(owner);
                        discard(her, shambler);
                    }
                })
                .thenSucceed();
    }

    /** Hold fire: one of them in plain sight 14 blocks off, she does not fire; once it is at arm's reach (point blank), she does. */
    @GameTest(template = FIELD, batch = "brain_roe_hold", timeoutTicks = 400)
    public static void holdingFireSheFiresOnlyPointBlank(GameTestHelper h) {
        ServerPlayer owner = player(h, 20.5, 8.5, 0);
        CompanionEntity her = companion(h, 22.5, 8.5, owner, null, WeaponClass.RIFLE);
        Infected shambler = standing(h, 22.5, 22.5);
        long[] given = {0};
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    SpeechLog.forget(her);
                    given[0] = now(h);
                    Squads.wheel(owner, sky(), WheelEntry.HOLD_FIRE);
                })
                .thenIdle(25)
                .thenExecute(() -> {
                    List<LineSpoken> said = SpeechLog.take(her);
                    h.assertTrue(said.size() == 1 && said.getFirst().event().equals(Lines.ACK_ROE_HOLD), "holding fire, not answered once: " + said.stream().map(LineSpoken::event).toList());
                    h.assertTrue(said.getFirst().quiet() && said.getFirst().key().contains(".quiet."), "holding fire, she answered aloud");
                    // Then he fires, as before: holding fire, she does not.
                    Arrow arrow = new Arrow(h.getLevel(), owner, new ItemStack(net.minecraft.world.item.Items.ARROW), null);
                    arrow.moveTo(owner.getEyePosition());
                    h.getLevel().addFreshEntity(arrow);
                })
                .thenIdle(60)
                .thenExecute(() -> {
                    h.assertTrue(her.shots() == 0, "holding fire, she fired at one 14 blocks off");
                    shambler.teleportTo(her.getX(), her.getY(), her.getZ() + 3);
                })
                .thenWaitUntil(() -> h.assertTrue(her.shots() > 0, "point blank, she did not fire"))
                .thenExecute(() -> {
                    leave(owner);
                    discard(her, shambler);
                })
                .thenSucceed();
    }

    /** Free fire: she fires at what she sees without his lead. */
    @GameTest(template = FIELD, batch = "brain_roe_free", timeoutTicks = 300)
    public static void freeFireSheFiresAtWhatSheSees(GameTestHelper h) {
        ServerPlayer owner = player(h, 20.5, 8.5, 0);
        CompanionEntity her = companion(h, 22.5, 8.5, owner, null, WeaponClass.RIFLE);
        Infected shambler = standing(h, 22.5, 22.5);
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> Squads.wheel(owner, sky(), WheelEntry.FREE_FIRE))
                .thenWaitUntil(() -> h.assertTrue(her.shots() > 0, "free to fire, she has not"))
                .thenExecute(() -> {
                    leave(owner);
                    discard(her, shambler);
                })
                .thenSucceed();
    }

    /** Free fire with two in sight, the further marked (a ping: focus fire): she fires on the marked one first. */
    @GameTest(template = FIELD, batch = "brain_roe_focus", timeoutTicks = 300)
    public static void theMarkedOneFirst(GameTestHelper h) {
        ServerPlayer owner = player(h, 20.5, 8.5, 0);
        CompanionEntity her = companion(h, 22.5, 8.5, owner, null, WeaponClass.RIFLE);
        Infected near = standing(h, 24.5, 18.5), far = standing(h, 19.5, 26.5);
        List<Object> at = new ArrayList<>();
        int[] shots = {0};
        long[] given = {0};
        h.onEachTick(() -> {
            if (her.shots() != shots[0]) {
                shots[0] = her.shots();
                at.add(her.threat());
            }
        });
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    Squads.wheel(owner, sky(), WheelEntry.FREE_FIRE);
                    Squads.ping(owner, at(far));
                    given[0] = now(h);
                    SpeechLog.forget(her);
                })
                .thenWaitUntil(() -> h.assertTrue(her.shots() >= 2, "she has not fired twice"))
                .thenExecute(() -> {
                    try {
                        h.assertTrue(Squads.orders(owner).focus(her.getUUID()).kind() == OrderKind.FOCUS_FIRE, "no focus order");
                        h.assertTrue(at.stream().allMatch(t -> t == far), "she fired at another than the marked one: " + at);
                        List<LineSpoken> said = answers(SpeechLog.take(her));
                        h.assertTrue(said.stream().anyMatch(l -> l.event().equals(Lines.ACK_FOCUS)), "she did not answer the mark: " + said.stream().map(LineSpoken::event).toList());
                    } finally {
                        leave(owner);
                        discard(her, near, far);
                    }
                })
                .thenSucceed();
    }

    // --- one voice

    /**
     * Two of them: an order to all is answered by one of them, once, 0.3-0.8 s on; an order to the one he selected, by her.
     * Changing the rule, once. Each line shown to the squad's players within 32 blocks, not further.
     */
    @GameTest(template = FIELD, batch = "brain_speech", timeoutTicks = 500)
    public static void oneVoiceAnswersEachOrder(GameTestHelper h) {
        ServerPlayer owner = player(h, 20.5, 10.5, 0), near = player(h, 26.5, 10.5, 0), far = player(h, 20.5, 39.5, 0);
        // The far one is 29 blocks off him; 33 off her.
        PlayerTeam team = squad(h, owner, near, far);
        CompanionEntity a = companion(h, 18.5, 7.5, owner, null, WeaponClass.RIFLE);
        CompanionEntity b = companion(h, 22.5, 7.5, owner, "gametest/assault", WeaponClass.RIFLE);
        long[] given = {0};
        Consumer<Runnable> give = order -> {
            SpeechLog.forget(a, b);
            given[0] = now(h);
            order.run();
        };
        h.startSequence()
                .thenIdle(20)
                .thenExecute(() -> {
                    far.teleportTo(a.getX(), a.getY(), a.getZ() + 34);
                    give.accept(() -> Squads.wheel(owner, sky(), WheelEntry.HOLD_HERE));
                })
                .thenIdle(25)
                .thenExecute(() -> {
                    List<LineSpoken> said = SpeechLog.take(a, b);
                    h.assertTrue(said.size() == 1, "an order to all answered " + said.size() + " times");
                    LineSpoken answer = said.getFirst();
                    h.assertTrue(answer.heard().contains(owner) && answer.heard().contains(near), "a squad player near did not hear it");
                    h.assertFalse(answer.heard().contains(far), "a squad player 34 blocks off heard it");
                    give.accept(() -> Squads.wheel(owner, sky(), WheelEntry.FOLLOW));
                })
                .thenIdle(25)
                .thenExecute(() -> {
                    answeredOnce(h, given[0], Lines.ACK_FOLLOW, a, b);
                    Squads.ping(owner, at(b));
                    h.assertTrue(b.getUUID().equals(Squads.orders(owner).selected()), "she was not selected");
                })
                .thenIdle(5)
                .thenExecute(() -> give.accept(() -> Squads.wheel(owner, sky(), WheelEntry.HOLD_HERE)))
                .thenIdle(25)
                .thenExecute(() -> {
                    List<LineSpoken> said = answers(SpeechLog.take(a, b));
                    h.assertTrue(said.size() == 1 && said.getFirst().her() == b, "the one he selected did not answer alone: " + said.stream().map(l -> l.her() == b).toList());
                    h.assertTrue(job(b).kind() == Job.Kind.HOLD && job(a).kind() == Job.Kind.FORMATION, "the order to her went to the other too");
                    give.accept(() -> Squads.wheel(owner, sky(), WheelEntry.FREE_FIRE));
                })
                .thenIdle(25)
                .thenExecute(() -> {
                    try {
                        answeredOnce(h, given[0], Lines.ACK_ROE_FREE, a, b);
                    } finally {
                        h.getLevel().getScoreboard().removePlayerTeam(team);
                        leave(owner, near, far);
                        discard(a, b);
                    }
                })
                .thenSucceed();
    }

    /**
     * One speaker at a time: both say something at once, the second waits until the first is done. He sneaks: what they
     * say is quiet, in the event's quiet lines.
     */
    @GameTest(template = FIELD, batch = "brain_speech", timeoutTicks = 300)
    public static void oneSpeakerAtATime(GameTestHelper h) {
        ServerPlayer owner = player(h, 20.5, 10.5, 0);
        CompanionEntity a = companion(h, 18.5, 7.5, owner, null, WeaponClass.RIFLE);
        CompanionEntity b = companion(h, 22.5, 7.5, owner, "gametest/assault", WeaponClass.RIFLE);
        long[] given = {0};
        h.startSequence()
                .thenIdle(20)
                .thenExecute(() -> {
                    SpeechLog.forget(a, b);
                    a.say(Lines.LOW_AMMO);
                    b.say(Lines.LOW_MEDS);
                })
                .thenIdle(90)
                .thenExecute(() -> {
                    List<LineSpoken> said = SpeechLog.take(a, b);
                    h.assertTrue(said.size() == 2, "not both spoke: " + said.size());
                    LineSpoken first = said.get(0), second = said.get(1);
                    h.assertTrue(first.her() != second.her(), "the same one spoke twice");
                    h.assertTrue(second.at() >= first.at() + first.ticks(), "two spoke at once: " + first.at() + "+" + first.ticks() + " and " + second.at());
                    owner.setShiftKeyDown(true);
                    given[0] = now(h);
                    Squads.wheel(owner, sky(), WheelEntry.HOLD_HERE);
                })
                .thenIdle(25)
                .thenExecute(() -> {
                    try {
                        List<LineSpoken> said = answers(SpeechLog.take(a, b));
                        h.assertTrue(said.size() == 1 && said.getFirst().quiet() && said.getFirst().key().contains(".ack_hold.quiet."),
                                "he sneaks, and the answer is not quiet: " + said.stream().map(LineSpoken::key).toList());
                    } finally {
                        owner.setShiftKeyDown(false);
                        leave(owner);
                        discard(a, b);
                    }
                })
                .thenSucceed();
    }

    // --- reflexes

    /** A grenade at her feet (its fuse long): she runs clear of its blast before anything else. */
    @GameTest(template = FIELD, batch = "brain_reflex", timeoutTicks = 200)
    public static void sheRunsFromAGrenadeAtHerFeet(GameTestHelper h) {
        ServerPlayer owner = player(h, 20.5, 14.5, 0);
        CompanionEntity her = companion(h, 20.5, 20.5, owner, null, WeaponClass.RIFLE);
        ThrownOrdnanceEntity[] grenade = {null};
        h.startSequence()
                .thenIdle(20)
                .thenExecute(() -> {
                    ThrownOrdnanceEntity g = Ordnance.THROWN_ORDNANCE.get().create(h.getLevel());
                    g.setItem(new ItemStack(Ordnance.M67_GRENADE.get()));
                    g.setFuse(400);
                    g.setNoGravity(true);
                    g.moveTo(her.getX(), her.getY() + 0.1, her.getZ());
                    h.getLevel().addFreshEntity(g);
                    grenade[0] = g;
                })
                .thenIdle(60)
                .thenExecute(() -> {
                    try {
                        h.assertTrue(her.distanceTo(grenade[0]) >= 6.5, "she is " + her.distanceTo(grenade[0]) + " from the grenade");
                    } finally {
                        leave(owner);
                        discard(her, grenade[0]);
                    }
                })
                .thenSucceed();
    }

    /** Burning phosphorus about her: she runs from it as from fire and gas, before it has burnt her. */
    @GameTest(template = FIELD, batch = "brain_reflex_phosphorus", timeoutTicks = 200)
    public static void sheRunsFromWhitePhosphorus(GameTestHelper h) {
        ServerPlayer owner = player(h, 20.5, 14.5, 0);
        CompanionEntity her = companion(h, 20.5, 20.5, owner, null, WeaponClass.RIFLE);
        h.startSequence()
                .thenIdle(20)
                .thenExecute(() -> {
                    h.assertFalse(new ReflexGoal(her).canUse(), "she runs from nothing");
                    HazardZoneEntity burning = HazardZoneEntity.whitePhosphorus(h.getLevel(), her.position(), null, 5, 200);
                    h.getLevel().addFreshEntity(burning);
                    try {
                        h.assertTrue(new ReflexGoal(her).canUse(), "she stays in it");
                    } finally {
                        leave(owner);
                        discard(her, burning);
                    }
                })
                .thenSucceed();
    }

    /** One of the infected at arm's length: she shoves it off. */
    @GameTest(template = FIELD, batch = "brain_reflex_melee", timeoutTicks = 200)
    public static void sheShovesWhatClosesIn(GameTestHelper h) {
        ServerPlayer owner = player(h, 20.5, 14.5, 0);
        CompanionEntity her = companion(h, 20.5, 20.5, owner, null, WeaponClass.RIFLE);
        Infected shambler = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(20.5, 0, 21.7));
        shambler.setInvulnerable(true);
        shambler.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(her.action().startsWith("apoc:melee:"), "she has not shoved it: " + her.action()))
                .thenExecute(() -> {
                    leave(owner);
                    discard(her, shambler);
                })
                .thenSucceed();
    }
}

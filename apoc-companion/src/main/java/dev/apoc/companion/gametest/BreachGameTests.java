package dev.apoc.companion.gametest;

import static dev.apoc.companion.gametest.Squaddies.FIELD;
import static dev.apoc.companion.gametest.Squaddies.block;
import static dev.apoc.companion.gametest.Squaddies.companion;
import static dev.apoc.companion.gametest.Squaddies.discard;
import static dev.apoc.companion.gametest.Squaddies.job;
import static dev.apoc.companion.gametest.Squaddies.leave;
import static dev.apoc.companion.gametest.Squaddies.now;
import static dev.apoc.companion.gametest.Squaddies.off;
import static dev.apoc.companion.gametest.Squaddies.player;
import static dev.apoc.companion.gametest.Squaddies.wall;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.Carried;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Lines;
import dev.apoc.companion.brain.Breach;
import dev.apoc.companion.brain.Job;
import dev.apoc.companion.brain.LineOfFire;
import dev.apoc.companion.brain.SquadBrain;
import dev.apoc.companion.brain.SquadBrains;
import dev.apoc.companion.brain.WeaponClass;
import dev.apoc.companion.recruit.Hires;
import dev.apoc.companion.recruit.Recruiting;
import dev.apoc.companion.room.Room;
import dev.apoc.companion.room.Rooms;
import dev.apoc.companion.speech.LineSpoken;
import dev.apoc.companion.squad.Squads;
import dev.apoc.companion.squad.WheelEntry;
import dev.apoc.gear.ordnance.C2ChargeBlock;
import dev.apoc.gear.ordnance.C4ChargeBlock;
import dev.apoc.gear.ordnance.M57DetonatorItem;
import dev.apoc.gear.ordnance.Ordnance;
import dev.apoc.gear.ordnance.PlacedChargeBlockEntity;
import dev.apoc.gear.ordnance.ThrownOrdnanceEntity;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Going in through a door (design doc: companions, squad AI, 实际做法：突入; the research's first bar: one door, one room,
 * three companions and the player): the stack's places and order, off the door's line and the player's, his place left
 * to him; waiting for the word, a tap or 进, and his own opening of the door or setting the charge off as the word; each
 * way in (open, flash, charge, a wall blown with C2, stone that needs C4); the flashbang never where it would blind one of
 * the squad; the charge stuck on and all backed off, none hurt; in, to the corners and straight ahead, never stopping in
 * the doorway; a hall only so far; the room found in the world, with its other door, and found again once a wall is
 * broken; one off duty takes no part. Orders through the squad key's own way in ({@link Squads}).
 */
@GameTestHolder(ApocCompanion.MODID)
@PrefixGameTestTemplate(false)
public final class BreachGameTests {
    /** The door in the room's north wall, of the test. */
    static final BlockPos DOOR = new BlockPos(20, 0, 20);

    private BreachGameTests() {}

    // --- the room

    /**
     * A room of stone bricks three high round x 14 to 26, z 20 to 30 of the test (inside: x 15 to 25, z 21 to 29), with an
     * oak door in its north wall at x 20; north of it, the squad's side.
     */
    static BlockPos room(GameTestHelper h) {
        wall(h, 14, 20, 26, 20, 3);
        wall(h, 14, 30, 26, 30, 3);
        wall(h, 14, 20, 14, 30, 3);
        wall(h, 26, 20, 26, 30, 3);
        door(h, DOOR, Blocks.OAK_DOOR);
        return DOOR;
    }

    static void door(GameTestHelper h, BlockPos lower, Block kind) {
        BlockState door = kind.defaultBlockState().setValue(DoorBlock.FACING, Direction.NORTH);
        h.setBlock(lower, door.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
        h.setBlock(lower.above(), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
    }

    /** The door's middle, at the feet, in the world. */
    static Vec3 middle(GameTestHelper h) {
        return Vec3.atBottomCenterOf(h.absolutePos(DOOR));
    }

    /** A tap on the door, from the squad's side. */
    static void tap(GameTestHelper h, ServerPlayer owner) {
        Squads.ping(owner, block(h, DOOR.above(), Direction.NORTH));
    }

    static void wheel(GameTestHelper h, ServerPlayer owner, WheelEntry entry) {
        Squads.wheel(owner, block(h, DOOR.above(), Direction.NORTH), entry);
    }

    /** The three of the research's first bar: an assault with a submachine gun, a breacher with a rifle, Kotoba (a medic). */
    static CompanionEntity[] three(GameTestHelper h, ServerPlayer owner) {
        return new CompanionEntity[] {
            companion(h, 17.5, 10.5, owner, "gametest/assault", WeaponClass.SMG),
            companion(h, 20.5, 9.5, owner, "gametest/breacher", WeaponClass.RIFLE),
            companion(h, 23.5, 10.5, owner, "kotoba", WeaponClass.RIFLE)};
    }

    static @Nullable SquadBrain brain(GameTestHelper h, ServerPlayer owner) {
        return SquadBrains.brain(SquadBrains.squadKey(owner), h.getLevel().dimension());
    }

    static @Nullable Breach breach(GameTestHelper h, ServerPlayer owner) {
        SquadBrain brain = brain(h, owner);
        return brain == null ? null : brain.breachOf(owner.getUUID());
    }

    static Breach.Phase phase(GameTestHelper h, ServerPlayer owner) {
        Breach b = breach(h, owner);
        return b == null ? null : b.phase();
    }

    static void waitPhase(GameTestHelper h, ServerPlayer owner, Breach.Phase at, CompanionEntity... who) {
        Breach b = breach(h, owner);
        StringBuilder why = new StringBuilder("not yet " + at + ": " + (b == null ? "no breach" : b.describe()));
        for (CompanionEntity c : who) {
            why.append("; ").append(c.body().describe());
            BlockPos place = b == null ? null : b.place(c.getUUID());
            SquadBrain brain = brain(h, owner);
            if (place != null && brain != null) {
                why.append(" [her place: ").append(dev.apoc.companion.body.Spots.why(c, brain, Vec3.atBottomCenterOf(place), dev.apoc.companion.body.Spots.TIGHT))
                        .append(dev.apoc.companion.brain.Terrain.standable(c, place) ? "" : " not standable")
                        .append(dev.apoc.companion.brain.Terrain.beforeDoorway(h.getLevel(), place) ? " funnel" : "").append("]");
            }
        }
        h.assertTrue(b != null && b.phase().ordinal() >= at.ordinal(), why.toString());
    }

    /** Whether the way the door is open (or gone). */
    static boolean open(GameTestHelper h) {
        BlockState s = h.getBlockState(DOOR);
        return !(s.getBlock() instanceof DoorBlock) || s.getValue(BlockStateProperties.OPEN);
    }

    /** Whether {@code e} stands in the room: inside its walls. */
    static boolean inside(GameTestHelper h, LivingEntity e) {
        Vec3 r = e.position().subtract(Vec3.atLowerCornerOf(h.absolutePos(BlockPos.ZERO)));
        return r.x > 15 && r.x < 25.99 && r.z > 21 && r.z < 29.99;
    }

    /** What {@code who} said, by event. */
    static List<String> said(CompanionEntity... who) {
        return SpeechLog.take(who).stream().map(LineSpoken::event).toList();
    }

    static long count(List<String> said, String event) {
        return said.stream().filter(event::equals).count();
    }

    /**
     * How long, at most, any of {@code who} has stood still in the doorway's funnel (the door's cell, before it or behind
     * it) since this was set going: counted each tick.
     */
    static int[] funnel(GameTestHelper h, CompanionEntity... who) {
        int[] most = {0};
        Map<CompanionEntity, Integer> still = new HashMap<>();
        BlockPos door = h.absolutePos(DOOR);
        List<BlockPos> cells = List.of(door, door.north(), door.south());
        h.onEachTick(() -> {
            for (CompanionEntity c : who) {
                boolean in = cells.contains(c.blockPosition()) && c.getDeltaMovement().horizontalDistance() < 0.02;
                int n = in ? still.getOrDefault(c, 0) + 1 : 0;
                still.put(c, n);
                most[0] = Math.max(most[0], n);
            }
        });
        return most;
    }

    /** Whether {@code c} stands on the door's line before it (within its width, on the squad's side). */
    static boolean onTheDoorsLine(GameTestHelper h, CompanionEntity c) {
        Vec3 m = middle(h);
        return Math.abs(c.getX() - m.x) < 0.5 && c.getZ() < m.z - 0.4 && c.getZ() > m.z - 8;
    }

    /** Each of them, what she is at, and whether a way to her job's anchor reaches it, for messages. */
    static String bodies(GameTestHelper h, ServerPlayer owner, CompanionEntity... who) {
        Breach b = breach(h, owner);
        StringBuilder s = new StringBuilder(b == null ? "no breach" : b.describe());
        s.append(" door open ").append(open(h));
        for (CompanionEntity c : who) {
            s.append(" || ").append(c.body().describe());
            Job j = job(c);
            if (j != null) {
                net.minecraft.world.level.pathfinder.Path path = c.getNavigation().createPath(j.anchor().x, j.anchor().y, j.anchor().z, 0);
                s.append(" anchor ").append(BlockPos.containing(j.anchor()).toShortString()).append(" path ")
                        .append(path == null ? "none" : path.canReach() + " to " + path.getEndNode());
            }
        }
        return s.toString();
    }

    static String key(Component c) {
        return c.getContents() instanceof TranslatableContents t ? t.getKey() : c.getString();
    }

    static void give(CompanionEntity her, ItemStack... things) {
        for (ItemStack s : things) Carried.put(her, s.copy());
    }

    // --- the stack

    /**
     * Open and go from the wheel: answered once; the stack against the wall either side of the door, the assault with the
     * submachine gun first by the door, the breacher by it on the other side, Kotoba (a medic) next to the assault; each in
     * her place, facing the door, none on the door's line; waiting, nobody goes in and the door stays shut.
     */
    @GameTest(template = FIELD, batch = "breach", timeoutTicks = 600)
    public static void theStackLinesUpInOrderOffTheDoorsLine(GameTestHelper h) {
        room(h);
        ServerPlayer owner = player(h, 20.5, 12.5, 0);
        CompanionEntity[] c = three(h, owner);
        long[] given = {0};
        h.startSequence()
                .thenIdle(20)
                .thenExecute(() -> {
                    SpeechLog.forget(c);
                    given[0] = now(h);
                    wheel(h, owner, WheelEntry.OPEN_GO);
                })
                .thenWaitUntil(() -> waitPhase(h, owner, Breach.Phase.READY, c))
                .thenExecute(() -> {
                    List<String> said = said(c);
                    h.assertTrue(count(said, Lines.ACK_STACK) == 1, "not answered once: " + said);
                    Breach b = breach(h, owner);
                    h.assertTrue(b.in().equals(List.of(c[0].getUUID(), c[1].getUUID(), c[2].getUUID())), "the order is not assault, breacher, medic");
                    BlockPos door = h.absolutePos(DOOR);
                    BlockPos a = b.place(c[0].getUUID()), br = b.place(c[1].getUUID()), m = b.place(c[2].getUUID());
                    h.assertTrue(a.getZ() == door.getZ() - 1 && Math.abs(a.getX() - door.getX()) == 1, "the assault is not first by the door: " + a);
                    h.assertTrue(br.getZ() == door.getZ() - 1 && br.getX() - door.getX() == -(a.getX() - door.getX()), "the breacher is not by the door on the other side: " + br);
                    h.assertTrue(m.getZ() == door.getZ() - 1 && m.getX() - door.getX() == 2 * (a.getX() - door.getX()), "the medic is not next to the assault: " + m);
                })
                .thenExecuteFor(60, () -> {
                    for (CompanionEntity her : c) {
                        h.assertTrue(!onTheDoorsLine(h, her), "she stands on the door's line: " + her.body().describe());
                        h.assertTrue(!inside(h, her), "she went in without the word");
                    }
                    h.assertTrue(!open(h), "the door was opened without the word");
                })
                .thenExecute(() -> {
                    try {
                        Breach b = breach(h, owner);
                        h.assertTrue(b.phase() == Breach.Phase.READY, "not waiting: " + b.phase());
                        Vec3 door = middle(h);
                        for (CompanionEntity her : c) {
                            Vec3 at = Vec3.atBottomCenterOf(b.place(her.getUUID()));
                            h.assertTrue(Math.hypot(her.getX() - at.x, her.getZ() - at.z) <= 1.0, "not in her place: " + her.body().describe());
                            h.assertTrue(job(her).kind() == Job.Kind.STACK, "not stacked: " + job(her).kind());
                            float toDoor = (float) Math.toDegrees(Math.atan2(-(door.x - her.getX()), door.z - her.getZ()));
                            h.assertTrue(off(her, toDoor) <= 60, "she does not face the door");
                        }
                    } finally {
                        leave(owner);
                        discard(c);
                    }
                })
                .thenSucceed();
    }

    /**
     * The player stands in the place first by the door, a crossbow in hand, and taps the door: his place is his, the rest
     * filled in their order; none of them in his line of fire, none within reach of him, none on the door's line.
     */
    @GameTest(template = FIELD, batch = "breach", timeoutTicks = 600)
    public static void thePlayerTakesAPlaceAndTheyFillTheRest(GameTestHelper h) {
        room(h);
        ServerPlayer owner = player(h, 21.5, 19.5, 0);
        owner.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(net.minecraft.world.item.Items.CROSSBOW));
        CompanionEntity[] c = three(h, owner);
        h.startSequence()
                .thenIdle(20)
                .thenExecute(() -> tap(h, owner))
                .thenWaitUntil(() -> waitPhase(h, owner, Breach.Phase.READY, c))
                .thenExecuteFor(40, () -> {
                    for (CompanionEntity her : c) {
                        h.assertTrue(her.position().distanceTo(owner.position()) > 0.9, "she stands in his place");
                        h.assertTrue(!LineOfFire.in(owner.getEyePosition(), owner.getLookAngle(), her.getBoundingBox()), "she is in his line of fire");
                        h.assertTrue(!onTheDoorsLine(h, her), "she stands on the door's line");
                    }
                })
                .thenExecute(() -> {
                    try {
                        Breach b = breach(h, owner);
                        BlockPos first = b.place(c[0].getUUID()), door = h.absolutePos(DOOR);
                        h.assertTrue(first.getZ() == door.getZ() - 1 && first.getX() == door.getX() - 1, "the assault is not in the first place he left: " + first);
                    } finally {
                        leave(owner);
                        discard(c);
                    }
                })
                .thenSucceed();
    }

    // --- the word, and in

    /**
     * Waiting until a tap on the door: then the countdown, once, the door still shut through it; the go, the door opened
     * by one of them, and in one after another: the first two to the corners along the door's wall either side, the third
     * straight ahead off the door's line; none stopping in the doorway; there they hold.
     */
    @GameTest(template = FIELD, batch = "breach", timeoutTicks = 900)
    public static void theyWaitForTheWordCountDownAndGoIn(GameTestHelper h) {
        room(h);
        ServerPlayer owner = player(h, 20.5, 12.5, 0);
        CompanionEntity[] c = three(h, owner);
        int[] stopped = funnel(h, c);
        long[] word = {0};
        h.startSequence()
                .thenIdle(20)
                .thenExecute(() -> wheel(h, owner, WheelEntry.OPEN_GO))
                .thenWaitUntil(() -> waitPhase(h, owner, Breach.Phase.READY, c))
                .thenIdle(40)
                .thenExecute(() -> {
                    h.assertTrue(!open(h) && phase(h, owner) == Breach.Phase.READY, "they did not wait for the word");
                    SpeechLog.forget(c);
                    word[0] = now(h);
                    tap(h, owner);
                })
                .thenIdle(25)
                .thenExecute(() -> {
                    List<String> said = said(c);
                    h.assertTrue(count(said, Lines.BREACH_COUNTDOWN) == 1, "no countdown, once: " + said);
                    h.assertTrue(count(said, Lines.ACK_STACK) == 0, "the word was taken for a new order");
                    h.assertTrue(!open(h), "the door opened before the countdown was out");
                })
                .thenWaitUntil(() -> h.assertTrue(open(h), "the door was not opened"))
                .thenExecute(() -> h.assertTrue(now(h) - word[0] >= 35, "the door opened before the countdown was out: " + (now(h) - word[0])))
                .thenWaitUntil(() -> waitPhase(h, owner, Breach.Phase.IN, c))
                .thenIdle(40)
                .thenExecute(() -> {
                    try {
                        List<String> said = said(c);
                        h.assertTrue(count(said, Lines.BREACH_GO) == 1, "no go, once: " + said);
                        Breach b = breach(h, owner);
                        BlockPos door = h.absolutePos(DOOR);
                        Room room = b.room();
                        h.assertTrue(room != null && !room.hall() && room.size() == 99, "not the room: " + (room == null ? null : room.size()));
                        int sides = 0;
                        for (int i = 0; i < 2; i++) {
                            CompanionEntity her = c[i];
                            h.assertTrue(job(her).kind() == Job.Kind.ENTER, "not in: " + bodies(h, owner, c));
                            h.assertTrue(her.getZ() < door.getZ() + 2.5 && Math.abs(her.getX() - (door.getX() + 0.5)) >= 3.5,
                                    (i == 0 ? "the first" : "the second") + " is not in a corner along the door's wall: " + her.position());
                            sides += her.getX() > door.getX() + 0.5 ? 1 : -1;
                        }
                        h.assertTrue(sides == 0, "the first two are not in the corners either side");
                        h.assertTrue(c[2].getZ() >= door.getZ() + 2 && Math.abs(c[2].getX() - (door.getX() + 0.5)) >= 0.5, "the third does not cover straight ahead off the line: "
                                + c[2].position());
                        for (CompanionEntity her : c) h.assertTrue(inside(h, her), "she is not in the room: " + her.body().describe());
                        h.assertTrue(stopped[0] < 20, "one stood still in the doorway for " + stopped[0] + " ticks");
                    } finally {
                        leave(owner);
                        discard(c);
                    }
                })
                .thenSucceed();
    }

    /** His own opening of the door is the word: no countdown, the go, and in. */
    @GameTest(template = FIELD, batch = "breach", timeoutTicks = 900)
    public static void hisOwnOpeningOfTheDoorIsTheWord(GameTestHelper h) {
        room(h);
        ServerPlayer owner = player(h, 20.5, 12.5, 0);
        CompanionEntity[] c = three(h, owner);
        h.startSequence()
                .thenIdle(20)
                .thenExecute(() -> tap(h, owner))
                .thenWaitUntil(() -> waitPhase(h, owner, Breach.Phase.READY, c))
                .thenIdle(20)
                .thenExecute(() -> {
                    SpeechLog.forget(c);
                    BlockPos at = h.absolutePos(DOOR);
                    BlockState state = h.getLevel().getBlockState(at);
                    ((DoorBlock) state.getBlock()).setOpen(owner, h.getLevel(), state, at, true);
                })
                .thenWaitUntil(() -> waitPhase(h, owner, Breach.Phase.ENTER, c))
                .thenWaitUntil(() -> h.assertTrue(inside(h, c[0]), "the first is not in"))
                .thenExecute(() -> {
                    try {
                        List<String> said = said(c);
                        h.assertTrue(count(said, Lines.BREACH_COUNTDOWN) == 0, "a countdown after he opened it himself: " + said);
                        h.assertTrue(count(said, Lines.BREACH_GO) == 1, "no go: " + said);
                    } finally {
                        leave(owner);
                        discard(c);
                    }
                })
                .thenSucceed();
    }

    /** 进 on the wheel before they are in place (就位就执行): stacked, they count down and go in with no other word. */
    @GameTest(template = FIELD, batch = "breach", timeoutTicks = 900)
    public static void goGivenBeforeTheyAreInPlace(GameTestHelper h) {
        room(h);
        ServerPlayer owner = player(h, 20.5, 12.5, 0);
        CompanionEntity[] c = three(h, owner);
        h.startSequence()
                .thenIdle(20)
                .thenExecute(() -> {
                    SpeechLog.forget(c);
                    wheel(h, owner, WheelEntry.GO);
                })
                .thenWaitUntil(() -> waitPhase(h, owner, Breach.Phase.ENTER, c))
                .thenWaitUntil(() -> h.assertTrue(inside(h, c[0]) && inside(h, c[1]), "they are not in: " + breach(h, owner).describe() + "; " + c[0].body().describe()
                        + "; " + c[1].body().describe()))
                .thenExecute(() -> {
                    try {
                        List<String> said = said(c);
                        h.assertTrue(count(said, Lines.ACK_STACK) == 1, "not answered once: " + said);
                        h.assertTrue(count(said, Lines.BREACH_COUNTDOWN) == 1 && count(said, Lines.BREACH_GO) == 1, "no countdown and go: " + said);
                    } finally {
                        leave(owner);
                        discard(c);
                    }
                })
                .thenSucceed();
    }

    /**
     * Holding fire, she signals instead of speaking: the countdown with a pointing hand (its clip, or the wave standing in
     * until it comes), her line shown quietly.
     */
    @GameTest(template = FIELD, batch = "breach", timeoutTicks = 900)
    public static void holdingFireTheySignal(GameTestHelper h) {
        room(h);
        ServerPlayer owner = player(h, 20.5, 12.5, 0);
        CompanionEntity[] c = three(h, owner);
        h.startSequence()
                .thenIdle(20)
                .thenExecute(() -> Squads.wheel(owner, Squaddies.sky(), WheelEntry.HOLD_FIRE))
                .thenIdle(5)
                .thenExecute(() -> wheel(h, owner, WheelEntry.OPEN_GO))
                .thenWaitUntil(() -> waitPhase(h, owner, Breach.Phase.READY, c))
                .thenExecute(() -> {
                    SpeechLog.forget(c);
                    tap(h, owner);
                })
                .thenIdle(15)
                .thenExecute(() -> {
                    try {
                        List<LineSpoken> said = SpeechLog.take(c).stream().filter(l -> l.event().equals(Lines.BREACH_COUNTDOWN)).toList();
                        h.assertTrue(said.size() == 1 && said.getFirst().quiet(), "the countdown was not given quietly: " + said.size());
                        h.assertTrue(said.getFirst().her().action().equals(dev.apoc.companion.body.Signals.Signal.POINT.clip), "no signal with it: "
                                + said.getFirst().her().action());
                    } finally {
                        leave(owner);
                        discard(c);
                    }
                })
                .thenSucceed();
    }

    // --- a flashbang

    /**
     * Flash and go: on the word one opens the door, the assault (who carries the flashbang) throws it in, calling it; it
     * comes down in the room; none of them goes in till it has gone off, and none is blinded; then in.
     */
    @GameTest(template = FIELD, batch = "breach", timeoutTicks = 900)
    public static void flashAndGo(GameTestHelper h) {
        room(h);
        // Off the door's line: before it, looking in, the flashbang would blind him.
        ServerPlayer owner = player(h, 17.5, 14.5, 0);
        CompanionEntity[] c = three(h, owner);
        give(c[0], new ItemStack(Ordnance.M84_FLASHBANG.get()));
        ThrownOrdnanceEntity[] flash = {null};
        boolean[] early = {false};
        String[] whereWhenOff = {""}, whenEarly = {""};
        h.onEachTick(() -> {
            if (flash[0] == null) return;
            if (flash[0].isRemoved()) {
                if (whereWhenOff[0].isEmpty()) {
                    StringBuilder w = new StringBuilder(" when it went off, at " + flash[0].position() + ":");
                    for (CompanionEntity her : c) w.append(" ").append(her.getUUID().toString(), 0, 4).append(" ").append(her.position()).append(" ").append(her.stance());
                    whereWhenOff[0] = w.toString();
                }
                return;
            }
            for (CompanionEntity her : c) {
                if (inside(h, her) && !early[0]) {
                    early[0] = true;
                    Breach b = breach(h, owner);
                    whenEarly[0] = " " + her.getUUID().toString().substring(0, 4) + " at " + her.position() + ", the flashbang " + flash[0].tickCount + " ticks old at "
                            + flash[0].position() + "; " + (b == null ? "no breach" : b.describe());
                }
            }
        });
        h.startSequence()
                .thenIdle(20)
                .thenExecute(() -> wheel(h, owner, WheelEntry.FLASH_GO))
                .thenWaitUntil(() -> waitPhase(h, owner, Breach.Phase.READY, c))
                .thenExecute(() -> {
                    SpeechLog.forget(c);
                    tap(h, owner);
                })
                .thenWaitUntil(() -> {
                    List<ThrownOrdnanceEntity> thrown = CombatGameTests.thrown(h, c[0]);
                    h.assertTrue(!thrown.isEmpty(), "no flashbang thrown: " + c[0].body().describe());
                    flash[0] = thrown.getFirst();
                })
                .thenExecute(() -> h.assertTrue(open(h), "thrown through a shut door"))
                .thenWaitUntil(() -> h.assertTrue(flash[0].isRemoved(), "it has not gone off"))
                .thenExecute(() -> h.assertTrue(!early[0], "she went in before it went off:" + whenEarly[0]))
                .thenWaitUntil(() -> h.assertTrue(inside(h, c[0]), "they did not go in after it: " + bodies(h, owner, c)))
                .thenExecute(() -> {
                    try {
                        List<String> said = said(c);
                        h.assertTrue(count(said, Lines.FLASH_OUT) == 1, "the flashbang was not called: " + said);
                        for (CompanionEntity her : c) h.assertTrue(!her.hasEffect(MobEffects.BLINDNESS), "one of them is blinded: " + her.getUUID() + whereWhenOff[0]);
                        h.assertTrue(CombatGameTests.carried(c[0], Ordnance.M84_FLASHBANG.get()) == 0, "it was not hers");
                    } finally {
                        leave(owner);
                        discard(c);
                    }
                })
                .thenSucceed();
    }

    /**
     * The player stands before the door looking in: the door is opened on the word, but no flashbang goes in while it would
     * blind him; once he is out of the way against the wall, it goes in.
     */
    @GameTest(template = FIELD, batch = "breach", timeoutTicks = 900)
    public static void theFlashNeverBlindsOneOfTheSquad(GameTestHelper h) {
        room(h);
        ServerPlayer owner = player(h, 20.5, 16.5, 0);
        CompanionEntity[] c = three(h, owner);
        give(c[0], new ItemStack(Ordnance.M84_FLASHBANG.get()));
        h.startSequence()
                .thenIdle(20)
                .thenExecute(() -> wheel(h, owner, WheelEntry.FLASH_GO))
                .thenWaitUntil(() -> waitPhase(h, owner, Breach.Phase.READY, c))
                .thenExecute(() -> tap(h, owner))
                .thenWaitUntil(() -> h.assertTrue(open(h), "the door was not opened"))
                .thenExecuteFor(50, () -> h.assertTrue(CombatGameTests.thrown(h, c[0]).isEmpty(), "she threw it with him in sight of it"))
                .thenExecute(() -> {
                    Vec3 aside = h.absoluteVec(new Vec3(24.5, 0, 17.5));
                    owner.teleportTo(aside.x, aside.y, aside.z);
                })
                .thenWaitUntil(() -> h.assertTrue(!CombatGameTests.thrown(h, c[0]).isEmpty(), "no flashbang once he was out of the way"))
                .thenExecute(() -> {
                    leave(owner);
                    discard(c);
                })
                .thenSucceed();
    }

    /** No one carries a flashbang: one says so (with its name), and on the word they open the door and go in. */
    @GameTest(template = FIELD, batch = "breach", timeoutTicks = 900)
    public static void noFlashbangAndOneSaysSo(GameTestHelper h) {
        room(h);
        ServerPlayer owner = player(h, 17.5, 14.5, 0);
        CompanionEntity[] c = three(h, owner);
        List<LineSpoken> heard = new ArrayList<>();
        h.startSequence()
                .thenIdle(20)
                .thenExecute(() -> {
                    SpeechLog.forget(c);
                    wheel(h, owner, WheelEntry.FLASH_GO);
                })
                .thenWaitUntil(() -> waitPhase(h, owner, Breach.Phase.READY, c))
                .thenExecute(() -> {
                    heard.addAll(SpeechLog.take(c));
                    tap(h, owner);
                })
                .thenWaitUntil(() -> h.assertTrue(inside(h, c[0]), "they did not go in: " + bodies(h, owner, c)))
                .thenExecute(() -> {
                    try {
                        List<LineSpoken> none = heard.stream().filter(l -> l.event().equals(Lines.NO_ITEM)).toList();
                        h.assertTrue(none.size() == 1, "not said once that no one carries one: " + heard.stream().map(LineSpoken::event).toList());
                        h.assertTrue(key(none.getFirst().fills().get("item")).equals("apoc_companion.squad.item.flashbang"), "not the flashbang that is missing");
                    } finally {
                        leave(owner);
                        discard(c);
                    }
                })
                .thenSucceed();
    }

    // --- a charge

    @GameTest(template = FIELD, batch = "akari_breach", timeoutTicks = 1200)
    public static void akariRemembersOnlyAfterOpeningTheWay(GameTestHelper h) {
        room(h);
        ServerPlayer owner = player(h, 20.5, 11.5, 0);
        var c = three(h, owner);
        CompanionEntity akari = c[1];
        akari.setCharacter(ApocCompanion.id("uzuki_akari"));
        Recruiting.join(akari, owner.getUUID());
        give(c[0], new ItemStack(Ordnance.C2_CHARGE.get()), new ItemStack(Ordnance.M57_DETONATOR.get()));
        Hires hires = Hires.of(owner.server);
        var memory = dev.apoc.companion.bond.Bond.Event.BREACH;
        h.startSequence().thenIdle(20)
                .thenExecute(() -> wheel(h, owner, WheelEntry.CHARGE_GO))
                .thenWaitUntil(() -> waitPhase(h, owner, Breach.Phase.READY, c))
                .thenExecute(() -> {
                    h.assertTrue(akari.getUUID().equals(breach(h, owner).placer()), "specialist not assigned");
                    h.assertTrue(!hires.bond(owner.getUUID(), akari.getUUID()).memories().containsKey(memory), "placement alone counted");
                    tap(h, owner);
                })
                .thenWaitUntil(() -> h.assertTrue(hires.bond(owner.getUUID(), akari.getUUID()).memories().containsKey(memory), "no memory"))
                .thenExecute(() -> {
                    var bond = hires.bond(owner.getUUID(), akari.getUUID());
                    h.assertTrue(!(h.getBlockState(DOOR).getBlock() instanceof DoorBlock) && bond.trust() == 8
                            && bond.memories().get(memory).times() == 1, "wrong breach record");
                    h.assertTrue(CombatGameTests.carried(akari, Ordnance.C2_CHARGE.get()) == 0
                            && CombatGameTests.carried(c[0], Ordnance.C2_CHARGE.get()) == 1, "wrong charge spent");
                    leave(owner);
                    discard(c);
                    RecruitGameTests.noHires(h);
                }).thenSucceed();
    }

    /**
     * Charge and go: the breacher sticks a C2 on the door (her player's, facing his side), says so; all back off out of its
     * reach and sight; on the word, the countdown, she sets it off with her detonator; the door is gone, none of the squad
     * hurt; and in.
     */
    @GameTest(template = FIELD, batch = "breach", timeoutTicks = 1200)
    public static void chargeAndGoBacksOffAndHurtsNone(GameTestHelper h) {
        room(h);
        ServerPlayer owner = player(h, 20.5, 11.5, 0);
        CompanionEntity[] c = three(h, owner);
        give(c[1], new ItemStack(Ordnance.C2_CHARGE.get()), new ItemStack(Ordnance.M57_DETONATOR.get()));
        float[] health = new float[4];
        h.startSequence()
                .thenIdle(20)
                .thenExecute(() -> {
                    SpeechLog.forget(c);
                    wheel(h, owner, WheelEntry.CHARGE_GO);
                })
                .thenWaitUntil(() -> waitPhase(h, owner, Breach.Phase.READY, c))
                .thenExecute(() -> {
                    Breach b = breach(h, owner);
                    BlockPos charge = h.absolutePos(DOOR.north());
                    h.assertTrue(charge.equals(b.charge()) && !b.c4(), "not a C2 before the door: " + b.charge());
                    BlockState state = h.getLevel().getBlockState(charge);
                    h.assertTrue(state.getBlock() instanceof C2ChargeBlock && state.getValue(C2ChargeBlock.FACING) == Direction.NORTH, "no C2 on the door: " + state);
                    h.assertTrue(h.getLevel().getBlockEntity(charge) instanceof PlacedChargeBlockEntity be && owner.getUUID().equals(be.owner()), "not his charge");
                    h.assertTrue(b.placer().equals(c[1].getUUID()), "not the breacher's");
                    List<String> said = said(c);
                    h.assertTrue(count(said, Lines.CHARGE_SET) == 1, "she did not say it is on: " + said);
                    for (CompanionEntity her : c) {
                        h.assertTrue(b.safe().contains(b.place(her.getUUID())), "she did not back off: " + her.body().describe());
                        h.assertTrue(her.position().distanceTo(Vec3.atCenterOf(charge)) > 1.0, "she is right by it");
                    }
                    for (int i = 0; i < 3; i++) health[i] = c[i].getHealth();
                    health[3] = owner.getHealth();
                    tap(h, owner);
                })
                .thenWaitUntil(() -> h.assertTrue(!(h.getBlockState(DOOR).getBlock() instanceof DoorBlock), "the door is not blown"))
                .thenExecute(() -> {
                    for (int i = 0; i < 3; i++) h.assertTrue(c[i].getHealth() >= health[i], "the blast hurt one of them: " + c[i].body().describe());
                    h.assertTrue(owner.getHealth() >= health[3], "the blast hurt him");
                })
                .thenWaitUntil(() -> h.assertTrue(inside(h, c[0]) && inside(h, c[1]), "they did not go in: " + bodies(h, owner, c)))
                .thenExecute(() -> {
                    try {
                        List<String> said = said(c);
                        h.assertTrue(count(said, Lines.BREACH_COUNTDOWN) == 1 && count(said, Lines.BREACH_GO) == 1, "no countdown and go: " + said);
                        h.assertTrue(CombatGameTests.carried(c[1], Ordnance.C2_CHARGE.get()) == 0, "the charge was not hers");
                    } finally {
                        leave(owner);
                        discard(c);
                    }
                })
                .thenSucceed();
    }

    /** His own detonator setting the charge off is the word: no countdown, and in once it has gone off. */
    @GameTest(template = FIELD, batch = "breach", timeoutTicks = 1200)
    public static void hisDetonatorIsTheWord(GameTestHelper h) {
        room(h);
        ServerPlayer owner = player(h, 20.5, 11.5, 0);
        CompanionEntity[] c = three(h, owner);
        give(c[1], new ItemStack(Ordnance.C2_CHARGE.get()));
        h.startSequence()
                .thenIdle(20)
                .thenExecute(() -> wheel(h, owner, WheelEntry.CHARGE_GO))
                .thenWaitUntil(() -> waitPhase(h, owner, Breach.Phase.READY, c))
                .thenExecute(() -> {
                    SpeechLog.forget(c);
                    h.assertTrue(M57DetonatorItem.detonateOwned(h.getLevel(), owner) == 1, "his detonator did not reach the charge");
                })
                .thenWaitUntil(() -> h.assertTrue(!(h.getBlockState(DOOR).getBlock() instanceof DoorBlock), "the door is not blown"))
                .thenWaitUntil(() -> h.assertTrue(inside(h, c[0]), "they did not go in: " + bodies(h, owner, c)))
                .thenExecute(() -> {
                    try {
                        List<String> said = said(c);
                        h.assertTrue(count(said, Lines.BREACH_COUNTDOWN) == 0, "a countdown after he set it off: " + said);
                    } finally {
                        leave(owner);
                        discard(c);
                    }
                })
                .thenSucceed();
    }

    /**
     * With the charge on the door he sends the breacher off to a supply pod, and gives the word while she is on her way: she
     * comes back and sets it off first, and only then fetches her things.
     */
    @GameTest(template = FIELD, batch = "breach_supply", timeoutTicks = 1600)
    public static void theWordCallsHerBackFromASupplyPod(GameTestHelper h) {
        room(h);
        ServerPlayer owner = player(h, 20.5, 11.5, 0);
        CompanionEntity[] c = three(h, owner);
        for (CompanionEntity her : c) Recruiting.join(her, owner.getUUID());
        give(c[1], new ItemStack(Ordnance.C2_CHARGE.get()), new ItemStack(Ordnance.M57_DETONATOR.get()));
        Entity pod = TestSupplyPod.put(h, 4.5, 2.5, List.of(owner, c[1]), new ItemStack(Items.BREAD, 2));
        ItemStack bread = new ItemStack(Items.BREAD);
        h.startSequence()
                .thenIdle(20)
                .thenExecute(() -> wheel(h, owner, WheelEntry.CHARGE_GO))
                .thenWaitUntil(() -> waitPhase(h, owner, Breach.Phase.READY, c))
                .thenExecute(() -> Squads.ping(owner, Squaddies.at(pod)))
                .thenWaitUntil(() -> h.assertTrue(job(c[1]).kind() == Job.Kind.RESUPPLY, "she does not go to the pod: " + bodies(h, owner, c)))
                .thenIdle(10)
                .thenExecute(() -> tap(h, owner))
                .thenWaitUntil(() -> h.assertTrue(!(h.getBlockState(DOOR).getBlock() instanceof DoorBlock), "the door is not blown: " + bodies(h, owner, c)))
                .thenExecute(() -> h.assertTrue(Carried.count(c[1], bread) == 0, "she fetched her things first"))
                .thenWaitUntil(() -> h.assertTrue(Carried.count(c[1], bread) == 1, "she never fetched them: " + bodies(h, owner, c)))
                .thenExecute(() -> {
                    leave(owner);
                    discard(c);
                    discard(pod);
                })
                .thenSucceed();
    }

    /**
     * The same without a detonator: she has to walk back to light the fuse, and then gets out of the way of it before she
     * thinks of the pod; unhurt, she fetches her things once it has gone off.
     */
    @GameTest(template = FIELD, batch = "breach_supply_fuse", timeoutTicks = 1600)
    public static void herFuseLitSheTakesCoverBeforeThePod(GameTestHelper h) {
        room(h);
        ServerPlayer owner = player(h, 20.5, 11.5, 0);
        CompanionEntity[] c = three(h, owner);
        for (CompanionEntity her : c) Recruiting.join(her, owner.getUUID());
        give(c[1], new ItemStack(Ordnance.C2_CHARGE.get()));
        Entity pod = TestSupplyPod.put(h, 4.5, 2.5, List.of(owner, c[1]), new ItemStack(Items.BREAD, 2));
        ItemStack bread = new ItemStack(Items.BREAD);
        float[] health = {0};
        int[] blast = {0};
        h.onEachTick(() -> {
            if (!c[1].isAlive() || phase(h, owner) != Breach.Phase.BLAST || job(c[1]) == null) return;
            blast[0]++;
            h.assertTrue(job(c[1]).kind() != Job.Kind.RESUPPLY, "off to the pod with her fuse burning");
        });
        h.startSequence()
                .thenIdle(20)
                .thenExecute(() -> wheel(h, owner, WheelEntry.CHARGE_GO))
                .thenWaitUntil(() -> waitPhase(h, owner, Breach.Phase.READY, c))
                .thenExecute(() -> Squads.ping(owner, Squaddies.at(pod)))
                .thenWaitUntil(() -> h.assertTrue(job(c[1]).kind() == Job.Kind.RESUPPLY, "she does not go to the pod: " + bodies(h, owner, c)))
                .thenIdle(20)
                .thenExecute(() -> {
                    health[0] = c[1].getHealth();
                    tap(h, owner);
                })
                .thenWaitUntil(() -> h.assertTrue(!(h.getBlockState(DOOR).getBlock() instanceof DoorBlock), "the door is not blown: " + bodies(h, owner, c)))
                .thenExecute(() -> {
                    h.assertTrue(blast[0] > 10, "her fuse was not seen burning: " + blast[0]);
                    h.assertTrue(Carried.count(c[1], bread) == 0, "she fetched her things first");
                    h.assertTrue(c[1].getHealth() >= health[0], "her own charge hurt her: " + c[1].body().describe());
                })
                .thenWaitUntil(() -> h.assertTrue(Carried.count(c[1], bread) == 1, "she never fetched them: " + bodies(h, owner, c)))
                .thenExecute(() -> {
                    leave(owner);
                    discard(c);
                    discard(pod);
                })
                .thenSucceed();
    }

    /**
     * A wall of planks blown in: the breacher sticks C2 on the wall where he aimed, low on it; all back off; a tap on the
     * wall is the word, and by hand (no detonator) she primes it and gets away; the hole is the way in, none hurt.
     */
    @GameTest(template = FIELD, batch = "breach", timeoutTicks = 1200)
    public static void aWallOfPlanksBlownInWithC2(GameTestHelper h) {
        room(h);
        BlockPos planks = new BlockPos(23, 0, 20);
        h.setBlock(planks, Blocks.OAK_PLANKS);
        h.setBlock(planks.above(), Blocks.OAK_PLANKS);
        ServerPlayer owner = player(h, 20.5, 11.5, 0);
        CompanionEntity[] c = three(h, owner);
        give(c[1], new ItemStack(Ordnance.C2_CHARGE.get()));
        float[] health = new float[4];
        h.startSequence()
                .thenIdle(20)
                .thenExecute(() -> Squads.wheel(owner, block(h, planks.above(), Direction.NORTH), WheelEntry.WALL_CHARGE))
                .thenWaitUntil(() -> waitPhase(h, owner, Breach.Phase.READY, c))
                .thenExecute(() -> {
                    Breach b = breach(h, owner);
                    h.assertTrue(h.absolutePos(planks).equals(b.door()), "the hole is not at the wall's foot: " + b.door());
                    h.assertTrue(h.getLevel().getBlockState(h.absolutePos(planks.north())).getBlock() instanceof C2ChargeBlock, "no C2 on the wall");
                    for (int i = 0; i < 3; i++) health[i] = c[i].getHealth();
                    health[3] = owner.getHealth();
                    Squads.ping(owner, block(h, planks.above(), Direction.NORTH));
                })
                .thenWaitUntil(() -> h.assertTrue(h.getBlockState(planks).isAir() && h.getBlockState(planks.above()).isAir(), "no hole"))
                .thenExecute(() -> {
                    for (int i = 0; i < 3; i++) h.assertTrue(c[i].getHealth() >= health[i], "the blast hurt one of them: " + c[i].body().describe());
                    h.assertTrue(owner.getHealth() >= health[3], "the blast hurt him");
                })
                .thenWaitUntil(() -> h.assertTrue(inside(h, c[0]) && inside(h, c[1]) && inside(h, c[2]), "they did not go in through the hole: " + bodies(h, owner, c)))
                .thenExecute(() -> {
                    leave(owner);
                    discard(c);
                })
                .thenSucceed();
    }

    /** Stone, and only C2 among them: one says C4 is wanted; nothing is stuck on. */
    @GameTest(template = FIELD, batch = "breach", timeoutTicks = 600)
    public static void stoneNeedsC4AndTheySaySo(GameTestHelper h) {
        room(h);
        BlockPos stone = new BlockPos(23, 1, 20);
        ServerPlayer owner = player(h, 20.5, 11.5, 0);
        CompanionEntity[] c = three(h, owner);
        give(c[1], new ItemStack(Ordnance.C2_CHARGE.get()));
        List<LineSpoken> heard = new ArrayList<>();
        h.startSequence()
                .thenIdle(20)
                .thenExecute(() -> {
                    SpeechLog.forget(c);
                    Squads.wheel(owner, block(h, stone, Direction.NORTH), WheelEntry.WALL_CHARGE);
                })
                .thenIdle(80)
                .thenExecute(() -> {
                    try {
                        heard.addAll(SpeechLog.take(c));
                        List<LineSpoken> none = heard.stream().filter(l -> l.event().equals(Lines.NO_ITEM)).toList();
                        h.assertTrue(none.size() == 1 && key(none.getFirst().fills().get("item")).equals("apoc_companion.squad.item.c4"),
                                "not said that C4 is wanted: " + heard.stream().map(LineSpoken::event).toList());
                        h.assertTrue(!(h.getLevel().getBlockState(h.absolutePos(new BlockPos(23, 0, 19))).getBlock() instanceof C2ChargeBlock), "a C2 was stuck on stone");
                        h.assertTrue(CombatGameTests.carried(c[1], Ordnance.C2_CHARGE.get()) == 1, "her C2 is gone");
                    } finally {
                        leave(owner);
                        discard(c);
                    }
                })
                .thenSucceed();
    }

    /** Stone, and a C4: stuck on at the middle of the hole it blows, all backed off out of its reach and sight; none hurt; in. */
    @GameTest(template = FIELD, batch = "breach", timeoutTicks = 1400)
    public static void stoneBlownInWithC4HurtsNone(GameTestHelper h) {
        room(h);
        BlockPos stone = new BlockPos(23, 1, 20);
        ServerPlayer owner = player(h, 20.5, 6.5, 0);
        CompanionEntity[] c = three(h, owner);
        give(c[1], new ItemStack(Ordnance.C4_CHARGE.get()), new ItemStack(Ordnance.M57_DETONATOR.get()));
        float[] health = new float[4];
        h.startSequence()
                .thenIdle(20)
                .thenExecute(() -> Squads.wheel(owner, block(h, stone, Direction.NORTH), WheelEntry.WALL_CHARGE))
                .thenWaitUntil(() -> waitPhase(h, owner, Breach.Phase.READY, c))
                .thenExecute(() -> {
                    Breach b = breach(h, owner);
                    h.assertTrue(b.c4() && h.absolutePos(new BlockPos(23, 1, 19)).equals(b.charge()), "not a C4 at the hole's middle: " + b.charge());
                    h.assertTrue(h.getLevel().getBlockState(b.charge()).getBlock() instanceof C4ChargeBlock, "no C4 on the wall");
                    for (int i = 0; i < 3; i++) health[i] = c[i].getHealth();
                    health[3] = owner.getHealth();
                    Squads.ping(owner, block(h, stone, Direction.NORTH));
                })
                .thenWaitUntil(() -> h.assertTrue(h.getBlockState(new BlockPos(23, 0, 20)).isAir() && h.getBlockState(stone).isAir(), "no hole"))
                .thenExecute(() -> {
                    for (int i = 0; i < 3; i++) h.assertTrue(c[i].getHealth() >= health[i], "the blast hurt one of them: " + c[i].body().describe());
                    h.assertTrue(owner.getHealth() >= health[3], "the blast hurt him");
                })
                .thenWaitUntil(() -> h.assertTrue(inside(h, c[0]), "they did not go in: " + bodies(h, owner, c)))
                .thenExecute(() -> {
                    leave(owner);
                    discard(c);
                })
                .thenSucceed();
    }

    // --- the room

    /**
     * Past the cap: a wall with a door across the field, the field open round it; the fill takes it for a hall, and they
     * go in only so far.
     */
    @GameTest(template = FIELD, batch = "breach", timeoutTicks = 900)
    public static void aHallPastTheCapIsAPushOnly(GameTestHelper h) {
        wall(h, 10, 20, 30, 20, 3);
        door(h, DOOR, Blocks.OAK_DOOR);
        ServerPlayer owner = player(h, 20.5, 12.5, 0);
        CompanionEntity[] c = three(h, owner);
        h.startSequence()
                .thenIdle(20)
                .thenExecute(() -> wheel(h, owner, WheelEntry.GO))
                .thenWaitUntil(() -> waitPhase(h, owner, Breach.Phase.IN, c))
                .thenIdle(20)
                .thenExecute(() -> {
                    try {
                        Breach b = breach(h, owner);
                        h.assertTrue(b.room() != null && b.room().hall(), "not a hall: " + (b.room() == null ? null : b.room().size()));
                        Vec3 door = middle(h);
                        for (CompanionEntity her : c) {
                            h.assertTrue(her.getZ() > door.z + 0.5, "she did not go in: " + her.body().describe());
                            h.assertTrue(her.position().distanceTo(door) <= Room.HALL_ALONG + 1.5, "she went further than a push: " + her.position().distanceTo(door));
                        }
                    } finally {
                        leave(owner);
                        discard(c);
                    }
                })
                .thenSucceed();
    }

    /**
     * The room behind the door, found in the world: its floor, its second door (an opening, east), no hall; kept; found
     * again once a block of its wall is broken (a gap one wide: another opening).
     */
    @GameTest(template = FIELD, batch = "breach", timeoutTicks = 200)
    public static void theRoomWithTwoDoorsIsFoundAndFoundAgain(GameTestHelper h) {
        room(h);
        door(h, new BlockPos(26, 0, 25), Blocks.SPRUCE_DOOR);
        BlockPos door = h.absolutePos(DOOR);
        Room[] found = {null};
        h.startSequence()
                .thenExecute(() -> Rooms.get(h.getLevel(), door, Direction.NORTH))
                .thenWaitUntil(() -> {
                    found[0] = Rooms.get(h.getLevel(), door, Direction.NORTH);
                    h.assertTrue(found[0] != null, "not found yet");
                })
                .thenExecute(() -> {
                    Room r = found[0];
                    h.assertTrue(r.size() == 99 && !r.hall(), "not the room: " + r.size());
                    h.assertTrue(r.openings().size() == 1 && r.openings().getFirst().door() && r.openings().getFirst().pos().equals(h.absolutePos(new BlockPos(26, 0, 25)))
                            && r.openings().getFirst().way() == Direction.EAST, "not its second door: " + r.openings());
                    h.assertTrue(Rooms.cached(h.getLevel(), door, Direction.NORTH), "not kept");
                    h.setBlock(new BlockPos(14, 0, 25), Blocks.AIR);
                    h.setBlock(new BlockPos(14, 1, 25), Blocks.AIR);
                    h.assertTrue(!Rooms.cached(h.getLevel(), door, Direction.NORTH), "kept after its wall was broken");
                    Rooms.get(h.getLevel(), door, Direction.NORTH);
                })
                .thenWaitUntil(() -> {
                    Room r = Rooms.get(h.getLevel(), door, Direction.NORTH);
                    h.assertTrue(r != null && r.openings().size() == 2, "not found again with the gap: " + (r == null ? null : r.openings()));
                })
                .thenSucceed();
    }

    /** One of three off duty takes no part: the stack is the other two. */
    @GameTest(template = FIELD, batch = "breach", timeoutTicks = 600)
    public static void oneOffDutyTakesNoPart(GameTestHelper h) {
        room(h);
        ServerPlayer owner = player(h, 20.5, 12.5, 0);
        CompanionEntity[] c = three(h, owner);
        Hires hires = Hires.of(h.getLevel().getServer());
        hires.note(c[2].getUUID(), owner.getUUID(), "gametest");
        hires.setOnDuty(c[2].getUUID(), false);
        Vec3 was = c[2].position();
        h.startSequence()
                .thenIdle(20)
                .thenExecute(() -> wheel(h, owner, WheelEntry.OPEN_GO))
                .thenWaitUntil(() -> waitPhase(h, owner, Breach.Phase.READY, c[0], c[1]))
                .thenExecute(() -> {
                    try {
                        Breach b = breach(h, owner);
                        h.assertTrue(b.in().size() == 2 && !b.in().contains(c[2].getUUID()) && b.place(c[2].getUUID()) == null, "the one off duty is in the stack");
                        h.assertTrue(c[2].position().distanceTo(was) < 2, "the one off duty went to the door");
                    } finally {
                        hires.forget(c[2].getUUID());
                        leave(owner);
                        discard(c);
                    }
                })
                .thenSucceed();
    }

    static AABB area(GameTestHelper h) {
        return new AABB(h.absolutePos(BlockPos.ZERO)).inflate(64);
    }
}

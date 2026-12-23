package dev.apoc.companion.gametest;

import static dev.apoc.companion.gametest.CasualtyGameTests.said;
import static dev.apoc.companion.gametest.CasualtyGameTests.what;
import static dev.apoc.companion.gametest.Squaddies.FIELD;
import static dev.apoc.companion.gametest.Squaddies.at;
import static dev.apoc.companion.gametest.Squaddies.companion;
import static dev.apoc.companion.gametest.Squaddies.discard;
import static dev.apoc.companion.gametest.Squaddies.face;
import static dev.apoc.companion.gametest.Squaddies.job;
import static dev.apoc.companion.gametest.Squaddies.leave;
import static dev.apoc.companion.gametest.Squaddies.now;
import static dev.apoc.companion.gametest.Squaddies.player;
import static dev.apoc.companion.gametest.Squaddies.sky;
import static dev.apoc.companion.gametest.Squaddies.wall;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.Carried;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Lines;
import dev.apoc.companion.brain.Job;
import dev.apoc.companion.brain.WeaponClass;
import dev.apoc.companion.recruit.Recruiting;
import dev.apoc.companion.speech.LineSpoken;
import dev.apoc.companion.squad.Order;
import dev.apoc.companion.squad.OrderKind;
import dev.apoc.companion.squad.Orders;
import dev.apoc.companion.squad.Resupply;
import dev.apoc.companion.squad.Squads;
import dev.apoc.companion.squad.Target;
import dev.apoc.companion.squad.WheelEntry;
import dev.apoc.gear.GearConfig;
import dev.apoc.lib.service.SupplyPod;
import dev.apoc.mobs.entity.Infected;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Sent to a landed supply pod (design doc: companions, 领取补给): how they get there and back, what puts the errand off or
 * ends it, who says what, and how the things are divided. The pod is {@link TestSupplyPod}'s; {@link ResupplyGameTests}
 * has raid's own.
 */
@GameTestHolder(ApocCompanion.MODID)
@PrefixGameTestTemplate(false)
public final class SupplyTripGameTests {
    private SupplyTripGameTests() {}

    private static void clean(GameTestHelper h) {
        CombatGameTests.clean(h);
        RecruitGameTests.noHires(h);
        TestMedical.DOWN.clear();
        TestMedical.HURT.clear();
        TestMedical.DISABLED.clear();
    }

    private static CompanionEntity hired(GameTestHelper h, double x, double z, ServerPlayer owner, String character) {
        CompanionEntity her = companion(h, x, z, owner, character, WeaponClass.RIFLE);
        Recruiting.join(her, owner.getUUID());
        return her;
    }

    private static int has(CompanionEntity her, Item item) {
        return Carried.count(her, new ItemStack(item));
    }

    private static boolean going(CompanionEntity her) {
        return job(her) != null && job(her).kind() == Job.Kind.RESUPPLY;
    }

    private static void end(GameTestHelper h, ServerPlayer owner, Entity... all) {
        leave(owner);
        discard(all);
        clean(h);
    }

    /**
     * Gun in hand, he has been looking at the pod for a while from 18 blocks off: his line of fire takes in the pod and
     * every place by it. The two he sends go straight there all the same, and are back with their things in no time.
     */
    @GameTest(template = FIELD, batch = "supply_armed", timeoutTicks = 500)
    public static void theyGoThoughHeWatchesThePodGunInHand(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = player(h, 20.5, 4.5, 0);
        owner.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, TestWeapons.of(WeaponClass.RIFLE));
        CompanionEntity a = hired(h, 17.5, 3.5, owner, "gametest/assault"), b = hired(h, 23.5, 3.5, owner, "gametest/support");
        Entity pod = TestSupplyPod.put(h, 20.5, 22.5, List.of(owner, a, b), new ItemStack(Items.BREAD, 3));
        h.onEachTick(() -> face(owner, pod.position()));
        h.startSequence()
                .thenIdle(60)
                .thenExecute(() -> {
                    Squads.ping(owner, at(pod));
                    h.assertTrue(TestSupplyPod.due(pod, a) == 1 && TestSupplyPod.due(pod, b) == 1, "not one loaf set aside for each");
                })
                .thenWaitUntil(() -> h.assertTrue(has(a, Items.BREAD) == 1 && has(b, Items.BREAD) == 1, "not fetched: " + a.body().describe() + " / " + b.body().describe()))
                .thenWaitUntil(() -> h.assertTrue(job(a).kind() == Job.Kind.FORMATION && job(b).kind() == Job.Kind.FORMATION, "not back at following him: " + what(a, b)))
                .thenExecute(() -> end(h, owner, a, b, pod))
                .thenSucceed();
    }

    /** An enemy turns up on her way: she fights, and fetches nothing; it is gone, and she goes on by herself. */
    @GameTest(template = FIELD, batch = "supply_fight", timeoutTicks = 1200)
    public static void aFightPutsItOff(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = player(h, 20.5, 3.5, 0);
        CompanionEntity her = hired(h, 18.5, 3.5, owner, "gametest/assault");
        Entity pod = TestSupplyPod.put(h, 20.5, 30.5, List.of(owner, her), new ItemStack(Items.BREAD, 2));
        Infected[] enemy = {null};
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> Squads.ping(owner, at(pod)))
                .thenWaitUntil(() -> h.assertTrue(going(her) && her.getZ() > h.absoluteVec(new Vec3(0, 0, 6.5)).z, "not on her way: " + what(her)))
                .thenExecute(() -> enemy[0] = CombatGameTests.standing(h, 20.5, 26.5))
                .thenWaitUntil(() -> h.assertTrue(job(her).kind() == Job.Kind.FIGHT, "she does not fight: " + what(her)))
                .thenExecuteFor(80, () -> h.assertTrue(!going(her) && has(her, Items.BREAD) == 0, "off to the pod in a fight: " + what(her)))
                .thenExecute(() -> enemy[0].discard())
                .thenWaitUntil(() -> h.assertTrue(has(her, Items.BREAD) == 1, "she did not go on: " + what(her) + her.body().describe()))
                .thenExecute(() -> end(h, owner, her, pod))
                .thenSucceed();
    }

    /**
     * The errand is over once the pod is gone, once no way leads to it, and after a minute on her way, a fight not counting;
     * her order to follow stands.
     */
    @GameTest(template = FIELD, batch = "supply_over", timeoutTicks = 900)
    public static void itIsOverWithoutAPodAWayOrTime(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = player(h, 20.5, 4.5, 0);
        CompanionEntity her = hired(h, 18.5, 4.5, owner, "gametest/assault");
        Orders orders = Squads.orders(owner);
        Entity first = TestSupplyPod.put(h, 20.5, 34.5, List.of(owner, her), new ItemStack(Items.BREAD, 2));
        Entity second = TestSupplyPod.put(h, 20.5, 20.5, List.of(owner, her), new ItemStack(Items.BREAD, 2));
        for (int[] w : new int[][] {{16, 16, 24, 16}, {16, 24, 24, 24}, {16, 16, 16, 24}, {24, 16, 24, 24}}) wall(h, w[0], w[1], w[2], w[3], 3);
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> Squads.ping(owner, at(first)))
                .thenWaitUntil(() -> h.assertTrue(going(her), "not on her way: " + what(her)))
                .thenExecute(() -> {
                    for (int t = 20; t <= 2000; t += 20) orders.supplies().job(owner, her, now(h) + t, true);
                    for (int t = 2020; t <= 3000; t += 20) h.assertTrue(orders.supplies().job(owner, her, now(h) + t, false) != null, "given up before a minute is over: " + t);
                    first.discard();
                })
                .thenWaitUntil(() -> h.assertTrue(!going(her) && !orders.supplies().going(her.getUUID()), "still off to a pod that is gone"))
                .thenExecute(() -> {
                    Squads.ping(owner, at(second));
                    h.assertTrue(orders.supplies().going(her.getUUID()), "not sent to the second");
                })
                .thenWaitUntil(() -> h.assertTrue(!orders.supplies().going(her.getUUID()), "still trying to get through a wall: " + her.body().describe()))
                .thenExecute(() -> {
                    h.assertTrue(has(her, Items.BREAD) == 0 && TestSupplyPod.due(second, her) == 1, "her share is not left for her");
                    Squads.ping(owner, at(second));
                    for (int t = 20; t < 1200; t += 20) h.assertTrue(orders.supplies().job(owner, her, now(h) + t, false) != null, "given up too soon: " + t);
                    h.assertTrue(orders.supplies().job(owner, her, now(h) + 1200, false) == null && !orders.supplies().going(her.getUUID()), "not given up after a minute");
                    h.assertTrue(orders.standing(her.getUUID()).kind() == OrderKind.FOLLOW, "her order to follow is gone");
                    end(h, owner, her, second);
                })
                .thenSucceed();
    }

    /**
     * Another order ends it: to be somewhere, to help someone up, to lie down; whom to shoot first does not. And it ends one
     * to lie down that she has not carried out yet.
     */
    @GameTest(template = FIELD, batch = "supply_orders", timeoutTicks = 200)
    public static void whichOrdersEndIt(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = player(h, 20.5, 4.5, 0);
        CompanionEntity her = hired(h, 18.5, 4.5, owner, "gametest/assault"), other = hired(h, 22.5, 4.5, owner, "gametest/support");
        UUID id = her.getUUID();
        Entity pod = TestSupplyPod.put(h, 20.5, 24.5, List.of(owner, her, other), new ItemStack(Items.BREAD, 3));
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    Orders orders = Squads.orders(owner);
                    Target something = new Target(other.position(), null, null, other.getUUID()), bed = Target.at(her.position());
                    for (Order later : List.of(new Order(OrderKind.HOLD, null, null, now(h)), new Order(OrderKind.HELP_UP, something, id, now(h)), new Order(OrderKind.LIE_DOWN, bed, id, now(h)))) {
                        Squads.ping(owner, at(pod));
                        h.assertTrue(orders.supplies().going(id) && orders.supplies().going(other.getUUID()), "not both sent before " + later.kind());
                        h.assertTrue(orders.bed(id) == null, "sent to the pod, she is still to lie down");
                        orders.give(new Order(OrderKind.FOCUS_FIRE, something, null, now(h)));
                        h.assertTrue(orders.supplies().going(id), "whom to shoot first ended it");
                        orders.give(later);
                        h.assertFalse(orders.supplies().going(id), later.kind() + " did not end it");
                        h.assertTrue(orders.supplies().going(other.getUUID()) == (later.to() != null), later.kind() + " to " + later.to() + " and the other");
                    }
                    Squads.ping(owner, at(pod));
                    h.assertTrue(orders.supplies().going(id) && orders.bed(id) == null, "sent to the pod, she is still to lie down");
                    end(h, owner, her, other, pod);
                })
                .thenSucceed();
    }

    /**
     * Two are sent and a third, who has no share, holds where she is: one of the two says so, they do not set off at the same
     * moment, and the one who holds goes on watching the way she did, though he has walked to the other side of her.
     */
    @GameTest(template = FIELD, batch = "supply_answer", timeoutTicks = 400)
    public static void thoseWhoGoAnswerAndTheOneWhoHoldsKeepsHerWatch(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = player(h, 20.5, 6.5, 0);
        CompanionEntity a = hired(h, 17.5, 10.5, owner, "gametest/assault"), b = hired(h, 23.5, 10.5, owner, "gametest/support"), stays = hired(h, 20.5, 10.5, owner, "kotoba");
        Entity pod = TestSupplyPod.put(h, 8.5, 20.5, List.of(owner, a, b), new ItemStack(Items.BREAD, 3));
        List<LineSpoken> said = new ArrayList<>();
        long[] left = {0, 0};
        float[] watch = {0};
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> Squads.wheel(owner, sky(), WheelEntry.HOLD_HERE))
                .thenIdle(60)
                .thenExecute(() -> {
                    h.assertTrue(job(stays).kind() == Job.Kind.HOLD, "she does not hold: " + what(stays));
                    watch[0] = job(stays).yaw();
                    Vec3 over = h.absoluteVec(new Vec3(20.5, 0, 20.5));
                    owner.teleportTo(over.x, over.y, over.z);
                    face(owner, pod.position());
                    SpeechLog.forget(a, b, stays);
                    Squads.ping(owner, at(pod));
                })
                .thenExecuteFor(60, () -> {
                    said.addAll(SpeechLog.take(a, b, stays));
                    CompanionEntity[] both = {a, b};
                    for (int i = 0; i < 2; i++) {
                        var assigned = Squaddies.assignment(both[i]);
                        if (left[i] == 0 && assigned.now(now(h)).kind() == Job.Kind.RESUPPLY) left[i] = now(h);
                    }
                })
                .thenExecute(() -> {
                    h.assertTrue(left[0] > 0 && left[1] > 0 && Math.abs(left[0] - left[1]) >= 2, "they left at " + left[0] + " and " + left[1]);
                    h.assertTrue(said(said, stays, Lines.ACK_MOVE) == null, "the one who stays said she goes");
                    h.assertTrue(said(said, a, Lines.ACK_MOVE) != null ^ said(said, b, Lines.ACK_MOVE) != null, "not one of the two said so: " + CasualtyGameTests.events(said));
                    h.assertTrue(job(stays).kind() == Job.Kind.HOLD && Math.abs(net.minecraft.util.Mth.wrapDegrees(job(stays).yaw() - watch[0])) < 1, "she turned from " + watch[0] + " to " + job(stays).yaw());
                    end(h, owner, a, b, stays, pod);
                })
                .thenSucceed();
    }

    /** One is down as the pod is shared out: her share waits for her, and once she is up she is sent for it. */
    @GameTest(template = FIELD, batch = "supply_down", timeoutTicks = 600)
    public static void oneWhoIsDownKeepsHerShare(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = player(h, 20.5, 4.5, 0);
        CompanionEntity down = hired(h, 18.5, 6.5, owner, "gametest/assault"), other = hired(h, 22.5, 6.5, owner, "gametest/support");
        Entity pod = TestSupplyPod.put(h, 20.5, 16.5, List.of(owner, down, other), new ItemStack(Items.BREAD, 3));
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    TestMedical.DOWN.add(down);
                    Squads.ping(owner, at(pod));
                    Orders orders = Squads.orders(owner);
                    h.assertTrue(orders.supplies().going(other.getUUID()) && !orders.supplies().going(down.getUUID()), "the one down was sent, or the other was not");
                    h.assertTrue(TestSupplyPod.due(pod, down) == 1, "no share for the one who is down");
                    TestMedical.DOWN.remove(down);
                    orders.select(down.getUUID());
                    Squads.ping(owner, at(pod));
                })
                .thenWaitUntil(() -> h.assertTrue(has(down, Items.BREAD) == 1 && has(other, Items.BREAD) == 1, "not fetched: " + what(down, other)))
                .thenExecute(() -> end(h, owner, down, other, pod))
                .thenSucceed();
    }

    /** One who lies in a bed awake gets up and goes, as for any other order to her. */
    @GameTest(template = FIELD, batch = "supply_bed", timeoutTicks = 900)
    public static void outOfABedForIt(GameTestHelper h) {
        clean(h);
        BlockPos surgery = new BlockPos(20, 0, 12);
        h.setBlock(surgery, TestMedical.SURGERY_BED.defaultBlockState().setValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING, Direction.SOUTH));
        ServerPlayer owner = player(h, 20.5, 4.5, 0);
        CompanionEntity her = hired(h, 18.5, 6.5, owner, "gametest/assault");
        TestMedical.DISABLED.add(her);
        Entity pod = TestSupplyPod.put(h, 10.5, 16.5, List.of(owner, her), new ItemStack(Items.BREAD, 2));
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    Squads.orders(owner).select(her.getUUID());
                    Squads.ping(owner, Squaddies.block(h, surgery, Direction.UP));
                })
                .thenWaitUntil(() -> h.assertTrue(her.lyingAwake(), "she does not lie down: " + what(her)))
                .thenIdle(10)
                .thenExecute(() -> Squads.ping(owner, at(pod)))
                .thenWaitUntil(() -> h.assertTrue(her.bed() == null && has(her, Items.BREAD) == 1, "not fetched: " + what(her) + her.body().describe()))
                .thenExecute(() -> end(h, owner, her, pod))
                .thenSucceed();
    }

    /** Lying awake in a bed with nothing for her in the pod, she lies on as another is sent there. */
    @GameTest(template = FIELD, batch = "supply_bed_on", timeoutTicks = 900)
    public static void oneWithNothingThereLiesOn(GameTestHelper h) {
        clean(h);
        BlockPos surgery = new BlockPos(20, 0, 12);
        h.setBlock(surgery, TestMedical.SURGERY_BED.defaultBlockState().setValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING, Direction.SOUTH));
        ServerPlayer owner = player(h, 20.5, 4.5, 0);
        CompanionEntity lies = hired(h, 18.5, 6.5, owner, "gametest/assault"), goes = hired(h, 22.5, 6.5, owner, "gametest/support");
        TestMedical.DISABLED.add(lies);
        Entity pod = TestSupplyPod.put(h, 10.5, 16.5, List.of(owner, goes), new ItemStack(Items.BREAD, 2));
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    Squads.orders(owner).select(lies.getUUID());
                    Squads.ping(owner, Squaddies.block(h, surgery, Direction.UP));
                    Squads.orders(owner).select(null);
                })
                .thenWaitUntil(() -> h.assertTrue(lies.lyingAwake(), "she does not lie down: " + what(lies)))
                .thenIdle(10)
                .thenExecute(() -> Squads.ping(owner, at(pod)))
                .thenWaitUntil(() -> {
                    h.assertTrue(lies.lyingAwake() && lies.bed() != null, "she got up, with nothing there for her");
                    h.assertTrue(has(goes, Items.BREAD) == 1, "the other has not fetched hers: " + what(goes));
                })
                .thenExecute(() -> {
                    h.assertTrue(lies.lyingAwake() && lies.bed() != null, "she got up, with nothing there for her");
                    end(h, owner, lies, goes, pod);
                })
                .thenSucceed();
    }

    /** A pod that has nothing for them does not call back those on their way to another, nor does the same pod pinged again. */
    @GameTest(template = FIELD, batch = "supply_two", timeoutTicks = 200)
    public static void anEmptyPodCallsNobodyBack(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = player(h, 20.5, 4.5, 0);
        CompanionEntity her = hired(h, 18.5, 4.5, owner, "gametest/assault");
        Entity full = TestSupplyPod.put(h, 20.5, 30.5, List.of(owner, her), new ItemStack(Items.BREAD, 2)), empty = TestSupplyPod.put(h, 10.5, 20.5, List.of(owner, her));
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    Squads.ping(owner, at(full));
                    Squads.ping(owner, at(empty));
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    h.assertTrue(going(her) && full.getUUID().equals(job(her).about()), "called back: " + what(her));
                    String key = job(her).key();
                    Squads.ping(owner, at(full));
                    var still = Squads.orders(owner).supplies().job(owner, her, now(h), false);
                    h.assertTrue(still != null && still.key().equals(key), "pinged again, it is another errand");
                    end(h, owner, her, full, empty);
                })
                .thenSucceed();
    }

    // --- how it is divided

    private static int part(List<SupplyPod.Portion> plan, int index, Entity who) {
        return plan.stream().filter(p -> p.index() == index && p.recipient().equals(who.getUUID())).mapToInt(SupplyPod.Portion::amount).sum();
    }

    /**
     * One each of what is for all of them while there is enough; to the one who has none before the one who has, a used one
     * being one she has; none to one whose bags are full, a player's locked slots being no room of his. What nobody has room
     * for stays.
     */
    @GameTest(template = FIELD, batch = "supply_shares", timeoutTicks = 100)
    public static void toWhoHasLeastAndHasRoom(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = player(h, 20.5, 4.5, 0);
        CompanionEntity a = hired(h, 18.5, 6.5, owner, "gametest/support"), b = hired(h, 22.5, 6.5, owner, "gametest/support");
        List<Entity> all = List.of(owner, a, b);
        try {
            var plan = Resupply.divide(owner, TestSupplyPod.offers(all, new ItemStack(Items.BREAD, 3)));
            h.assertTrue(part(plan, 0, owner) == 1 && part(plan, 0, a) == 1 && part(plan, 0, b) == 1, "a loaf each: " + plan);

            owner.getInventory().add(new ItemStack(Items.FLINT, 5));
            Carried.put(a, new ItemStack(Items.FLINT, 5));
            plan = Resupply.divide(owner, TestSupplyPod.offers(all, new ItemStack(Items.FLINT, 5)));
            h.assertTrue(part(plan, 0, b) == 5, "they are not for the one who has none: " + plan);

            ItemStack used = new ItemStack(Items.SHEARS);
            used.setDamageValue(100);
            owner.getInventory().add(used.copy());
            Carried.put(b, used.copy());
            plan = Resupply.divide(owner, TestSupplyPod.offers(all, new ItemStack(Items.SHEARS)));
            h.assertTrue(part(plan, 0, a) == 1, "a used pair does not count: " + plan);

            for (int i = 0; i < 36; i++) owner.getInventory().setItem(i, i < 18 ? new ItemStack(Items.COBBLESTONE, 64) : ItemStack.EMPTY);
            for (CompanionEntity one : List.of(a, b)) while (Carried.put(one, new ItemStack(Items.COBBLESTONE, 64)).isEmpty()) {}
            int was = GearConfig.openRows(1);
            try {
                plan = Resupply.divide(owner, TestSupplyPod.offers(all, new ItemStack(Items.CLAY_BALL, 3)));
                h.assertTrue(plan.isEmpty(), "promised room there is not: " + plan);
            } finally {
                GearConfig.openRows(was);
            }
            plan = Resupply.divide(owner, TestSupplyPod.offers(all, new ItemStack(Items.CLAY_BALL, 3)));
            h.assertTrue(part(plan, 0, owner) == 3, "his own slots are no room, unlocked: " + plan);
        } finally {
            end(h, owner, a, b);
        }
        h.succeed();
    }

    private static double need(LivingEntity who, SupplyPod.Kind kind, String item) {
        return Resupply.need(who, kind, ResourceLocation.parse(item));
    }

    /**
     * More to those who need it more: food to a hungry player, medicine to the wounded and the medic, things to throw to the
     * assault and the breacher, the armour kit by the wear of the armour it mends (not of vanilla's, which it does not), oil
     * by that of the gun in hand.
     */
    @GameTest(template = FIELD, batch = "supply_need", timeoutTicks = 100)
    public static void moreToWhoNeedsItMore(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = player(h, 20.5, 4.5, 0);
        CompanionEntity support = hired(h, 18.5, 6.5, owner, "gametest/support"), medic = hired(h, 22.5, 6.5, owner, "kotoba");
        CompanionEntity assault = hired(h, 16.5, 6.5, owner, "gametest/assault"), breacher = hired(h, 24.5, 6.5, owner, "gametest/breacher");
        try {
            SupplyPod.Kind own = SupplyPod.Kind.PERSONAL, shared = SupplyPod.Kind.SHARED;
            owner.getFoodData().setFoodLevel(20);
            h.assertTrue(need(owner, own, "apoc_raid:ration_can") == need(support, own, "apoc_raid:ration_can"), "full, he needs more food than she");
            owner.getFoodData().setFoodLevel(5);
            h.assertTrue(need(owner, own, "apoc_raid:ration_can") > need(support, own, "apoc_raid:ration_can"), "hungry, he needs no more food");

            String bandage = "apoc_medical:bandage", grenade = "apoc_gear:m67_grenade", kit = "apoc_guns:armor_repair_kit", oil = "apoc_raid:gun_oil";
            h.assertTrue(need(medic, shared, bandage) > need(support, shared, bandage), "the medic needs no more of it");
            support.setHealth(support.getMaxHealth() * 0.4f);
            h.assertTrue(need(support, shared, bandage) > need(medic, shared, bandage), "the badly wounded one needs no more of it than the medic");
            h.assertTrue(need(assault, shared, grenade) > need(medic, shared, grenade) && need(breacher, shared, grenade) == need(assault, shared, grenade), "who throws");

            support.setItemSlot(EquipmentSlot.CHEST, TestGunWear.worn(new ItemStack(Items.LEATHER_CHESTPLATE), 0.9, 1));
            assault.setItemSlot(EquipmentSlot.CHEST, TestGunWear.worn(new ItemStack(Items.LEATHER_CHESTPLATE), 0.2, 1));
            ItemStack iron = new ItemStack(Items.IRON_CHESTPLATE);
            iron.setDamageValue(iron.getMaxDamage() - 1);
            breacher.setItemSlot(EquipmentSlot.CHEST, iron);
            h.assertTrue(need(assault, shared, kit) > need(support, shared, kit) && need(support, shared, kit) > need(breacher, shared, kit) && need(breacher, shared, kit) == 1,
                    "the armour kit: " + need(assault, shared, kit) + ", " + need(support, shared, kit) + ", " + need(breacher, shared, kit));

            TestGunWear.worn(medic.getMainHandItem(), 0.3, 1);
            h.assertTrue(need(medic, shared, oil) > need(assault, shared, oil), "the oil is not for the worn gun");
            h.assertTrue(need(medic, SupplyPod.Kind.AMMO, bandage) == 1, "ammunition goes by need");
        } finally {
            end(h, owner, support, medic, assault, breacher);
        }
        h.succeed();
    }
}

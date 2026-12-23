package dev.apoc.companion.gametest;

import dev.apoc.companion.Carried;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.brain.Job;
import dev.apoc.companion.brain.WeaponClass;
import dev.apoc.companion.recruit.Hires;
import dev.apoc.companion.squad.OrderKind;
import dev.apoc.companion.squad.PingKind;
import dev.apoc.companion.squad.Squads;
import dev.apoc.companion.squad.WheelEntry;
import dev.apoc.lib.service.SupplyPod;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Cross-mod check with a real kit, landed pod and live backpacks. */
@PrefixGameTestTemplate(false)
public final class ResupplyGameTests {
    private ResupplyGameTests() {}

    private static int count(CompanionEntity her, Item item) {
        var bag = Carried.of(her);
        int n = 0;
        for (int slot = 0; slot < bag.getSlots(); slot++) if (bag.getStackInSlot(slot).is(item)) n += bag.getStackInSlot(slot).getCount();
        return n;
    }

    @GameTest(templateNamespace = CompatTests.NAMESPACE, template = Squaddies.FIELD, batch = "pod_trip", skyAccess = true, timeoutTicks = 2000)
    public static void markAnArkPodAndComeBack(GameTestHelper h) {
        var owner = Squaddies.player(h, 20.5, 20.5, 0);
        var level = h.getLevel();
        var medic = Squaddies.companion(h, 18.5, 18.5, owner, "kotoba", WeaponClass.RIFLE);
        var support = Squaddies.companion(h, 22.5, 18.5, owner, "senryou", WeaponClass.RIFLE);
        var hires = Hires.of(level.getServer());
        hires.note(medic.getUUID(), owner.getUUID(), "kotoba");
        hires.note(support.getUUID(), owner.getUUID(), Hires.SENRYOU);
        Item frag = BuiltInRegistries.ITEM.get(ResourceLocation.parse("apoc_gear:m67_grenade"));
        var extra = frag.getDefaultInstance();
        extra.setCount(4);
        owner.getInventory().add(extra.copy());
        Carried.put(medic, extra.copy());
        int initial = count(medic, frag);
        h.assertTrue(initial >= 3 && owner.getInventory().countItem(frag) >= 3, "test needs well-stocked player and medic");
        var orders = Squads.orders(owner);
        var api = SupplyPod.get();
        Item food = BuiltInRegistries.ITEM.get(ResourceLocation.parse("apoc_raid:ration_can"));
        Entity[] target = new Entity[1];
        boolean[] walked = new boolean[1];
        int[] frags = new int[1];
        h.onEachTick(() -> {
            if (Squaddies.job(medic) != null && Squaddies.job(medic).kind() == Job.Kind.RESUPPLY) walked[0] = true;
        });
        h.startSequence().thenIdle(10)
                .thenExecute(() -> level.getServer().getCommands().performPrefixedCommand(
                        owner.createCommandSourceStack().withPermission(2), "apoc_raid supply ark apoc_raid:green"))
                .thenWaitUntil(() -> {
                    target[0] = level.getEntities(owner, owner.getBoundingBox().inflate(24), api::landed).stream().findFirst().orElse(null);
                    h.assertTrue(target[0] != null, "no landed ark pod");
                }).thenExecute(() -> {
                    Entity pod = target[0];
                    frags[0] = api.offers(owner, pod).stream().filter(o -> o.sample().is(frag)).mapToInt(SupplyPod.Offer::amount).sum();
                    h.assertTrue(frags[0] > 0, "no frag grenades in the supply kit");
                    Vec3 by = h.absoluteVec(new Vec3(20.5, 0, pod.getZ() > owner.getZ() ? 3.5 : 36.5));
                    owner.teleportTo(by.x, by.y, by.z);
                    medic.teleportTo(by.x - 2, by.y, by.z);
                    support.teleportTo(by.x + 2, by.y, by.z);
                    h.assertTrue(owner.hasLineOfSight(pod), "owner cannot see pod " + owner.position() + " to " + pod.position());
                    h.assertTrue(Squads.recipients(owner).size() == 2, "no recipients " + Squads.recipients(owner).size());
                    Squads.wheel(owner, Squaddies.at(pod), WheelEntry.MARK);
                    h.assertTrue(orders.ping(level.getGameTime()).kind() == PingKind.SUPPLY
                            && orders.ping(level.getGameTime()).order() == null, "mark-only gave an order");
                    orders.select(medic.getUUID());
                    Squads.wheel(owner, Squaddies.at(pod), WheelEntry.RESUPPLY);
                    long now = level.getGameTime();
                    h.assertTrue(orders.supplies().job(owner, medic, now, false) != null
                            && orders.supplies().job(owner, support, now, false) == null, "selection ignored");
                    h.assertTrue(orders.supplies().job(owner, medic, now, true) == null, "supply took priority over combat");
                    Squads.wheel(owner, Squaddies.sky(), WheelEntry.FOLLOW);
                    h.assertTrue(orders.supplies().job(owner, medic, now, false) == null, "later order did not cancel pickup");
                    orders.select(null);
                    Squads.ping(owner, Squaddies.at(pod));
                    h.assertTrue(orders.ping(level.getGameTime()).order() == OrderKind.RESUPPLY, "pod tap failed, pod=" + pod.position() + " offers=" + api.offers(owner, pod) + " member=" + medic.body().describe());
                    h.assertTrue(count(medic, food) + count(support, food) == 0, "remote transfer");
                }).thenWaitUntil(() -> h.assertTrue(count(medic, food) == 1 && count(support, food) == 1,
                        "missing rations: " + medic.body().describe() + " / " + support.body().describe()))
                .thenWaitUntil(() -> h.assertTrue(medic.distanceTo(owner) < 9 && support.distanceTo(owner) < 9, "did not return"))
                .thenExecute(() -> {
                    try {
                        h.assertTrue(walked[0] && orders.standing(medic.getUUID()).kind() == OrderKind.FOLLOW, "lost the follow order");
                        h.assertTrue(count(medic, Items.ARROW) + count(support, Items.ARROW) > 32, "no matching supplied rounds");
                        h.assertTrue(count(medic, frag) == initial && count(support, frag) == frags[0], "did not prioritise the member without grenades");
                        h.assertTrue(owner.getInventory().countItem(food) == 0, "delivered food to the player remotely");
                        h.assertTrue(api.offers(owner, target[0]).isEmpty(), "a repeated ping could take another share");
                    } finally {
                        hires.forget(medic.getUUID());
                        hires.forget(support.getUUID());
                        Squaddies.leave(owner);
                        Squaddies.discard(medic, support, target[0]);
                    }
                }).thenSucceed();
    }
}

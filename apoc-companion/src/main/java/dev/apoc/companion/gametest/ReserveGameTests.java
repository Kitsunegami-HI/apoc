package dev.apoc.companion.gametest;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Outfit;
import dev.apoc.companion.bond.Bond;
import dev.apoc.companion.bond.Together;
import dev.apoc.companion.character.Reserves;
import dev.apoc.companion.character.Specialty;
import dev.apoc.companion.hub.BondReport;
import dev.apoc.companion.hub.Duty;
import dev.apoc.companion.hub.HubViews;
import dev.apoc.companion.recruit.Hires;
import dev.apoc.companion.recruit.RecruitMenu;
import dev.apoc.companion.recruit.Recruiting;
import dev.apoc.companion.squad.SquadConfig;
import dev.apoc.lib.event.DownedEvent;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(ApocCompanion.MODID)
@PrefixGameTestTemplate(false)
public final class ReserveGameTests {
    private static final String ARENA = "gametest/arena";
    private static CompanionEntity desk(GameTestHelper h) {
        RecruitGameTests.noHires(h);
        var post = AskGameTests.candidate(h, Reserves.DESK.getPath(), 8.5, 8.5);
        TestRescue.ARRIVALS = GlobalPos.of(h.getLevel().dimension(), post.blockPosition());
        return post;
    }

    private static void clean(GameTestHelper h, CompanionEntity post, ServerPlayer... owners) {
        TestRescue.ARRIVALS = null;
        SquadConfig.permadeathForTests(null);
        post.discard();
        for (var player : owners) RecruitGameTests.leave(player);
        RecruitGameTests.noHires(h);
    }

    @GameTest(template = ARENA, batch = "reserve_contract")
    public static void oneDeskTwoCaptainsAndNoFreeContracts(GameTestHelper h) {
        var post = desk(h);
        var p = RecruitGameTests.player(h, 7.5, 11.5);
        var q = RecruitGameTests.player(h, 9.5, 11.5);
        long fee = SquadConfig.reservePrice();
        try {
            var actor = Specialty.BREACHER;
            TestWallet.BALANCES.put(p.getUUID(), fee - 1);
            h.assertTrue(!Recruiting.enlist(p, post).ok() && !Recruiting.hire(p, post).ok(), "bypassed the desk");
            h.assertTrue(Recruiting.contract(p, post, actor, fee) == Recruiting.Outcome.POOR, "insufficient funds");
            TestWallet.BALANCES.put(p.getUUID(), fee * 2);
            TestWallet.BALANCES.put(q.getUUID(), fee);
            h.assertTrue(!Recruiting.contract(p, post, actor, 0).ok(), "tampered quote");
            var saved = TestRescue.ARRIVALS;
            TestRescue.ARRIVALS = null;
            h.assertTrue(!Recruiting.contract(p, post, actor, fee).ok(), "no Ark");
            TestRescue.ARRIVALS = saved;
            var menu = new RecruitMenu(2, p.getInventory(), post, fee, fee * 2, false);
            h.assertTrue(!menu.clickMenuButton(p, RecruitMenu.CONTRACT + 7) && !menu.clickMenuButton(p, RecruitMenu.JOIN), "invalid index");
            h.assertTrue(menu.clickMenuButton(p, RecruitMenu.CONTRACT + Reserves.ROLES.indexOf(actor)) && menu.outcome().ok(), "contract");
            h.assertTrue(Recruiting.contract(p, post, actor, fee) == Recruiting.Outcome.HAS_ONE, "repeated payment");
            h.assertTrue(Recruiting.contract(q, post, actor, fee).ok(), "shared desk");
            var a = RecruitGameTests.follower(p);
            var b = RecruitGameTests.follower(q);
            h.assertTrue(a.reserve() && b.reserve() && !a.getUUID().equals(b.getUUID()) && a.persona().specialty() == actor, "owner isolation");
            h.assertTrue(a.outfit() == Outfit.FIELD && b.outfit() == Outfit.FIELD && post.candidate()
                    && post.getOwnerUUID() == null && post.outfit() == Outfit.SHOP, "desk became a follower");
            h.assertTrue(Recruiting.balance(p) == fee && Recruiting.balance(q) == 0, "must charge exactly once");
        } finally { clean(h, post, p, q); }
        h.succeed();
    }

    @GameTest(template = ARENA, batch = "reserve_return")
    public static void onlyCarryingHerAcrossToTheArkHandsOffHerKit(GameTestHelper h) {
        var post = desk(h);
        var player = RecruitGameTests.player(h, 8.5, 11.5);
        long fee = SquadConfig.reservePrice();
        TestWallet.BALANCES.put(player.getUUID(), fee);
        var exit = new net.minecraft.core.BlockPos(20, 200, 8);
        var home = player.server.getLevel(net.minecraft.world.level.Level.NETHER);
        TestRescue.floor(home, exit);
        TestRescue.recoveryDeck = home;
        try {
            h.assertTrue(Recruiting.contract(player, post, Specialty.SUPPORT, fee).ok(), "support");
            var soldier = RecruitGameTests.follower(player);
            soldier.hurt(soldier.damageSources().generic(), 1000);
            var body = h.getLevel().getEntitiesOfClass(dev.apoc.companion.rescue.Fallen.class, soldier.getBoundingBox().inflate(3)).getFirst();
            h.assertTrue(body.lift(player), "missing passenger");
            var extraction = new dev.apoc.lib.event.SortieEvent.Extract(player, java.util.UUID.randomUUID(), ApocCompanion.id("test"));
            NeoForge.EVENT_BUS.post(extraction);
            h.assertTrue(body.isPassenger() && !body.isRemoved() && dev.apoc.companion.rescue.Recovery.deposit(player) == 0, "premature payout");
            player.teleportTo(home, exit.getX() + .5, exit.getY(), exit.getZ() + .5, 0, 0);
            h.assertTrue(body.isRemoved() && dev.apoc.companion.rescue.Recovery.deposit(player) >= 2, "no kit at arrivals");
            h.assertTrue(Hires.of(player.server).companionsOf(player.getUUID()).isEmpty(), "fallen soldier returned alive");
        } finally {
            TestRescue.recoveryDeck = null;
            clean(h, post, player);
        }
        h.succeed();
    }

    @GameTest(template = ARENA, batch = "reserve_permissions")
    public static void aRefusalOrAFullSquadTakesNothing(GameTestHelper h) {
        var post = desk(h);
        var player = RecruitGameTests.player(h, 8.5, 11.5);
        var hires = Hires.of(player.server);
        long fee = SquadConfig.reservePrice();
        TestWallet.BALANCES.put(player.getUUID(), fee);
        java.util.function.Consumer<dev.apoc.lib.event.PlayerActionEvent> rule = e -> {
            if (e.player() == player && e.action().equals(Recruiting.ACTION)) e.deny(net.minecraft.network.chat.Component.literal("denied"));
        };
        try {
            NeoForge.EVENT_BUS.addListener(rule);
            try {
                h.assertTrue(Recruiting.contract(player, post, Specialty.MARKSMAN, fee) == Recruiting.Outcome.REFUSED, "ignored refusal");
            } finally { NeoForge.EVENT_BUS.unregister(rule); }
            h.assertTrue(hires.companionsOf(player.getUUID()).isEmpty(), "orphan");
            for (int i = 1; i < TestSquads.CAP; i++) hires.note(java.util.UUID.randomUUID(), player.getUUID(), "companion_" + i);
            h.assertTrue(Recruiting.contract(player, post, Specialty.MARKSMAN, fee) == Recruiting.Outcome.SQUAD_FULL, "ignored cap");
            h.assertTrue(Recruiting.balance(player) == fee, "charge despite refusal");
        } finally { clean(h, post, player); }
        h.succeed();
    }

    @GameTest(template = ARENA, batch = "reserve_record")
    public static void ordersAndRecallButNoBondOrSocialInvitations(GameTestHelper h) {
        var post = desk(h);
        var owner = RecruitGameTests.player(h, 8.5, 11.5);
        long fee = SquadConfig.reservePrice();
        try {
            TestWallet.BALANCES.put(owner.getUUID(), fee);
            h.assertTrue(Recruiting.contract(owner, post, Specialty.MEDIC, fee).ok(), "medic");
            var c = RecruitGameTests.follower(owner);
            var id = c.getUUID();
            var name = Reserves.name("reserve_medic", id);
            h.assertTrue(c.getName().equals(name), "personal name");
            h.assertFalse(c.rapport().record(owner, Bond.Event.RESCUE), "bond started");
            h.assertFalse(BondReport.of(owner).entries().containsKey(id), "journal");
            c.setRelaxed(true);
            c.together().invite(owner, Together.Pose.HUG);
            h.assertFalse(c.together().engaged(), "accepted a social request");
            c.setOutfit(Outfit.SWIM);
            h.assertTrue(c.outfit() == Outfit.FIELD, "unauthorized outfit");
            c.setOutfit(Outfit.SHOP);
            h.assertTrue(Duty.set(owner, id, false).done(), "park");
            h.assertTrue(HubViews.build(owner).mate(id).orElseThrow().name().equals(name), "lost unloaded name");
            h.assertTrue(Duty.set(owner, id, true).done(), "recall");
            var back = RecruitGameTests.follower(owner);
            h.assertTrue(back.getUUID().equals(id) && back.getName().equals(name) && back.outfit() == Outfit.SHOP, "lost identity");
        } finally { clean(h, post, owner); }
        h.succeed();
    }

    @GameTest(template = ARENA, batch = "reserve_gear")
    public static void ownerCanRecoverEquipmentWhileDownOutOrHeld(GameTestHelper h) {
        var post = desk(h);
        var p = RecruitGameTests.player(h, 8.5, 11.5);
        var other = RecruitGameTests.player(h, 9.5, 11.5);
        var regular = AskGameTests.candidate(h, "kotoba", 10.5, 8.5);
        try {
            h.assertTrue(Recruiting.enlist(p, regular).ok(), "regular");
            var c = RecruitGameTests.follower(p);
            var menu = new dev.apoc.companion.CompanionMenu(2, p.getInventory(), c);
            for (int state = 0; state < 3; state++) {
                TestMedical.down(c, state == 0);
                TestMedical.out(c, state == 1);
                if (state == 2) {
                    TestMedical.hold(c);
                    c.setAwaitingRescue(true);
                }
                h.assertTrue(menu.stillValid(p) && dev.apoc.companion.hub.HubViews.inReach(p, c), "blocked patient " + state);
                h.assertFalse(menu.stillValid(other), "stranger");
                h.assertFalse(menu.clickMenuButton(p, dev.apoc.companion.CompanionMenu.outfitButton(Outfit.SHOP)), "changed outfit");
            }
            p.moveTo(p.getX() + 10, p.getY(), p.getZ());
            h.assertFalse(menu.stillValid(p), "remote looting");
        } finally { regular.discard(); clean(h, post, p, other); }
        h.succeed();
    }

    @GameTest(template = ARENA, batch = "reserve_death")
    public static void expiredReserveDiesAndReplacementGetsFreshIdentity(GameTestHelper h) {
        var post = desk(h);
        var p = RecruitGameTests.player(h, 8.5, 11.5);
        long fee = SquadConfig.reservePrice();
        SquadConfig.permadeathForTests(false);
        try {
            TestWallet.BALANCES.put(p.getUUID(), fee * 2);
            h.assertTrue(Recruiting.contract(p, post, Specialty.SCOUT, fee).ok(), "scout");
            var soldier = RecruitGameTests.follower(p);
            var id = soldier.getUUID();
            TestRescue.LEFT.clear();
            soldier.setItemSlot(net.minecraft.world.entity.EquipmentSlot.OFFHAND, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.EMERALD, 5));
            var cause = soldier.damageSources().generic();
            h.assertFalse(NeoForge.EVENT_BUS.post(new DownedEvent.Dying(soldier, cause)).isCanceled(), "timer expiry intercepted");
            h.assertFalse(soldier.awaitingRescue(), "entered the infirmary");
            soldier.hurt(cause, 1000);
            h.assertTrue(soldier.isDeadOrDying() && Hires.of(p.server).of(id).isEmpty(), "death did not release slot");
            var remains = h.getLevel().getEntitiesOfClass(dev.apoc.companion.rescue.Fallen.class, soldier.getBoundingBox().inflate(2));
            h.assertTrue(remains.size() == 1, "missing remains");
            var body = remains.getFirst();
            h.assertTrue(body.limp() && !body.awaitingRescue() && body.getOwnerUUID() == null && !Duty.canAct(body), "recoverable hire");
            h.assertFalse(Recruiting.grant(p, body).ok(), "re-hired remains");
            h.assertTrue(body.getOffhandItem().getCount() == 5 && soldier.getOffhandItem().isEmpty(), "equipment transfer");
            h.assertTrue(body.lift(p) && body.getVehicle() == p, "cannot carry");
            body.lower(p);
            h.assertFalse(body.isPassenger(), "could not lower");
            body.getOffhandItem().shrink(2);
            h.assertFalse(Duty.set(p, id, true).done(), "recalled a dead reserve");
            var next = Recruiting.contract(p, post, Specialty.SCOUT, fee);
            h.assertTrue(next.ok(), "replacement: " + next);
            h.assertTrue(!RecruitGameTests.follower(p).getUUID().equals(id) && Recruiting.balance(p) == 0, "unpaid replacement");
            var tag = new net.minecraft.nbt.CompoundTag();
            h.assertTrue(body.save(tag), "not persistent");
            body.discard();
            var restored = (dev.apoc.companion.rescue.Fallen) net.minecraft.world.entity.EntityType.loadEntityRecursive(tag, h.getLevel(), e -> e);
            h.assertTrue(restored != null && h.getLevel().addFreshEntity(restored) && restored.accessibleBy(p)
                    && !restored.expired() && restored.getOffhandItem().getCount() == 3, "bad reload");
            TestRescue.EPOCH++;
            h.assertTrue(restored.expired() && restored.isRemoved() && restored.expired(), "did not settle");
            h.assertTrue(TestRescue.LEFT.size() == 1 && TestRescue.LEFT.getFirst().owner().equals(p.getUUID())
                    && TestRescue.LEFT.getFirst().items().stream().filter(it -> it.is(net.minecraft.world.item.Items.EMERALD))
                    .mapToInt(net.minecraft.world.item.ItemStack::getCount).sum() == 3, "corpse contents");
        } finally { clean(h, post, p); }
        h.succeed();
    }
}

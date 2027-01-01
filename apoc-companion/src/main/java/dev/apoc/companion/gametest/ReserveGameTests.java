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
import dev.apoc.companion.reserve.Contract;
import dev.apoc.companion.reserve.Desk;
import dev.apoc.companion.reserve.Kit;
import dev.apoc.companion.reserve.Merits;
import dev.apoc.companion.reserve.Rank;
import dev.apoc.companion.reserve.Service;
import dev.apoc.companion.shop.Shopfront;
import dev.apoc.companion.squad.SquadConfig;
import dev.apoc.gear.ApocGear;
import dev.apoc.gear.Gear;
import dev.apoc.gear.GearSlot;
import dev.apoc.lib.event.DownedEvent;
import dev.apoc.lib.event.SortieEvent;
import dev.apoc.lib.service.Skills;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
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

    /** The places of the kits and ranks of the jar, at the desk. */
    private static final int STANDARD = 1, ELITE = 3, SKILLED = 1, VETERAN = 2;

    private static Recruiting.Outcome sign(ServerPlayer p, CompanionEntity post, Specialty role) {
        return sign(p, post, role, STANDARD, 0);
    }

    private static Recruiting.Outcome sign(ServerPlayer p, CompanionEntity post, Specialty role, int kit, int rank) {
        Desk desk = Desk.of(p);
        return Recruiting.contract(p, post, desk, desk.choice(Reserves.ROLES.indexOf(role), kit, rank));
    }

    /** A shop whose trust is {@code trust}, where every thing costs 10; it keeps what it was told was brought home. */
    private record Shop(int level, List<String> told) implements Shopfront {
        @Override
        public boolean present() {
            return true;
        }

        @Override
        public void open(ServerPlayer player, CompanionEntity her) {}

        @Override
        public int trust(ServerPlayer player) {
            return level;
        }

        @Override
        public Optional<Component> broughtHome(ServerPlayer player, int trust, boolean alive) {
            told.add((alive ? "alive " : "body ") + trust);
            return Optional.empty();
        }

        @Override
        public double retail(ItemStack stack) {
            return 10 * stack.getCount();
        }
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
            h.assertTrue(sign(p, post, actor) == Recruiting.Outcome.POOR, "insufficient funds");
            TestWallet.BALANCES.put(p.getUUID(), fee * 2);
            TestWallet.BALANCES.put(q.getUUID(), fee);
            h.assertTrue(!Recruiting.contract(p, post, Desk.of(p), Desk.of(p).choices()).ok(), "a choice there is none of");
            var saved = TestRescue.ARRIVALS;
            TestRescue.ARRIVALS = null;
            h.assertTrue(!sign(p, post, actor).ok(), "no Ark");
            TestRescue.ARRIVALS = saved;
            var offers = Desk.of(p);
            var menu = new RecruitMenu(2, p.getInventory(), post, 0, fee * 2, false, false, "", offers);
            h.assertTrue(!menu.clickMenuButton(p, RecruitMenu.CONTRACT + offers.choices()) && !menu.clickMenuButton(p, RecruitMenu.JOIN), "invalid index");
            h.assertTrue(menu.clickMenuButton(p, RecruitMenu.CONTRACT + offers.choice(Reserves.ROLES.indexOf(actor), STANDARD, 0)) && menu.outcome().ok(), "contract");
            h.assertTrue(sign(p, post, actor) == Recruiting.Outcome.HAS_ONE, "repeated payment");
            h.assertTrue(sign(q, post, actor).ok(), "shared desk");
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
            h.assertTrue(sign(player, post, Specialty.SUPPORT).ok(), "support");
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
                h.assertTrue(sign(player, post, Specialty.MARKSMAN) == Recruiting.Outcome.REFUSED, "ignored refusal");
            } finally { NeoForge.EVENT_BUS.unregister(rule); }
            h.assertTrue(hires.companionsOf(player.getUUID()).isEmpty(), "orphan");
            for (int i = 1; i < TestSquads.CAP; i++) hires.note(java.util.UUID.randomUUID(), player.getUUID(), "companion_" + i);
            h.assertTrue(sign(player, post, Specialty.MARKSMAN) == Recruiting.Outcome.SQUAD_FULL, "ignored cap");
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
            h.assertTrue(sign(owner, post, Specialty.MEDIC).ok(), "medic");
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
            h.assertTrue(HubViews.build(owner).mate(id).orElseThrow().name().equals(Service.ranked(name, Hires.of(owner.server).contract(id))), "lost unloaded name");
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
            h.assertTrue(sign(p, post, Specialty.SCOUT).ok(), "scout");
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
            var next = sign(p, post, Specialty.SCOUT);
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

    /** A kit and a rank are paid for together, for more than the things and less for trust; and not had without it. */
    @GameTest(template = ARENA, batch = "reserve_kits")
    public static void aKitAndARankAreHadTogetherForTrust(GameTestHelper h) {
        var post = desk(h);
        var p = RecruitGameTests.player(h, 8.5, 11.5);
        try {
            h.assertTrue(Kit.all().size() == 4 && Rank.all().size() == 4, "kits " + Kit.all() + ", ranks " + Rank.all());
            Shopfront.use(new Shop(1, new ArrayList<>()));
            TestWallet.BALANCES.put(p.getUUID(), 100_000L);
            h.assertTrue(sign(p, post, Specialty.ASSAULT, ELITE, 0) == Recruiting.Outcome.NOT_TRUSTED && sign(p, post, Specialty.ASSAULT, STANDARD, VETERAN) == Recruiting.Outcome.NOT_TRUSTED,
                    "had without trust");
            Desk low = Desk.of(p);
            for (int kit = 0; kit < low.kits().size(); kit++) {
                Desk.Offer o = low.kits().get(kit).offers().getFirst();
                h.assertTrue(o.worth() > 0 && o.price() > o.worth() && low.total(0, kit, 0) == o.price(), "kit " + kit + ": " + o);
            }
            Shopfront.use(new Shop(4, new ArrayList<>()));
            Desk high = Desk.of(p);
            long full = high.full(0, ELITE, VETERAN), total = high.total(0, ELITE, VETERAN);
            h.assertTrue(total < full && total >= high.kits().get(ELITE).offers().getFirst().worth() && high.total(0, ELITE, 0) >= high.kits().get(ELITE).offers().getFirst().worth(), total + " of " + full);
            h.assertTrue(sign(p, post, Specialty.ASSAULT, ELITE, VETERAN).ok(), "not had with trust");
            h.assertTrue(Recruiting.balance(p) == 100_000 - total, "paid " + (100_000 - Recruiting.balance(p)) + " for " + total);
            var her = RecruitGameTests.follower(p);
            Hires hires = Hires.of(p.server);
            Contract contract = hires.contract(her.getUUID());
            h.assertTrue(contract != null && contract.kit().equals(Kit.all().get(ELITE)) && contract.rank().equals(Rank.all().get(VETERAN)), "her contract");
            h.assertTrue(Gear.of(her).get(GearSlot.BACKPACK).is(ApocGear.HIKING_PACK.get()) && !Gear.of(her).get(GearSlot.RIG).isEmpty(), "she does not wear her kit");
            h.assertTrue(dev.apoc.companion.Carried.count(her, new ItemStack(dev.apoc.gear.ordnance.Ordnance.M67_GRENADE.get())) == 2, "she does not carry her kit");
            var grade = Service.grades(her).get(Skills.PISTOL);
            h.assertTrue(grade != null && grade.start() == 8 && grade.cap() == 12 && Service.grades(her).get(Skills.SMG).start() == 8, "a veteran's skills: " + Service.grades(her));
            Hires read = Hires.read(hires.save(new net.minecraft.nbt.CompoundTag(), p.registryAccess()), p.registryAccess());
            h.assertTrue(read.contract(her.getUUID()) != null && read.contract(her.getUUID()).rank().equals(contract.rank()), "her contract was not kept");
        } finally {
            Shopfront.use(null);
            clean(h, post, p);
        }
        h.succeed();
    }

    /** Her contract with such a sortie behind her: {@code minutes} long, {@code score} brought down. */
    private static Contract served(Contract was, double minutes, double score, float friendly, float foe) {
        var tag = was.save();
        tag.putUUID("sortie", java.util.UUID.randomUUID());
        tag.putInt("ticks", (int) (minutes * 1200));
        tag.putDouble("score", score);
        tag.putFloat("friendly", friendly);
        tag.putFloat("foe", foe);
        return Contract.load(tag).orElseThrow();
    }

    /** What bringing her home is worth: the lesser of her time and her part, nothing for neither; her body half; nothing if her own side shot her. */
    @GameTest(template = ARENA, batch = "reserve_merit")
    public static void bringingHerHomeIsWorthWhatTheSortieWas(GameTestHelper h) {
        var post = desk(h);
        var p = RecruitGameTests.player(h, 8.5, 11.5);
        List<String> told = new ArrayList<>();
        TestWallet.BALANCES.put(p.getUUID(), 100_000L);
        try {
            Shopfront.use(new Shop(1, told));
            h.assertTrue(sign(p, post, Specialty.SUPPORT, 0, SKILLED).ok(), "support");
            var her = RecruitGameTests.follower(p);
            her.moveTo(p.position());
            Hires hires = Hires.of(p.server);
            Contract first = hires.contract(her.getUUID());
            var id = java.util.UUID.randomUUID();
            NeoForge.EVENT_BUS.post(new SortieEvent.Extract(p, id, ApocCompanion.id("test")));
            h.assertTrue(told.isEmpty(), "never out, and worth " + told);
            NeoForge.EVENT_BUS.post(new SortieEvent.Start(p, id, p.blockPosition()));
            h.assertTrue(first.out(), "the sortie did not begin for her");
            NeoForge.EVENT_BUS.post(new SortieEvent.Extract(p, id, ApocCompanion.id("test")));
            h.assertTrue(told.isEmpty() && !first.out(), "out and straight home is worth " + told);
            Object[][] sorties = {{60.0, 0.0, null}, {1.0, 1000.0, null}, {15.0, 300.0, "alive 120"}, {60.0, 150.0, "alive 60"}, {9.0, 1000.0, "alive 60"}};
            for (Object[] s : sorties) {
                told.clear();
                hires.sign(her.getUUID(), served(first, (double) s[0], (double) s[1], 0, 0));
                NeoForge.EVENT_BUS.post(new SortieEvent.Extract(p, id, ApocCompanion.id("test")));
                h.assertTrue(s[2] == null ? told.isEmpty() : told.equals(List.of(s[2])), s[0] + " minutes and " + s[1] + " are worth " + told);
            }
            told.clear();
            Merits.carriedHome(p, her.getName(), served(first, 15, 300, 2, 40));
            h.assertTrue(told.equals(List.of("body 60")), "her body is worth " + told);
            told.clear();
            Merits.carriedHome(p, her.getName(), served(first, 15, 300, 20, 30));
            h.assertTrue(told.isEmpty(), "shot by her own, and worth " + told);
            // What she has her part in.
            hires.sign(her.getUUID(), served(first, 0, 0, 0, 0));
            Contract now = hires.contract(her.getUUID());
            for (boolean hers : new boolean[] {true, false}) {
                var zombie = h.spawn(net.minecraft.world.entity.EntityType.ZOMBIE, new net.minecraft.core.BlockPos(10, 2, 10));
                zombie.hurt(hers ? her.damageSources().mobAttack(her) : p.damageSources().playerAttack(p), 1000);
            }
            h.assertTrue(Math.abs(now.score() - 28) < 0.01, "hers and his zombie count " + now.score());
            her.hurt(p.damageSources().playerAttack(p), 1000);
            var body = h.getLevel().getEntitiesOfClass(dev.apoc.companion.rescue.Fallen.class, her.getBoundingBox().inflate(3)).getFirst();
            h.assertTrue(body.contract() != null && body.contract().betrayed() && body.contract().score() == now.score(), "her body does not tell who shot her");
        } finally {
            Shopfront.use(null);
            clean(h, post, p);
        }
        h.succeed();
    }
}

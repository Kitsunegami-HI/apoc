package dev.apoc.companion.gametest;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.Carried;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Doing;
import dev.apoc.companion.brain.SquadBrains;
import dev.apoc.companion.hub.Duty;
import dev.apoc.companion.hub.HubActions;
import dev.apoc.companion.hub.HubView;
import dev.apoc.companion.hub.HubViews;
import dev.apoc.companion.recruit.Hires;
import dev.apoc.companion.recruit.Recruiting;
import dev.apoc.companion.rescue.Plight;
import dev.apoc.companion.rescue.Rescues;
import dev.apoc.companion.squad.SquadConfig;
import dev.apoc.gear.ApocGear;
import dev.apoc.gear.Gear;
import dev.apoc.gear.GearSlot;
import dev.apoc.lib.event.DownedEvent;
import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.lib.service.CompanionQuery;
import dev.apoc.lib.service.SquadControl;
import dev.apoc.lib.service.SquadView;
import dev.apoc.lib.tag.ApocTags;
import dev.apoc.mobs.bandit.Bandit;
import dev.apoc.mobs.bandit.Bandits;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.InfectedTypes;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * A hired companion's fall, rescue and revival (design doc: companions, 倒下、待救和复活; {@code rescue.Rescues}): her death
 * called off, she waits to be rescued where she lies, past harm and out of everyone's sights, her hire kept and her place in
 * the squad given up; saved, she is well and back on duty (off it if her squad has filled up); not saved by the map's
 * refresh, her things are left in a corpse where she lay and she lies in the infirmary for her fee; paid on her owner's
 * screen (refused when he cannot pay), she wakes and rests, off duty, until her time is over; her rescue given up, she
 * wakes in the infirmary at once, her things left behind, no fee, the same rest; her owner dead, she keeps watch by his
 * corpse out of her squad's brain until he comes back or the map refreshes, then goes home to the arrivals hall with her own
 * things; permanent death on, she dies as before. Her hire is kept through all of it.
 *
 * <p>The test server has none of the other mods: apoc-medical's hold is stood in for ({@link TestMedical}: the tests post
 * {@code DownedEvent.Dying} as it does, and hold her if it is called off, as it would; its clock running out and the killing
 * blow are tested in medical's own {@code HeldGameTests}), and raid's epochs and corpses, ark's return points and trade's
 * fee too ({@link TestRescue}). Hires and the epoch are the world's, so each test is a batch of its own and begins and ends
 * with nobody taken on.
 */
@GameTestHolder(ApocCompanion.MODID)
@PrefixGameTestTemplate(false)
public final class RescueGameTests {
    private static final String ARENA = "gametest/arena";

    private RescueGameTests() {}

    private static void clean(GameTestHelper h) {
        RecruitGameTests.noHires(h);
        TestMedical.DOWN.clear();
        TestMedical.OUT.clear();
        TestMedical.HELD.clear();
        TestRescue.reset();
        TestSquadControl.reset();
        SquadConfig.permadeathForTests(null);
    }

    /** 千两 taken on by {@code owner}: a crossbow in her hand, an iron helmet, a daypack holding 12 arrows. */
    private static CompanionEntity hired(GameTestHelper h, double x, double z, UUID owner) {
        CompanionEntity her = ShopkeeperGameTests.senryou(h, x, z);
        Recruiting.join(her, owner);
        Gear.of(her).set(GearSlot.BACKPACK, ApocGear.DAYPACK.toStack());
        Carried.put(her, new ItemStack(Items.ARROW, 12));
        her.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        return her;
    }

    /**
     * {@code her} about to die of {@code cause}, as apoc-medical asks before a death it lets go ahead: whether it was called
     * off; if it was, she is held, as apoc-medical would hold her.
     */
    private static boolean fall(CompanionEntity her, DamageSource cause) {
        boolean off = NeoForge.EVENT_BUS.post(new DownedEvent.Dying(her, cause)).isCanceled();
        if (off) TestMedical.hold(her);
        return off;
    }

    private static Hires.Hire hire(GameTestHelper h, CompanionEntity her) {
        return Hires.of(h.getLevel().getServer()).of(her.getUUID()).orElseThrow(() -> new AssertionError("her hire is gone"));
    }

    private static String key(Component c) {
        return c.getContents() instanceof TranslatableContents t ? t.getKey() : c.getString();
    }

    private static HubView.Mate mate(ServerPlayer owner, CompanionEntity her) {
        return HubViews.build(owner).mate(her.getUUID()).orElseThrow(() -> new AssertionError("she is not on his screen"));
    }

    /** The same place but for settling onto the floor: the same column, within a block up or down. */
    private static boolean same(BlockPos a, BlockPos b) {
        return a.getX() == b.getX() && a.getZ() == b.getZ() && Math.abs(a.getY() - b.getY()) <= 1;
    }

    private static void discardAround(GameTestHelper h) {
        h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(h.absolutePos(BlockPos.ZERO)).inflate(24)).forEach(Entity::discard);
    }

    /**
     * Her death called off (the clock run out: any cause stands in): she waits to be rescued where she lies, alive, limp
     * (her clients told), the region's epoch and her place noted; off duty and unable to act, so she gives up her place in
     * the squad, but she is his still. A killing blow as she lies there is called off too, and changes nothing. One nobody
     * has taken on (keeping shop), and {@code /kill}, die as ever.
     */
    @GameTest(template = ARENA, batch = "rescue_enter")
    public static void sheWaitsToBeRescuedInsteadOfDying(GameTestHelper h) {
        clean(h);
        MinecraftServer server = h.getLevel().getServer();
        ServerPlayer owner = RecruitGameTests.player(h, 8.5, 11.5);
        CompanionEntity her = hired(h, 8.5, 8.5, owner.getUUID()), keeper = ShopkeeperGameTests.senryou(h, 2.5, 2.5);
        TestRescue.EPOCH += 3;
        try {
            int room = SquadView.get().room(owner);
            h.assertTrue(fall(her, her.damageSources().generic()), "her death went ahead");
            Hires.Hire hire = hire(h, her);
            h.assertTrue(hire.plight() == Plight.AWAITING && hire.epoch() == TestRescue.EPOCH, "she is " + hire.plight() + " at epoch " + hire.epoch());
            h.assertFalse(CompanionQuery.get().countedDead(her.getUUID()), "waiting to be rescued, she counts as dead");
            h.assertTrue(hire.seen().filter(s -> s.pos().equals(her.blockPosition())).isPresent(), "where she lies is not noted: " + hire.seen());
            h.assertTrue(her.isAlive() && her.awaitingRescue() && her.limp() && her.getEntityData().get(CompanionEntity.AWAITING_RESCUE), "she is not lying limp");
            h.assertFalse(CompanionQuery.get().onDuty(her.getUUID()) || Duty.on(her) || Duty.canAct(her), "waiting to be rescued, she is on duty or can act");
            h.assertTrue(SquadView.get().room(owner) == room + 1, "she keeps her place: " + room + " then " + SquadView.get().room(owner));
            h.assertTrue(CompanionQuery.get().companionsOf(owner.getUUID()).equals(List.of(her.getUUID())) && hire.owner().equals(owner.getUUID())
                    && hire.who().equals(Hires.SENRYOU), "she is not his still");
            // His screen, and his squad mate's: her row says she waits to be rescued (the mate's too, though she takes no place).
            ServerPlayer mate = RecruitGameTests.player(h, 4.5, 11.5);
            TestSquadControl.form(owner.getUUID(), mate.getUUID());
            for (ServerPlayer who : List.of(owner, mate)) {
                HubView.Member row = HubViews.build(who).squad().stream().filter(m -> m.id().equals(her.getUUID())).findFirst().orElse(null);
                h.assertTrue(row != null && row.state() == HubView.State.AWAITING && row.onDuty(), who.getGameProfile().getName() + "'s screen has her as " + row);
            }
            h.assertTrue(mate(owner, her).state() == HubView.State.AWAITING, "his companions tab has her as " + mate(owner, her).state());
            RecruitGameTests.leave(mate);
            h.assertTrue(fall(her, her.damageSources().magic()) && hire(h, her).plight() == Plight.AWAITING && hire(h, her).epoch() == hire.epoch(),
                    "a killing blow as she lies there went ahead, or changed her plight");
            h.assertFalse(fall(keeper, keeper.damageSources().generic()), "the death of one nobody has taken on was called off");
            h.assertFalse(fall(her, her.damageSources().genericKill()), "/kill was called off");
        } finally {
            clean(h);
            RecruitGameTests.leave(owner);
            her.discard();
            keeper.discard();
        }
        h.succeed();
    }

    /** With permanent death on (a server switch), her death goes ahead: she dies as before, her things drop, her hire ends. */
    @GameTest(template = ARENA, batch = "rescue_permadeath")
    public static void permanentDeathLetsHerDie(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = RecruitGameTests.player(h, 8.5, 11.5);
        CompanionEntity her = hired(h, 8.5, 8.5, owner.getUUID());
        SquadConfig.permadeathForTests(true);
        try {
            h.assertFalse(fall(her, her.damageSources().generic()), "with permanent death on, her death was called off");
            her.hurt(her.damageSources().generic(), 1000);
            h.assertTrue(her.isDeadOrDying() && Hires.of(h.getLevel().getServer()).of(her.getUUID()).isEmpty(), "she did not die, or is hired still");
            h.assertFalse(h.getLevel().getEntitiesOfClass(ItemEntity.class, her.getBoundingBox().inflate(3), e -> e.getItem().is(Items.IRON_HELMET)).isEmpty(),
                    "her things did not drop");
        } finally {
            clean(h);
            discardAround(h);
            RecruitGameTests.leave(owner);
            her.discard();
        }
        h.succeed();
    }

    /**
     * Waiting to be rescued, nothing hurts her (an arrow, a blow, poison, fire) and nothing goes for her: the infected, the
     * nearest to her, pass her over for someone further off; a bandit counts another companion its foe and her not.
     * {@code /kill} still kills.
     */
    @GameTest(template = ARENA, batch = "rescue_untouchable", timeoutTicks = 300)
    public static void nothingHurtsOrHuntsHer(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = RecruitGameTests.player(h, 2.5, 15.5), other = RecruitGameTests.player(h, 15.5, 15.5);
        CompanionEntity her = hired(h, 8.5, 6.5, owner.getUUID());
        CompanionEntity control = h.spawn(ApocCompanion.COMPANION.get(), new Vec3(8.5, 1, 13.5));
        control.setOwnerUUID(other.getUUID());
        Hires.of(h.getLevel().getServer()).note(control.getUUID(), other.getUUID(), "gametest");
        fall(her, her.damageSources().generic());
        float health = her.getHealth();
        h.assertFalse(her.hurt(her.damageSources().mobAttack(control), 5) || her.hurt(her.damageSources().magic(), 5)
                || her.hurt(her.damageSources().onFire(), 5) || her.hurt(her.damageSources().arrow(null, null), 5), "something hurt her");
        h.assertTrue(her.getHealth() == health, "her health went from " + health + " to " + her.getHealth());
        h.assertFalse(her.canBeSeenAsEnemy(), "she is to be seen as an enemy");
        Bandit bandit = h.spawn(Bandits.BANDIT.get(), new Vec3(2.5, 1, 2.5));
        h.assertTrue(bandit.isFoe(control) && !bandit.isFoe(her), "a bandit's foes: the other " + bandit.isFoe(control) + ", her " + bandit.isFoe(her));
        Infected shambler = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(8.5, 1, 3.5));
        h.onEachTick(() -> h.assertFalse(shambler.getTarget() == her, "the infected went for her"));
        h.succeedWhen(() -> {
            // Someone else it goes for (the other companion, or a player): it hunts, and passes her over.
            h.assertTrue(shambler.getTarget() != null && shambler.getTarget() != her, "the infected went for nobody (to show it hunts)");
            her.kill();
            h.assertTrue(her.isDeadOrDying(), "/kill did not kill her");
            clean(h);
            discardAround(h);
            RecruitGameTests.leave(owner);
            RecruitGameTests.leave(other);
            for (Entity e : List.of(her, control, bandit, shambler)) e.discard();
        });
    }

    /**
     * Brought round where she lies (apoc-medical's surgery kit or bed, its revival posted): she is well, not limp, back on
     * duty and able to act. Again, with her squad full meanwhile: well, but off duty (no place was kept for her).
     */
    @GameTest(template = ARENA, batch = "rescue_saved")
    public static void savedWhereSheLies(GameTestHelper h) {
        clean(h);
        MinecraftServer server = h.getLevel().getServer();
        ServerPlayer owner = RecruitGameTests.player(h, 8.5, 11.5);
        CompanionEntity her = hired(h, 8.5, 8.5, owner.getUUID());
        Hires hires = Hires.of(server);
        try {
            fall(her, her.damageSources().generic());
            TestMedical.HELD.remove(her);
            TestMedical.DOWN.remove(her);
            NeoForge.EVENT_BUS.post(new DownedEvent.Revive(her, owner));
            h.assertTrue(hire(h, her).plight() == Plight.FINE && !her.awaitingRescue(), "brought round, she is " + hire(h, her).plight());
            h.assertTrue(CompanionQuery.get().onDuty(her.getUUID()) && Duty.canAct(her), "brought round, she is off duty or cannot act");

            fall(her, her.damageSources().generic());
            for (int i = 0; i < 3; i++) hires.note(UUID.randomUUID(), owner.getUUID(), "gametest");
            h.assertTrue(SquadView.get().room(owner) == 0, "the squad is not full: " + SquadView.get().room(owner));
            TestMedical.HELD.remove(her);
            TestMedical.DOWN.remove(her);
            NeoForge.EVENT_BUS.post(new DownedEvent.Revive(her, owner));
            h.assertTrue(hire(h, her).plight() == Plight.FINE && !hire(h, her).onDuty(), "with her squad full she came back on duty");
            h.assertTrue(SquadView.get().room(owner) == 0, "she took a place in a full squad");
        } finally {
            clean(h);
            RecruitGameTests.leave(owner);
            her.discard();
        }
        h.succeed();
    }

    /**
     * Brought round where she lies by the nun's treatment (apoc-trade's nun, through apoc-medical's {@code bringRound}, lib
     * 1.33.0, which brings her round whole and posts the revival with no rescuer): she is well, not limp, back on duty and
     * able to act, with no rest before it and no fee taken; nothing left behind. She did not count as dead meanwhile (so the
     * nun lists her). Again, only down (not held): up, as she was.
     */
    @GameTest(template = ARENA, batch = "rescue_nun")
    public static void theNunBringsHerRound(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = RecruitGameTests.player(h, 8.5, 11.5);
        CompanionEntity her = hired(h, 8.5, 8.5, owner.getUUID());
        TestRescue.FEE = 2500;
        TestWallet.BALANCES.put(owner.getUUID(), 3000L);
        try {
            h.assertTrue(fall(her, her.damageSources().generic()) && hire(h, her).plight() == Plight.AWAITING, "she does not wait to be rescued");
            h.assertFalse(CompanionQuery.get().countedDead(her.getUUID()), "waiting to be rescued, she counts as dead");
            h.assertTrue(dev.apoc.lib.service.MedicalApi.get().bringRound(her), "she was not brought round");
            Hires.Hire hire = hire(h, her);
            h.assertTrue(hire.plight() == Plight.FINE && hire.restUntil() == 0 && Rescues.restLeft(hire) == 0 && !her.awaitingRescue() && !her.limp(),
                    "brought round by the nun, she is " + hire.plight() + ", resting until " + hire.restUntil() + ", limp " + her.limp());
            h.assertTrue(hire.onDuty() && CompanionQuery.get().onDuty(her.getUUID()) && Duty.canAct(her), "brought round, she is off duty or cannot act");
            h.assertTrue(mate(owner, her).state() == HubView.State.FINE, "his screen has her " + mate(owner, her).state());
            h.assertTrue(TestWallet.TAKEN.stream().noneMatch(t -> t.player().equals(owner.getUUID())) && TestWallet.BALANCES.get(owner.getUUID()) == 3000,
                    "a fee was taken: " + TestWallet.TAKEN);
            h.assertTrue(TestRescue.LEFT.isEmpty() && her.getMainHandItem().is(Items.CROSSBOW), "her things were left behind: " + TestRescue.LEFT);

            TestMedical.down(her, true);
            h.assertTrue(dev.apoc.lib.service.MedicalApi.get().bringRound(her) && hire(h, her).plight() == Plight.FINE && hire(h, her).onDuty(),
                    "only down, she was not brought round as she was: " + hire(h, her).plight());
        } finally {
            clean(h);
            RecruitGameTests.leave(owner);
            her.discard();
        }
        h.succeed();
    }

    /**
     * Not saved by the map's refresh (the epoch moves on where she lies): she counts as dead. Everything she carried is left
     * in a corpse where she lay, her owner's; she is taken to the infirmary (in another world: the nether stands in for the
     * ark), lies there limp, held, and his screen has her waiting for her fee, with the fee. Her hire holds. A surgery kit
     * held on her there does nothing but say why.
     */
    @GameTest(template = ARENA, batch = "rescue_refresh", timeoutTicks = 400)
    public static void theRefreshTakesHerToTheInfirmary(GameTestHelper h) {
        clean(h);
        MinecraftServer server = h.getLevel().getServer();
        ServerPlayer owner = RecruitGameTests.player(h, 8.5, 11.5);
        CompanionEntity her = hired(h, 8.5, 8.5, owner.getUUID());
        UUID id = her.getUUID();
        ServerLevel nether = server.getLevel(Level.NETHER);
        BlockPos bed = new BlockPos(8, 200, 8);
        TestRescue.floor(nether, bed);
        TestRescue.INFIRMARY = GlobalPos.of(Level.NETHER, bed);
        TestRescue.FEE = 2500;
        fall(her, her.damageSources().generic());
        BlockPos fell = her.blockPosition();
        TestRescue.EPOCH++;
        h.startSequence().thenWaitUntil(() -> {
            RecruitGameTests.rest();
            h.assertTrue(Hires.of(server).parked(id), "not in roster");
        }).thenExecute(() -> {
            CompanionEntity there = dev.apoc.companion.recruit.Roster.asKept(nether, id).orElseThrow();
            Hires.Hire hire = hire(h, there);
            h.assertTrue(hire.plight() == Plight.RESTING && hire.aboard(), "not recovering");
            h.assertFalse(CompanionQuery.get().countedDead(id), "refresh still requires payment");
            h.assertTrue(there.blockPosition().equals(bed) && !there.awaitingRescue(), "bad stored location or pose");
            h.assertTrue(dev.apoc.companion.hub.Whereabouts.find(server, id) == null, "standing in public infirmary");
            h.assertTrue(TestRescue.LEFT.size() == 1, "corpses left: " + TestRescue.LEFT);
            TestRescue.Left left = TestRescue.LEFT.getFirst();
            h.assertTrue(left.owner().equals(owner.getUUID()) && same(left.at().pos(), fell) && left.at().dimension().equals(h.getLevel().dimension()),
                    "the corpse is not his where she fell (" + fell + "): " + left);
            h.assertTrue(left.items().stream().anyMatch(s -> s.is(Items.CROSSBOW)) && left.items().stream().anyMatch(s -> s.is(Items.IRON_HELMET))
                    && left.items().stream().anyMatch(s -> s.is(ApocGear.DAYPACK.get())), "the corpse does not hold her things: " + left.items());
            h.assertTrue(there.getMainHandItem().isEmpty() && there.getItemBySlot(EquipmentSlot.HEAD).isEmpty() && Gear.of(there).get(GearSlot.BACKPACK).isEmpty(),
                    "she took her things aboard");
            HubView.Mate mate = mate(owner, there);
            h.assertTrue(mate.state() == HubView.State.RESTING && mate.fee() == 2500, "his screen has her " + mate.state() + ", fee " + mate.fee());
            h.assertTrue(Hires.of(server).has(owner.getUUID(), Hires.SENRYOU), "she is not his still");
            clean(h);
            RecruitGameTests.leave(owner);
            there.discard();
        }).thenSucceed();
    }

    /**
     * Dying of what leaves nothing to save ({@code #apoc:beyond_rescue}), she does not wait to be rescued: she counts as dead
     * at once, with the map as it was, her things in a corpse where she fell, and she lies in the infirmary for her fee.
     */
    @GameTest(template = ARENA, batch = "rescue_beyond", timeoutTicks = 400)
    public static void beyondRescueSheIsDeadAtOnce(GameTestHelper h) {
        clean(h);
        MinecraftServer server = h.getLevel().getServer();
        ServerPlayer owner = RecruitGameTests.player(h, 8.5, 11.5);
        CompanionEntity her = hired(h, 8.5, 8.5, owner.getUUID());
        UUID id = her.getUUID();
        ServerLevel nether = server.getLevel(Level.NETHER);
        BlockPos bed = new BlockPos(8, 200, 8);
        TestRescue.floor(nether, bed);
        TestRescue.INFIRMARY = GlobalPos.of(Level.NETHER, bed);
        BlockPos fell = her.blockPosition();
        // The tag's entries are other mods': an anomaly's damage, here any that says it is of it.
        h.assertTrue(fall(her, new DamageSource(her.damageSources().generic().typeHolder()) {
            @Override
            public boolean is(TagKey<DamageType> tag) {
                return tag.equals(ApocTags.DamageTypes.BEYOND_RESCUE) || super.is(tag);
            }
        }), "it was not called off: her hire would be over");
        h.assertTrue(hire(h, her).plight() == Plight.INFIRMARY && CompanionQuery.get().countedDead(id), "she does not count as dead: " + hire(h, her));
        h.startSequence().thenWaitUntil(() -> {
            RecruitGameTests.rest();
            h.assertTrue(nether.getEntity(id) instanceof CompanionEntity, "she is not in the infirmary: " + Hires.of(server).of(id));
        }).thenExecute(() -> {
            h.assertTrue(TestRescue.LEFT.size() == 1 && same(TestRescue.LEFT.getFirst().at().pos(), fell)
                    && TestRescue.LEFT.getFirst().items().stream().anyMatch(s -> s.is(Items.CROSSBOW)), "her corpse, from " + fell + ": " + TestRescue.LEFT);
            clean(h);
            RecruitGameTests.leave(owner);
            nether.getEntity(id).discard();
        }).thenSucceed();
    }

    /**
     * Laid in an ordinary bed (as apoc-medical lays one carried: vanilla's sleeping), she stays lying in it, her pose the
     * bed's, though her stance is set (as her brain might): a second on she is still in it, lying, waiting to be rescued,
     * her bed ({@link CompanionEntity#bed}, by which her clients lay her on her back) its head, along it; read back, so
     * still. The bed broken, she is out of it. On a surgery bed's seat (at its head, turned to it), the same.
     */
    @GameTest(template = ARENA, batch = "rescue_bed")
    public static void inABedSheLiesInIt(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = RecruitGameTests.player(h, 8.5, 11.5);
        CompanionEntity her = hired(h, 8.5, 8.5, owner.getUUID());
        net.minecraft.world.level.block.state.BlockState bed = net.minecraft.world.level.block.Blocks.WHITE_BED.defaultBlockState()
                .setValue(net.minecraft.world.level.block.BedBlock.FACING, net.minecraft.core.Direction.EAST);
        h.setBlock(new BlockPos(4, 1, 4), bed.setValue(net.minecraft.world.level.block.BedBlock.PART, net.minecraft.world.level.block.state.properties.BedPart.FOOT));
        h.setBlock(new BlockPos(5, 1, 4), bed.setValue(net.minecraft.world.level.block.BedBlock.PART, net.minecraft.world.level.block.state.properties.BedPart.HEAD));
        BlockPos head = h.absolutePos(new BlockPos(5, 1, 4));
        fall(her, her.damageSources().generic());
        her.startSleeping(head);
        her.setStance(Doing.Stance.STAND);
        h.startSequence()
                .thenIdle(25)
                .thenExecute(() -> {
                    h.assertTrue(her.isSleeping() && her.getPose() == net.minecraft.world.entity.Pose.SLEEPING, "she is not lying in the bed: " + her.getPose());
                    h.assertTrue(her.getSleepingPos().filter(head::equals).isPresent() && her.getBedOrientation() == net.minecraft.core.Direction.EAST,
                            "not at the bed's head along it: " + her.getSleepingPos() + " " + her.getBedOrientation());
                    h.assertTrue(hire(h, her).plight() == Plight.AWAITING, "in the bed, she is " + hire(h, her).plight());
                    h.assertTrue(new CompanionEntity.InBed(head, net.minecraft.core.Direction.EAST).equals(her.bed()), "her bed is " + her.bed());
                    CompanionEntity copy = ApocCompanion.COMPANION.get().create(h.getLevel());
                    copy.load(her.saveWithoutId(new net.minecraft.nbt.CompoundTag()));
                    h.assertTrue(copy.isSleeping() && copy.getPose() == net.minecraft.world.entity.Pose.SLEEPING && copy.getSleepingPos().filter(head::equals).isPresent(),
                            "read back, she is not lying in the bed: " + copy.getPose());
                    h.setBlock(new BlockPos(5, 1, 4), net.minecraft.world.level.block.Blocks.AIR);
                    h.setBlock(new BlockPos(4, 1, 4), net.minecraft.world.level.block.Blocks.AIR);
                })
                .thenIdle(2)
                .thenExecute(() -> {
                    h.assertTrue(!her.isSleeping() && her.getPose() != net.minecraft.world.entity.Pose.SLEEPING && her.bed() == null,
                            "the bed broken, she still lies in it: " + her.getPose());
                    // Her client may hear of the bed gone before of her out of it: she is drawn out of it already.
                    her.setSleepingPos(head);
                    h.assertTrue(her.bed() == null, "the bed gone, she is drawn in it: " + her.bed());
                    her.clearSleepingPos();
                    // A surgery bed's seat at the head block, turned to its head (west here).
                    net.minecraft.world.entity.decoration.ArmorStand seat = net.minecraft.world.entity.EntityType.ARMOR_STAND.create(h.getLevel());
                    seat.setNoGravity(true);
                    seat.moveTo(head.getX() + 0.5, head.getY() + 0.6875, head.getZ() + 0.5, net.minecraft.core.Direction.WEST.toYRot(), 0);
                    h.getLevel().addFreshEntity(seat);
                    her.startRiding(seat, true);
                    TestMedical.BED.add(her);
                    h.assertTrue(new CompanionEntity.InBed(head, net.minecraft.core.Direction.WEST).equals(her.bed()), "on a surgery bed, her bed is " + her.bed());
                    TestMedical.BED.remove(her);
                    h.assertTrue(her.bed() == null, "riding what is no surgery bed, she is in one: " + her.bed());
                    her.stopRiding();
                    seat.discard();
                    clean(h);
                    RecruitGameTests.leave(owner);
                    her.discard();
                })
                .thenSucceed();
    }

    /**
     * Carried over a region border (the regions' epochs differ: the east one is {@code EPOCH + EAST}) and put down there at
     * once, she still waits to be rescued (the refresh that counts was taken where she fell, and is taken again where she
     * lies now, not mixed with where she was last seen). Then the east, where she lies now, refreshes: she counts as dead.
     */
    @GameTest(template = ARENA, batch = "rescue_border", timeoutTicks = 500)
    public static void carriedOverARegionBorderSheStaysHeld(GameTestHelper h) {
        clean(h);
        MinecraftServer server = h.getLevel().getServer();
        ServerPlayer owner = RecruitGameTests.player(h, 4.5, 8.5);
        CompanionEntity her = hired(h, 5.5, 8.5, owner.getUUID());
        UUID id = her.getUUID();
        ServerLevel nether = server.getLevel(Level.NETHER);
        BlockPos bed = new BlockPos(8, 200, 8);
        TestRescue.floor(nether, bed);
        TestRescue.INFIRMARY = GlobalPos.of(Level.NETHER, bed);
        TestRescue.BORDER = h.absolutePos(new BlockPos(10, 0, 0)).getX();
        fall(her, her.damageSources().generic());
        Vec3 east = h.absoluteVec(new Vec3(14.5, 1, 8.5));
        h.startSequence()
                .thenExecute(() -> {
                    // Over and down within a tick: nothing of her carrying was looked at.
                    h.assertTrue(her.startRiding(owner, true), "she could not be carried");
                    owner.teleportTo(east.x, east.y, east.z);
                    her.stopRiding();
                    her.teleportTo(east.x + 1, east.y, east.z);
                })
                .thenIdle(50)
                .thenExecute(() -> {
                    h.assertTrue(her.getX() >= TestRescue.BORDER, "not put down east: " + her.position());
                    h.assertTrue(hire(h, her).plight() == Plight.AWAITING, "put down over the border, she is " + hire(h, her).plight());
                })
                .thenExecute(() -> TestRescue.EAST++)
                .thenWaitUntil(() -> h.assertTrue(Hires.of(server).plight(id) != Plight.AWAITING, "the map refreshed where she lies, and she still waits"))
                .thenExecute(() -> {
                    CompanionEntity found = dev.apoc.companion.hub.Whereabouts.find(server, id);
                    clean(h);
                    RecruitGameTests.leave(owner);
                    if (found != null) found.discard();
                })
                .thenSucceed();
    }

    /**
     * A crash while she is carried (vanilla saves no rider of a player with the chunk): his player data holds a copy of her,
     * and on his login she is made again beside him, still his and waiting to be rescued, her things on her. With her about,
     * the copy makes nobody.
     */
    @GameTest(template = ARENA, batch = "rescue_crash")
    public static void aCrashWhileCarryingLosesNobody(GameTestHelper h) {
        clean(h);
        MinecraftServer server = h.getLevel().getServer();
        ServerPlayer owner = RecruitGameTests.player(h, 8.5, 11.5);
        CompanionEntity her = hired(h, 8.5, 8.5, owner.getUUID());
        UUID id = her.getUUID();
        try {
            fall(her, her.damageSources().generic());
            h.assertTrue(her.startRiding(owner, true), "she could not be carried");
            dev.apoc.companion.rescue.CarriedSnapshot.write(owner);
            net.minecraft.nbt.CompoundTag saved = owner.getPersistentData().getCompound(dev.apoc.companion.rescue.CarriedSnapshot.KEY).copy();
            h.assertTrue(saved.hasUUID("companion"), "no copy of her in his data");
            h.assertTrue(dev.apoc.companion.rescue.CarriedSnapshot.restore(owner) == null && h.getLevel().getEntity(id) == her, "with her about, the copy made another");
            // The crash: she is gone with the chunk, his data kept the copy.
            her.stopRiding();
            her.discard();
            owner.getPersistentData().put(dev.apoc.companion.rescue.CarriedSnapshot.KEY, saved);
            CompanionEntity back = dev.apoc.companion.rescue.CarriedSnapshot.restore(owner);
            h.assertTrue(back != null && back.getUUID().equals(id) && h.getLevel().getEntity(id) == back, "she was not made again");
            h.assertTrue(back.distanceTo(owner) < 1.5, "not beside him: " + back.position());
            h.assertTrue(hire(h, back).plight() == Plight.AWAITING && hire(h, back).owner().equals(owner.getUUID()), "not his, waiting: " + hire(h, back));
            h.assertTrue(back.getMainHandItem().is(Items.CROSSBOW) && back.getItemBySlot(EquipmentSlot.HEAD).is(Items.IRON_HELMET)
                    && Carried.count(back, new ItemStack(Items.ARROW)) == 12, "her things are not on her");
            h.assertFalse(owner.getPersistentData().contains(dev.apoc.companion.rescue.CarriedSnapshot.KEY), "the copy stayed");
            back.discard();
        } finally {
            clean(h);
            RecruitGameTests.leave(owner);
            if (!her.isRemoved()) her.discard();
        }
        h.succeed();
    }

    /**
     * Logging out while he carries her (apoc-medical puts her down first; here by hand): the copy of her goes with the
     * logout, before his data is saved, not up to a second later; else at his next login, her chunk's entities not in yet,
     * she would be made again and be two.
     */
    @GameTest(template = ARENA, batch = "rescue_logout")
    public static void aLogoutWhileCarryingLeavesNoCopy(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = RecruitGameTests.player(h, 8.5, 11.5);
        CompanionEntity her = hired(h, 8.5, 8.5, owner.getUUID());
        try {
            fall(her, her.damageSources().generic());
            h.assertTrue(her.startRiding(owner, true), "she could not be carried");
            dev.apoc.companion.rescue.CarriedSnapshot.write(owner);
            h.assertTrue(owner.getPersistentData().contains(dev.apoc.companion.rescue.CarriedSnapshot.KEY), "no copy of her in his data");
            her.stopRiding();
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent(owner));
            h.assertFalse(owner.getPersistentData().contains(dev.apoc.companion.rescue.CarriedSnapshot.KEY), "the copy of her stayed past his logout");
        } finally {
            clean(h);
            RecruitGameTests.leave(owner);
            if (!her.isRemoved()) her.discard();
        }
        h.succeed();
    }

    /**
     * Carried aboard (the lead, 2026-12-19): waiting to be rescued, on his shoulder (riding him) as he extracts and goes home
     * to another world (the nether stands in for the ark), she is taken to the infirmary and brought round there as one who
     * extracted (lib 1.31.0 {@code MedicalApi#extracted}): well, no fee taken (his money as it was), no rest, everything she
     * carried still on her, back on duty (his squad has room). Walking out of the risk zone instead (no trip home) takes
     * her nowhere: she is still on his shoulder, waiting.
     */
    @GameTest(template = ARENA, batch = "rescue_aboard", timeoutTicks = 400)
    public static void carriedAboardSheWakesInTheInfirmary(GameTestHelper h) {
        clean(h);
        MinecraftServer server = h.getLevel().getServer();
        ServerPlayer owner = RecruitGameTests.player(h, 8.5, 11.5);
        CompanionEntity her = hired(h, 8.5, 8.5, owner.getUUID());
        UUID id = her.getUUID();
        ServerLevel nether = server.getLevel(Level.NETHER);
        BlockPos bed = new BlockPos(8, 200, 8), arrivals = new BlockPos(20, 200, 8);
        TestRescue.floor(nether, bed);
        TestRescue.floor(nether, arrivals);
        TestRescue.INFIRMARY = GlobalPos.of(Level.NETHER, bed);
        TestRescue.FEE = 2500;
        dev.apoc.lib.service.Wallet.get().deposit(owner.getUUID(), 10000, ApocCompanion.id("gametest"));
        long money = dev.apoc.lib.service.Wallet.get().balance(owner.getUUID());
        fall(her, her.damageSources().generic());
        h.assertTrue(hire(h, her).plight() == Plight.AWAITING, "she does not wait to be rescued");
        h.assertTrue(her.startRiding(owner, true), "she could not be carried");
        // Walking out of the risk zone: an extraction with no trip home.
        NeoForge.EVENT_BUS.post(new dev.apoc.lib.event.SortieEvent.Extract(owner, UUID.randomUUID(), ApocCompanion.id("gametest_on_foot")));
        h.startSequence().thenIdle(3).thenExecute(() -> {
            h.assertTrue(her.getVehicle() == owner && hire(h, her).plight() == Plight.AWAITING, "walking out, she was taken off his shoulder or saved");
            NeoForge.EVENT_BUS.post(new dev.apoc.lib.event.SortieEvent.Extract(owner, UUID.randomUUID(), ApocCompanion.id("gametest")));
            owner.teleportTo(nether, arrivals.getX() + 0.5, arrivals.getY(), arrivals.getZ() + 0.5, 0, 0);
        }).thenWaitUntil(() -> {
            RecruitGameTests.rest();
            h.assertTrue(nether.getEntity(id) instanceof CompanionEntity, "she is not aboard: " + Hires.of(server).of(id));
        }).thenExecute(() -> {
            CompanionEntity there = (CompanionEntity) nether.getEntity(id);
            Hires.Hire hire = hire(h, there);
            h.assertTrue(same(there.blockPosition(), bed), "she is not in the infirmary: " + there.blockPosition());
            h.assertTrue(hire.plight() == Plight.FINE && hire.restUntil() == 0 && !there.awaitingRescue() && !TestMedical.HELD.contains(there),
                    "carried aboard, she is " + hire.plight() + ", resting until " + hire.restUntil());
            h.assertTrue(TestMedical.EXTRACTED.contains(there), "apoc-medical was not told she extracted");
            h.assertTrue(dev.apoc.lib.service.Wallet.get().balance(owner.getUUID()) == money, "a fee was taken: " + dev.apoc.lib.service.Wallet.get().balance(owner.getUUID()));
            h.assertTrue(hire.onDuty() && CompanionQuery.get().onDuty(id), "back aboard with room in his squad, she is off duty");
            h.assertTrue(there.getMainHandItem().is(Items.CROSSBOW) && there.getItemBySlot(EquipmentSlot.HEAD).is(Items.IRON_HELMET)
                    && Gear.of(there).get(GearSlot.BACKPACK).is(ApocGear.DAYPACK.get()) && Carried.count(there, new ItemStack(Items.ARROW)) == 12, "her things are not on her");
            h.assertTrue(TestRescue.LEFT.isEmpty(), "a corpse was left: " + TestRescue.LEFT);
            clean(h);
            TestMedical.EXTRACTED.clear();
            RecruitGameTests.leave(owner);
            there.discard();
        }).thenSucceed();
    }

    /**
     * Carried up (2026-12-19: his own companion picked up awake), on his shoulder as he extracts and goes home to another
     * world: she comes along, beside him where he arrives (not to the infirmary), and has extracted too (lib 1.31.0
     * {@code MedicalApi#extracted}), well and on duty.
     */
    @GameTest(template = ARENA, batch = "rescue_aboard_up", timeoutTicks = 400)
    public static void carriedUpAboardSheComesAlong(GameTestHelper h) {
        clean(h);
        MinecraftServer server = h.getLevel().getServer();
        ServerPlayer owner = RecruitGameTests.player(h, 8.5, 11.5);
        CompanionEntity her = hired(h, 8.5, 8.5, owner.getUUID());
        UUID id = her.getUUID();
        ServerLevel nether = server.getLevel(Level.NETHER);
        BlockPos bed = new BlockPos(8, 200, 8), arrivals = new BlockPos(20, 200, 8);
        TestRescue.floor(nether, bed);
        TestRescue.floor(nether, arrivals);
        TestRescue.INFIRMARY = GlobalPos.of(Level.NETHER, bed);
        h.assertTrue(her.startRiding(owner, true), "she could not be carried");
        h.startSequence().thenIdle(3).thenExecute(() -> {
            NeoForge.EVENT_BUS.post(new dev.apoc.lib.event.SortieEvent.Extract(owner, UUID.randomUUID(), ApocCompanion.id("gametest")));
            owner.teleportTo(nether, arrivals.getX() + 0.5, arrivals.getY(), arrivals.getZ() + 0.5, 0, 0);
        }).thenWaitUntil(() -> {
            RecruitGameTests.rest();
            h.assertTrue(nether.getEntity(id) instanceof CompanionEntity, "she did not come along: " + Hires.of(server).of(id));
        }).thenExecute(() -> {
            CompanionEntity there = (CompanionEntity) nether.getEntity(id);
            h.assertTrue(same(there.blockPosition(), arrivals), "she is not beside him where he arrived: " + there.blockPosition());
            h.assertTrue(TestMedical.EXTRACTED.contains(there), "apoc-medical was not told she extracted");
            h.assertTrue(hire(h, there).plight() == Plight.FINE && hire(h, there).onDuty(), "she is not well and on duty");
            clean(h);
            TestMedical.EXTRACTED.clear();
            RecruitGameTests.leave(owner);
            there.discard();
        }).thenSucceed();
    }

    /**
     * Her revival fee, on his screen (the hub's contract): refused when he cannot pay (nothing taken, she lies as she was,
     * he is told he is short), and when another mod refuses the action; paid, the fee is taken for her revival, she wakes
     * (not held, not limp) and rests, his screen showing how long.
     */
    @GameTest(template = ARENA, batch = "rescue_fee", timeoutTicks = 300)
    public static void theFeeIsPaidOnHisScreen(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = RecruitGameTests.player(h, 8.5, 11.5);
        CompanionEntity her = hired(h, 8.5, 8.5, owner.getUUID());
        TestRescue.INFIRMARY = GlobalPos.of(h.getLevel().dimension(), h.absolutePos(new BlockPos(14, 1, 14)));
        TestRescue.FEE = 2500;
        TestWallet.BALANCES.put(owner.getUUID(), 2000L);
        fall(her, her.damageSources().generic());
        TestRescue.EPOCH++;
        Consumer<PlayerActionEvent> rule = e -> {
            if (e.player() == owner && e.action().equals(HubActions.Kind.EXPEDITE.action()) && e.player().getTags().contains("barred")) e.deny(Component.literal("not now"));
        };
        NeoForge.EVENT_BUS.addListener(rule);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(hire(h, her).aboard(), "she is not aboard yet")).thenExecute(() -> {
            HubView.Mate mate = mate(owner, her);
            h.assertTrue(mate.state() == HubView.State.RESTING && mate.fee() == 2500 && !mate.canPay(), "short of her fee, his screen has " + mate);
            SquadControl.Outcome no = HubActions.act(owner, HubActions.Kind.EXPEDITE, Optional.of(her.getUUID()), Optional.empty(), mate.visit().episode(), mate.fee());
            h.assertTrue(!no.done() && key(no.message()).equals("apoc_companion.rescue.short"), "short of her fee: " + no.message());
            h.assertTrue(TestWallet.TAKEN.stream().noneMatch(t -> t.player().equals(owner.getUUID())) && hire(h, her).plight() == Plight.RESTING,
                    "short of her fee, something was taken or she woke");
            TestWallet.BALANCES.put(owner.getUUID(), 3000L);
            owner.addTag("barred");
            h.assertFalse(HubActions.act(owner, HubActions.Kind.EXPEDITE, Optional.of(her.getUUID()), Optional.empty(), mate.visit().episode(), mate.fee()).done(), "paid though the action was refused");
            owner.removeTag("barred");
            h.assertFalse(HubActions.act(owner, HubActions.Kind.EXPEDITE, Optional.of(her.getUUID()), Optional.empty(),
                    mate.visit().episode(), mate.fee() - 1).done(), "stale quote");
            SquadControl.Outcome paid = HubActions.act(owner, HubActions.Kind.EXPEDITE, Optional.of(her.getUUID()), Optional.empty(), mate.visit().episode(), mate.fee());
            h.assertTrue(paid.done() && key(paid.message()).equals("apoc_companion.care.paid"), "not paid: " + paid.message());
            h.assertTrue(TestWallet.TAKEN.contains(new TestWallet.Taken(owner.getUUID(), 2500, Rescues.REVIVAL)) && TestWallet.BALANCES.get(owner.getUUID()) == 500,
                    "her fee was not taken for her revival: " + TestWallet.TAKEN);
            Hires.Hire hire = hire(h, her);
            h.assertTrue(hire.plight() == Plight.FINE && Rescues.restLeft(hire) == 0, "paid but still resting");
            h.assertFalse(HubActions.act(owner, HubActions.Kind.EXPEDITE, Optional.of(her.getUUID()), Optional.empty(),
                    mate.visit().episode(), mate.fee()).done(), "duplicate payment");
            h.assertTrue(TestWallet.BALANCES.get(owner.getUUID()) == 500, "charged twice");
        }).thenExecute(() -> {
            NeoForge.EVENT_BUS.unregister(rule);
            clean(h);
            RecruitGameTests.leave(owner);
            her.discard();
        }).thenSucceed();
    }

    /**
     * Resting she is off duty whatever her switch says, and cannot act; switched off, she may not be put on duty, and he is
     * told how long is left. Her rest over, she is well, and on duty again by her switch.
     */
    @GameTest(template = ARENA, batch = "rescue_rest", timeoutTicks = 200)
    public static void restKeepsHerOffDuty(GameTestHelper h) {
        clean(h);
        MinecraftServer server = h.getLevel().getServer();
        ServerPlayer owner = RecruitGameTests.player(h, 8.5, 11.5);
        CompanionEntity her = hired(h, 8.5, 8.5, owner.getUUID());
        Hires hires = Hires.of(server);
        hires.setPlight(her.getUUID(), Plight.RESTING, 0, System.currentTimeMillis() + 60_000, true);
        h.assertTrue(hire(h, her).onDuty() && !CompanionQuery.get().onDuty(her.getUUID()) && !Duty.canAct(her), "resting, she is on duty or can act");
        hires.setOnDuty(her.getUUID(), false);
        SquadControl.Outcome no = Duty.set(owner, her.getUUID(), true);
        h.assertTrue(!no.done() && key(no.message()).equals("apoc_companion.duty.resting"), "resting, she was put on duty: " + no.message());
        h.assertTrue(mate(owner, her).state() == HubView.State.RESTING && mate(owner, her).restLeft() > 50, "his screen has " + mate(owner, her));
        hires.setOnDuty(her.getUUID(), true);
        hires.setPlight(her.getUUID(), Plight.RESTING, 0, System.currentTimeMillis() - 1, true);
        h.succeedWhen(() -> {
            h.assertTrue(hire(h, her).plight() == Plight.FINE, "her rest is over, and she is " + hire(h, her).plight());
            h.assertTrue(CompanionQuery.get().onDuty(her.getUUID()) && Duty.canAct(her), "rested, she is off duty or cannot act");
            clean(h);
            RecruitGameTests.leave(owner);
            her.discard();
        });
    }

    /**
     * Her rescue given up on his screen (only while she waits for it): she wakes in the infirmary at once, everything she
     * carried left in a corpse where she lay; no fee taken; she rests as long as after a revival.
     */
    @GameTest(template = ARENA, batch = "rescue_give_up")
    public static void givingUpWakesHerAboard(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = RecruitGameTests.player(h, 8.5, 11.5);
        CompanionEntity her = hired(h, 8.5, 8.5, owner.getUUID());
        BlockPos bed = h.absolutePos(new BlockPos(14, 1, 14));
        TestRescue.INFIRMARY = GlobalPos.of(h.getLevel().dimension(), bed);
        TestRescue.FEE = 2500;
        TestWallet.BALANCES.put(owner.getUUID(), 5000L);
        try {
            SquadControl.Outcome early = HubActions.act(owner, HubActions.Kind.GIVE_UP, Optional.of(her.getUUID()));
            h.assertTrue(!early.done() && key(early.message()).equals("apoc_companion.rescue.not_awaiting"), "given up while she was well: " + early.message());
            fall(her, her.damageSources().generic());
            BlockPos fell = her.blockPosition();
            SquadControl.Outcome done = HubActions.act(owner, HubActions.Kind.GIVE_UP, Optional.of(her.getUUID()));
            h.assertTrue(done.done() && key(done.message()).equals("apoc_companion.rescue.gave_up"), "not given up: " + done.message());
            Hires.Hire hire = hire(h, her);
            h.assertTrue(hire.plight() == Plight.RESTING && hire.aboard(), "given up, she is " + hire.plight() + ", aboard " + hire.aboard());
            h.assertTrue(same(her.blockPosition(), bed) && !TestMedical.HELD.contains(her) && !her.awaitingRescue(), "she did not wake in the infirmary at once");
            h.assertTrue(TestRescue.LEFT.size() == 1 && same(TestRescue.LEFT.getFirst().at().pos(), fell)
                    && TestRescue.LEFT.getFirst().items().stream().anyMatch(s -> s.is(Items.CROSSBOW)), "her things are not where she fell: " + TestRescue.LEFT);
            h.assertTrue(her.getMainHandItem().isEmpty() && Gear.of(her).get(GearSlot.BACKPACK).isEmpty(), "she took her things");
            h.assertTrue(TestWallet.TAKEN.stream().noneMatch(t -> t.player().equals(owner.getUUID())), "a fee was taken: " + TestWallet.TAKEN);
            long rest = SquadConfig.restMillis() / 1000;
            h.assertTrue(Rescues.restLeft(hire) > rest - 5 && Rescues.restLeft(hire) <= rest, "she rests " + Rescues.restLeft(hire) + " s, not " + rest);
        } finally {
            clean(h);
            RecruitGameTests.leave(owner);
            her.discard();
        }
        h.succeed();
    }

    /**
     * Her owner dead while she lives (near him, on duty): she keeps watch by his corpse, crouched within reach of it, out of
     * her squad's brain (though he is back, far off in her world) but keeping her place; he comes within reach of her: her
     * watch is over. Dead again, she keeps watch again, and at the map's refresh goes home to the arrivals hall with her
     * own things.
     */
    @GameTest(template = ARENA, batch = "rescue_watch", timeoutTicks = 900)
    public static void sheKeepsWatchByHisCorpse(GameTestHelper h) {
        clean(h);
        MinecraftServer server = h.getLevel().getServer();
        ServerPlayer[] owner = {RecruitGameTests.player(h, 3.5, 3.5)};
        CompanionEntity her = hired(h, 13.5, 13.5, owner[0].getUUID());
        BlockPos home = h.absolutePos(new BlockPos(14, 1, 2));
        TestRescue.ARRIVALS = GlobalPos.of(h.getLevel().dimension(), home);
        Vec3[] corpse = {owner[0].position()};
        h.startSequence().thenExecute(() -> {
            owner[0].kill();
            h.assertTrue(Rescues.watching(her) && hire(h, her).waiting().filter(w -> w.by().pos().equals(BlockPos.containing(corpse[0]))).isPresent(),
                    "she keeps no watch by his corpse: " + hire(h, her).waiting());
        }).thenWaitUntil(() -> {
            h.assertTrue(her.position().distanceTo(corpse[0]) <= 3.5 && her.stance() == Doing.Stance.CROUCH,
                    "she is not crouched by his corpse: " + her.position().distanceTo(corpse[0]) + " off, " + her.stance() + ", " + her.goalsRunning());
        }).thenExecute(() -> {
            ServerPlayer back = server.getPlayerList().respawn(owner[0], false, Entity.RemovalReason.KILLED);
            owner[0] = back;
            Vec3 far = h.absoluteVec(new Vec3(16.5, 1, 16.5)).add(40, 0, 40);
            // Moved, not teleported: a test player's connection still speaks for the one who died.
            back.moveTo(far.x, far.y, far.z);
        }).thenIdle(25).thenExecute(() -> {
            h.assertTrue(Rescues.watching(her) && SquadBrains.of(her) == null && !Duty.on(her), "he is back far off, and she left her watch for his squad");
            h.assertTrue(CompanionQuery.get().onDuty(her.getUUID()), "keeping watch, she gave up her place");
            Vec3 near = h.absoluteVec(new Vec3(8.5, 1, 8.5));
            owner[0].moveTo(near.x, near.y, near.z);
        }).thenWaitUntil(() -> h.assertFalse(Rescues.watching(her), "he came back for her, and she keeps watch still: he is "
                + server.getPlayerList().getPlayer(owner[0].getUUID()) + ", alive " + owner[0].isAlive() + ", " + owner[0].distanceTo(her) + " off")).thenExecute(() -> {
            corpse[0] = owner[0].position();
            owner[0].kill();
            h.assertTrue(Rescues.watching(her), "dead again, she keeps no watch");
            TestRescue.EPOCH++;
        }).thenWaitUntil(() -> {
            h.assertTrue(same(her.blockPosition(), home), "at the map's refresh she did not go home: " + her.blockPosition() + ", home " + home);
            h.assertFalse(Rescues.watching(her), "home, she keeps watch still");
            h.assertTrue(her.getItemBySlot(EquipmentSlot.HEAD).is(Items.IRON_HELMET) && her.getMainHandItem().is(Items.CROSSBOW), "she went home without her own things");
        }).thenExecute(() -> {
            clean(h);
            discardAround(h);
            RecruitGameTests.leave(owner[0]);
            her.discard();
        }).thenSucceed();
    }

    /**
     * Her hire through it all: waiting, in the infirmary and resting she is his (listed, one 千两 of his), and the world's
     * list of hires saves and reads back how she is, the epoch, her rest, whether she is aboard and her watch.
     */
    @GameTest(template = ARENA, batch = "rescue_hire")
    public static void theHireHoldsThroughIt(GameTestHelper h) {
        clean(h);
        MinecraftServer server = h.getLevel().getServer();
        UUID owner = UUID.randomUUID(), companion = UUID.randomUUID();
        Hires hires = Hires.of(server);
        hires.note(companion, owner, Hires.SENRYOU);
        try {
            GlobalPos by = GlobalPos.of(Level.OVERWORLD, new BlockPos(1, 2, 3));
            hires.setWaiting(companion, Optional.of(new Hires.Watch(by, 7)));
            for (Plight plight : Plight.values()) {
                hires.setPlight(companion, plight, 11, 1234567L, plight == Plight.RESTING);
                h.assertTrue(hires.companionsOf(owner).equals(List.of(companion)) && hires.has(owner, Hires.SENRYOU),
                        plight.getSerializedName() + ": she is not his");
                Hires read = Hires.read(hires.save(new CompoundTag(), server.registryAccess()), server.registryAccess());
                Hires.Hire back = read.of(companion).orElseThrow(() -> new AssertionError("her hire was not read back"));
                h.assertTrue(back.equals(hires.of(companion).orElseThrow()), plight.getSerializedName() + ": read back as " + back);
            }
        } finally {
            clean(h);
        }
        h.succeed();
    }
    /**
     * Her squad's brain sends no one to help up a companion who is held (waiting to be rescued: lib 1.27.0
     * {@code MedicalApi#isHeld}): getting up does nothing for her, only a surgery kit does. The medic beside her stays at
     * her place while she is held; once she is only down, the medic is sent to her (to show the brain would).
     */
    @GameTest(template = Squaddies.FIELD, batch = "rescue_brain", timeoutTicks = 400)
    public static void noOneIsSentToHelpHerUp(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = Squaddies.player(h, 20.5, 6.5, 0);
        CompanionEntity medic = Squaddies.companion(h, 15.5, 7.5, owner, null, dev.apoc.companion.brain.WeaponClass.RIFLE);
        CompanionEntity held = Squaddies.companion(h, 20.5, 10.5, owner, "gametest/assault", dev.apoc.companion.brain.WeaponClass.RIFLE);
        TestMedical.hold(held);
        h.onEachTick(() -> {
            if (TestMedical.HELD.contains(held)) {
                h.assertFalse(CasualtyGameTests.on(medic, dev.apoc.companion.brain.Job.Kind.HELP_UP, held), "the medic was sent to help one held up");
            }
        });
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(SquadBrains.of(medic) != null && SquadBrains.of(held) != null, "they are not in his squad's brain"))
                .thenIdle(80)
                .thenExecute(() -> TestMedical.HELD.remove(held))
                .thenWaitUntil(() -> h.assertTrue(CasualtyGameTests.on(medic, dev.apoc.companion.brain.Job.Kind.HELP_UP, held),
                        "once only down, no one was sent to her: " + CasualtyGameTests.what(medic, held)))
                .thenExecute(() -> {
                    clean(h);
                    Squaddies.leave(owner);
                    medic.discard();
                    held.discard();
                })
                .thenSucceed();
    }

    /**
     * One of them down (not held) whom her owner carries on his shoulder (riding him, as apoc-medical's carrying has it):
     * her squad's brain sends no one to help her up while she is carried (2026-12-19); put down, the medic is sent to her.
     */
    @GameTest(template = Squaddies.FIELD, batch = "rescue_carried", timeoutTicks = 400)
    public static void noOneHelpsUpOneCarried(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = Squaddies.player(h, 20.5, 6.5, 0);
        CompanionEntity medic = Squaddies.companion(h, 15.5, 7.5, owner, null, dev.apoc.companion.brain.WeaponClass.RIFLE);
        CompanionEntity down = Squaddies.companion(h, 20.5, 7.5, owner, "gametest/assault", dev.apoc.companion.brain.WeaponClass.RIFLE);
        boolean[] carried = {false};
        h.onEachTick(() -> {
            if (carried[0] && down.getVehicle() == owner) {
                h.assertFalse(CasualtyGameTests.on(medic, dev.apoc.companion.brain.Job.Kind.HELP_UP, down)
                        || CasualtyGameTests.on(medic, dev.apoc.companion.brain.Job.Kind.DRAG, down), "the medic was sent to one carried");
            }
        });
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(SquadBrains.of(medic) != null && SquadBrains.of(down) != null, "they are not in his squad's brain"))
                .thenExecute(() -> {
                    TestMedical.DOWN.add(down);
                    carried[0] = down.startRiding(owner, true);
                    h.assertTrue(carried[0], "she could not be carried");
                })
                .thenIdle(80)
                .thenExecute(() -> down.stopRiding())
                .thenWaitUntil(() -> h.assertTrue(CasualtyGameTests.on(medic, dev.apoc.companion.brain.Job.Kind.HELP_UP, down),
                        "put down, no one was sent to her: " + CasualtyGameTests.what(medic, down)))
                .thenExecute(() -> {
                    clean(h);
                    Squaddies.leave(owner);
                    medic.discard();
                    down.discard();
                })
                .thenSucceed();
    }

    private static void clinicBed(GameTestHelper h) {
        var state = net.minecraft.world.level.block.Blocks.WHITE_BED.defaultBlockState()
                .setValue(net.minecraft.world.level.block.BedBlock.FACING, net.minecraft.core.Direction.EAST);
        h.setBlock(new BlockPos(6, 1, 9), state.setValue(net.minecraft.world.level.block.BedBlock.PART, net.minecraft.world.level.block.state.properties.BedPart.FOOT));
        h.setBlock(new BlockPos(7, 1, 9), state.setValue(net.minecraft.world.level.block.BedBlock.PART, net.minecraft.world.level.block.state.properties.BedPart.HEAD));
    }

    private static CompanionEntity admitted(GameTestHelper h, ServerPlayer owner, double x) {
        var her = hired(h, x, 8.5, owner.getUUID());
        fall(her, her.damageSources().generic());
        h.assertTrue(Rescues.giveUp(owner, her.getUUID()).done(), "give up");
        h.assertTrue(Hires.of(owner.server).parked(her.getUUID()), "no snapshot");
        return her;
    }

    private static CompanionEntity patient(ServerPlayer owner, UUID id) {
        return dev.apoc.companion.hub.Whereabouts.find(owner.server, id);
    }

    @GameTest(template = ARENA, batch = "ward_bed", timeoutTicks = 240)
    public static void sharedBedKeepsIndependentVisitsAcrossRecall(GameTestHelper h) {
        clean(h);
        var owner = RecruitGameTests.player(h, 8.5, 11.5);
        var other = RecruitGameTests.player(h, 9.5, 11.5);
        var hires = Hires.of(owner.server);
        TestRescue.INFIRMARY = GlobalPos.of(h.getLevel().dimension(), h.absolutePos(new BlockPos(14, 1, 14)));
        UUID a = admitted(h, owner, 7.5).getUUID(), b = admitted(h, other, 9.5).getUUID();
        var plan = hires.care(a);
        long deadline = hires.of(a).orElseThrow().restUntil();
        h.assertFalse(Duty.set(owner, a, true).done() || !hires.parked(a), "no bed fallback spawned patient");
        clinicBed(h);
        h.assertFalse(Duty.set(other, a, true).done(), "bed for stranger");
        var arrive = Duty.set(owner, a, true);
        h.assertTrue(arrive.done() && patient(owner, a) != null && patient(owner, a).bed() != null, "arrival " + arrive.message().getString());
        h.assertFalse(Duty.set(other, b, true).done(), "two patients on one bed");
        h.assertFalse(hires.onDuty(a) || Duty.canAct(patient(owner, a)), "bed counts as combat duty");
        h.assertTrue(HubActions.act(owner, HubActions.Kind.NURSE, Optional.of(a), Optional.empty(), plan.episode, 0).done(), "cannot visit");
        h.startSequence().thenIdle(46).thenExecute(() -> {
            int left = plan.left();
            h.assertTrue(left < 60 && left > 55 && plan.stage() == 0, "no bedside progress " + left);
            h.assertTrue(Duty.set(owner, a, false).done() && patient(owner, a) == null, "not put away");
            h.assertTrue(!plan.attending() && hires.parked(a), "background care kept running");
            Hires copy = Hires.read(hires.save(new CompoundTag(), owner.server.registryAccess()), owner.server.registryAccess());
            h.assertTrue(copy.care(a).left() == left && copy.care(a).episode == plan.episode
                    && copy.of(a).orElseThrow().restUntil() == deadline && copy.parked(a), "visit save");
            h.assertTrue(Duty.set(other, b, true).done() && patient(other, b).bed() != null, "released bed not reusable");
            h.assertTrue(Duty.set(other, b, false).done(), "second recall");
            h.assertTrue(Duty.set(owner, a, true).done() && patient(owner, a).bed() != null && hires.care(a).left() == left, "lost visit");
            h.assertTrue(TestRescue.LEFT.size() == 2, "duplicate item drop");
            h.setBlock(new BlockPos(7, 1, 9), net.minecraft.world.level.block.Blocks.AIR);
        }).thenIdle(30).thenExecute(() -> {
            h.assertTrue(hires.parked(a) && patient(owner, a) == null, "broken bed left an entity");
            hires.setPlight(a, Plight.RESTING, 0, System.currentTimeMillis() - 1, true);
        }).thenIdle(25).thenExecute(() -> {
            h.assertTrue(hires.parked(a) && hires.plight(a) == Plight.FINE && hires.care(a) == null, "stored deadline");
            h.assertTrue(Duty.set(owner, a, true).done() && patient(owner, a).bed() == null, "stale sleeping pose");
            h.assertTrue(Duty.set(owner, a, false).done(), "could not store recovered patient");
            RecruitGameTests.leave(owner);
            RecruitGameTests.leave(other);
            clean(h);
        }).thenSucceed();
    }

    @GameTest(template = ARENA, batch = "ward_steps", timeoutTicks = 130)
    public static void allFourStagesReleaseOnceWithoutPayment(GameTestHelper h) {
        clean(h);
        var owner = RecruitGameTests.player(h, 8.5, 11.5);
        var hires = Hires.of(owner.server);
        TestRescue.INFIRMARY = GlobalPos.of(h.getLevel().dimension(), h.absolutePos(new BlockPos(14, 1, 14)));
        UUID id = admitted(h, owner, 7.5).getUUID();
        clinicBed(h);
        h.assertTrue(Duty.set(owner, id, true).done(), "bed");
        var plan = hires.care(id);
        for (int i = 0; i < 4; i++) {
            int seconds = plan.left();
            long before = hires.of(id).orElseThrow().restUntil();
            h.assertTrue(plan.stage() == i && !plan.attending(), "stage " + i);
            h.assertTrue(HubActions.act(owner, HubActions.Kind.NURSE, Optional.of(id), Optional.empty(), plan.episode, i * 2).done(), "start " + i);
            for (int t = 0; t < seconds; t++) Rescues.look(owner.server, hires.of(id).orElseThrow(), patient(owner, id));
            if (i < 3) h.assertTrue(hires.of(id).orElseThrow().restUntil() == before - plan.duration * new int[]{4, 8, 6}[i] / 30, "credit " + i);
        }
        h.assertTrue(hires.plight(id) == Plight.FINE && hires.parked(id) && hires.care(id) == null, "still resting");
        h.assertFalse(HubActions.act(owner, HubActions.Kind.NURSE, Optional.of(id), Optional.empty(), plan.episode, 0).done(), "stale visit");
        h.assertTrue(TestWallet.TAKEN.stream().noneMatch(t -> t.player().equals(owner.getUUID())), "paid for care");
        RecruitGameTests.leave(owner);
        clean(h);
        h.succeed();
    }

    @GameTest(template = ARENA, batch = "ward_choices", timeoutTicks = 160)
    public static void visitsRespectInjuryOwnershipAndANearbyMark(GameTestHelper h) {
        clean(h);
        var owner = RecruitGameTests.player(h, 8.5, 11.5);
        var other = RecruitGameTests.player(h, 9.5, 11.5);
        var hires = Hires.of(owner.server);
        TestRescue.INFIRMARY = GlobalPos.of(h.getLevel().dimension(), h.absolutePos(new BlockPos(14, 1, 14)));
        var id = admitted(h, owner, 7.5).getUUID();
        clinicBed(h);
        h.assertTrue(Duty.set(owner, id, true).done(), "not in bed");
        var her = patient(owner, id);
        var plan = hires.care(id);
        h.assertFalse(HubActions.act(other, HubActions.Kind.NURSE, Optional.of(id), Optional.empty(), plan.episode, 0).done(), "wrong owner");
        dev.apoc.companion.rescue.Ward.interact(owner, her);
        h.assertTrue(plan.attending(), "empty hand");
        for (int k = 0; k < 60; k++) Rescues.look(owner.server, hire(h, her), her);
        TestMedical.DISABLED.add(her);
        h.assertFalse(dev.apoc.companion.rescue.Ward.nurse(owner, id, 2).done(), "ignored disabled limb");
        TestMedical.DISABLED.remove(her);
        dev.apoc.companion.rescue.Ward.interact(owner, her);
        for (int k = 0; k < 120; k++) Rescues.look(owner.server, hire(h, her), her);
        h.assertTrue(plan.stage() == 2, "no review");
        dev.apoc.companion.rescue.Ward.interact(owner, her);
        owner.setShiftKeyDown(true);
        for (int k = 0; k < 5; k++) Rescues.look(owner.server, hire(h, her), her);
        h.assertTrue(plan.assisted() && plan.left() == 70, "quiet company " + plan.left());
        for (int k = 0; k < 70; k++) Rescues.look(owner.server, hire(h, her), her);
        h.assertTrue(plan.stage() == 3, "company repeated");
        dev.apoc.companion.rescue.Ward.interact(owner, her);
        h.assertFalse(dev.apoc.companion.rescue.Ward.point(owner, owner.position().add(18, 0, 0)), "distant exercise");
        h.assertTrue(dev.apoc.companion.rescue.Ward.point(owner, owner.position().add(1, 0, 0)), "nearby exercise");
        h.assertFalse(dev.apoc.companion.rescue.Ward.point(owner, owner.position()), "repeat exercise");
        for (int k = 0; k < 75; k++) Rescues.look(owner.server, hire(h, her), her);
        h.assertTrue(hires.plight(id) == Plight.FINE && hires.onDuty(id) && her.bed() == null && her.bedside() == 0, "marked return");
        var bond = hires.bond(owner.getUUID(), id);
        h.assertTrue(bond.memories().containsKey(dev.apoc.companion.bond.Bond.Event.RECOVERY)
                && bond.affection() == 0 && bond.trust() == 0, "abandonment rewards or lost memory");
        her.discard();
        RecruitGameTests.leave(owner);
        RecruitGameTests.leave(other);
        clean(h);
        h.succeed();
    }
}

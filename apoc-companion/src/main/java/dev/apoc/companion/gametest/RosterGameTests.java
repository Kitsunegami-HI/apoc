package dev.apoc.companion.gametest;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.Carried;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Outfit;
import dev.apoc.companion.hub.Duty;
import dev.apoc.companion.hub.HubActions;
import dev.apoc.companion.hub.HubView;
import dev.apoc.companion.hub.HubViews;
import dev.apoc.companion.hub.Whereabouts;
import dev.apoc.companion.recruit.Candidates;
import dev.apoc.companion.recruit.Hires;
import dev.apoc.companion.recruit.Recruiting;
import dev.apoc.companion.recruit.Roster;
import dev.apoc.companion.rescue.Plight;
import dev.apoc.companion.rescue.Rescues;
import dev.apoc.companion.shop.ShopGear;
import dev.apoc.companion.squad.SquadConfig;
import dev.apoc.gear.ApocGear;
import dev.apoc.gear.Gear;
import dev.apoc.gear.GearSlot;
import dev.apoc.lib.service.CompanionQuery;
import dev.apoc.lib.service.SquadControl;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(ApocCompanion.MODID)
@PrefixGameTestTemplate(false)
public final class RosterGameTests {
    private static final String ARENA = "gametest/arena";
    /** Keeps a chunk far from every test: with radius 0 it is loaded and nobody in it ticks, with 2 they do. */
    private static final TicketType<ChunkPos> FAR = TicketType.create("apoc_companion_roster_test", Comparator.comparingLong(ChunkPos::toLong));

    private RosterGameTests() {}

    private static void keep(ServerLevel level, BlockPos far, int radius) {
        ChunkPos chunk = new ChunkPos(far);
        level.getChunkSource().addRegionTicket(FAR, chunk, radius, chunk);
    }

    private static void letGo(ServerLevel level, BlockPos far, int radius) {
        ChunkPos chunk = new ChunkPos(far);
        level.getChunkSource().removeRegionTicket(FAR, chunk, radius, chunk);
    }

    private static void entitiesIn(GameTestHelper h, BlockPos far) {
        RecruitGameTests.rest();
        h.assertTrue(h.getLevel().areEntitiesLoaded(ChunkPos.asLong(far)), "the far chunk does not load");
    }

    private static CompanionEntity kotoba(GameTestHelper h, ServerPlayer owner) {
        h.assertTrue(Recruiting.enlist(owner, AskGameTests.candidate(h, "kotoba", 8.5, 8.5)).ok(), "join");
        CompanionEntity her = RecruitGameTests.follower(owner);
        Carried.put(her, new ItemStack(Items.EMERALD, 5));
        return her;
    }

    /** The game unloads her chunk itself: she is recalled from there, does not come back with it, and is summoned with her things. */
    @GameTest(template = ARENA, batch = "roster_chunk", timeoutTicks = 900)
    public static void sheIsRecalledFromAnUnloadedChunk(GameTestHelper h) {
        RecruitGameTests.noHires(h);
        ServerLevel level = h.getLevel();
        ServerPlayer owner = RecruitGameTests.player(h, 8.5, 10.5);
        Hires hires = Hires.of(owner.server);
        CompanionEntity her = kotoba(h, owner);
        UUID id = her.getUUID();
        BlockPos far = h.absolutePos(new BlockPos(8, 1, 8)).offset(-640, 0, -640);
        keep(level, far, 0);
        h.startSequence()
                .thenWaitUntil(() -> entitiesIn(h, far))
                .thenExecute(() -> {
                    her.moveTo(far.getBottomCenter());
                    h.assertTrue(level.getEntity(id) == her, "she is not in the far chunk");
                    letGo(level, far, 0);
                })
                .thenWaitUntil(() -> {
                    RecruitGameTests.rest();
                    h.assertTrue(her.getRemovalReason() == Entity.RemovalReason.UNLOADED_TO_CHUNK, "the far chunk does not unload");
                })
                .thenExecute(() -> {
                    h.assertTrue(HubViews.build(owner).mates().getFirst().state() == HubView.State.DISTANT, "she cannot be recalled from there");
                    h.assertTrue(Duty.set(owner, id, false).done() && hires.parked(id), "not recalled");
                    h.assertFalse(hires.isDirty(), "her recall is not written yet");
                    keep(level, far, 0);
                })
                .thenWaitUntil(() -> entitiesIn(h, far))
                .thenExecute(() -> {
                    h.assertTrue(level.getEntity(id) == null, "she came back with her chunk");
                    h.assertTrue(Duty.set(owner, id, true).done(), "not summoned");
                    h.assertTrue(Carried.count(RecruitGameTests.follower(owner), new ItemStack(Items.EMERALD)) == 5, "her things are lost, or doubled");
                    letGo(level, far, 0);
                    RecruitGameTests.leave(owner);
                    RecruitGameTests.noHires(h);
                })
                .thenSucceed();
    }

    /**
     * Her chunk is hidden and the game has not let go of her body there. She is recalled, with {@code again} summoned in
     * another world too, and the chunk is shown again: no one joins the level, her old body is just back in it. It goes.
     */
    private static void shownAgain(GameTestHelper h, boolean again) {
        RecruitGameTests.noHires(h);
        ServerLevel level = h.getLevel();
        ServerPlayer owner = RecruitGameTests.player(h, 8.5, 10.5);
        Hires hires = Hires.of(owner.server);
        CompanionEntity her = kotoba(h, owner);
        UUID id = her.getUUID();
        BlockPos far = h.absolutePos(new BlockPos(8, 1, 8)).offset(-640, 0, again ? -960 : -800);
        ServerLevel nether = owner.server.getLevel(Level.NETHER);
        keep(level, far, 0);
        h.startSequence()
                .thenWaitUntil(() -> entitiesIn(h, far))
                .thenExecute(() -> {
                    her.moveTo(far.getBottomCenter());
                    if (again) {
                        BlockPos floor = new BlockPos(8, 199, 8);
                        for (BlockPos p : BlockPos.betweenClosed(floor.offset(-4, 0, -4), floor.offset(4, 0, 4))) {
                            nether.setBlock(p, Blocks.STONE.defaultBlockState(), 3);
                            nether.setBlock(p.above(), Blocks.AIR.defaultBlockState(), 3);
                            nether.setBlock(p.above(2), Blocks.AIR.defaultBlockState(), 3);
                        }
                        owner.teleportTo(nether, 8.5, 200, 8.5, Set.of(), 0, 0);
                    }
                })
                // Moving her there loaded the chunk for a tick (NeoForge, Entity#setPosRaw).
                .thenIdle(4)
                .thenExecute(() -> {
                    letGo(level, far, 0);
                    while (level.getEntity(id) != null && level.getChunkSource().pollTask()) {}
                    h.assertTrue(level.getEntity(id) == null && !her.isRemoved(), "her body is not waiting in a hidden chunk");
                    h.assertTrue(Duty.set(owner, id, false).done(), "not recalled");
                    if (again) h.assertTrue(Duty.set(owner, id, true).done(), "not summoned in the other world");
                    keep(level, far, 2);
                    long until = System.nanoTime() + 10_000_000_000L;
                    while (level.getEntity(id) == null && System.nanoTime() < until) if (!level.getChunkSource().pollTask()) RecruitGameTests.rest();
                    h.assertTrue(level.getEntity(id) == her, "her body is not back with its chunk");
                    h.assertTrue(Whereabouts.find(owner.server, id) != her, "her old body is taken for her");
                })
                .thenWaitUntil(() -> {
                    RecruitGameTests.rest();
                    h.assertTrue(her.getRemovalReason() == Entity.RemovalReason.DISCARDED, "her old body stays");
                })
                .thenIdle(25)
                .thenExecute(() -> {
                    h.assertTrue(level.getEntity(id) == null && hires.parked(id) != again, "she is not where she should be");
                    if (!again) h.assertTrue(Duty.set(owner, id, true).done(), "not summoned");
                })
                .thenWaitUntil(() -> {
                    RecruitGameTests.rest();
                    h.assertTrue(Whereabouts.find(owner.server, id) != null, "she is not with him");
                })
                .thenExecute(() -> {
                    CompanionEntity one = RecruitGameTests.follower(owner);
                    h.assertTrue(one.level() == owner.level() && Carried.count(one, new ItemStack(Items.EMERALD)) == 5, "her things are lost, or doubled");
                    letGo(level, far, 2);
                    RecruitGameTests.leave(owner);
                    RecruitGameTests.noHires(h);
                })
                .thenSucceed();
    }

    @GameTest(template = ARENA, batch = "roster_shown", timeoutTicks = 900)
    public static void recalledHerOldBodyGoes(GameTestHelper h) {
        shownAgain(h, false);
    }

    @GameTest(template = ARENA, batch = "roster_shown_again", timeoutTicks = 900)
    public static void summonedElsewhereHerOldBodyGoes(GameTestHelper h) {
        shownAgain(h, true);
    }

    // --- the danger zone (the lead, 2026-12-24)

    /** The danger zone west of {@code x} in the arena; the infirmary in its far corner, out of it. */
    private static BlockPos danger(GameTestHelper h, double x) {
        TestRescue.reset();
        TestRescue.DANGER = AABB.encapsulatingFullBlocks(h.absolutePos(new BlockPos(0, -8, 0)), h.absolutePos(new BlockPos((int) x, 8, 16)));
        BlockPos bed = h.absolutePos(new BlockPos(14, 1, 14));
        TestRescue.INFIRMARY = GlobalPos.of(h.getLevel().dimension(), bed);
        return bed;
    }

    private static void end(GameTestHelper h, ServerPlayer owner) {
        RecruitGameTests.leave(owner);
        RecruitGameTests.noHires(h);
        TestRescue.reset();
        TestSquadControl.reset();
    }

    private static boolean press(ServerPlayer owner, HubActions.Kind kind, UUID id, String says) {
        SquadControl.Outcome done = HubActions.act(owner, kind, Optional.of(id));
        if (!(done.message().getContents() instanceof TranslatableContents t) || !t.getKey().equals("apoc_companion.duty." + says)) {
            throw new GameTestAssertException(kind + " says " + done.message().getString() + ", not " + says);
        }
        return done.done();
    }

    /** All she had ({@link #kotoba}) lies in one corpse at {@code at}, and she rests at {@code bed}, hurt, empty-handed and off duty. */
    private static void leftBehind(GameTestHelper h, ServerPlayer owner, UUID id, BlockPos at, BlockPos bed) {
        h.assertTrue(Hires.of(owner.server).parked(id) && Whereabouts.find(owner.server, id) == null, "patient not stored");
        CompanionEntity her = Roster.asKept(owner.serverLevel(), id).orElseThrow();
        h.assertTrue(her.blockPosition().closerThan(bed, 2), "she is not in the infirmary");
        h.assertTrue(TestRescue.LEFT.size() == 1 && TestRescue.LEFT.getFirst().at().pos().closerThan(at, 2) && TestRescue.LEFT.getFirst().owner().equals(owner.getUUID()),
                "her things are not where she was: " + TestRescue.LEFT);
        List<ItemStack> left = TestRescue.LEFT.getFirst().items();
        h.assertTrue(left.stream().anyMatch(s -> s.is(ApocGear.DAYPACK.get())) && left.stream().anyMatch(s -> ItemStack.isSameItem(s, ShopGear.gun())), "some are missing: " + left);
        h.assertTrue(her.getMainHandItem().isEmpty() && Gear.of(her).get(GearSlot.BACKPACK).isEmpty(), "she took some along");
        Hires.Hire hire = Hires.of(owner.server).of(id).orElseThrow();
        long rest = SquadConfig.restMillis() / 1000;
        h.assertTrue(hire.plight() == Plight.RESTING && hire.aboard() && Rescues.restLeft(hire) > rest - 60 && Rescues.restLeft(hire) <= rest, "she does not rest: " + hire);
        h.assertTrue(her.getHealth() <= her.getMaxHealth() * 0.31F && TestMedical.EXTRACTED.stream().anyMatch(c -> c.getUUID().equals(id)), "she is not hurt: " + her.getHealth());
        h.assertTrue(CompanionQuery.get().onDutyOf(owner.getUUID()).isEmpty() && !hire.onDuty(), "she keeps her place in the squad");
    }

    /**
     * Recalled in a safe place she comes away with her things, sure or not. In the danger zone his screen says what it
     * costs, the plain recall is refused and changes nothing, and the sure one leaves all she carries there.
     */
    @GameTest(template = ARENA, batch = "roster_abandon")
    public static void recalledOutOfDangerSheLeavesHerThings(GameTestHelper h) {
        RecruitGameTests.noHires(h);
        ServerPlayer owner = RecruitGameTests.player(h, 8.5, 10.5);
        Hires hires = Hires.of(owner.server);
        try {
            UUID id = kotoba(h, owner).getUUID();
            TestRescue.reset();
            for (HubActions.Kind kind : List.of(HubActions.Kind.DUTY_OFF, HubActions.Kind.ABANDON)) {
                h.assertTrue(HubViews.build(owner).mate(id).orElseThrow().abandon() == -1, "a safe place counts as danger");
                h.assertTrue(press(owner, kind, id, "off") && hires.parked(id) && TestRescue.LEFT.isEmpty(), "recalled in a safe place, she is not in the roster");
                h.assertTrue(press(owner, HubActions.Kind.DUTY_ON, id, "on"), "not summoned");
                h.assertTrue(Carried.count(RecruitGameTests.follower(owner), new ItemStack(Items.EMERALD)) == 5, "she lost her things in a safe place");
            }
            BlockPos bed = danger(h, 13);
            CompanionEntity her = RecruitGameTests.follower(owner);
            BlockPos at = her.blockPosition();
            h.assertTrue(HubViews.build(owner).mate(id).orElseThrow().abandon() == SquadConfig.restMillis() / 60_000, "his screen does not tell");
            h.assertFalse(press(owner, HubActions.Kind.DUTY_OFF, id, "danger"), "recalled unasked");
            h.assertTrue(Whereabouts.find(owner.server, id) == her && hires.onDuty(id) && hires.of(id).orElseThrow().plight() == Plight.FINE
                    && Carried.count(her, new ItemStack(Items.EMERALD)) == 5 && TestRescue.LEFT.isEmpty(), "refused, something changed");
            TestMedical.down(her, true);
            h.assertFalse(press(owner, HubActions.Kind.ABANDON, id, "cannot_act"), "recalled while down");
            TestMedical.down(her, false);
            h.assertTrue(press(owner, HubActions.Kind.ABANDON, id, "abandoned"), "not recalled though he is sure");
            leftBehind(h, owner, id, at, bed);
        } finally {
            end(h, owner);
        }
        h.succeed();
    }

    /** The same from a chunk that is not loaded: it is, for her things to be left there. */
    @GameTest(template = ARENA, batch = "roster_abandon_far", timeoutTicks = 900)
    public static void recalledFromAnUnloadedChunkTheyStayThere(GameTestHelper h) {
        RecruitGameTests.noHires(h);
        ServerLevel level = h.getLevel();
        ServerPlayer owner = RecruitGameTests.player(h, 8.5, 10.5);
        CompanionEntity her = kotoba(h, owner);
        UUID id = her.getUUID();
        BlockPos far = h.absolutePos(new BlockPos(8, 1, 8)).offset(-640, 0, -1120);
        BlockPos bed = danger(h, 0);
        TestRescue.DANGER = new AABB(far).inflate(8);
        keep(level, far, 0);
        h.startSequence()
                .thenWaitUntil(() -> entitiesIn(h, far))
                .thenExecute(() -> {
                    her.moveTo(far.getBottomCenter());
                    letGo(level, far, 0);
                })
                .thenWaitUntil(() -> {
                    RecruitGameTests.rest();
                    h.assertTrue(her.getRemovalReason() == Entity.RemovalReason.UNLOADED_TO_CHUNK, "the far chunk does not unload");
                })
                .thenExecute(() -> {
                    h.assertFalse(press(owner, HubActions.Kind.DUTY_OFF, id, "danger"), "recalled from there unasked");
                    h.assertFalse(Hires.of(owner.server).parked(id), "refused, she is in the roster");
                    h.assertTrue(press(owner, HubActions.Kind.ABANDON, id, "abandoned"), "not recalled though he is sure");
                })
                .thenWaitUntil(() -> {
                    RecruitGameTests.rest();
                    h.assertTrue(Hires.of(owner.server).of(id).orElseThrow().aboard(), "she is not fetched");
                })
                .thenExecute(() -> {
                    leftBehind(h, owner, id, far, bed);
                    end(h, owner);
                })
                .thenSucceed();
    }

    /**
     * She stands in the danger zone and he does not: logging off he does not bring her home. She stays there with her
     * things, a chunk unloaded or not, and is not summoned as he comes back.
     */
    @GameTest(template = ARENA, batch = "roster_left", timeoutTicks = 400)
    public static void loggingOffDoesNotBringHerHome(GameTestHelper h) {
        RecruitGameTests.noHires(h);
        ServerPlayer owner = RecruitGameTests.player(h, 8.5, 10.5);
        Hires hires = Hires.of(owner.server);
        CompanionEntity her = kotoba(h, owner);
        UUID id = her.getUUID();
        danger(h, 6);
        her.moveTo(h.absolutePos(new BlockPos(3, 1, 3)).getBottomCenter());
        owner.moveTo(h.absolutePos(new BlockPos(13, 1, 13)).getBottomCenter());
        RecruitGameTests.leave(owner);
        // Brought round by somebody while he is away: well again, she still stays.
        hires.setPlight(id, Plight.AWAITING, 0, 0, false);
        hires.setPlight(id, Plight.FINE, 0, 0, false);
        ServerPlayer[] back = {null};
        h.startSequence()
                .thenExecuteFor(45, () -> h.assertTrue(Whereabouts.find(owner.server, id) == her && !hires.parked(id), "he logged off, and she is gone from there"))
                .thenExecute(() -> {
                    h.assertTrue(Carried.count(her, new ItemStack(Items.EMERALD)) == 5, "she lost her things");
                    her.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
                    h.assertFalse(hires.parked(id), "her chunk unloaded, she is in the roster");
                    back[0] = RecruitGameTests.player(h, 13.5, 13.5, owner.getUUID());
                })
                .thenExecuteFor(45, () -> h.assertTrue(Whereabouts.find(owner.server, id) == null && !hires.parked(id), "he is back, and she is beside him"))
                .thenExecute(() -> {
                    HubView.Mate mate = HubViews.build(back[0]).mate(id).orElseThrow();
                    h.assertTrue(mate.state() == HubView.State.DISTANT && mate.abandon() >= 0, "his screen has her " + mate.state());
                    end(h, back[0]);
                })
                .thenSucceed();
    }

    /**
     * Both in the danger zone as he logs off: she comes back with him, beside him if he is there again ({@code there}), else
     * where she was.
     */
    private static void offAndBack(GameTestHelper h, boolean there) {
        RecruitGameTests.noHires(h);
        ServerPlayer owner = RecruitGameTests.player(h, 8.5, 10.5);
        Hires hires = Hires.of(owner.server);
        CompanionEntity her = kotoba(h, owner);
        UUID id = her.getUUID();
        danger(h, 10);
        BlockPos was = h.absolutePos(new BlockPos(9, 1, 2));
        her.moveTo(was.getBottomCenter());
        RecruitGameTests.leave(owner);
        h.assertTrue(hires.parked(id), "he logged off beside her, and she is not in the roster");
        ServerPlayer back = RecruitGameTests.player(h, there ? 2.5 : 14.5, 14.5, owner.getUUID());
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(Whereabouts.find(back.server, id) != null, "she does not come back"))
                .thenExecute(() -> {
                    CompanionEntity one = RecruitGameTests.follower(back);
                    h.assertTrue(there ? one.distanceTo(back) < 6 : one.blockPosition().closerThan(was, 2), "she came back " + one.distanceTo(back) + " blocks from him");
                    h.assertTrue(Carried.count(one, new ItemStack(Items.EMERALD)) == 5, "her things are lost, or doubled");
                    end(h, back);
                })
                .thenSucceed();
    }

    @GameTest(template = ARENA, batch = "roster_danger_there")
    public static void backInTheDangerZoneSheIsBesideHim(GameTestHelper h) {
        offAndBack(h, true);
    }

    @GameTest(template = ARENA, batch = "roster_danger_elsewhere")
    public static void backElsewhereSheIsWhereSheWas(GameTestHelper h) {
        offAndBack(h, false);
    }

    /** She waits for a place in his squad to come back into the danger zone: to call that off is to recall her out of it. */
    @GameTest(template = ARENA, batch = "roster_danger_pending")
    public static void calledOffInTheDangerZoneSheLeavesHerThings(GameTestHelper h) {
        RecruitGameTests.noHires(h);
        ServerPlayer owner = RecruitGameTests.player(h, 8.5, 10.5);
        UUID id = kotoba(h, owner).getUUID();
        BlockPos bed = danger(h, 13);
        BlockPos at = RecruitGameTests.follower(owner).blockPosition();
        RecruitGameTests.leave(owner);
        ServerPlayer back = RecruitGameTests.player(h, 8.5, 10.5, owner.getUUID());
        try {
            h.assertTrue(HubViews.build(back).mate(id).orElseThrow().abandon() >= 0, "his screen does not tell");
            h.assertFalse(press(back, HubActions.Kind.DUTY_OFF, id, "danger"), "called off unasked");
            h.assertTrue(Hires.of(back.server).parked(id), "refused, she is out of the roster");
            h.assertTrue(press(back, HubActions.Kind.ABANDON, id, "abandoned"), "not called off though he is sure");
            leftBehind(h, back, id, at, bed);
        } finally {
            end(h, back);
        }
        h.succeed();
    }

    /**
     * She joins the level on duty: a full cabin of the ark's ({@code CabinGuard}) lets his squad mates in and turns other
     * creatures away. Turned away all the same, she is in the roster as she was.
     */
    @GameTest(template = ARENA, batch = "roster_cabin")
    public static void sheIsOnDutyAsSheJoins(GameTestHelper h) {
        RecruitGameTests.noHires(h);
        ServerPlayer owner = RecruitGameTests.player(h, 8.5, 10.5);
        Hires hires = Hires.of(owner.server);
        UUID id = kotoba(h, owner).getUUID();
        boolean[] shut = {true};
        Consumer<EntityJoinLevelEvent> cabin = e -> {
            if (e.getEntity().getUUID().equals(id) && (shut[0] || !CompanionQuery.get().onDuty(id))) e.setCanceled(true);
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.LOW, cabin);
        try {
            h.assertTrue(Duty.set(owner, id, false).done(), "not recalled");
            h.assertFalse(Duty.set(owner, id, true).done(), "summoned though turned away");
            h.assertTrue(hires.parked(id) && !hires.of(id).orElseThrow().onDuty() && Whereabouts.find(owner.server, id) == null, "turned away, she is not back in the roster");
            shut[0] = false;
            h.assertTrue(Duty.set(owner, id, true).done() && hires.onDuty(id), "a full cabin turns her away");
            h.assertTrue(Carried.count(RecruitGameTests.follower(owner), new ItemStack(Items.EMERALD)) == 5, "her things are lost, or doubled");
        } finally {
            NeoForge.EVENT_BUS.unregister(cabin);
            RecruitGameTests.leave(owner);
            RecruitGameTests.noHires(h);
        }
        h.succeed();
    }

    @GameTest(template = ARENA, batch = "roster_shared")
    public static void bothPlayersCanAskAllSixAtOnePost(GameTestHelper h) {
        RecruitGameTests.noHires(h);
        ServerPlayer a = RecruitGameTests.player(h, 8.5, 8.5);
        ServerPlayer b = RecruitGameTests.player(h, 9.5, 8.5);
        Hires hires = Hires.of(a.server);
        try {
            BlockPos pos = h.absolutePos(new BlockPos(8, 1, 8));
            List<CompanionEntity> posts = Candidates.stand(h.getLevel(), pos).stream().filter(c -> !c.reserve()).toList();
            h.assertTrue(posts.size() == 6, "missing posts");
            for (CompanionEntity post : posts) {
                for (ServerPlayer player : List.of(a, b)) {
                    // The test squad has four places including the player. Keep all six hires, three deployed.
                    var roster = hires.companionsOf(player.getUUID());
                    if (roster.stream().filter(hires::onDuty).count() == TestSquads.CAP - 1) {
                        h.assertTrue(Recruiting.checkAsk(player, post) == Recruiting.Outcome.SQUAD_FULL, "did not respect squad cap");
                        h.assertTrue(Duty.set(player, roster.stream().filter(hires::onDuty).findFirst().orElseThrow(), false).done(), "could not make room");
                    }
                    h.assertTrue(Recruiting.enlist(player, post).ok(), "could not recruit " + post.character());
                    h.assertTrue(Recruiting.enlist(player, post) == Recruiting.Outcome.HAS_ONE, "repeat click accepted");
                }
                h.assertTrue(post.candidate() && post.getOwnerUUID() == null, "recruitment took a post");
            }
            List<UUID> first = hires.companionsOf(a.getUUID()), second = hires.companionsOf(b.getUUID());
            h.assertTrue(first.size() == posts.size() && second.size() == posts.size() && java.util.Collections.disjoint(first, second), "shared roster");
            h.assertFalse(Duty.set(b, first.getFirst(), false).done(), "another player recalled her");
            RecruitGameTests.leave(a);
            h.assertTrue(first.stream().allMatch(id -> hires.parked(id) && Whereabouts.find(b.server, id) == null), "offline entities left behind");
            h.assertTrue(second.stream().filter(hires::parked).count() == posts.size() - (TestSquads.CAP - 1)
                    && second.stream().allMatch(id -> (Whereabouts.find(b.server, id) == null) == hires.parked(id)), "wrong owner affected");
            h.assertTrue(Candidates.stand(h.getLevel(), pos).isEmpty(), "posts multiplied");
        } finally {
            RecruitGameTests.leave(a);
            RecruitGameTests.leave(b);
            RecruitGameTests.noHires(h);
        }
        h.succeed();
    }

    @GameTest(template = ARENA, batch = "roster_rejoin", timeoutTicks = 120)
    public static void reconnectOnlyRestoresPreviouslyDeployedCompanions(GameTestHelper h) {
        RecruitGameTests.noHires(h);
        ServerPlayer a = RecruitGameTests.player(h, 8.5, 9.5);
        UUID owner = a.getUUID();
        Hires hires = Hires.of(a.server);
        CompanionEntity post = AskGameTests.candidate(h, "kotoba", 6.5, 8.5);
        h.assertTrue(Recruiting.enlist(a, post).ok(), "first join");
        CompanionEntity her = RecruitGameTests.follower(a);
        UUID id = her.getUUID();
        her.setSatiety(61);
        her.setHealth(13);
        her.setOutfit(Outfit.SHOP);
        Carried.put(her, new ItemStack(Items.EMERALD, 7));
        h.assertTrue(Recruiting.enlist(a, AskGameTests.candidate(h, "nekoyashiki", 7.5, 8.5)).ok(), "second join");
        UUID off = hires.companionsOf(owner).getLast();
        h.assertTrue(Duty.set(a, off, false).done() && Duty.set(a, off, false).done(), "recall was not idempotent");
        RecruitGameTests.leave(a);
        h.assertFalse(hires.isDirty(), "his logout is not written yet");
        h.assertTrue(her.isRemoved() && CompanionQuery.get().onDutyOf(owner).isEmpty(), "logout did not release places");
        var registries = h.getLevel().registryAccess();
        CompoundTag tag = hires.save(new CompoundTag(), registries);
        Hires read = Hires.read(tag, registries);
        h.assertTrue(read.parked(id) && read.parked(off) && read.of(id).orElseThrow().onDuty()
                && !read.of(off).orElseThrow().onDuty() && tag.equals(read.save(new CompoundTag(), registries)), "saved intent or body lost");
        ServerPlayer back = RecruitGameTests.player(h, 12.5, 12.5, owner);
        h.startSequence().thenIdle(24).thenExecute(() -> {
            try {
                CompanionEntity restored = Whereabouts.find(back.server, id);
                h.assertTrue(restored != null && restored != her && restored.distanceTo(back) < 6, "no restore near owner");
                h.assertTrue(restored.satiety() == 61 && restored.getHealth() == 13 && restored.outfit() == Outfit.SHOP, "condition reset");
                h.assertTrue(Carried.count(restored, new ItemStack(Items.EMERALD)) == 7, "inventory lost or doubled");
                h.assertTrue(hires.parked(off) && Whereabouts.find(back.server, off) == null && CompanionQuery.get().onDutyOf(owner).equals(List.of(id)),
                        "recalled companion returned too");
                h.assertTrue(Duty.set(back, id, true).done() && Whereabouts.find(back.server, id) == restored, "duplicate summon");
                h.assertTrue(Duty.set(back, off, true).done() && Whereabouts.find(back.server, off) != null, "manual return failed");
            } finally {
                RecruitGameTests.leave(back);
                RecruitGameTests.noHires(h);
            }
        }).thenSucceed();
    }

    @GameTest(template = ARENA, batch = "roster_blocked")
    public static void noFootingCostsNothingAndDoesNotConsumeSnapshots(GameTestHelper h) {
        RecruitGameTests.noHires(h);
        ServerPlayer owner = RecruitGameTests.player(h, 8.5, 8.5);
        Hires hires = Hires.of(owner.server);
        CompanionEntity post = ShopkeeperGameTests.senryou(h, 2.5, 8.5);
        TestWallet.BALANCES.put(owner.getUUID(), Recruiting.price());
        try {
            for (BlockPos p : BlockPos.betweenClosed(new BlockPos(4, 1, 4), new BlockPos(12, 3, 12))) {
                if (p.getX() != 8 || p.getZ() != 8) h.setBlock(p, net.minecraft.world.level.block.Blocks.STONE);
            }
            h.assertTrue(Recruiting.hire(owner, post) == Recruiting.Outcome.NO_SPACE && Recruiting.balance(owner) == Recruiting.price()
                    && hires.companionsOf(owner.getUUID()).isEmpty(), "blocked recruitment charged the player");
            var clear = h.absolutePos(new BlockPos(2, 1, 6)).getBottomCenter();
            var sealed = owner.position();
            owner.moveTo(clear);
            h.assertTrue(Recruiting.hire(owner, post).ok(), "could not try again on open ground");
            CompanionEntity her = RecruitGameTests.follower(owner);
            UUID id = her.getUUID();
            her.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
            h.assertTrue(HubViews.build(owner).mates().getFirst().state() == HubView.State.DISTANT, "missing remote recall");
            h.assertTrue(Duty.set(owner, id, false).done() && hires.parked(id), "remote recall failed");
            owner.moveTo(sealed);
            h.assertFalse(Duty.set(owner, id, true).done() || !hires.parked(id) || hires.onDuty(id), "blocked summon lost her");
            owner.moveTo(clear);
            h.assertTrue(Duty.set(owner, id, true).done() && RecruitGameTests.follower(owner).getUUID().equals(id), "retry failed");
        } finally {
            RecruitGameTests.leave(owner);
            RecruitGameTests.noHires(h);
        }
        h.succeed();
    }

    @GameTest(template = ARENA, batch = "roster_post", timeoutTicks = 60)
    public static void aDisplacedPostKeepsItsHome(GameTestHelper h) {
        CompanionEntity post = AskGameTests.candidate(h, "kotoba", 3.5, 8.5);
        BlockPos home = post.getRestrictCenter();
        post.moveTo(h.absolutePos(new BlockPos(12, 1, 8)).getBottomCenter());
        CompanionEntity copy = ApocCompanion.COMPANION.get().create(h.getLevel());
        copy.load(post.saveWithoutId(new CompoundTag()));
        h.assertTrue(copy.candidate() && copy.getRestrictCenter().equals(home), "home changed on save");
        h.startSequence().thenIdle(4).thenExecute(() -> h.assertTrue(post.isAlive() && post.blockPosition().closerThan(home, 3),
                "a push made a roaming candidate")).thenSucceed();
    }

    @GameTest(template = ARENA, batch = "roster_unload")
    public static void unloadedChunkCannotDuplicateARecalledHire(GameTestHelper h) {
        RecruitGameTests.noHires(h);
        ServerPlayer a = RecruitGameTests.player(h, 8.5, 10.5);
        Hires hires = Hires.of(a.server);
        h.assertTrue(Recruiting.enlist(a, AskGameTests.candidate(h, "kotoba", 8.5, 8.5)).ok(), "join");
        CompanionEntity her = RecruitGameTests.follower(a);
        UUID id = her.getUUID();
        CompoundTag old = her.saveWithoutId(new CompoundTag());
        her.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        RecruitGameTests.leave(a);
        h.assertTrue(hires.parked(id), "unloaded companion not stored");
        ServerPlayer back = RecruitGameTests.player(h, 8.5, 10.5, a.getUUID());
        try {
            TestSquadControl.form(a.getUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
            Hires.Hire hire = hires.of(id).orElseThrow();
            Roster.tick(back.server, hires, hire, null);
            h.assertTrue(hires.parked(id) && HubViews.build(back).mates().getFirst().state() == HubView.State.RETURNING, "ignored full squad");
            TestSquadControl.reset();
            Roster.tick(back.server, hires, hire, null);
            CompanionEntity restored = RecruitGameTests.follower(back);
            restored.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
            CompanionEntity stale = ApocCompanion.COMPANION.get().create(h.getLevel());
            stale.load(old);
            h.assertFalse(h.getLevel().addFreshEntity(stale), "older chunk copy accepted");
        } finally {
            TestSquadControl.reset();
            RecruitGameTests.leave(back);
            RecruitGameTests.noHires(h);
        }
        h.succeed();
    }
}

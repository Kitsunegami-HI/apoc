package dev.apoc.companion.gametest;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.Carried;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.CompanionMenu;
import dev.apoc.companion.Outfit;
import dev.apoc.companion.hub.HubActions;
import dev.apoc.companion.hub.HubPayloads;
import dev.apoc.companion.hub.HubView;
import dev.apoc.companion.hub.HubViews;
import dev.apoc.companion.hub.Whereabouts;
import dev.apoc.companion.recruit.Hires;
import dev.apoc.companion.recruit.Recruiting;
import dev.apoc.companion.squad.Engagement;
import dev.apoc.companion.squad.OrderKind;
import dev.apoc.gear.ApocGear;
import dev.apoc.gear.Gear;
import dev.apoc.gear.GearSlot;
import dev.apoc.lib.service.CompanionQuery;
import dev.apoc.lib.service.SquadControl;
import dev.apoc.lib.service.SquadView;
import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The integrated screen on the server (design doc: companions, the integrated screen): what its view holds, tab by tab,
 * and that it holds nothing a player could not know; its squad buttons going through the lib's {@code SquadControl}; the
 * on-duty switch (places, who may, when she cannot act, and that off duty she does not follow); her look and her
 * equipment from it; where she was last seen. Without apoc-raid and apoc-medical: their stand-ins
 * ({@link TestSquadControl}, {@link TestSquads}, {@link TestMedical}). Who has taken 千两 on is the world's, so each test is a
 * batch of its own, and begins and ends with nobody taken on and no squads.
 */
@GameTestHolder(ApocCompanion.MODID)
@PrefixGameTestTemplate(false)
public final class HubGameTests {
    private static final String ARENA = "gametest/arena";

    private HubGameTests() {}

    private static void clean(GameTestHelper h) {
        RecruitGameTests.noHires(h);
        TestSquadControl.reset();
        TestMedical.DOWN.clear();
        TestMedical.OUT.clear();
    }

    /** 千两 taken on by {@code owner}: a crossbow in her hand, a daypack holding {@code pack} alone. */
    private static CompanionEntity hired(GameTestHelper h, double x, double z, UUID owner, ItemStack... pack) {
        CompanionEntity her = ShopkeeperGameTests.senryou(h, x, z);
        Recruiting.join(her, owner);
        Gear.of(her).set(GearSlot.BACKPACK, ApocGear.DAYPACK.toStack());
        for (ItemStack s : pack) Carried.put(her, s.copy());
        return her;
    }

    /** Another companion, {@code owner}'s, as the world notes her (one not 千两: a player has one 千两 at most). */
    private static CompanionEntity another(GameTestHelper h, double x, double z, UUID owner, boolean onDuty) {
        CompanionEntity her = h.spawn(ApocCompanion.COMPANION.get(), new Vec3(x, 1, z));
        her.setOwnerUUID(owner);
        Hires hires = Hires.of(h.getLevel().getServer());
        hires.note(her.getUUID(), owner, "gametest");
        hires.setOnDuty(her.getUUID(), onDuty);
        return her;
    }

    private static List<UUID> ids(List<HubView.Member> rows) {
        return rows.stream().map(HubView.Member::id).toList();
    }

    private static HubView.Member row(GameTestHelper h, HubView view, UUID id) {
        return view.squad().stream().filter(m -> m.id().equals(id)).findFirst().orElseThrow(() -> new AssertionError("no row for " + id));
    }

    /**
     * The view, tab by tab. His squad: him (leading), his 千两, his squad mate and the mate's companion on duty, in that
     * order; not the mate's companion off duty, not a stranger nor the stranger's companion; each with how they are, their
     * health and where they are; a companion with her order and her owner's rule. Whom he may ask in: the stranger, by name
     * alone. His companions: 千两 alone, with her gun and its kind, the rounds in it and those she carries, her medicine,
     * where she is, whether she can act and is within reach. The places left. The stranger's view has none of them, and the
     * mate's has his own companion off duty (he switches her), and 千两 as not his. It reads back as it was written.
     */
    @GameTest(template = ARENA, batch = "hub_view")
    public static void theViewShowsHisSquadAndHisCompanionsAndNoMore(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = RecruitGameTests.player(h, 8.5, 10.5), mate = RecruitGameTests.player(h, 4.5, 4.5),
                stranger = RecruitGameTests.player(h, 14.5, 2.5);
        CompanionEntity her = hired(h, 8.5, 8.5, owner.getUUID(), new ItemStack(Items.ARROW, 5), new ItemStack(Items.PAPER, 2));
        CompanionEntity mates = another(h, 4.5, 6.5, mate.getUUID(), true), matesOff = another(h, 2.5, 6.5, mate.getUUID(), false),
                strangers = another(h, 14.5, 4.5, stranger.getUUID(), true);
        try {
            TestSquadControl.form(owner.getUUID(), mate.getUUID());
            HubView view = HubViews.build(owner);
            h.assertTrue(view.squads() && view.leads(), "squads " + view.squads() + ", leads " + view.leads());
            h.assertTrue(ids(view.squad()).equals(List.of(owner.getUUID(), her.getUUID(), mate.getUUID(), mates.getUUID())), "his squad is " + ids(view.squad()));
            HubView.Member me = row(h, view, owner.getUUID()), them = row(h, view, mate.getUUID()), senryou = row(h, view, her.getUUID());
            h.assertTrue(me.player() && me.leader() && me.state() == HubView.State.FINE && me.health() == 1, "his own row is " + me);
            h.assertTrue(me.spot().filter(s -> s.live() && s.pos().equals(owner.blockPosition())).isPresent(), "his place is " + me.spot());
            h.assertTrue(them.player() && !them.leader() && them.spot().filter(s -> s.pos().equals(mate.blockPosition())).isPresent(),
                    "his squad mate's row is " + them);
            h.assertTrue(!senryou.player() && senryou.mine() && senryou.onDuty() && senryou.order().equals(Optional.of(OrderKind.FOLLOW))
                    && senryou.engagement().equals(Optional.of(Engagement.ON_MY_LEAD)), "千两's row is " + senryou);
            h.assertFalse(row(h, view, mates.getUUID()).mine(), "his mate's companion is his");
            // Players the other tests left online are in no squad too: he may ask them in as well.
            List<UUID> askable = view.candidates().stream().map(HubView.Candidate::id).toList();
            h.assertTrue(askable.contains(stranger.getUUID()) && !askable.contains(owner.getUUID()) && !askable.contains(mate.getUUID()),
                    "he may ask in " + view.candidates());
            h.assertTrue(view.room() == 0, "four in the squad leave " + view.room() + " places");
            h.assertTrue(view.mates().size() == 1, "he has " + view.mates().size() + " companions");
            HubView.Mate mine = view.mates().getFirst();
            h.assertTrue(mine.id().equals(her.getUUID()) && mine.who().equals(Hires.SENRYOU) && mine.onDuty() && mine.state() == HubView.State.FINE
                    && mine.health() == 1 && mine.entity() == her.getId(), "his companion is " + mine);
            h.assertTrue(mine.held().is(Items.CROSSBOW) && mine.gunClass().equals("crossbow") && mine.loaded() == 0 && mine.carried() == 5
                    && mine.medicine() == 2, "her arms are " + mine.held() + " " + mine.gunClass() + " " + mine.loaded() + "/" + mine.carried() + ", medicine " + mine.medicine());
            h.assertTrue(mine.canAct() && mine.inReach() && mine.outfit() == Outfit.FIELD && mine.order() == OrderKind.FOLLOW, "she is " + mine);
            h.assertTrue(mine.spot().filter(s -> s.live() && s.pos().equals(her.blockPosition())).isPresent(), "her place is " + mine.spot());

            HubView theirs = HubViews.build(mate);
            h.assertFalse(theirs.leads(), "his mate leads");
            h.assertTrue(ids(theirs.squad()).equals(List.of(owner.getUUID(), her.getUUID(), mate.getUUID(), mates.getUUID(), matesOff.getUUID())),
                    "his mate's squad is " + ids(theirs.squad()));
            h.assertTrue(!row(h, theirs, her.getUUID()).mine() && row(h, theirs, matesOff.getUUID()).mine() && !row(h, theirs, matesOff.getUUID()).onDuty(),
                    "his mate's rows for 千两 and his own off duty are wrong");
            h.assertTrue(theirs.mates().size() == 2, "his mate has " + theirs.mates().size() + " companions");

            HubView strangers2 = HubViews.build(stranger);
            h.assertTrue(ids(strangers2.squad()).equals(List.of(stranger.getUUID(), strangers.getUUID())), "the stranger sees " + ids(strangers2.squad()));
            List<UUID> strangerAsks = strangers2.candidates().stream().map(HubView.Candidate::id).toList();
            h.assertTrue(!strangerAsks.contains(owner.getUUID()) && !strangerAsks.contains(mate.getUUID()) && !strangerAsks.contains(stranger.getUUID()),
                    "the stranger may ask in " + strangers2.candidates());
            h.assertTrue(strangers2.mates().size() == 1 && strangers2.mates().getFirst().id().equals(strangers.getUUID()), "the stranger has " + strangers2.mates());

            RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), h.getLevel().registryAccess());
            HubView.STREAM_CODEC.encode(buf, view);
            HubView read = HubView.STREAM_CODEC.decode(buf);
            h.assertTrue(read.squad().equals(view.squad()) && read.candidates().equals(view.candidates()) && read.room() == view.room()
                    && read.invitation().equals(view.invitation()) && read.engagement() == view.engagement(), "the view reads back otherwise");
            HubView.Mate back = read.mates().getFirst();
            h.assertTrue(ItemStack.matches(back.held(), mine.held()) && back.carried() == mine.carried() && back.spot().equals(mine.spot())
                    && back.name().equals(mine.name()) && back.order() == mine.order(), "her card reads back otherwise");
        } finally {
            clean(h);
            for (ServerPlayer p : List.of(owner, mate, stranger)) RecruitGameTests.leave(p);
            for (CompanionEntity c : List.of(her, mates, matesOff, strangers)) c.discard();
        }
        h.succeed();
    }

    /**
     * The squad's buttons go through the lib's {@code SquadControl}, as its provider rules: ask a player in, who sees the
     * invitation in his view, turns it down, is asked again and takes it up; the leader puts him out; one leaves. Asking
     * in a player who is not online goes nowhere; a player some rule refuses (as apoc-medical refuses one down) does nothing.
     */
    @GameTest(template = ARENA, batch = "hub_squad")
    public static void theSquadButtonsGoThroughTheContract(GameTestHelper h) {
        clean(h);
        ServerPlayer leader = RecruitGameTests.player(h, 4.5, 4.5), other = RecruitGameTests.player(h, 12.5, 12.5);
        try {
            h.assertTrue(HubActions.act(leader, HubActions.Kind.INVITE, Optional.of(other.getUUID())).done(), "could not ask him in");
            h.assertTrue(TestSquadControl.CALLS.getLast().equals(new TestSquadControl.Call("invite", leader.getUUID(), other.getUUID())),
                    "the contract was asked " + TestSquadControl.CALLS);
            HubView.Invite held = HubViews.build(other).invitation().orElse(null);
            h.assertTrue(held != null && held.from().getString().equals(leader.getGameProfile().getName()) && held.seconds() == 60,
                    "his view shows the invitation as " + held);
            h.assertTrue(HubActions.act(other, HubActions.Kind.DECLINE, Optional.empty()).done(), "could not turn it down");
            h.assertTrue(HubViews.build(other).invitation().isEmpty(), "turned down, it shows still");
            HubActions.act(leader, HubActions.Kind.INVITE, Optional.of(other.getUUID()));
            h.assertTrue(HubActions.act(other, HubActions.Kind.ACCEPT, Optional.empty()).done(), "could not take it up");
            h.assertTrue(TestSquadControl.squadOf(other.getUUID()).equals(List.of(leader.getUUID(), other.getUUID())), "not in his squad");
            h.assertTrue(HubActions.act(leader, HubActions.Kind.KICK, Optional.of(other.getUUID())).done(), "the leader could not put him out");
            h.assertTrue(TestSquadControl.squadOf(other.getUUID()).isEmpty(), "put out, he is in the squad still");
            TestSquadControl.form(leader.getUUID(), other.getUUID());
            h.assertTrue(HubActions.act(other, HubActions.Kind.LEAVE, Optional.empty()).done() && TestSquadControl.squadOf(leader.getUUID()).isEmpty(),
                    "he could not leave");
            int calls = TestSquadControl.CALLS.size();
            h.assertFalse(HubActions.act(leader, HubActions.Kind.INVITE, Optional.of(UUID.randomUUID())).done(), "asked in someone not online");
            leader.addTag(SquadTestEvents.REFUSE);
            for (HubActions.Kind kind : List.of(HubActions.Kind.INVITE, HubActions.Kind.ACCEPT, HubActions.Kind.DECLINE, HubActions.Kind.LEAVE, HubActions.Kind.KICK)) {
                h.assertFalse(HubActions.act(leader, kind, Optional.of(other.getUUID())).done(), kind + " went through for a refused player");
            }
            h.assertTrue(TestSquadControl.CALLS.size() == calls, "refused, the contract was asked " + TestSquadControl.CALLS.subList(calls, TestSquadControl.CALLS.size()));
        } finally {
            leader.removeTag(SquadTestEvents.REFUSE);
            clean(h);
            RecruitGameTests.leave(leader);
            RecruitGameTests.leave(other);
        }
        h.succeed();
    }

    /**
     * On duty or off: only her owner switches it. Off, she takes no place (his squad has room again; the lib's query says
     * so); on again only where there is a place. Not while she is down, out cold, or nowhere loaded; nor for a player some
     * rule refuses.
     */
    @GameTest(template = ARENA, batch = "hub_duty")
    public static void theDutySwitch(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = RecruitGameTests.player(h, 8.5, 10.5), stranger = RecruitGameTests.player(h, 2.5, 2.5);
        UUID[] others = {UUID.randomUUID(), UUID.randomUUID()};
        CompanionEntity her = hired(h, 8.5, 8.5, owner.getUUID());
        UUID id = her.getUUID();
        Optional<UUID> she = Optional.of(id);
        try {
            h.assertTrue(CompanionQuery.get().onDuty(id) && SquadView.get().room(owner) == TestSquads.CAP - 2, "taken on, she is not on duty, or takes no place");
            h.assertFalse(HubActions.act(stranger, HubActions.Kind.DUTY_OFF, she).done() || !CompanionQuery.get().onDuty(id), "a stranger put her off duty");
            TestMedical.DOWN.add(her);
            h.assertFalse(HubActions.act(owner, HubActions.Kind.DUTY_OFF, she).done() || !CompanionQuery.get().onDuty(id), "recalled while down");
            TestMedical.DOWN.clear();
            TestMedical.OUT.add(her);
            h.assertFalse(HubActions.act(owner, HubActions.Kind.DUTY_OFF, she).done() || !CompanionQuery.get().onDuty(id), "recalled while out cold");
            TestMedical.OUT.clear();
            h.assertTrue(HubActions.act(owner, HubActions.Kind.DUTY_OFF, she).done(), "her owner could not put her off duty");
            h.assertTrue(!CompanionQuery.get().onDuty(id) && !Hires.of(h.getLevel().getServer()).onDuty(id) && CompanionQuery.get().onDutyOf(owner.getUUID()).isEmpty(),
                    "off duty, she is on duty still");
            h.assertTrue(SquadView.get().room(owner) == TestSquads.CAP - 1, "off duty, she takes a place: room " + SquadView.get().room(owner));
            TestSquadControl.form(owner.getUUID(), stranger.getUUID(), others[0], others[1]);
            h.assertTrue(SquadView.get().room(owner) == 0, "four players leave room " + SquadView.get().room(owner));
            h.assertFalse(HubActions.act(owner, HubActions.Kind.DUTY_ON, she).done() || CompanionQuery.get().onDuty(id), "on duty in a full squad");
            TestSquadControl.reset();
            owner.addTag(SquadTestEvents.REFUSE);
            h.assertFalse(HubActions.act(owner, HubActions.Kind.DUTY_ON, she).done() || CompanionQuery.get().onDuty(id), "on duty for a refused player");
            owner.removeTag(SquadTestEvents.REFUSE);
            h.assertTrue(HubActions.act(owner, HubActions.Kind.DUTY_ON, she).done() && CompanionQuery.get().onDuty(id), "her owner could not put her on duty");
            h.assertTrue(SquadView.get().room(owner) == TestSquads.CAP - 2, "on duty again, she takes no place");
            h.assertTrue(her.isRemoved(), "former entity survived recall");
            RecruitGameTests.follower(owner).discard();
            h.assertFalse(HubActions.act(owner, HubActions.Kind.DUTY_OFF, she).done() || !CompanionQuery.get().onDuty(id), "off duty while nowhere loaded");
        } finally {
            owner.removeTag(SquadTestEvents.REFUSE);
            clean(h);
            RecruitGameTests.leave(owner);
            RecruitGameTests.leave(stranger);
            her.discard();
        }
        h.succeed();
    }

    /** A recall leaves no entity behind, and the same hire returns beside the owner. */
    @GameTest(template = ARENA, batch = "hub_follow", timeoutTicks = 600)
    public static void recallRemovesHerAndSummonRestoresHerNearHerOwner(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = RecruitGameTests.player(h, 14.5, 14.5);
        CompanionEntity her = hired(h, 2.5, 2.5, owner.getUUID());
        UUID id = her.getUUID();
        h.assertTrue(HubActions.act(owner, HubActions.Kind.DUTY_OFF, Optional.of(her.getUUID())).done(), "could not put her off duty");
        h.startSequence()
                .thenIdle(100)
                .thenExecute(() -> {
                    h.assertTrue(her.isRemoved() && Whereabouts.find(owner.server, id) == null, "recalled companion still in world");
                    h.assertTrue(HubViews.build(owner).mates().getFirst().state() == HubView.State.STORED, "cannot summon from roster");
                    h.assertTrue(HubActions.act(owner, HubActions.Kind.DUTY_ON, Optional.of(her.getUUID())).done(), "could not put her on duty");
                })
                .thenWaitUntil(() -> h.assertTrue(RecruitGameTests.follower(owner).distanceTo(owner) <= 6.5, "summon too far away"))
                .thenExecute(() -> {
                    clean(h);
                    RecruitGameTests.leave(owner);
                    her.discard();
                })
                .thenSucceed();
    }

    /**
     * Where she was last seen is kept as she goes (once a second, and as she leaves the world): his view, with her nowhere
     * loaded, says so, and nothing it cannot know now (how she is, what she holds and carries).
     */
    @GameTest(template = ARENA, batch = "hub_where", timeoutTicks = 200)
    public static void whereSheWasLastSeenIsKept(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = RecruitGameTests.player(h, 14.5, 14.5);
        CompanionEntity her = hired(h, 3.5, 3.5, owner.getUUID(), new ItemStack(Items.ARROW, 5));
        UUID id = her.getUUID();
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(Hires.of(h.getLevel().getServer()).of(id).flatMap(Hires.Hire::seen).isPresent(), "she was never seen"))
                .thenExecute(() -> {
                    her.setPos(h.absoluteVec(new Vec3(5.5, 1, 3.5)));
                    BlockPos last = her.blockPosition();
                    her.discard();
                    try {
                        h.assertTrue(Whereabouts.find(h.getLevel().getServer(), id) == null, "discarded, she is found");
                        h.assertTrue(Hires.of(h.getLevel().getServer()).of(id).flatMap(Hires.Hire::seen)
                                .equals(Optional.of(GlobalPos.of(h.getLevel().dimension(), last))), "as she left she was not seen where she was");
                        HubView.Mate mate = HubViews.build(owner).mates().getFirst();
                        h.assertTrue(mate.state() == HubView.State.AWAY && mate.health() < 0 && mate.entity() == -1 && !mate.canAct() && !mate.inReach(),
                                "nowhere loaded she is " + mate);
                        h.assertTrue(mate.held().isEmpty() && mate.loaded() < 0 && mate.carried() < 0 && mate.medicine() < 0, "nowhere loaded her kit is known: " + mate);
                        h.assertTrue(mate.spot().filter(s -> !s.live() && s.pos().equals(last)).isPresent(), "her last place is " + mate.spot());
                        HubView.Member row = HubViews.build(owner).squad().stream().filter(m -> m.id().equals(id)).findFirst().orElseThrow();
                        h.assertTrue(row.state() == HubView.State.AWAY && row.spot().filter(s -> !s.live()).isPresent(), "her squad row is " + row);
                    } finally {
                        clean(h);
                        RecruitGameTests.leave(owner);
                    }
                })
                .thenSucceed();
    }

    /**
     * Her look from the screen, and her equipment screen when he is near her: hers to change and open, nobody else's. (The
     * test's players cannot be sent a screen with data, so that the screen opens is seen in the development client.)
     */
    @GameTest(template = ARENA, batch = "hub_look")
    public static void herLookAndEquipmentFromTheScreen(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = RecruitGameTests.player(h, 8.5, 10.5), stranger = RecruitGameTests.player(h, 10.5, 8.5);
        CompanionEntity her = hired(h, 8.5, 8.5, owner.getUUID());
        Optional<UUID> she = Optional.of(her.getUUID());
        try {
            h.assertFalse(HubActions.act(stranger, HubActions.Kind.OUTFIT, she, Optional.of(Outfit.SWIM)).done() || her.outfit() != Outfit.FIELD, "a stranger changed her look");
            h.assertFalse(HubActions.act(owner, HubActions.Kind.OUTFIT, she).done() || her.outfit() != Outfit.FIELD, "no outfit picked, her look changed");
            var character = her.character();
            her.setCharacter(ApocCompanion.id("gametest/breacher"));
            h.assertFalse(HubActions.act(owner, HubActions.Kind.OUTFIT, she, Optional.of(Outfit.SWIM)).done(), "unavailable outfit accepted");
            h.assertTrue(her.outfit() == Outfit.FIELD, "unavailable outfit changed the model");
            her.setCharacter(character);
            String said = her.lastLine();
            h.assertTrue(HubActions.act(owner, HubActions.Kind.OUTFIT, she, Optional.of(Outfit.SWIM)).done() && her.outfit() == Outfit.SWIM,
                    "her owner could not pick her swimwear");
            h.assertTrue(java.util.Objects.equals(said, her.lastLine()), "she said her field clothes' line of her swimwear: " + her.lastLine());
            HubPayloads.Act pick = new HubPayloads.Act(HubActions.Kind.OUTFIT, she, Optional.of(Outfit.SHOP));
            RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), h.getLevel().registryAccess());
            HubPayloads.Act.STREAM_CODEC.encode(buf, pick);
            h.assertTrue(HubPayloads.Act.STREAM_CODEC.decode(buf).equals(pick), "the outfit picked reads back otherwise");
            h.assertFalse(HubActions.act(stranger, HubActions.Kind.EQUIPMENT, she).done() || stranger.containerMenu instanceof CompanionMenu, "a stranger opened her equipment");
            h.assertTrue(HubActions.act(owner, HubActions.Kind.OUTFIT, she, pick.outfit()).done() && her.outfit() == Outfit.SHOP, "her owner could not change her look");
            h.assertTrue(HubViews.inReach(owner, her) && HubViews.build(owner).mates().getFirst().inReach(), "near her, her owner may not open her equipment");
            h.assertFalse(HubViews.inReach(stranger, her), "a stranger near her may open her equipment");
            TestMedical.DOWN.add(her);
            net.neoforged.neoforge.network.registration.ChannelAttributes.getOrCreateAdHocChannels(owner.connection.getConnection())
                    .add(net.minecraft.resources.ResourceLocation.parse("neoforge:advanced_open_screen"));
            h.assertTrue(HubViews.inReach(owner, her) && HubActions.act(owner, HubActions.Kind.EQUIPMENT, she).done()
                    && owner.containerMenu instanceof CompanionMenu menu && menu.stillValid(owner), "owner cannot inspect the casualty");
            h.assertFalse(HubViews.inReach(stranger, her) || HubActions.act(stranger, HubActions.Kind.EQUIPMENT, she).done(), "other player opened casualty");
            owner.closeContainer();
            TestMedical.DOWN.clear();
            Vec3 far = h.absoluteVec(new Vec3(0.5, 1, 0.5));
            owner.teleportTo(far.x, far.y, far.z);
            h.assertFalse(HubActions.act(owner, HubActions.Kind.EQUIPMENT, she).done() || owner.containerMenu instanceof CompanionMenu, "opened her equipment from afar");
            h.assertTrue(HubViews.build(owner).mates().getFirst().outfit() == Outfit.SHOP && !HubViews.build(owner).mates().getFirst().inReach(),
                    "the view has her look or her reach wrong");
            her.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            h.assertTrue(HubViews.build(owner).mates().getFirst().gunClass().isEmpty() && HubViews.build(owner).mates().getFirst().loaded() < 0,
                    "empty-handed she has a gun");
        } finally {
            clean(h);
            RecruitGameTests.leave(owner);
            RecruitGameTests.leave(stranger);
            her.discard();
        }
        h.succeed();
    }

    /** Without apoc-raid, a stand-in provides the contract, so the screen's squad buttons are there. */
    @GameTest(template = ARENA, batch = "hub_contract")
    public static void theStandInProvidesTheContract(GameTestHelper h) {
        h.assertTrue(SquadControl.get() != SquadControl.ABSENT, "no SquadControl in the companion's GameTests");
        h.succeed();
    }
}

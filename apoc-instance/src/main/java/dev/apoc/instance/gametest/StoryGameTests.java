package dev.apoc.instance.gametest;

import static dev.apoc.instance.gametest.InstanceGameTests.at;
import static dev.apoc.instance.gametest.InstanceGameTests.closed;
import static dev.apoc.instance.gametest.InstanceGameTests.eachTick;
import static dev.apoc.instance.gametest.InstanceGameTests.gone;
import static dev.apoc.instance.gametest.InstanceGameTests.instances;
import static dev.apoc.instance.gametest.InstanceGameTests.level;
import static dev.apoc.instance.gametest.InstanceGameTests.stands;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.apoc.fx.net.FxPayloads;
import dev.apoc.instance.ApocInstance;
import dev.apoc.instance.Instance;
import dev.apoc.instance.Instances;
import dev.apoc.instance.Visits;
import dev.apoc.instance.check.Check;
import dev.apoc.instance.story.Looks;
import dev.apoc.instance.story.Shown;
import dev.apoc.instance.story.Stories;
import dev.apoc.instance.story.Story;
import dev.apoc.instance.story.Telling;
import dev.apoc.lib.event.PickupEvent;
import dev.apoc.lib.service.PickupQuery;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.ChannelAttributes;

/**
 * A story in an instance ({@code data/apoc_instance/apoc_instance/story/gametest/tale.json}): two apples, till one has two
 * diamonds; an emerald, and a pig in the yard, till it is dead; the yard; a word, and it closes. And what else a kind can say of
 * who goes in and where the dead come back.
 */
@GameTestHolder(ApocInstance.MODID)
@PrefixGameTestTemplate(false)
public final class StoryGameTests {
    private static final String GROUND = "gametest/ground", ALONE = "apoc_instance_story_";
    private static final ResourceLocation TALE = ApocInstance.id("gametest/tale");

    private StoryGameTests() {}

    // ---- Helpers.

    private static ServerPlayer join(GameTestHelper h) {
        return seeing(TestPlayers.join(h.getLevel().getServer()));
    }

    /** As if their client had this mod and apoc-fx. */
    private static ServerPlayer seeing(ServerPlayer player) {
        var channels = ChannelAttributes.getOrCreateAdHocChannels(player.connection.getConnection());
        for (CustomPacketPayload.Type<?> type : List.of(Shown.Hint.TYPE, Shown.Line.TYPE, FxPayloads.SetAtmosphere.TYPE, FxPayloads.ClearAtmosphere.TYPE, FxPayloads.Title.TYPE)) channels.add(type.id());
        return player;
    }

    private static Instance open(GameTestHelper h, ServerPlayer opener) {
        Instances.Opened opened = instances(h).open(TALE, opener);
        if (opened.instance() == null) h.fail("not opened: " + opened.why().getString());
        return opened.instance();
    }

    /** Till who is in it is known: before that its story does not begin, and the test server runs on without waiting for the disk. */
    static Runnable peopled(GameTestHelper h, Instance[] tale) {
        return eachTick(() -> h.assertTrue(tale[0].phase() == Instance.Phase.OPEN && tale[0].chunks().allMatch(pos -> level(h, tale[0]).areEntitiesLoaded(pos.toLong())), "not read yet"));
    }

    private static int count(ServerPlayer player, Item item) {
        return player.getInventory().countItem(item);
    }

    /** What has been put on {@code player}'s screen since the last call. */
    private static List<CustomPacketPayload> shown(ServerPlayer player) {
        return sent(player).stream().filter(what -> what instanceof Shown.Hint || what instanceof Shown.Line).toList();
    }

    /** The air given to {@code player} since the last call and taken from them, a profile for the one and nothing for the other. */
    private static List<Optional<ResourceLocation>> aired(ServerPlayer player) {
        return sent(player).stream().<Optional<ResourceLocation>>mapMulti((what, on) -> {
            if (what instanceof FxPayloads.SetAtmosphere set && set.source().getNamespace().equals(ApocInstance.MODID)) on.accept(Optional.of(set.profile()));
            else if (what instanceof FxPayloads.ClearAtmosphere clear && clear.source().filter(source -> source.getNamespace().equals(ApocInstance.MODID)).isPresent()) on.accept(Optional.empty());
        }).toList();
    }

    private static List<CustomPacketPayload> sent(ServerPlayer player) {
        player.connection.resumeFlushing();
        EmbeddedChannel channel = (EmbeddedChannel) player.connection.getConnection().channel();
        List<CustomPacketPayload> sent = new ArrayList<>();
        for (Object message; (message = channel.readOutbound()) != null; ) if (message instanceof ClientboundCustomPayloadPacket packet) sent.add(packet.payload());
        return sent;
    }

    private static Runnable step(GameTestHelper h, Instance[] tale, int step) {
        return eachTick(() -> h.assertValueEqual(Telling.at(level(h, tale[0]), tale[0]), step, "the step that is on"));
    }

    private static List<Pig> pigs(GameTestHelper h, Instance tale) {
        return level(h, tale).getEntitiesOfClass(Pig.class, new AABB(at(tale, 33, 2, 6)).inflate(2));
    }

    private static Story story() {
        return Stories.of(TALE).orElseThrow();
    }

    // ---- Going through one.

    /**
     * From one end to the other: nothing before somebody is inside; what happens in a step happens once, each thing in its
     * time, and not again after a restart in the middle of it; the next begins once what it waits for holds; the hint is on
     * the screen as long as its step; while one step says so falling hurts nobody; and the last act closes it.
     */
    @GameTest(template = GROUND, batch = ALONE + "through", timeoutTicks = 20000)
    public static void aStoryGoesStepByStep(GameTestHelper h) {
        ServerPlayer player = join(h);
        Instance[] tale = {open(h, player)};
        stands(h, tale[0]).thenWaitUntil(peopled(h, tale)).thenIdle(40).thenExecute(() -> {
            h.assertValueEqual(count(player, Items.APPLE), 0, "apples before he is in it");
            h.assertTrue(Visits.enter(player, tale[0], "gate"), "he cannot go in");
            shown(player);
        }).thenIdle(12).thenExecute(() -> {
            h.assertValueEqual(count(player, Items.APPLE), 1, "apples in the first second");
            List<CustomPacketPayload> shown = shown(player);
            h.assertTrue(shown.size() == 2 && shown.getFirst() instanceof Shown.Line said && said.ticks() == 120 && shown.getLast().equals(new Shown.Hint(story().steps().getFirst().hint())), "on his screen is " + shown);
        }).thenIdle(4).thenExecute(() -> {
            Instances.restart(h.getLevel().getServer());
            tale[0] = instances(h).get(tale[0].id()).orElseThrow();
        }).thenWaitUntil(peopled(h, tale)).thenIdle(60).thenExecute(() -> {
            h.assertValueEqual(count(player, Items.APPLE), 2, "apples after the restart");
            h.assertTrue(shown(player).isEmpty(), "the same hint is sent again and again");
            player.getInventory().add(new ItemStack(Items.DIAMOND));
        }).thenIdle(12).thenExecute(() -> {
            h.assertValueEqual(Telling.at(level(h, tale[0]), tale[0]), 0, "the step that is on with one diamond of two");
            h.assertFalse(CommonHooks.onLivingFall(player, 20, 1) == null, "falling hurts nobody from the start");
            player.getInventory().offhand.set(0, new ItemStack(Items.DIAMOND));
        }).thenWaitUntil(step(h, tale, 1)).thenIdle(12).thenExecute(() -> {
            h.assertValueEqual(count(player, Items.EMERALD), 1, "emeralds in the second step");
            h.assertTrue(level(h, tale[0]).getBlockState(at(tale[0], 32, 5, 6)).is(Blocks.GOLD_BLOCK), "the command did not run at the marker");
            h.assertValueEqual(pigs(h, tale[0]).size(), 1, "pigs in the yard");
            h.assertTrue(shown(player).equals(List.of(new Shown.Hint(Optional.empty()))), "the hint is there still");
            h.assertValueEqual(Telling.at(level(h, tale[0]), tale[0]), 1, "the step that is on with the pig alive");
            pigs(h, tale[0]).getFirst().kill();
        }).thenWaitUntil(step(h, tale, 2)).thenExecute(() -> {
            h.assertTrue(CommonHooks.onLivingFall(player, 20, 1) == null, "falling hurts in the step in which it hurts nobody");
        }).thenIdle(12).thenExecute(() -> {
            h.assertValueEqual(Telling.at(level(h, tale[0]), tale[0]), 2, "the step that is on far from the yard");
            shown(player);
            Vec3 yard = Vec3.atBottomCenterOf(at(tale[0], 30, 2, 6));
            player.teleportTo(yard.x, yard.y, yard.z);
        }).thenWaitUntil(step(h, tale, 3)).thenIdle(2).thenExecute(() -> {
            List<CustomPacketPayload> shown = shown(player);
            h.assertTrue(shown.contains(new Shown.Line(Component.literal("Radio"), Component.literal("That is all."), 20)), "on his screen is " + shown);
        }).thenWaitUntil(gone(h, tale)).thenExecute(() -> {
            h.assertTrue(player.level() == h.getLevel(), "he is in " + player.level().dimension());
            h.assertTrue(Telling.at(level(h, tale[0]), tale[0]) == 0, "how far it got is kept though it is gone");
            TestPlayers.leave(player);
        }).thenSucceed();
    }

    /** It stands still while nobody is in it alive, and for one who is in the dimension but went into another. */
    @GameTest(template = GROUND, batch = ALONE + "still", timeoutTicks = 20000)
    public static void itWaitsForThem(GameTestHelper h) {
        ServerPlayer player = join(h);
        Instance tale = open(h, player);
        closed(stands(h, tale).thenWaitUntil(peopled(h, new Instance[] {tale})).thenExecute(() -> Visits.enter(player, tale, "gate")).thenIdle(3).thenExecute(() -> {
            h.assertValueEqual(count(player, Items.APPLE), 1, "apples at once");
            TestPlayers.leave(player);
        }).thenIdle(60).thenExecute(() -> {
            ServerPlayer again = TestPlayers.rejoin(player);
            h.assertValueEqual(count(again, Items.APPLE), 1, "apples he has as he logs in again");
            h.assertTrue(Shown.hint(again).equals(story().steps().getFirst().hint()), "logged in again he has not the hint");
        }).thenIdle(30).thenExecute(() -> {
            ServerPlayer again = player.server.getPlayerList().getPlayer(player.getUUID());
            h.assertValueEqual(count(again, Items.APPLE), 2, "apples after he has been in it for a second in all");
            TestPlayers.leave(again);
        }), h, tale).thenSucceed();
    }

    /**
     * Its air is on whoever is inside, whatever step is on, and given once: again after a login and on coming back from another
     * dimension, for which a client forgets it, but not after a death in there; and it is taken away in one beside it that has none.
     */
    @GameTest(template = GROUND, batch = ALONE + "air", timeoutTicks = 20000)
    public static void itsAirIsAlwaysOnThem(GameTestHelper h) {
        Optional<ResourceLocation> air = Optional.of(ApocInstance.id("gametest/air"));
        h.assertTrue(story().atmosphere().equals(air), "its air is " + story().atmosphere());
        ServerPlayer[] player = {join(h)};
        Instance tale = open(h, player[0]), house = InstanceGameTests.open(h, ApocInstance.id("gametest/house"));
        GameTestSequence inside = stands(h, tale).thenWaitUntil(eachTick(() -> h.assertTrue(house.phase() == Instance.Phase.OPEN, "does not stand yet"))).thenExecute(() -> {
            h.assertTrue(aired(player[0]).isEmpty(), "he has its air before he is in it");
            Visits.enter(player[0], tale, "gate");
        }).thenIdle(12).thenExecute(() -> {
            h.assertValueEqual(aired(player[0]), List.of(air), "the air given as he goes in");
            Telling.go(level(h, tale), tale, story().steps().size());
            dies(player);
        }).thenIdle(12).thenExecute(() -> {
            h.assertTrue(player[0].level() == level(h, tale) && aired(player[0]).isEmpty(), "it is given or taken as he dies and comes back, or once its story is told");
            TestPlayers.leave(player[0]);
            player[0] = seeing(TestPlayers.rejoin(player[0]));
        }).thenIdle(12).thenExecute(() -> {
            h.assertValueEqual(aired(player[0]), List.of(air), "the air given as he logs in again");
            Visits.enter(player[0], house, "gate");
        }).thenIdle(12).thenExecute(() -> {
            h.assertValueEqual(aired(player[0]), List.of(Optional.empty()), "the air given in the one beside it");
            Visits.enter(player[0], tale, "gate");
        }).thenIdle(12).thenExecute(() -> {
            h.assertValueEqual(aired(player[0]), List.of(air), "the air given as he comes back from it");
            player[0].teleportTo(h.getLevel(), h.absolutePos(BlockPos.ZERO).getX(), h.absolutePos(BlockPos.ZERO).getY() + 2, h.absolutePos(BlockPos.ZERO).getZ(), 0, 0);
        }).thenIdle(12).thenExecute(() -> {
            h.assertTrue(aired(player[0]).isEmpty(), "something is sent for a dimension in which his client has none");
            Visits.enter(player[0], tale, "gate");
        }).thenIdle(12).thenExecute(() -> h.assertValueEqual(aired(player[0]), List.of(air), "the air given as he comes back from another dimension"));
        closed(closed(inside, h, tale), h, house).thenExecute(() -> TestPlayers.leave(player[0])).thenSucceed();
    }

    /** With two in it a step is over once all it waits for holds for one of them, and what the next has happen happens to that one. */
    @GameTest(template = GROUND, batch = ALONE + "two", timeoutTicks = 20000)
    public static void whoeverDoesItIsNext(GameTestHelper h) {
        ServerPlayer first = join(h), other = join(h);
        Instance[] tale = {open(h, first)};
        closed(stands(h, tale[0]).thenExecute(() -> {
            Visits.enter(first, tale[0], "gate");
            Visits.enter(other, tale[0], "gate");
            // One each is not two for one of them.
            first.getInventory().add(new ItemStack(Items.DIAMOND));
            other.getInventory().add(new ItemStack(Items.DIAMOND));
        }).thenWaitUntil(peopled(h, tale)).thenIdle(12).thenExecute(() -> {
            h.assertValueEqual(Telling.at(level(h, tale[0]), tale[0]), 0, "the step that is on with a diamond each");
            other.getInventory().add(new ItemStack(Items.DIAMOND));
        }).thenWaitUntil(step(h, tale, 1)).thenIdle(2).thenExecute(() -> {
            h.assertTrue(count(other, Items.EMERALD) == 1 && count(first, Items.EMERALD) == 0, "the emerald went to the one who did nothing");
        }), h, tale[0]).thenExecute(() -> {
            TestPlayers.leave(first);
            TestPlayers.leave(other);
        }).thenSucceed();
    }

    /** Somebody who goes in the moment it stands: what a command of the first step lets out, the next one finds. */
    @GameTest(template = GROUND, batch = ALONE + "at_once", timeoutTicks = 20000)
    public static void itBeginsOnceEverybodyCanBeFound(GameTestHelper h) {
        ServerPlayer player = join(h);
        Instance[] tale = {open(h, player)};
        Telling.go(level(h, tale[0]), tale[0], 1);
        instances(h).whenOpen(tale[0], () -> Visits.enter(player, tale[0], "gate"));
        closed(stands(h, tale[0]).thenWaitUntil(eachTick(() -> h.assertValueEqual(count(player, Items.EMERALD), 1, "emeralds"))).thenExecute(() -> {
            Pig pig = pigs(h, tale[0]).stream().findFirst().orElseThrow(() -> new IllegalStateException("there is no pig yet"));
            h.assertTrue(pig.getTags().contains("apoc_instance.found"), "the second command did not find it");
        }), h, tale[0]).thenExecute(() -> TestPlayers.leave(player)).thenSucceed();
    }

    /** What a story has for whoever comes in they get each time: going in, back from the dead in it, logging in to it. */
    @GameTest(template = GROUND, batch = ALONE + "coming_in", timeoutTicks = 20000)
    public static void whoeverComesInGetsItEachTime(GameTestHelper h) {
        ServerPlayer[] player = {join(h)};
        Instance tale = open(h, player[0]);
        closed(stands(h, tale).thenExecute(() -> {
            h.assertValueEqual(count(player[0], Items.STICK), 0, "sticks before he is in it");
            Visits.enter(player[0], tale, "gate");
            h.assertValueEqual(count(player[0], Items.STICK), 1, "sticks as he goes in");
            player[0].getInventory().clearContent();
            dies(player);
            h.assertValueEqual(count(player[0], Items.STICK), 1, "sticks as he comes back from the dead");
        }).thenIdle(30).thenExecute(() -> {
            h.assertValueEqual(count(player[0], Items.STICK), 1, "sticks a while later");
            TestPlayers.leave(player[0]);
            player[0] = seeing(TestPlayers.rejoin(player[0]));
            h.assertValueEqual(count(player[0], Items.STICK), 2, "sticks as he logs in again");
        }), h, tale).thenExecute(() -> TestPlayers.leave(player[0])).thenSucceed();
    }

    /** A card goes to everybody inside, and to nobody else. */
    @GameTest(template = GROUND, batch = ALONE + "credit", timeoutTicks = 20000)
    public static void aCardIsShownToAllInside(GameTestHelper h) {
        ServerPlayer first = join(h), other = join(h), outside = join(h);
        Instance[] tale = {open(h, first)};
        Telling.go(level(h, tale[0]), tale[0], 1);
        closed(stands(h, tale[0]).thenWaitUntil(peopled(h, tale)).thenExecute(() -> {
            Visits.enter(first, tale[0], "gate");
            Visits.enter(other, tale[0], "gate");
        }).thenIdle(6).thenExecute(() -> {
            FxPayloads.Title card = new FxPayloads.Title(ApocInstance.id("gametest/a_card"));
            h.assertTrue(sent(first).contains(card) && sent(other).contains(card), "not shown to both who are in it");
            h.assertFalse(sent(outside).contains(card), "shown to one who is not in it");
        }), h, tale[0]).thenExecute(() -> List.of(first, other, outside).forEach(TestPlayers::leave)).thenSucceed();
    }

    /** A ferry is called to the instance he is in from its call until it is off or called off; one to another place is not. */
    @GameTest(template = GROUND, batch = ALONE + "ferry", timeoutTicks = 20000)
    public static void aFerryIsCalledWhileItComes(GameTestHelper h) {
        ServerPlayer player = join(h);
        Instance tale = open(h, player);
        Looks.FerryCalled called = new Looks.FerryCalled();
        closed(stands(h, tale).thenExecute(() -> {
            Visits.enter(player, tale, "gate");
            ServerLevel there = level(h, tale);
            PickupQuery.Pad pad = new PickupQuery.Pad(at(tale, 32, 1, 6), 3), elsewhere = new PickupQuery.Pad(h.absolutePos(BlockPos.ZERO), 3);
            NeoForge.EVENT_BUS.post(new PickupEvent.Called(h.getLevel(), elsewhere, player, 300, 600));
            h.assertFalse(called.test(player), "one called to another place counts");
            NeoForge.EVENT_BUS.post(new PickupEvent.Called(there, pad, player, 300, 600));
            h.assertTrue(called.test(player), "called, it is not");
            NeoForge.EVENT_BUS.post(new PickupEvent.Cancelled(there, pad));
            h.assertFalse(called.test(player), "called off, it still is");
            NeoForge.EVENT_BUS.post(new PickupEvent.Called(there, pad, player, 300, 600));
            NeoForge.EVENT_BUS.post(new PickupEvent.Departed(there, pad, List.of()));
            h.assertFalse(called.test(player), "off without him, it still is");
            NeoForge.EVENT_BUS.post(new PickupEvent.Cancelled(h.getLevel(), elsewhere));
        }), h, tale).thenExecute(() -> TestPlayers.leave(player)).thenSucceed();
    }

    /** {@code /apoc_instance step} goes to a step: it begins, and nothing of those before it happens. */
    @GameTest(template = GROUND, batch = ALONE + "step", timeoutTicks = 20000)
    public static void oneCanGoToAStep(GameTestHelper h) {
        ServerPlayer player = join(h);
        Instance[] tale = {open(h, player)};
        MinecraftServer server = h.getLevel().getServer();
        closed(stands(h, tale[0]).thenExecute(() -> {
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "apoc_instance step " + tale[0].id() + " 9");
            h.assertValueEqual(Telling.at(level(h, tale[0]), tale[0]), 0, "the step that is on, asked to go to one there is not");
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "apoc_instance step " + tale[0].id() + " 2");
            Visits.enter(player, tale[0], "gate");
        }).thenWaitUntil(peopled(h, tale)).thenIdle(12).thenExecute(() -> {
            h.assertTrue(count(player, Items.APPLE) == 0 && count(player, Items.EMERALD) == 1 && pigs(h, tale[0]).size() == 1, "in the second step he has " + player.getInventory().items);
        }), h, tale[0]).thenExecute(() -> TestPlayers.leave(player)).thenSucceed();
    }

    // ---- Written as data.

    /** A misspelt field anywhere in a step is said, one of a type's own too; and a story has a step at least. */
    @GameTest(template = GROUND)
    public static void misspeltFieldsAreSaid(GameTestHelper h) {
        for (String wrong : List.of("{\"steps\": [{\"untill\": []}]}", "{\"steps\": [{\"do\": [{\"afer\": 1, \"type\": \"apoc_instance:close\"}]}]}",
                "{\"steps\": [{\"do\": [{\"type\": \"apoc_instance:command\", \"att\": \"gate\", \"run\": \"stop\"}]}]}",
                "{\"steps\": [{\"until\": [{\"type\": \"apoc_instance:near\", \"at\": \"gate\", \"whithin\": 3}]}]}", "{\"steps\": []}")) {
            var read = Story.CODEC.parse(RegistryOps.create(JsonOps.INSTANCE, h.getLevel().registryAccess()), JsonParser.parseString(wrong));
            h.assertTrue(read.isError(), "read without a word: " + wrong);
        }
        h.succeed();
    }

    /** The air is the story's until a step has another, which stays until the next that has one, and when it is over. */
    @GameTest(template = GROUND)
    public static void aStepMayChangeTheAir(GameTestHelper h) {
        Story story = Story.CODEC.parse(RegistryOps.create(JsonOps.INSTANCE, h.getLevel().registryAccess()), JsonParser.parseString(
                "{\"atmosphere\": \"a:fog\", \"steps\": [{}, {\"atmosphere\": \"a:clear\"}, {}, {\"atmosphere\": \"a:dusk\"}]}")).getOrThrow();
        List<String> air = java.util.stream.IntStream.rangeClosed(0, 4).mapToObj(at -> story.air(at).orElseThrow().getPath()).toList();
        h.assertValueEqual(air, List.of("fog", "clear", "clear", "dusk", "dusk"), "the air, step by step and after the last");
        h.succeed();
    }

    /** {@code /apoc_instance check} looks for the markers a story goes by, wherever in it they are, and for the story. */
    @GameTest(template = GROUND)
    public static void aStorysMarkersAreLookedFor(GameTestHelper h) {
        String near = "{\"type\": \"apoc_instance:near\", \"at\": \"%s\"}";
        Story story = Story.CODEC.parse(RegistryOps.create(JsonOps.INSTANCE, h.getLevel().registryAccess()), JsonParser.parseString("{\"steps\": [{\"do\": [{\"type\": \"apoc:all\", \"rewards\": ["
                + "{\"type\": \"apoc_instance:command\", \"at\": \"a\", \"run\": \"stop\"}, {\"type\": \"apoc_instance:command\", \"run\": \"stop\"}]}], \"until\": ["
                + "{\"type\": \"apoc:not\", \"condition\": " + near.formatted("b") + "}, {\"type\": \"apoc:any_of\", \"conditions\": [" + near.formatted("c") + ", " + near.formatted("a") + "]}]}]}")).getOrThrow();
        h.assertTrue(story.marked().equals(List.of("a", "b", "c")), "it goes by " + story.marked());
        ServerLevel level = dev.apoc.instance.world.Setting.OPEN_AIR.level(h.getLevel().getServer());
        List<Check.Line> lines = Check.of(level, dev.apoc.instance.InstanceKinds.of(TALE).orElseThrow());
        h.assertTrue(lines.stream().noneMatch(Check.Line::wrong), "wrong with it is " + lines.stream().map(Check.Line::what).toList());
        h.succeed();
    }

    // ---- Who goes in, and where the dead come back.

    /** A solo one is for whoever has it opened, not for their squad. */
    @GameTest(template = GROUND, batch = ALONE + "solo", timeoutTicks = 20000)
    public static void aSoloOneIsForOne(GameTestHelper h) {
        ServerPlayer first = join(h), mate = join(h);
        EntranceGameTests.squad(first, mate);
        Instance tale = open(h, first);
        h.assertTrue(tale.admits(first) && !tale.admits(mate), "it is not for one alone");
        closed(stands(h, tale), h, tale).thenExecute(() -> EntranceGameTests.leave(first, mate)).thenSucceed();
    }

    /**
     * Whoever dies in one that says so comes back in it, and stays: at the gate while no deploy point is on, else beside the
     * one nearest to where he died. In one that does not say so, he does not.
     */
    @GameTest(template = GROUND, batch = ALONE + "respawn", timeoutTicks = 20000)
    public static void theDeadComeBackInside(GameTestHelper h) {
        ServerPlayer[] player = {join(h)};
        Instance tale = open(h, player[0]);
        Instance house = InstanceGameTests.open(h, ApocInstance.id("gametest/house"));
        BlockPos yard = at(tale, 32, 2, 6);
        GameTestSequence inside = stands(h, tale).thenExecute(() -> {
            Visits.enter(player[0], tale, "gate");
            Vec3 far = Vec3.atBottomCenterOf(at(tale, 12, 2, 16));
            player[0].teleportTo(far.x, far.y, far.z);
            dies(player);
            h.assertTrue(player[0].level() == level(h, tale) && player[0].blockPosition().equals(at(tale, 4, 2, 4)) && player[0].getYRot() == 0, "he comes back at " + player[0].blockPosition());
        }).thenIdle(30).thenExecute(() -> {
            h.assertTrue(instances(h).inside(tale).contains(player[0]), "he was sent out");
            Looks.SwitchedOn on = new Looks.SwitchedOn("yard");
            h.assertFalse(on.test(player[0]), "the yard's is on before anybody has used it");
            player[0].gameMode.useItemOn(player[0], player[0].serverLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(yard), Direction.UP, yard, false));
            h.assertTrue(on.test(player[0]), "used, the yard's is not on");
            dies(player);
            h.assertTrue(player[0].blockPosition().distManhattan(yard) == 1, "with the yard's on he comes back at " + player[0].blockPosition());
        }).thenIdle(30).thenExecute(() -> h.assertTrue(instances(h).inside(tale).contains(player[0]), "the second time he was sent out"));
        closed(closed(inside.thenWaitUntil(eachTick(() -> h.assertTrue(house.phase() == Instance.Phase.OPEN, "does not stand yet"))).thenExecute(() -> {
            Visits.enter(player[0], house, "gate");
            dies(player);
            h.assertTrue(player[0].level() != level(h, house), "he comes back in one that says nothing of it");
        }), h, tale), h, house).thenExecute(() -> TestPlayers.leave(player[0])).thenSucceed();
    }

    /** He dies, and asks to come back. As long as his client has not said that it is in the new dimension nothing can hurt him, and here there is none to say so. */
    static void dies(ServerPlayer[] player) {
        player[0].hasChangedDimension();
        player[0].kill();
        if (!player[0].isDeadOrDying()) throw new IllegalStateException("he does not die");
        player[0] = player[0].server.getPlayerList().respawn(player[0], false, Entity.RemovalReason.KILLED);
    }
}

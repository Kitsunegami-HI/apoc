package dev.apoc.instance.gametest;

import static dev.apoc.instance.gametest.InstanceGameTests.at;
import static dev.apoc.instance.gametest.InstanceGameTests.box;
import static dev.apoc.instance.gametest.InstanceGameTests.closed;
import static dev.apoc.instance.gametest.InstanceGameTests.eachTick;
import static dev.apoc.instance.gametest.InstanceGameTests.gone;
import static dev.apoc.instance.gametest.InstanceGameTests.instances;
import static dev.apoc.instance.gametest.InstanceGameTests.level;
import static dev.apoc.instance.gametest.InstanceGameTests.open;
import static dev.apoc.instance.gametest.InstanceGameTests.stands;

import dev.apoc.instance.ApocInstance;
import dev.apoc.instance.DeployPoints;
import dev.apoc.instance.Doors;
import dev.apoc.instance.Instance;
import dev.apoc.instance.Instance.Phase;
import dev.apoc.instance.Instances;
import dev.apoc.lib.attach.TravelPermit;
import dev.apoc.lib.event.CorpseEvent;
import dev.apoc.lib.event.LandingEvent;
import dev.apoc.lib.event.SortieEvent;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.BuildingQuery;
import dev.apoc.lib.service.CompanionQuery;
import dev.apoc.lib.service.CorpseQuery;
import dev.apoc.lib.service.FerryDestinations;
import dev.apoc.lib.service.MedicalApi;
import dev.apoc.lib.service.RegionQuery;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.ChannelAttributes;

/**
 * Going into an instance by the ferry, as its desk has it, and coming out: whose it is, the screen, the deploy points, what
 * is left in it, a sortie's end. The ferry itself is apoc-ark's; here one only says where it would go, and the test sets
 * whoever goes down there as that does. What needs apoc-raid, apoc-medical and apoc-companion is looked at only with them
 * there ({@code -PinstanceWith}).
 */
@GameTestHolder(ApocInstance.MODID)
@PrefixGameTestTemplate(false)
public final class EntranceGameTests {
    private static final String GROUND = "gametest/ground", ALONE = "apoc_instance_", SORTIE = ALONE + "sortie";
    /** Those that may run side by side; not with those of InstanceGameTests, or there would be more instances than there may be. */
    private static final String TOGETHER = ALONE + "entrances";
    private static final ResourceLocation HOUSE = ApocInstance.id("gametest/house"), CELLAR = ApocInstance.id("gametest/cellar"), LAIR = ApocInstance.id("gametest/lair");

    private EntranceGameTests() {}

    // ---- The ferry, the squad, the screen.

    /** A ferry that only says where it was sent. */
    private static final class Ferry implements FerryDestinations.Ferry {
        FerryDestinations.Trip trip;

        @Override
        public boolean depart(ServerPlayer player, FerryDestinations.Trip trip) {
            this.trip = trip;
            return true;
        }
    }

    private static FerryDestinations desk() {
        return FerryDestinations.all().stream().filter(d -> d.getClass().getPackageName().equals(ApocInstance.class.getPackageName())).findFirst().orElseThrow();
    }

    /** What the desk says of {@code kind} to {@code player}; empty if it does not list it. */
    private static Optional<String> listed(ServerPlayer player, ResourceLocation kind) {
        return desk().list(player).stream().filter(d -> d.id().equals(kind)).findFirst().map(d -> key(d.detail()));
    }

    private static String key(Component text) {
        return text.getContents() instanceof TranslatableContents t ? t.getKey() : text.getString();
    }

    private static ServerPlayer join(GameTestHelper h) {
        ServerPlayer player = TestPlayers.join(h.getLevel().getServer());
        ChannelAttributes.getOrCreateAdHocChannels(player.connection.getConnection()).add(Doors.Screen.TYPE.id());
        return player;
    }

    /** {@code one} and {@code other} are a squad, as apoc-raid has it, or without it a scoreboard team. */
    static void squad(ServerPlayer one, ServerPlayer other) {
        MinecraftServer server = one.server;
        if (ModList.get().isLoaded("apoc_raid")) {
            server.getCommands().performPrefixedCommand(one.createCommandSourceStack(), "apoc_raid squad invite " + other.getScoreboardName());
            server.getCommands().performPrefixedCommand(other.createCommandSourceStack(), "apoc_raid squad accept");
            return;
        }
        Scoreboard board = server.getScoreboard();
        PlayerTeam team = board.addPlayerTeam(one.getScoreboardName());
        board.addPlayerToTeam(one.getScoreboardName(), team);
        board.addPlayerToTeam(other.getScoreboardName(), team);
    }

    static void leave(ServerPlayer... players) {
        for (ServerPlayer player : players) {
            Scoreboard board = player.server.getScoreboard();
            if (board.getPlayerTeam(player.getScoreboardName()) instanceof PlayerTeam team) board.removePlayerTeam(team);
            TestPlayers.leave(player);
        }
    }

    /** What has been sent to {@code player} since the last call: the screens, and the keys of what he was told. */
    private record Sent(List<Doors.Screen> screens, List<String> told) {}

    private static Sent sent(ServerPlayer player) {
        player.connection.resumeFlushing();
        EmbeddedChannel channel = (EmbeddedChannel) player.connection.getConnection().channel();
        Sent sent = new Sent(new ArrayList<>(), new ArrayList<>());
        for (Object message; (message = channel.readOutbound()) != null; ) {
            if (message instanceof ClientboundCustomPayloadPacket packet && packet.payload() instanceof Doors.Screen screen) sent.screens.add(screen);
            if (message instanceof ClientboundSystemChatPacket chat) sent.told.add(key(chat.content()));
        }
        return sent;
    }

    /** {@code player} chooses {@code kind} at the desk: the screen he gets. */
    private static Doors.Screen choose(GameTestHelper h, ServerPlayer player, ResourceLocation kind, Ferry ferry) {
        sent(player);
        desk().chosen(player, kind, ferry);
        Sent sent = sent(player);
        h.assertTrue(sent.screens.size() == 1, "no screen came, but " + sent);
        return sent.screens.getFirst();
    }

    private static void go(ServerPlayer player, Doors.Screen screen, String at) {
        Doors.choose(player, new Doors.Choice(screen.instance(), Optional.of(at)));
    }

    /** Sets {@code player} down as the ferry does. */
    private static void land(GameTestHelper h, ServerPlayer player, FerryDestinations.Trip trip) {
        FerryDestinations.Spot spot = trip.spot(player).orElseThrow(() -> new IllegalStateException("there is nowhere to be set down"));
        ServerLevel there = player.server.getLevel(spot.pos().dimension());
        BlockPos pos = spot.pos().pos();
        TravelPermit.grant(player, there.dimension(), 200, ApocInstance.id("gametest"));
        player.teleportTo(there, pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, spot.yaw(), 0);
        h.assertTrue(player.level() == there, "he did not get there");
        NeoForge.EVENT_BUS.post(new LandingEvent(player, pos, trip.id()));
    }

    // ---- Who goes where.

    /** The desk lists the kinds with a ferry among their ways in, and no other; and says of his squad's how many are in it. */
    @GameTest(template = GROUND, batch = TOGETHER, timeoutTicks = 20000)
    public static void theDeskListsWhatTheFerryFliesTo(GameTestHelper h) {
        ServerPlayer player = join(h);
        Ferry ferry = new Ferry();
        h.assertTrue(listed(player, HOUSE).equals(Optional.of("")), "of the house it says " + listed(player, HOUSE));
        h.assertTrue(listed(player, CELLAR).isEmpty(), "it lists one with no way in");
        Doors.Screen screen = choose(h, player, HOUSE, ferry);
        Instance house = instances(h).get(screen.instance()).orElseThrow();
        h.assertTrue(listed(player, HOUSE).equals(Optional.of("apoc_instance.desk.open")), "of the one he has had opened it says " + listed(player, HOUSE));
        go(player, screen, "gate");
        closed(stands(h, house).thenExecute(() -> {
            land(h, player, ferry.trip);
            h.assertTrue(listed(player, HOUSE).equals(Optional.of("apoc_instance.desk.inside")), "with him in it, it says " + listed(player, HOUSE));
        }), h, house).thenExecute(() -> {
            h.assertTrue(listed(player, HOUSE).equals(Optional.of("")), "it is over, and it says " + listed(player, HOUSE));
            leave(player);
        }).thenSucceed();
    }

    /**
     * Opening the screen opens one for the squad; his squad mate gets the same, a stranger one of his own, and none goes into
     * the other's. While whoever had it opened is offline, those who were with him may still, and nobody else.
     */
    @GameTest(template = GROUND, batch = ALONE + "squad", timeoutTicks = 20000)
    public static void eachSquadHasItsOwn(GameTestHelper h) {
        ServerPlayer first = join(h), mate = join(h), stranger = join(h);
        squad(first, mate);
        Doors.Screen screen = choose(h, first, HOUSE, new Ferry()), his = choose(h, mate, HOUSE, new Ferry()), other = choose(h, stranger, HOUSE, new Ferry());
        h.assertTrue(his.instance() == screen.instance(), "his squad mate gets another");
        h.assertTrue(other.instance() != screen.instance(), "a stranger gets the same");
        h.assertTrue(screen.name().getString().equals("The house") && screen.inside().isEmpty() && screen.most() == 2 && screen.left() == 1, "the screen says " + screen);
        h.assertTrue(screen.ways().stream().map(way -> way.at() + " " + way.open()).toList().equals(List.of("gate true", "yard false")), "one can come in by " + screen.ways());
        Instance house = instances(h).get(screen.instance()).orElseThrow(), theirs = instances(h).get(other.instance()).orElseThrow();
        closed(closed(stands(h, house).thenExecute(() -> {
            h.assertFalse(house.admits(stranger) || theirs.admits(first), "one may go into another squad's");
            // What a stranger's client may say changes nothing.
            Doors.choose(stranger, new Doors.Choice(house.id(), Optional.empty()));
            h.assertTrue(house.phase() == Phase.OPEN, "a stranger closed it");
            TestPlayers.leave(first);
            h.assertTrue(house.admits(mate), "with the first of them offline, his squad mate may not go in");
            h.assertFalse(house.admits(stranger), "with the first of them offline, a stranger may go in");
        }), h, house), h, theirs).thenExecute(() -> leave(first, mate, stranger)).thenSucceed();
    }

    /**
     * Down to the gate: the ferry waits till it stands; each of them stands in a place of his own, facing as the gate says; no
     * more go than may be in it at a time, nor a stranger; and once it is over nobody, and nobody waits for it.
     */
    @GameTest(template = GROUND, batch = ALONE + "trip", timeoutTicks = 20000)
    public static void downToTheGate(GameTestHelper h) {
        ServerPlayer first = join(h), mate = join(h), third = join(h), stranger = join(h);
        squad(first, mate);
        squad(first, third);
        Ferry ferry = new Ferry();
        Doors.Screen screen = choose(h, first, HOUSE, ferry);
        go(first, screen, "gate");
        FerryDestinations.Trip trip = ferry.trip;
        h.assertTrue(trip != null && trip.id().equals(HOUSE) && trip.name().getString().equals("The house"), "the ferry was not sent there");
        h.assertTrue(!trip.ready() && trip.spot(first).isEmpty(), "it is ready before it stands");
        Instance house = instances(h).get(screen.instance()).orElseThrow();
        closed(stands(h, house).thenExecute(() -> {
            h.assertTrue(trip.ready(), "it stands, and is not ready");
            h.assertTrue(trip.refusal(stranger).map(EntranceGameTests::key).equals(Optional.of("apoc_instance.door.not_yours")), "a stranger may go: " + trip.refusal(stranger));
            // As the ferry leaves: each is asked about, and given a place, one after the other.
            for (ServerPlayer one : List.of(first, mate)) h.assertTrue(trip.refusal(one).isEmpty() && trip.spot(one).isPresent(), "one of the squad may not go");
            h.assertTrue(trip.refusal(third).map(EntranceGameTests::key).equals(Optional.of("apoc_instance.door.full")), "more go than there may be in it: " + trip.refusal(third));
            for (ServerPlayer one : List.of(first, mate)) land(h, one, trip);
            h.assertTrue(first.blockPosition().equals(at(house, 4, 2, 4)) && first.getYRot() == 0, "the first stands at " + first.blockPosition());
            h.assertTrue(mate.blockPosition().distManhattan(first.blockPosition()) == 1, "his mate stands at " + mate.blockPosition());
        }).thenIdle(30).thenExecute(() -> {
            h.assertTrue(instances(h).inside(house).containsAll(List.of(first, mate)), "they were sent out again");
            h.assertTrue(choose(h, third, HOUSE, new Ferry()).inside().size() == 2, "the screen does not say who is in it");
        }), h, house).thenExecute(() -> {
            h.assertTrue(trip.ready() && trip.spot(first).isEmpty() && trip.refusal(first).map(EntranceGameTests::key).equals(Optional.of("apoc_instance.over")), "one goes to one that is over");
            leave(first, mate, third, stranger);
        }).thenSucceed();
    }

    // ---- Deploy points.

    private static void use(ServerPlayer player, BlockPos pos) {
        player.gameMode.useItemOn(player, player.serverLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
    }

    /**
     * The yard's cannot be chosen until someone has used its post; then the whole squad can, and is told so, and they come down
     * beside it. It is on still after a restart, and off in the next instance.
     */
    @GameTest(template = GROUND, batch = ALONE + "deploy_point", timeoutTicks = 20000)
    public static void aDeployPointIsForTheSquad(GameTestHelper h) {
        ServerPlayer first = join(h), mate = join(h);
        squad(first, mate);
        Ferry ferry = new Ferry();
        Instance[] house = new Instance[1];
        h.startSequence().thenExecute(() -> {
            Doors.Screen screen = choose(h, first, HOUSE, ferry);
            house[0] = instances(h).get(screen.instance()).orElseThrow();
            go(first, screen, "yard");
            h.assertTrue(ferry.trip == null && sent(first).told.equals(List.of("apoc_instance.door.off")), "one can be set down at a deploy point that is not on");
            go(first, choose(h, first, HOUSE, ferry), "gate");
        }).thenWaitUntil(open(h, house)).thenExecute(() -> {
            land(h, first, ferry.trip);
            BlockPos post = at(house[0], 32, 2, 6);
            ServerLevel level = level(h, house[0]);
            BlockState off = level.getBlockState(post);
            h.assertTrue(off.is(DeployPoints.BLOCK.get()) && !off.getValue(DeployPoints.LIT) && off.getDestroySpeed(level, post) < 0, "in the yard stands " + off);
            first.teleportTo(post.getX() + 1.5, post.getY(), post.getZ() + 0.5);
            sent(first);
            sent(mate);
            use(first, post);
            h.assertTrue(level.getBlockState(post).getValue(DeployPoints.LIT) && house[0].active().contains("yard"), "using it does nothing");
            h.assertTrue(sent(first).told.contains("apoc_instance.deploy_point.on") && sent(mate).told.contains("apoc_instance.deploy_point.on"), "the squad is not told");
            use(first, post);
            h.assertTrue(sent(first).told.equals(List.of("apoc_instance.deploy_point.already")), "it can be switched on twice");
            Instances.restart(h.getLevel().getServer());
            house[0] = instances(h).get(house[0].id()).orElseThrow();
        }).thenWaitUntil(open(h, house)).thenExecute(() -> {
            Doors.Screen screen = choose(h, mate, HOUSE, ferry);
            h.assertTrue(screen.instance() == house[0].id() && screen.ways().stream().allMatch(Doors.Way::open), "after a restart one can come in by " + screen.ways());
            go(mate, screen, "yard");
        }).thenWaitUntil(eachTick(() -> h.assertTrue(ferry.trip.ready(), "it stands, and is not ready"))).thenExecute(() -> {
            land(h, mate, ferry.trip);
            h.assertTrue(mate.blockPosition().distManhattan(at(house[0], 32, 2, 6)) <= 2 && mate.getYRot() == 90, "his mate was set down at " + mate.blockPosition() + ", facing " + mate.getYRot());
            instances(h).close(house[0]);
        }).thenWaitUntil(gone(h, house)).thenExecute(() -> {
            Doors.Screen screen = choose(h, first, HOUSE, ferry);
            house[0] = instances(h).get(screen.instance()).orElseThrow();
            h.assertTrue(screen.ways().stream().filter(Doors.Way::open).count() == 1, "in the next one it is on still");
        }).thenWaitUntil(open(h, house)).thenExecute(() -> {
            h.assertFalse(level(h, house[0]).getBlockState(at(house[0], 32, 2, 6)).getValue(DeployPoints.LIT), "in the next one its post is lit");
            instances(h).close(house[0]);
        }).thenWaitUntil(gone(h, house)).thenExecute(() -> leave(first, mate)).thenSucceed();
    }

    // ---- Being in one.

    /** Closed at its door, whoever is in it is sent out and told, and so is the squad. */
    @GameTest(template = GROUND, batch = ALONE + "door", timeoutTicks = 20000)
    public static void theSquadClosesIt(GameTestHelper h) {
        ServerPlayer first = join(h), mate = join(h);
        squad(first, mate);
        Ferry ferry = new Ferry();
        Doors.Screen screen = choose(h, first, HOUSE, ferry);
        Instance[] house = {instances(h).get(screen.instance()).orElseThrow()};
        go(first, screen, "gate");
        stands(h, house[0]).thenExecute(() -> {
            land(h, first, ferry.trip);
            sent(first);
            Doors.Screen his = choose(h, mate, HOUSE, ferry);
            Doors.choose(mate, new Doors.Choice(his.instance(), Optional.empty()));
            h.assertTrue(house[0].over(), "it is " + house[0].phase());
            // The screen he had is used up.
            Doors.choose(mate, new Doors.Choice(his.instance(), Optional.of("gate")));
        }).thenWaitUntil(gone(h, house)).thenExecute(() -> {
            h.assertTrue(first.level() == h.getLevel(), "he is in " + first.level().dimension());
            List<String> told = sent(first).told;
            h.assertTrue(told.contains("apoc_instance.over.closed") && told.contains("apoc_instance.over.out"), "he was told " + told);
            leave(first, mate);
        }).thenSucceed();
    }

    /** A bed in one sets no respawn point: the dead come back by the way in. */
    @GameTest(template = GROUND, batch = TOGETHER, timeoutTicks = 20000)
    public static void nobodyRespawnsInOne(GameTestHelper h) {
        ServerPlayer player = join(h);
        Instance house = open(h, HOUSE);
        closed(stands(h, house).thenExecute(() -> {
            player.setRespawnPosition(level(h, house).dimension(), at(house, 3, 2, 8), 0, false, false);
            h.assertTrue(player.getRespawnPosition() == null, "he would respawn at " + player.getRespawnPosition());
            player.setRespawnPosition(Level.OVERWORLD, BlockPos.ZERO, 0, false, false);
            h.assertTrue(BlockPos.ZERO.equals(player.getRespawnPosition()), "nor can he anywhere else");
        }), h, house).thenExecute(() -> leave(player)).thenSucceed();
    }

    /** To the other mods it is a building of its kind and tier, and from the moment it closes none. By that apoc-raid tells its time, if it is there. */
    @GameTest(template = GROUND, batch = TOGETHER, timeoutTicks = 20000)
    public static void toOthersItIsABuilding(GameTestHelper h) {
        Instance house = open(h, HOUSE);
        ServerLevel level = level(h, house);
        BlockPos in = at(house, 6, 2, 7), beside = at(house, -40, 2, 7);
        closed(stands(h, house).thenExecute(() -> {
            BuildingQuery.Building building = BuildingQuery.get().at(level, in).orElseThrow();
            h.assertTrue(building.type().equals(HOUSE) && building.key() == house.id() && !building.renewed(), "it is " + building);
            h.assertTrue(BuildingQuery.get().at(level, at(house, 38, 9, 20)).equals(Optional.of(building)), "the other end of it is another");
            h.assertTrue(BuildingQuery.get().tierAt(level, in).equals(OptionalInt.of(3)), "its tier is " + BuildingQuery.get().tierAt(level, in));
            h.assertTrue(BuildingQuery.get().at(level, beside).isEmpty() && BuildingQuery.get().tierAt(level, beside).isEmpty(), "the emptiness beside it is a building");
            h.assertTrue(BuildingQuery.get().tierAt(h.getLevel(), in).isEmpty(), "it is one in the overworld too");
            if (ApocServices.present(RegionQuery.KEY)) h.assertTrue(RegionQuery.get().at(level, in).epoch() == house.id(), "its epoch is " + RegionQuery.get().at(level, in).epoch());
            instances(h).close(house);
            h.assertTrue(BuildingQuery.get().at(level, in).isEmpty() && BuildingQuery.get().tierAt(level, in).isEmpty() && RegionQuery.get().at(level, in).epoch() == 0, "closing, it is one still");
        }), h, house).thenSucceed();
    }

    /** A corpse lies in it until it closes, listed (apoc-raid); then it is off the list, and those who keep count of what was on it are told, once. */
    @GameTest(template = GROUND, batch = ALONE + "corpse", timeoutTicks = 20000)
    public static void aCorpseGoesWithIt(GameTestHelper h) {
        if (!ApocServices.present(CorpseQuery.KEY)) {
            h.succeed();
            return;
        }
        MinecraftServer server = h.getLevel().getServer();
        UUID owner = UUID.randomUUID();
        Instance house = open(h, HOUSE);
        List<UUID> corpse = new ArrayList<>(), expired = new ArrayList<>();
        Consumer<CorpseEvent.Expired> listener = e -> {
            if (e.owner().equals(owner) && e.left().stream().anyMatch(stack -> stack.is(Items.DIAMOND))) expired.add(e.corpseId());
        };
        NeoForge.EVENT_BUS.addListener(CorpseEvent.Expired.class, listener);
        closed(stands(h, house).thenExecute(() -> {
            LivingEntity body = EntityType.ZOMBIE.spawn(level(h, house), at(house, 6, 2, 7), MobSpawnType.COMMAND);
            corpse.add(CorpseQuery.get().leave(body, owner, List.of(new ItemStack(Items.DIAMOND, 3))).orElseThrow());
            body.discard();
        }).thenIdle(300).thenExecute(() -> h.assertTrue(CorpseQuery.get().lying(server).stream().anyMatch(c -> c.corpse().equals(corpse.getFirst())) && expired.isEmpty(), "it does not lie there")), h, house).thenExecute(() -> {
            h.assertTrue(CorpseQuery.get().lying(server).stream().noneMatch(c -> c.corpse().equals(corpse.getFirst())), "it is on the list still");
            h.assertTrue(expired.equals(corpse), "it was told of as gone " + expired.size() + " times");
            NeoForge.EVENT_BUS.unregister(listener);
        }).thenSucceed();
    }

    // ---- With apoc-raid: a sortie.

    private static final List<SortieEvent> SORTIES = new ArrayList<>();
    private static final Consumer<SortieEvent.Start> STARTED = SORTIES::add;
    private static final Consumer<SortieEvent.Extract> EXTRACTED = SORTIES::add;
    private static final Consumer<SortieEvent.Fail> FAILED = SORTIES::add;
    private static final List<Runnable> BACK = new ArrayList<>();
    private static boolean spawned;

    private static boolean raid() {
        return ModList.get().isLoaded("apoc_raid");
    }

    /** Puts one of apoc-raid's settings to what {@code to} names of its kind, till the batch is over. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void set(String setting, Object to) {
        try {
            ModConfigSpec.ConfigValue value = (ModConfigSpec.ConfigValue) Class.forName("dev.apoc.raid.RaidConfig").getField(setting).get(null);
            Object was = value.get();
            BACK.add(() -> value.set(was));
            value.set(was instanceof Enum<?> e ? Enum.valueOf((Class) e.getDeclaringClass(), (String) to) : to);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Sorties as with apoc-ark: on, everywhere in the instances, and begun by a landing. */
    @BeforeBatch(batch = SORTIE)
    public static void sortiesOn(ServerLevel level) {
        if (!raid()) return;
        set("SORTIE_LAYER", "ON");
        set("RISK_MIN_DISTANCE", 0.0);
        // Not in the overworld, where one comes out here for want of an ark: there his sortie would go on.
        set("RISK_DIMENSIONS", List.of("apoc_instance:open_air", "apoc_instance:indoors"));
        set("SORTIE_START", "LANDING");
        spawned = level.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING);
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(true, level.getServer());
        // The GameTest server's players see no further than the chunk they are in: nothing would run by the marker.
        PlayerList players = level.getServer().getPlayerList();
        int seen = players.getViewDistance(), simulated = players.getSimulationDistance();
        BACK.add(() -> {
            players.setViewDistance(seen);
            players.setSimulationDistance(simulated);
        });
        players.setViewDistance(6);
        players.setSimulationDistance(6);
        NeoForge.EVENT_BUS.addListener(SortieEvent.Start.class, STARTED);
        NeoForge.EVENT_BUS.addListener(SortieEvent.Extract.class, EXTRACTED);
        NeoForge.EVENT_BUS.addListener(SortieEvent.Fail.class, FAILED);
    }

    @AfterBatch(batch = SORTIE)
    public static void sortiesOff(ServerLevel level) {
        if (!raid()) return;
        BACK.forEach(Runnable::run);
        BACK.clear();
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(spawned, level.getServer());
        NeoForge.EVENT_BUS.unregister(STARTED);
        NeoForge.EVENT_BUS.unregister(EXTRACTED);
        NeoForge.EVENT_BUS.unregister(FAILED);
        SORTIES.clear();
    }

    private static List<String> sorties(ServerPlayer player) {
        return SORTIES.stream().filter(e -> e.player() == player).map(e -> e instanceof SortieEvent.Fail f ? f.reason().name() : e.getClass().getSimpleName()).toList();
    }

    /** {@code check}, to wait on, with {@code player} ticked, whom the server does not for want of a real connection. */
    private static Runnable ticking(ServerPlayer player, Runnable check) {
        return eachTick(() -> {
            player.doTick();
            check.run();
        });
    }

    private static List<Husk> husks(GameTestHelper h, Instance lair) {
        return level(h, lair).getEntitiesOfClass(Husk.class, box(lair), Entity::isAlive);
    }

    /**
     * Coming down in one is a sortie; what its spawn marker says comes as he is there, and nothing else; standing where one
     * extracts ends the sortie as anywhere. Once it closes the monsters are gone; the next, on the same ground, has its own come.
     */
    @GameTest(template = GROUND, batch = SORTIE, timeoutTicks = 20000)
    public static void aSortieInTheLair(GameTestHelper h) {
        if (!raid()) {
            h.succeed();
            return;
        }
        ServerPlayer player = join(h);
        Ferry ferry = new Ferry();
        Instance[] lair = new Instance[1];
        List<UUID> before = new ArrayList<>();
        // No way in leads there, but the desk does not have to have listed what is chosen.
        h.startSequence().thenExecute(() -> {
            Doors.Screen screen = choose(h, player, LAIR, ferry);
            lair[0] = instances(h).get(screen.instance()).orElseThrow();
            go(player, screen, "gate");
        }).thenWaitUntil(open(h, lair)).thenExecute(() -> {
            BlockState under = level(h, lair[0]).getBlockState(at(lair[0], 14, 1, 7));
            h.assertTrue(under.is(BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("apoc_raid", "extraction_marker"))), "where one extracts is " + under);
            h.assertTrue(husks(h, lair[0]).isEmpty(), "they are there before anyone");
            land(h, player, ferry.trip);
            h.assertTrue(sorties(player).equals(List.of("Start")), "coming down there is " + sorties(player));
        }).thenWaitUntil(ticking(player, () -> h.assertTrue(husks(h, lair[0]).size() == 2, "of its two there are " + husks(h, lair[0]).size()))).thenExecute(() -> {
            husks(h, lair[0]).forEach(husk -> {
                h.assertTrue(husk.blockPosition().distManhattan(at(lair[0], 37, 2, 9)) <= 7, "one came at " + husk.blockPosition());
                husk.setNoAi(true);
                before.add(husk.getUUID());
            });
            Vec3 pad = Vec3.atBottomCenterOf(at(lair[0], 14, 2, 7));
            player.teleportTo(pad.x, pad.y, pad.z);
        }).thenWaitUntil(ticking(player, () -> h.assertTrue(sorties(player).contains("Extract"), "he is not out yet"))).thenExecute(() -> {
            h.assertTrue(sorties(player).equals(List.of("Start", "Extract")) && player.level() == h.getLevel(), "his sortie went " + sorties(player) + ", and he is in " + player.level().dimension());
            h.assertTrue(level(h, lair[0]).getEntitiesOfClass(Mob.class, box(lair[0])).size() == 2, "others came: " + level(h, lair[0]).getEntitiesOfClass(Mob.class, box(lair[0])));
            h.assertTrue(lair[0].phase() == Phase.OPEN, "it is over with his sortie");
            instances(h).close(lair[0]);
        }).thenWaitUntil(gone(h, lair)).thenExecute(() -> {
            SORTIES.clear();
            Doors.Screen screen = choose(h, player, LAIR, ferry);
            Instance next = instances(h).get(screen.instance()).orElseThrow();
            h.assertTrue(next.plot().equals(lair[0].plot()), "the next is on other ground: the test shows nothing");
            lair[0] = next;
            go(player, screen, "gate");
        }).thenWaitUntil(open(h, lair)).thenExecute(() -> land(h, player, ferry.trip))
                .thenWaitUntil(ticking(player, () -> h.assertTrue(husks(h, lair[0]).size() == 2, "in the next there are " + husks(h, lair[0]).size()))).thenExecute(() -> {
                    h.assertTrue(husks(h, lair[0]).stream().noneMatch(husk -> before.contains(husk.getUUID())), "those of the one before are there");
                    // Closed over his head, his sortie is given up.
                    instances(h).close(lair[0]);
                }).thenWaitUntil(gone(h, lair)).thenExecute(() -> {
                    h.assertTrue(sorties(player).equals(List.of("Start", "ABANDONED")), "closed over his head, his sortie went " + sorties(player));
                    leave(player);
                }).thenSucceed();
    }

    /** With apoc-companion and apoc-medical too: one who lies there waiting to be rescued as it closes was not saved: she is his still, and resting aboard, not counted dead; her things went with it. */
    @GameTest(template = GROUND, batch = ALONE + "not_saved", timeoutTicks = 20000)
    public static void aCompanionLyingThereIsNotSaved(GameTestHelper h) {
        if (!raid() || !ModList.get().isLoaded("apoc_companion") || !ModList.get().isLoaded("apoc_medical")) {
            h.succeed();
            return;
        }
        ServerPlayer owner = join(h);
        Ferry ferry = new Ferry();
        Doors.Screen screen = choose(h, owner, HOUSE, ferry);
        Instance house = instances(h).get(screen.instance()).orElseThrow();
        go(owner, screen, "gate");
        LivingEntity[] her = new LivingEntity[1];
        // Whoever is put down where the chunk does not tick yet is found by nobody: not by the looks below, not by the commands.
        closed(stands(h, house).thenExecute(() -> land(h, owner, ferry.trip))
                .thenWaitUntil(eachTick(() -> h.assertTrue(level(h, house).isPositionEntityTicking(owner.blockPosition()), "where he landed does not tick yet"))).thenExecute(() -> {
            MinecraftServer server = owner.server;
            server.getCommands().performPrefixedCommand(owner.createCommandSourceStack().withPermission(4), "apoc_companion shopkeeper");
            // One who keeps shop: taken on, another of her goes along, and she stays.
            LivingEntity post = level(h, house).getEntitiesOfClass(LivingEntity.class, box(house), e -> EntityType.getKey(e.getType()).getNamespace().equals("apoc_companion")).stream()
                    .findFirst().orElseThrow(() -> new IllegalStateException("no companion came"));
            server.getCommands().performPrefixedCommand(owner.createCommandSourceStack().withPermission(4), "apoc_companion recruit " + post.getStringUUID() + " " + owner.getScoreboardName());
            post.discard();
            her[0] = level(h, house).getEntitiesOfClass(LivingEntity.class, box(house), e -> owner.getUUID().equals(CompanionQuery.get().ownerOf(e))).stream()
                    .findFirst().orElseThrow(() -> new IllegalStateException("she is not taken on: " + sent(owner).told));
        }).thenWaitUntil(eachTick(() -> {
            her[0].invulnerableTime = 0;
            her[0].hurt(her[0].damageSources().drown(), 1000);
            h.assertTrue(MedicalApi.get().isHeld(her[0]), "she does not lie there waiting to be rescued");
        })).thenIdle(60).thenExecute(() -> h.assertFalse(CompanionQuery.get().countedDead(her[0].getUUID()), "she counts as dead while it is open")), h, house).thenExecute(() -> {
            h.assertTrue(her[0].isRemoved() && CompanionQuery.get().companionsOf(owner.getUUID()).contains(her[0].getUUID()) && !CompanionQuery.get().countedDead(her[0].getUUID()), "she lies there still, or is his no more, or has died of it");
            h.assertTrue(CorpseQuery.get().lying(owner.server).stream().noneMatch(c -> c.owner().equals(owner.getUUID())), "her corpse is on the list still");
            leave(owner);
        }).thenSucceed();
    }
}

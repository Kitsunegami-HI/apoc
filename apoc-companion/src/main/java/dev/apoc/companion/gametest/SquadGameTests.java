package dev.apoc.companion.gametest;

import com.mojang.authlib.GameProfile;
import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.squad.Aim;
import dev.apoc.companion.squad.Engagement;
import dev.apoc.companion.squad.Order;
import dev.apoc.companion.squad.OrderKind;
import dev.apoc.companion.squad.Orders;
import dev.apoc.companion.squad.Ping;
import dev.apoc.companion.squad.PingKind;
import dev.apoc.companion.squad.SquadConfig;
import dev.apoc.companion.squad.SquadEvent;
import dev.apoc.companion.squad.SquadPayloads;
import dev.apoc.companion.squad.Squads;
import dev.apoc.companion.squad.WheelEntry;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.InfectedTypes;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.ChannelAttributes;

/**
 * The squad command key on the server (design doc: companions, squad AI, the command key): what a ping lands on and the
 * order it gives, who is shown it, one ping a player and for its time, the reach, selecting a companion and letting her
 * go, the wheel's orders and rules, and that a player who may not command, cannot. Tamed wolves stand in for companions
 * (they are owned, and in {@code #apoc:companion} by a GameTest-only tag); {@link TestMedical} for apoc-medical. The
 * squad is a scoreboard team, as the lib's {@code SquadView} has it without apoc-raid.
 */
@GameTestHolder(ApocCompanion.MODID)
@PrefixGameTestTemplate(false)
public final class SquadGameTests {
    private static final String ARENA = "gametest/arena";
    private static final Vec3 UP = new Vec3(0, 1, 0);

    private SquadGameTests() {}

    // --- players and what they are sent

    /** A survival player at {@code x, z} of the test, whose connection takes the squad's payloads as a real client's does. */
    private static ServerPlayer player(GameTestHelper h, double x, double z) {
        UUID id = UUID.randomUUID();
        MinecraftServer server = h.getLevel().getServer();
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(id, "sq-" + id.toString().substring(0, 8)), false);
        ServerPlayer player = new ServerPlayer(server, h.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        ChannelAttributes.getOrCreateAdHocChannels(connection).addAll(List.of(SquadPayloads.MarkPayload.TYPE.id(),
                SquadPayloads.NotePayload.TYPE.id(), SquadPayloads.StatePayload.TYPE.id()));
        Vec3 at = h.absoluteVec(new Vec3(x, 1, z));
        player.moveTo(at.x, at.y, at.z, 0, 0);
        player.setGameMode(GameType.SURVIVAL);
        sent(player, CustomPacketPayload.class);
        return player;
    }

    private static void leave(ServerPlayer... players) {
        for (ServerPlayer p : players) {
            if (p.server.getPlayerList().getPlayer(p.getUUID()) == p) p.server.getPlayerList().remove(p);
            SquadTestEvents.take(p.getUUID());
        }
    }

    /** A squad of these players: a scoreboard team. */
    private static PlayerTeam squad(GameTestHelper h, ServerPlayer... players) {
        Scoreboard board = h.getLevel().getScoreboard();
        PlayerTeam team = board.addPlayerTeam("sq-" + UUID.randomUUID().toString().substring(0, 8));
        for (ServerPlayer p : players) board.addPlayerToTeam(p.getScoreboardName(), team);
        return team;
    }

    private static void disband(GameTestHelper h, PlayerTeam team) {
        h.getLevel().getScoreboard().removePlayerTeam(team);
    }

    /** The payloads of {@code type} {@code player}'s client was sent since the last call; the rest are dropped. */
    private static <T extends CustomPacketPayload> List<T> sent(ServerPlayer player, Class<T> type) {
        EmbeddedChannel channel = (EmbeddedChannel) player.connection.getConnection().channel();
        List<T> out = new ArrayList<>();
        for (Object m; (m = channel.readOutbound()) != null; ) {
            if (m instanceof ClientboundCustomPayloadPacket packet && type.isInstance(packet.payload())) out.add(type.cast(packet.payload()));
        }
        return out;
    }

    private static <T> List<T> only(List<?> all, Class<T> type) {
        return all.stream().filter(type::isInstance).map(type::cast).toList();
    }

    // --- aiming

    /** An aim at the middle of {@code face} of the block at {@code rel}. */
    private static Aim at(GameTestHelper h, BlockPos rel, Direction face) {
        BlockPos pos = h.absolutePos(rel);
        Vec3 hit = Vec3.atCenterOf(pos).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
        return Aim.block(hit, pos, face, UP);
    }

    private static Aim at(Entity e) {
        return Aim.entity(e.getId(), e.getBoundingBox().getCenter(), UP);
    }

    private static Aim sky() {
        return Aim.nothing(UP);
    }

    private static BlockPos stone(GameTestHelper h, int x, int y, int z) {
        BlockPos rel = new BlockPos(x, y, z);
        h.setBlock(rel, Blocks.STONE);
        return rel;
    }

    /** A wolf at {@code x, z} of the test, tamed by {@code owner} (null: wild), standing still. */
    private static Wolf wolf(GameTestHelper h, double x, double z, @Nullable ServerPlayer owner) {
        Wolf wolf = h.spawn(EntityType.WOLF, new Vec3(x, 1, z));
        wolf.setNoAi(true);
        if (owner != null) {
            wolf.setTame(true, true);
            wolf.setOwnerUUID(owner.getUUID());
        }
        return wolf;
    }

    private static Infected shambler(GameTestHelper h, double x, double z) {
        Infected shambler = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(x, 1, z));
        shambler.setNoAi(true);
        return shambler;
    }

    private static <T extends SquadEvent> List<T> events(List<SquadEvent> seen, Class<T> type) {
        return seen.stream().filter(type::isInstance).map(type::cast).toList();
    }

    private static long now(GameTestHelper h) {
        return h.getLevel().getGameTime();
    }

    // --- pings

    /**
     * A ping on the ground: the pinger's squad mates and he are shown it, with his name and the order it carries (go there
     * and hold, for the whole squad); a player out of the squad is shown nothing; his companions are ordered there; it is
     * his live ping; the order and the ping are posted.
     */
    @GameTest(template = ARENA)
    public static void aPingOnTheGroundIsShownToTheSquadAndOrdersThere(GameTestHelper h) {
        ServerPlayer a = player(h, 2.5, 2.5), b = player(h, 4.5, 2.5), c = player(h, 6.5, 2.5);
        PlayerTeam team = squad(h, a, b);
        BlockPos ground = stone(h, 8, 1, 8);
        Squads.ping(a, at(h, ground, Direction.UP));
        UUID anyone = UUID.randomUUID();
        Order order = Squads.orders(a).standing(anyone);
        h.assertTrue(order.kind() == OrderKind.MOVE_TO && order.to() == null, "the squad was not ordered there: " + order);
        h.assertTrue(order.target() != null && h.absolutePos(ground).equals(order.target().block()), "the order is not about that block: " + order.target());
        for (ServerPlayer mate : List.of(a, b)) {
            List<SquadPayloads.MarkPayload> marks = sent(mate, SquadPayloads.MarkPayload.class);
            h.assertTrue(marks.size() == 1, mate.getScoreboardName() + " was shown " + marks.size() + " marks");
            SquadPayloads.MarkPayload mark = marks.getFirst();
            h.assertTrue(mark.kind() == PingKind.GROUND && mark.author().equals(a.getUUID()) && mark.name().equals(a.getGameProfile().getName()),
                    "the mark is not a's on the ground: " + mark);
            h.assertTrue(mark.order().orElse(null) == OrderKind.MOVE_TO && mark.to().isEmpty(), "the mark does not carry the order to all: " + mark);
            h.assertTrue(mark.ticks() == SquadConfig.pingTicks() && mark.pos().distanceTo(h.absoluteVec(new Vec3(8.5, 2, 8.5))) < 0.01,
                    "the mark is not where the aim hit, or not for its time: " + mark);
        }
        h.assertTrue(sent(c, SquadPayloads.MarkPayload.class).isEmpty(), "a player out of the squad was shown the mark");
        Ping ping = Squads.orders(a).ping(now(h));
        h.assertTrue(ping != null && ping.kind() == PingKind.GROUND && ping.order() == OrderKind.MOVE_TO, "it is not a's live ping: " + ping);
        List<SquadEvent> seen = SquadTestEvents.take(a.getUUID());
        h.assertTrue(events(seen, SquadEvent.Ordered.class).size() == 1 && events(seen, SquadEvent.Pinged.class).size() == 1,
                "the order and the ping were not posted once each: " + seen);
        disband(h, team);
        leave(a, b, c);
        h.succeed();
    }

    /** A ping on one of the infected: everyone fires on it first; the mark follows it (its id), red. */
    @GameTest(template = ARENA)
    public static void aPingOnAnEnemyFocusesFireOnIt(GameTestHelper h) {
        ServerPlayer a = player(h, 2.5, 2.5);
        Infected shambler = shambler(h, 9.5, 9.5);
        Squads.ping(a, at(shambler));
        Order focus = Squads.orders(a).focus(UUID.randomUUID());
        h.assertTrue(focus != null && focus.kind() == OrderKind.FOCUS_FIRE && focus.target() != null && shambler.getUUID().equals(focus.target().entity()),
                "no focus fire on the shambler: " + focus);
        h.assertTrue(Squads.orders(a).standing(UUID.randomUUID()).kind() == OrderKind.FOLLOW, "focusing changed where they are to be");
        List<SquadPayloads.MarkPayload> marks = sent(a, SquadPayloads.MarkPayload.class);
        h.assertTrue(marks.size() == 1 && marks.getFirst().kind() == PingKind.ENEMY && marks.getFirst().entity() == shambler.getId()
                && marks.getFirst().order().orElse(null) == OrderKind.FOCUS_FIRE, "the mark is not on the shambler: " + marks);
        shambler.discard();
        leave(a);
        h.succeed();
    }

    /** A ping on a door (its upper half): stack on both sides of it, about its lower half and the face aimed at. */
    @GameTest(template = ARENA)
    public static void aPingOnADoorStacksOnIt(GameTestHelper h) {
        ServerPlayer a = player(h, 2.5, 2.5);
        BlockPos lower = new BlockPos(8, 1, 8);
        BlockState door = Blocks.OAK_DOOR.defaultBlockState();
        h.setBlock(lower.below(), Blocks.STONE);
        h.setBlock(lower, door.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
        h.setBlock(lower.above(), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        Squads.ping(a, at(h, lower.above(), Direction.NORTH));
        Order stack = Squads.orders(a).standing(UUID.randomUUID());
        h.assertTrue(stack.kind() == OrderKind.STACK && stack.target() != null && h.absolutePos(lower).equals(stack.target().block())
                && stack.target().face() == Direction.NORTH, "not stacking on the door's lower half, from the north: " + stack);
        List<SquadPayloads.MarkPayload> marks = sent(a, SquadPayloads.MarkPayload.class);
        h.assertTrue(marks.size() == 1 && marks.getFirst().kind() == PingKind.DOOR, "the mark is not on a door: " + marks);
        // Trapdoors and fence gates are doors too.
        for (var block : List.of(Blocks.OAK_TRAPDOOR, Blocks.OAK_FENCE_GATE)) {
            BlockPos at = new BlockPos(10, 1, 4);
            h.setBlock(at, block);
            Squads.ping(a, at(h, at, Direction.UP));
            h.assertTrue(Squads.orders(a).ping(now(h)).kind() == PingKind.DOOR, block + " is not a door to the squad");
        }
        leave(a);
        h.succeed();
    }

    /** A ping on someone down (a squad mate here): go and help them up; no one is selected. */
    @GameTest(template = ARENA)
    public static void aPingOnSomeoneDownSendsHelp(GameTestHelper h) {
        ServerPlayer a = player(h, 2.5, 2.5), b = player(h, 6.5, 6.5);
        PlayerTeam team = squad(h, a, b);
        TestMedical.DOWN.add(b);
        Squads.ping(a, at(b));
        Order help = Squads.orders(a).help(UUID.randomUUID());
        h.assertTrue(help != null && help.kind() == OrderKind.HELP_UP && b.getUUID().equals(help.target().entity()), "no one sent to help b up: " + help);
        h.assertTrue(sent(b, SquadPayloads.MarkPayload.class).stream().anyMatch(m -> m.kind() == PingKind.DOWNED), "b was not shown the mark on himself");
        // Up again, the order to help him ends.
        TestMedical.DOWN.remove(b);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new dev.apoc.lib.event.DownedEvent.Revive(b, null));
        h.assertTrue(Squads.orders(a).help(UUID.randomUUID()) == null, "the order to help him up outlived his getting up");
        disband(h, team);
        leave(a, b);
        h.succeed();
    }

    /** A ping at the sky: follow, said as a line (there is no spot to mark); it leaves the live ping as it was. */
    @GameTest(template = ARENA)
    public static void aPingAtTheSkyFollows(GameTestHelper h) {
        ServerPlayer a = player(h, 2.5, 2.5);
        Squads.wheel(a, sky(), WheelEntry.HOLD_HERE);
        h.assertTrue(Squads.orders(a).standing(UUID.randomUUID()).kind() == OrderKind.HOLD, "the wheel's hold did not take");
        sent(a, CustomPacketPayload.class);
        Squads.ping(a, sky());
        Order follow = Squads.orders(a).standing(UUID.randomUUID());
        h.assertTrue(follow.kind() == OrderKind.FOLLOW && follow.to() == null && follow.target() == null, "not following: " + follow);
        List<SquadPayloads.NotePayload> notes = sent(a, SquadPayloads.NotePayload.class);
        h.assertTrue(notes.size() == 1 && notes.getFirst().order().orElse(null) == OrderKind.FOLLOW && notes.getFirst().to().isEmpty(),
                "no line saying the squad follows: " + notes);
        h.assertTrue(Squads.orders(a).ping(now(h)) == null, "the sky left a ping");
        leave(a);
        h.succeed();
    }

    /** A ping on an item, a squad mate, or someone else's companion: a mark, and no order. */
    @GameTest(template = ARENA)
    public static void aPingOnAnItemOrAFriendIsAMarkOnly(GameTestHelper h) {
        ServerPlayer a = player(h, 2.5, 2.5), b = player(h, 12.5, 12.5);
        ItemEntity item = new ItemEntity(h.getLevel(), h.absoluteVec(new Vec3(7.5, 1, 7.5)).x, h.absoluteVec(new Vec3(7.5, 1, 7.5)).y,
                h.absoluteVec(new Vec3(7.5, 1, 7.5)).z, new ItemStack(Items.BREAD));
        item.setNoGravity(true);
        item.setDeltaMovement(Vec3.ZERO);
        h.getLevel().addFreshEntity(item);
        Wolf theirs = wolf(h, 9.5, 4.5, b);
        record Case(Entity on, PingKind kind) {}
        for (Case c : List.of(new Case(item, PingKind.ITEM), new Case(b, PingKind.FRIEND), new Case(theirs, PingKind.FRIEND))) {
            Squads.ping(a, at(c.on()));
            List<SquadPayloads.MarkPayload> marks = sent(a, SquadPayloads.MarkPayload.class);
            h.assertTrue(marks.size() == 1 && marks.getFirst().kind() == c.kind() && marks.getFirst().order().isEmpty(),
                    c.on() + ": not a mark only of " + c.kind() + ": " + marks);
            h.assertTrue(Squads.orders(a).selected() == null, "someone else's was selected");
        }
        Orders orders = Squads.orders(a);
        h.assertTrue(orders.standing(UUID.randomUUID()) == Order.START && orders.focus(UUID.randomUUID()) == null && orders.help(UUID.randomUUID()) == null,
                "a mark only gave an order");
        h.assertTrue(events(SquadTestEvents.take(a.getUUID()), SquadEvent.Ordered.class).isEmpty(), "an order was posted");
        // A wild wolf (of a companion kind) is neither: the ground it stands on.
        Wolf wild = wolf(h, 4.5, 9.5, null);
        Squads.ping(a, at(wild));
        h.assertTrue(Squads.orders(a).ping(now(h)).kind() == PingKind.GROUND, "a wild wolf is not just ground");
        item.discard();
        theirs.discard();
        wild.discard();
        leave(a, b);
        h.succeed();
    }

    /**
     * A ping on his own companion selects her, and the next orders are for her alone; again, she is let go. A ping at the
     * sky with her selected: she follows, and the orders are for all again. His client is told each time.
     */
    @GameTest(template = ARENA)
    public static void pingingOnesCompanionSelectsHer(GameTestHelper h) {
        ServerPlayer a = player(h, 2.5, 2.5);
        Wolf her = wolf(h, 6.5, 6.5, a), other = wolf(h, 8.5, 6.5, a);
        Squads.ping(a, at(her));
        h.assertTrue(her.getUUID().equals(Squads.orders(a).selected()), "she was not selected");
        List<SquadPayloads.StatePayload> states = sent(a, SquadPayloads.StatePayload.class);
        h.assertTrue(states.size() == 1 && states.getFirst().selected() == her.getId(), "his client was not told she is selected: " + states);
        h.assertTrue(Squads.orders(a).ping(now(h)) == null, "selecting her left a ping");
        Squads.ping(a, at(her));
        h.assertTrue(Squads.orders(a).selected() == null, "pinging her again did not let her go");
        h.assertTrue(sent(a, SquadPayloads.StatePayload.class).getLast().selected() == -1, "his client was not told she was let go");
        // Selected, the ground ping is for her alone.
        Squads.ping(a, at(her));
        BlockPos ground = stone(h, 12, 1, 12);
        Squads.ping(a, at(h, ground, Direction.UP));
        Orders orders = Squads.orders(a);
        h.assertTrue(orders.standing(her.getUUID()).kind() == OrderKind.MOVE_TO && her.getUUID().equals(orders.standing(her.getUUID()).to()),
                "the ground ping was not hers: " + orders.standing(her.getUUID()));
        h.assertTrue(orders.standing(other.getUUID()).kind() == OrderKind.FOLLOW, "the other one was ordered too");
        List<SquadPayloads.MarkPayload> marks = sent(a, SquadPayloads.MarkPayload.class);
        h.assertTrue(marks.size() == 1 && marks.getFirst().to().isPresent(), "the mark does not say it is for her: " + marks);
        // The sky: she follows, and no one is selected.
        Squads.ping(a, sky());
        h.assertTrue(orders.selected() == null, "the sky did not let her go");
        Order follow = orders.standing(her.getUUID());
        h.assertTrue(follow.kind() == OrderKind.FOLLOW && her.getUUID().equals(follow.to()), "she does not follow: " + follow);
        List<SquadPayloads.NotePayload> notes = sent(a, SquadPayloads.NotePayload.class);
        h.assertTrue(notes.size() == 1 && notes.getFirst().to().isPresent(), "no line saying she follows: " + notes);
        // Dead, she is no longer selected.
        Squads.ping(a, at(her));
        her.kill();
        h.assertTrue(Squads.orders(a).selected() == null, "she is still selected, dead");
        other.discard();
        leave(a);
        h.succeed();
    }

    /** One ping a player: a new one takes the old one's place; it lasts the configured time. */
    @GameTest(template = ARENA)
    public static void aNewPingTakesTheOldOnesPlaceAndPingsEnd(GameTestHelper h) {
        ServerPlayer a = player(h, 2.5, 2.5);
        BlockPos ground = stone(h, 8, 1, 8);
        Squads.ping(a, at(h, ground, Direction.UP));
        Ping first = Squads.orders(a).ping(now(h));
        h.assertTrue(first != null && first.until() == first.givenAt() + SquadConfig.pingTicks() && SquadConfig.pingTicks() == 200,
                "a ping does not last ten seconds: " + first);
        Infected shambler = shambler(h, 10.5, 10.5);
        Squads.ping(a, at(shambler));
        Ping second = Squads.orders(a).ping(now(h));
        h.assertTrue(second != null && second.kind() == PingKind.ENEMY, "the second ping did not take the first's place: " + second);
        h.assertTrue(Squads.orders(a).ping(second.until() - 1) == second, "it went early");
        h.assertTrue(Squads.orders(a).ping(second.until()) == null, "it outlasted its time");
        shambler.discard();
        leave(a);
        h.succeed();
    }

    /**
     * Within the range (160 blocks) a ping takes; past it (with the slack for lag, 8), not; nor on an entity that is not
     * there, nor with the point hit off the block named.
     */
    @GameTest(template = ARENA)
    public static void tooFarOrNotThereIsNoPing(GameTestHelper h) {
        ServerPlayer a = player(h, 2.5, 2.5);
        // Straight up, so the test keeps to its own column.
        BlockPos near = new BlockPos(2, 150, 2), far = new BlockPos(2, 175, 2);
        h.getLevel().setBlock(h.absolutePos(near), Blocks.STONE.defaultBlockState(), 3);
        h.getLevel().setBlock(h.absolutePos(far), Blocks.STONE.defaultBlockState(), 3);
        try {
            Squads.ping(a, at(h, far, Direction.DOWN));
            h.assertTrue(Squads.orders(a).ping(now(h)) == null, "a ping " + (int) a.getEyePosition().distanceTo(Vec3.atCenterOf(h.absolutePos(far))) + " blocks off took");
            Squads.ping(a, at(h, near, Direction.DOWN));
            h.assertTrue(Squads.orders(a).ping(now(h)) != null, "a ping " + (int) a.getEyePosition().distanceTo(Vec3.atCenterOf(h.absolutePos(near))) + " blocks off did not take");
            Squads.orders(a).clearPing();
            // The point hit is not on the block named.
            BlockPos ground = stone(h, 8, 1, 8);
            Aim off = at(h, ground, Direction.UP);
            Squads.ping(a, Aim.block(off.at().add(5, 0, 0), off.block(), Direction.UP, UP));
            h.assertTrue(Squads.orders(a).ping(now(h)) == null, "a ping off its block took");
            // An entity too far, gone, or the player himself.
            Infected high = shambler(h, 2.5, 2.5);
            Vec3 up = h.absoluteVec(new Vec3(2.5, 176, 2.5));
            high.setNoGravity(true);
            high.moveTo(up.x, up.y, up.z);
            Squads.ping(a, at(high));
            h.assertTrue(Squads.orders(a).ping(now(h)) == null, "a ping on an entity out of reach took");
            int gone = high.getId();
            high.discard();
            Squads.ping(a, Aim.entity(gone, a.position(), UP));
            Squads.ping(a, Aim.entity(a.getId(), a.position(), UP));
            h.assertTrue(Squads.orders(a).ping(now(h)) == null, "a ping on what is not there, or on himself, took");
        } finally {
            h.getLevel().setBlock(h.absolutePos(near), Blocks.AIR.defaultBlockState(), 3);
            h.getLevel().setBlock(h.absolutePos(far), Blocks.AIR.defaultBlockState(), 3);
        }
        leave(a);
        h.succeed();
    }

    /** A player some mod refuses (as apoc-medical refuses one who is down), or a spectator, commands nothing. */
    @GameTest(template = ARENA)
    public static void aPlayerWhoMayNotCommandCannot(GameTestHelper h) {
        ServerPlayer a = player(h, 2.5, 2.5);
        BlockPos ground = stone(h, 8, 1, 8);
        a.addTag(SquadTestEvents.REFUSE);
        Squads.ping(a, at(h, ground, Direction.UP));
        Squads.wheel(a, at(h, ground, Direction.UP), WheelEntry.FREE_FIRE);
        h.assertTrue(Squads.orders(a).ping(now(h)) == null && Squads.orders(a).engagement() == Engagement.ON_MY_LEAD, "a refused player commanded");
        a.removeTag(SquadTestEvents.REFUSE);
        a.setGameMode(GameType.SPECTATOR);
        Squads.ping(a, at(h, ground, Direction.UP));
        h.assertTrue(Squads.orders(a).ping(now(h)) == null, "a spectator pinged");
        a.setGameMode(GameType.SURVIVAL);
        Squads.ping(a, at(h, ground, Direction.UP));
        h.assertTrue(Squads.orders(a).ping(now(h)) != null, "allowed again, still no ping");
        leave(a);
        h.succeed();
    }

    /** Focus fire on one of the infected ends when it dies. */
    @GameTest(template = ARENA)
    public static void focusFireEndsWithTheEnemy(GameTestHelper h) {
        ServerPlayer a = player(h, 2.5, 2.5);
        Infected shambler = shambler(h, 9.5, 9.5);
        Squads.ping(a, at(shambler));
        h.assertTrue(Squads.orders(a).focus(UUID.randomUUID()) != null, "no focus");
        shambler.kill();
        h.assertTrue(Squads.orders(a).focus(UUID.randomUUID()) == null, "the focus outlived the shambler");
        leave(a);
        h.succeed();
    }

    // --- the wheel

    /**
     * The wheel's orders, each stored for the squad and shown to it: those about a spot as a mark with the order, those
     * about none as a line.
     */
    @GameTest(template = ARENA)
    public static void theWheelsOrdersAreStoredAndShown(GameTestHelper h) {
        ServerPlayer a = player(h, 2.5, 2.5), b = player(h, 4.5, 2.5);
        PlayerTeam team = squad(h, a, b);
        BlockPos ground = stone(h, 8, 1, 8);
        BlockPos gate = new BlockPos(12, 1, 4);
        h.setBlock(gate, Blocks.OAK_FENCE_GATE);
        Infected shambler = shambler(h, 10.5, 12.5);
        ServerPlayer downed = player(h, 6.5, 12.5);
        TestMedical.DOWN.add(downed);
        record Case(Aim aim, WheelEntry entry, OrderKind order, boolean marked) {}
        List<Case> cases = List.of(
                new Case(at(h, ground, Direction.UP), WheelEntry.MOVE_THERE, OrderKind.MOVE_TO, true),
                new Case(at(shambler), WheelEntry.FOCUS_FIRE, OrderKind.FOCUS_FIRE, true),
                new Case(at(h, gate, Direction.UP), WheelEntry.STACK, OrderKind.STACK, true),
                new Case(at(h, gate, Direction.UP), WheelEntry.HOLD_DOOR, OrderKind.HOLD_DOOR, true),
                new Case(at(downed), WheelEntry.HELP_UP, OrderKind.HELP_UP, true),
                new Case(at(h, ground, Direction.UP), WheelEntry.RETREAT, OrderKind.RETREAT, true),
                new Case(sky(), WheelEntry.RETREAT, OrderKind.RETREAT, false),
                new Case(sky(), WheelEntry.FOLLOW, OrderKind.FOLLOW, false),
                new Case(at(h, ground, Direction.UP), WheelEntry.HOLD_HERE, OrderKind.HOLD, false),
                new Case(at(shambler), WheelEntry.REGROUP, OrderKind.REGROUP, false));
        for (Case c : cases) {
            Squads.wheel(a, c.aim(), c.entry());
            Order given = Squads.orders(a).order(c.order().slot(), UUID.randomUUID());
            h.assertTrue(given != null && given.kind() == c.order() && given.to() == null, c.entry() + " gave " + given);
            List<CustomPacketPayload> shown = sent(b, CustomPacketPayload.class);
            List<SquadPayloads.MarkPayload> marks = only(shown, SquadPayloads.MarkPayload.class);
            List<SquadPayloads.NotePayload> notes = only(shown, SquadPayloads.NotePayload.class);
            if (c.marked()) h.assertTrue(marks.size() == 1 && marks.getFirst().order().orElse(null) == c.order() && notes.isEmpty(),
                    c.entry() + ": b was not shown it marked: " + marks + notes);
            else h.assertTrue(notes.size() == 1 && notes.getFirst().order().orElse(null) == c.order() && marks.isEmpty(),
                    c.entry() + ": b was not shown it as a line: " + marks + notes);
        }
        h.assertTrue(events(SquadTestEvents.take(a.getUUID()), SquadEvent.Ordered.class).size() == cases.size(), "not every order was posted");
        // A retreat toward the sky points the way he looks, 32 blocks off.
        Squads.wheel(a, sky(), WheelEntry.RETREAT);
        Order retreat = Squads.orders(a).standing(UUID.randomUUID());
        h.assertTrue(retreat.target() != null && retreat.target().pos().subtract(a.getEyePosition()).normalize().dot(UP) > 0.99,
                "the retreat does not point where he looked: " + retreat.target());
        // Mark only: shown, no order.
        sent(b, CustomPacketPayload.class);
        SquadTestEvents.take(a.getUUID());
        Squads.wheel(a, at(shambler), WheelEntry.MARK);
        List<SquadPayloads.MarkPayload> marks = sent(b, SquadPayloads.MarkPayload.class);
        h.assertTrue(marks.size() == 1 && marks.getFirst().kind() == PingKind.ENEMY && marks.getFirst().order().isEmpty(), "mark only: " + marks);
        h.assertTrue(events(SquadTestEvents.take(a.getUUID()), SquadEvent.Ordered.class).isEmpty(), "mark only gave an order");
        TestMedical.DOWN.remove(downed);
        shambler.discard();
        disband(h, team);
        leave(a, b, downed);
        h.succeed();
    }

    /** The rules of engagement, one at a time: stored, said to the squad as a line, his client told, posted. */
    @GameTest(template = ARENA)
    public static void theWheelSetsTheRuleOfEngagement(GameTestHelper h) {
        ServerPlayer a = player(h, 2.5, 2.5), b = player(h, 4.5, 2.5), c = player(h, 6.5, 2.5);
        PlayerTeam team = squad(h, a, b);
        h.assertTrue(Squads.orders(a).engagement() == Engagement.ON_MY_LEAD, "they do not start on his lead");
        for (WheelEntry entry : List.of(WheelEntry.FREE_FIRE, WheelEntry.HOLD_FIRE, WheelEntry.ON_MY_LEAD)) {
            Squads.wheel(a, sky(), entry);
            h.assertTrue(Squads.orders(a).engagement() == entry.engagement(), entry + " did not take: " + Squads.orders(a).engagement());
            List<SquadPayloads.NotePayload> notes = sent(b, SquadPayloads.NotePayload.class);
            h.assertTrue(notes.size() == 1 && notes.getFirst().engagement().orElse(null) == entry.engagement() && notes.getFirst().author().equals(a.getUUID()),
                    entry + ": b was not told: " + notes);
            List<SquadPayloads.StatePayload> states = sent(a, SquadPayloads.StatePayload.class);
            h.assertTrue(!states.isEmpty() && states.getLast().engagement() == entry.engagement(), entry + ": his client was not told");
            h.assertTrue(sent(c, SquadPayloads.NotePayload.class).isEmpty(), "a player out of the squad was told");
        }
        List<SquadEvent.Engaged> engaged = events(SquadTestEvents.take(a.getUUID()), SquadEvent.Engaged.class);
        h.assertTrue(engaged.size() == 3 && engaged.getFirst().engagement() == Engagement.FREE_FIRE, "the rules were not posted: " + engaged);
        disband(h, team);
        leave(a, b, c);
        h.succeed();
    }

    /**
     * What the wheel does not offer for a target, it does not give: stacking on the ground, blowing a door as a wall, blowing
     * the top of a block as a wall, the word on what they were never ordered to and is no door, selecting another's.
     */
    @GameTest(template = ARENA)
    public static void theWheelGivesOnlyWhatItOffers(GameTestHelper h) {
        ServerPlayer a = player(h, 2.5, 2.5), b = player(h, 12.5, 12.5);
        BlockPos ground = stone(h, 8, 1, 8);
        BlockPos gate = new BlockPos(12, 1, 4);
        h.setBlock(gate, Blocks.OAK_FENCE_GATE);
        Wolf theirs = wolf(h, 9.5, 4.5, b);
        Squads.wheel(a, at(h, ground, Direction.UP), WheelEntry.STACK);
        Squads.wheel(a, at(h, gate, Direction.UP), WheelEntry.WALL_CHARGE);
        Squads.wheel(a, at(h, ground, Direction.UP), WheelEntry.WALL_CHARGE);
        Squads.wheel(a, at(h, ground, Direction.UP), WheelEntry.GO);
        Squads.wheel(a, at(theirs), WheelEntry.SELECT);
        Squads.wheel(a, at(theirs), WheelEntry.HER_HOLD);
        Squads.wheel(a, sky(), WheelEntry.MARK);
        Orders orders = Squads.orders(a);
        h.assertTrue(orders.standing(UUID.randomUUID()) == Order.START && orders.standing(theirs.getUUID()) == Order.START && orders.selected() == null
                && orders.ping(now(h)) == null, "the wheel gave what it does not offer");
        h.assertTrue(SquadTestEvents.take(a.getUUID()).isEmpty(), "something was posted");
        theirs.discard();
        leave(a, b);
        h.succeed();
    }

    /** On his own companion the wheel selects her and lets her go, and gives her alone follow and hold; with her selected, its orders are hers. */
    @GameTest(template = ARENA)
    public static void theWheelOnOnesCompanion(GameTestHelper h) {
        ServerPlayer a = player(h, 2.5, 2.5);
        Wolf her = wolf(h, 6.5, 6.5, a), other = wolf(h, 8.5, 6.5, a);
        Squads.wheel(a, at(her), WheelEntry.HER_HOLD);
        Orders orders = Squads.orders(a);
        h.assertTrue(orders.standing(her.getUUID()).kind() == OrderKind.HOLD && orders.standing(other.getUUID()).kind() == OrderKind.FOLLOW,
                "her hold was not hers alone");
        h.assertTrue(orders.selected() == null, "holding selected her");
        Squads.wheel(a, at(her), WheelEntry.HER_FOLLOW);
        h.assertTrue(orders.standing(her.getUUID()).kind() == OrderKind.FOLLOW && her.getUUID().equals(orders.standing(her.getUUID()).to()),
                "she does not follow alone");
        Squads.wheel(a, at(her), WheelEntry.SELECT);
        h.assertTrue(her.getUUID().equals(orders.selected()), "the wheel did not select her");
        BlockPos ground = stone(h, 12, 1, 12);
        Squads.wheel(a, at(h, ground, Direction.UP), WheelEntry.MOVE_THERE);
        Squads.wheel(a, sky(), WheelEntry.REGROUP);
        h.assertTrue(orders.standing(her.getUUID()).kind() == OrderKind.REGROUP && orders.standing(other.getUUID()).kind() == OrderKind.FOLLOW,
                "with her selected, the wheel's orders went to all");
        h.assertTrue(her.getUUID().equals(orders.selected()), "an order let her go");
        Squads.wheel(a, at(her), WheelEntry.SELECT);
        h.assertTrue(orders.selected() == null, "selecting her again did not let her go");
        List<SquadEvent.Selected> selected = events(SquadTestEvents.take(a.getUUID()), SquadEvent.Selected.class);
        h.assertTrue(selected.size() == 2 && selected.get(0).companion() == her && selected.get(1).companion() == null, "selecting was not posted: " + selected);
        her.discard();
        other.discard();
        leave(a);
        h.succeed();
    }
}

package dev.apoc.ark.gametest;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.boat.Aboard;
import dev.apoc.ark.boat.BoatPayloads;
import dev.apoc.ark.boat.BoatPose;
import dev.apoc.ark.boat.BoatSeat;
import dev.apoc.ark.boat.BoatShape;
import dev.apoc.ark.boat.BoatShape.Fixture;
import dev.apoc.ark.boat.Boats;
import dev.apoc.ark.boat.CabinBoat;
import dev.apoc.ark.boat.Carrying;
import dev.apoc.ark.boat.WalkCheck;
import dev.apoc.lib.event.ClimateEvent;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.service.WalkableBoats;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.locks.LockSupport;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/**
 * Boats one walks about on, and who is aboard. Each test has a basin of its own, high over its room, and a batch of its own,
 * so that no two basins are there at once. The players have no clients: the tests say what those would.
 */
@GameTestHolder(ApocArk.MODID)
@PrefixGameTestTemplate(false)
public final class BoatTests {
    static final String ROOM = "gametest/room";
    /** Half the basin's width and length, and its depth, in blocks. */
    private static final int WIDE = 11, LONG = 26, DEEP = 3;
    private static final double DECK = BoatShape.DECK;
    private static final Vec3 FORE = new Vec3(1, DECK, 4.5);

    private BoatTests() {}

    private static ServerPlayer join(ServerLevel level) {
        ServerPlayer player = hears(TestPlayers.join(level, p -> {}));
        answer(player);
        return player;
    }

    /** Has {@code player}'s connection take what the mods send, as a client with them does: it goes nowhere. */
    public static ServerPlayer hears(ServerPlayer player) {
        NetworkRegistry.configureMockConnection(player.connection.getConnection());
        return player;
    }

    /** Water in a stone basin, half so wide and long, and a boat on it, its bow along +z, as long as the test runs. */
    record Sea(GameTestHelper h, ServerLevel level, BlockPos middle, int wide, int along, CabinBoat boat, List<Task> tasks) {
        /** Something to do at every tick, or once so many are over. GameTestHelper's own must not be added from within one. */
        static final class Task {
            final Runnable what;
            int in;

            Task(Runnable what, int in) {
                this.what = what;
                this.in = in;
            }
        }

        private boolean ticks() {
            for (int x = -wide; x <= wide; x += wide) for (int z = -along; z <= along; z += along / 2) if (!level.isPositionEntityTicking(middle.offset(x, 0, z))) return false;
            return true;
        }

        void after(int ticks, Runnable what) {
            tasks.add(new Task(what, ticks));
        }

        Task each(Runnable what) {
            Task task = new Task(what, -1);
            tasks.add(task);
            return task;
        }

        private void tick() {
            // The basin's chunks are loaded on other threads, and ticks go by here as fast as they can: until all of it ticks, nothing is counted.
            if (!boat.isRemoved() && (boat.seats().isEmpty() || !ticks())) {
                LockSupport.parkNanos(5_000_000);
                return;
            }
            for (Task task : List.copyOf(tasks)) {
                if (task.in > 0 && --task.in > 0 || !tasks.contains(task)) continue;
                if (task.in == 0) tasks.remove(task);
                task.what.run();
            }
        }

        static Sea with(GameTestHelper h, int back) {
            return with(h, 0, back, WIDE, LONG);
        }

        static Sea with(GameTestHelper h, int abeam, int back, int wide, int along) {
            ServerLevel level = h.getLevel();
            BlockPos middle = h.absolutePos(new BlockPos(3, 60, 3));
            // What a test that failed near here has left.
            level.getEntitiesOfClass(CabinBoat.class, new AABB(middle).inflate(60)).forEach(Entity::discard);
            // And whoever is still about from the batch before may see her move.
            level.players().forEach(BoatTests::hears);
            for (BlockPos p : BlockPos.betweenClosed(middle.offset(-wide, -DEEP, -along), middle.offset(wide, 6, along))) {
                boolean rim = Math.abs(p.getX() - middle.getX()) == wide || Math.abs(p.getZ() - middle.getZ()) == along || p.getY() == middle.getY() - DEEP;
                set(level, p, rim && p.getY() <= middle.getY() ? Blocks.STONE : p.getY() <= middle.getY() ? Blocks.WATER : Blocks.AIR);
            }
            forced(level, middle, wide, along, true);
            CabinBoat boat = Boats.launch(level, Vec3.atCenterOf(middle).add(abeam, 0, -back), 0).orElseThrow();
            Sea sea = new Sea(h, level, middle, wide, along, boat, new ArrayList<>());
            h.onEachTick(sea::tick);
            return sea;
        }

        private static void forced(ServerLevel level, BlockPos middle, int wide, int along, boolean forced) {
            for (int x = middle.getX() - wide >> 4; x <= middle.getX() + wide >> 4; x++) for (int z = middle.getZ() - along >> 4; z <= middle.getZ() + along >> 4; z++) level.setChunkForced(x, z, forced);
        }

        static void set(ServerLevel level, BlockPos at, Block block) {
            level.setBlock(at, block.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }

        /** Rows of {@code block} across the basin, {@code from} to {@code to} from its middle along it, so high over the water's block. */
        void rows(Block block, int from, int to, int up) {
            for (int x = 1 - wide; x < wide; x++) for (int z = from; z <= to; z++) set(level, middle.offset(x, up, z), block);
        }

        /** How high the water stands. */
        double surface() {
            return middle.getY() + 8 / 9.0;
        }

        ServerPlayer player(Vec3 local) {
            ServerPlayer player = join(level);
            Carrying.put(player, boat, local, 0);
            return player;
        }

        /** Someone at the helm, who keeps it so for {@code ticks}. */
        ServerPlayer steers(int ahead, int starboard, int ticks) {
            boat.set(Fixture.ENGINE, true);
            ServerPlayer player = player(new Vec3(-0.9, DECK, 0.5));
            BoatSeat helm = seat(BoatShape.Place.HELM);
            helm.interact(player, InteractionHand.MAIN_HAND);
            h.assertTrue(player.getVehicle() == helm, "nobody sat down at the helm");
            hold(player, ahead, starboard, ticks);
            return player;
        }

        /** {@code player} uses a door, a switch or a locker by hand. */
        void uses(ServerPlayer player, Fixture fixture) {
            boat.interactAt(player, fixture.handle(boat.on(fixture)), InteractionHand.MAIN_HAND);
        }

        BoatSeat seat(BoatShape.Place place) {
            return boat.seats().stream().filter(s -> s.place() == place).findFirst().orElseThrow();
        }

        void hold(ServerPlayer player, int ahead, int starboard, int ticks) {
            each(new Runnable() {
                private int left = ticks;

                @Override
                public void run() {
                    if (--left >= 0) player.setPlayerInput(-starboard, ahead, false, false);
                    else if (left == -1) player.setPlayerInput(0, 0, false, false);
                }
            });
        }

        Husk husk(Vec3 local) {
            return husk(local, EntityType.HUSK.create(level));
        }

        Husk husk(Vec3 local, Husk husk) {
            husk.goalSelector.removeAllGoals(g -> true);
            husk.targetSelector.removeAllGoals(g -> true);
            husk.setPersistenceRequired();
            Vec3 at = boat.pose().out(local);
            husk.moveTo(at.x, at.y, at.z, 0, 0);
            level.addFreshEntity(husk);
            return husk;
        }

        Vec3 on(Entity e) {
            return boat.pose().in(e.position());
        }

        /** What {@code player}'s client says: they went to {@code local}, and saw the boat so many ticks late. */
        void walks(ServerPlayer player, Vec3 local, double late) {
            Aboard aboard = Aboard.of(player);
            WalkCheck.walked(player, new BoatPayloads.Walk(boat.getId(), aboard == null ? 0 : aboard.fix(), local, 0, 0, true, boat.clock() - late));
        }

        void near(double wanted, double got, double within, String what) {
            h.assertTrue(Math.abs(wanted - got) <= within, what + " is " + got + ", not " + wanted);
        }

        void near(Vec3 wanted, Vec3 got, double within, String what) {
            h.assertTrue(wanted.distanceTo(got) <= within, what + " is at " + got + ", not at " + wanted);
        }

        void done(ServerPlayer... players) {
            tasks.clear();
            boat.discard();
            for (ServerPlayer player : players) if (!player.hasDisconnected() && player.server.getPlayerList().getPlayer(player.getUUID()) == player) TestPlayers.leave(player);
            forced(level, middle, wide, along, false);
            for (BlockPos p : BlockPos.betweenClosed(middle.offset(-wide, 6, -along), middle.offset(wide, -DEEP, along))) set(level, p, Blocks.AIR);
            h.succeed();
        }
    }

    @GameTest(template = ROOM, batch = "boat_steers", timeoutTicks = 800)
    public static void steersHeavilyAndIsLeftAlone(GameTestHelper h) {
        Sea sea = Sea.with(h, 16);
        CabinBoat boat = sea.boat();
        double[] fastest = {0};
        sea.after(20, () -> {
            ServerPlayer player = sea.steers(1, 0, 70);
            double z = boat.getZ();
            sea.each(() -> fastest[0] = Math.max(fastest[0], boat.speed() * 20));
            sea.after(30, () -> h.assertTrue(boat.speed() * 20 > 3 && boat.speed() * 20 < 5, "after 1.5 s it goes at " + boat.speed() * 20));
            sea.after(69, () -> {
                sea.near(8, fastest[0], 0.01, "its speed");
                h.assertTrue(boat.getZ() > z + 12 && Math.abs(boat.pose().yaw()) < 1e-6, "it went to " + boat.pose());
                sea.hold(player, -1, 1, 60);
            });
            sea.after(132, () -> {
                double yaw = boat.pose().yaw();
                h.assertTrue(yaw > 10 && yaw < 60, "to starboard it turned to " + yaw);
                player.stopRiding();
                h.assertTrue(Aboard.boat(player) == boat && sea.on(player).distanceTo(new Vec3(-0.9, DECK, 0.5)) < 1e-6, "getting up they are at " + sea.on(player));
                TestPlayers.leave(player);
            });
            sea.after(300, () -> {
                BoatPose at = boat.pose();
                h.assertTrue(boat.asleep() && boat.speed() == 0, "it does not lie still");
                sea.near(sea.surface(), at.y(), 0.02, "its height");
                sea.after(25, () -> {
                    h.assertTrue(boat.pose() == at, "it moves with nobody aboard");
                    sea.done(player);
                });
            });
        });
    }

    @GameTest(template = ROOM, batch = "boat_ice", timeoutTicks = 700)
    public static void breaksThinIceAndStopsAtThick(GameTestHelper h) {
        Sea sea = Sea.with(h, 14);
        sea.rows(Blocks.FROSTED_ICE, -4, 2, 0);
        sea.rows(Blocks.PACKED_ICE, 8, 9, 0);
        sea.after(20, () -> {
            ServerPlayer player = sea.steers(1, 0, 220);
            sea.after(215, () -> {
                sea.near(sea.middle().getZ() + 8 - BoatShape.BOW, sea.boat().getZ(), 0.1, "it stopped with its middle at z, which");
                for (int z = -4; z <= 2; z++) h.assertTrue(sea.level().getBlockState(sea.middle().offset(0, 0, z)).is(Blocks.WATER), "there is no water where it broke the ice");
                h.assertTrue(sea.level().getBlockState(sea.middle().offset(5, 0, 0)).is(Blocks.FROSTED_ICE), "it broke ice it did not touch");
                h.assertTrue(sea.level().getBlockState(sea.middle().offset(0, 0, 8)).is(Blocks.PACKED_ICE), "it broke thick ice");
                sea.done(player);
            });
        });
    }

    @GameTest(template = ROOM, batch = "boat_floats", timeoutTicks = 900)
    public static void followsTheWaterAndGrounds(GameTestHelper h) {
        Sea sea = Sea.with(h, 0);
        CabinBoat boat = sea.boat();
        sea.after(30, () -> {
            sea.near(sea.surface(), boat.getY(), 1e-3, "its height");
            // A block lower: nobody is aboard, yet it follows.
            sea.rows(Blocks.AIR, 1 - LONG, LONG - 1, 0);
            sea.after(100, () -> {
                sea.near(sea.surface() - 1, boat.getY(), 0.02, "its height once the water fell");
                // Gone: it lies on the bottom, and its engine does nothing.
                sea.rows(Blocks.AIR, 1 - LONG, LONG - 1, -1);
                sea.rows(Blocks.AIR, 1 - LONG, LONG - 1, -2);
                sea.after(80, () -> {
                    sea.near(sea.middle().getY() - DEEP + 1 + 0.7, boat.getY(), 0.05, "its height aground");
                    ServerPlayer player = sea.steers(1, 0, 100);
                    double z = boat.getZ();
                    sea.after(100, () -> {
                        h.assertTrue(boat.getZ() - z < 1, "aground it went " + (boat.getZ() - z));
                        sea.rows(Blocks.WATER, 1 - LONG, LONG - 1, -2);
                        sea.rows(Blocks.WATER, 1 - LONG, LONG - 1, -1);
                        sea.rows(Blocks.WATER, 1 - LONG, LONG - 1, 0);
                        sea.after(100, () -> {
                            sea.near(sea.surface(), boat.getY(), 0.08, "its height once the water rose");
                            sea.done(player);
                        });
                    });
                });
            });
        });
    }

    @GameTest(template = ROOM, batch = "boat_carries", timeoutTicks = 700)
    public static void carriesMobsAndThings(GameTestHelper h) {
        Sea sea = Sea.with(h, 14);
        CabinBoat boat = sea.boat();
        Husk husk = sea.husk(new Vec3(-1, DECK + 0.1, 4));
        Vec3 drop = boat.pose().out(new Vec3(1, DECK + 0.5, -4));
        ItemEntity item = new ItemEntity(sea.level(), drop.x, drop.y, drop.z, new ItemStack(Items.IRON_INGOT), 0, 0, 0);
        item.setPickUpDelay(32767);
        sea.level().addFreshEntity(item);
        sea.after(30, () -> {
            h.assertTrue(Aboard.boat(husk) == boat && Aboard.boat(item) == boat, "they are not aboard");
            Vec3 was = sea.on(husk), lay = sea.on(item), world = husk.position();
            float faced = husk.yBodyRot;
            ServerPlayer player = sea.steers(1, 1, 90);
            sea.after(90, () -> {
                h.assertTrue(husk.position().distanceTo(world) > 10 && boat.pose().yaw() > 30, "it hardly sailed: " + boat.pose());
                sea.near(was, sea.on(husk), 1e-6, "the husk on the boat");
                sea.near(lay, sea.on(item), 1e-6, "the thing on the boat");
                sea.near(boat.pose().yaw(), husk.yBodyRot - faced, 1, "what the husk was turned by");
                husk.discard();
                item.discard();
                sea.done(player);
            });
        });
    }

    /** A bridge the boat fits under, but not who stands on its deck: they are held back by it, and end up somewhere they can be. */
    @GameTest(template = ROOM, batch = "boat_bridge", timeoutTicks = 700)
    public static void carriesNobodyIntoBlocks(GameTestHelper h) {
        Sea sea = Sea.with(h, 16);
        CabinBoat boat = sea.boat();
        // Its underside is 1.6 over the deck: more than the gunwale is high, less than whoever stands there, or the cabin.
        sea.rows(Blocks.STONE_BRICKS, -2, -1, 3);
        sea.after(20, () -> {
            Husk husk = sea.husk(new Vec3(-1, DECK, 4.6));
            ServerPlayer player = sea.steers(1, 0, 150), stands = sea.player(new Vec3(1, DECK, 4.6));
            int[] inside = {0};
            sea.each(() -> {
                if (!sea.level().noBlockCollision(husk, husk.getBoundingBox().deflate(1e-3)) || !sea.level().noBlockCollision(stands, stands.getBoundingBox().deflate(1e-3))) inside[0]++;
            });
            sea.after(150, () -> {
                h.assertTrue(boat.getZ() + 6 > sea.middle().getZ() + 0.5, "the bow did not get under the bridge: " + boat.pose());
                h.assertTrue(inside[0] == 0, "for " + inside[0] + " ticks someone was in the bridge");
                h.assertTrue(husk.getZ() < sea.middle().getZ() - 2 + 0.01, "the husk is past the bridge, at " + husk.position());
                h.assertTrue(Aboard.boat(husk) == boat && sea.on(husk).y > DECK - 0.1, "the husk was pushed along the deck, but is at " + sea.on(husk));
                husk.discard();
                sea.done(player, stands);
            });
        });
    }

    @GameTest(template = ROOM, batch = "boat_walk", timeoutTicks = 600)
    public static void letsAPlayerWalkAsVanillaDoes(GameTestHelper h) {
        Sea sea = Sea.with(h, 0);
        CabinBoat boat = sea.boat();
        sea.after(20, () -> {
            ServerPlayer player = sea.player(FORE);
            Vec3 step = FORE.add(-0.2, 0, 0);
            // What was said before their client had answered counts for nothing: here it has.
            sea.walks(player, step, 0);
            sea.near(step, sea.on(player), 1e-6, "after a step the player");
            sea.near(boat.pose().out(step), player.position(), 1e-6, "in the world the player");
            // Through the gunwale.
            sea.walks(player, new Vec3(3.2, DECK, 4.5), 0);
            sea.near(step, sea.on(player), 1e-6, "refused the way through the gunwale the player");
            sea.after(1, () -> {
                // The refusal was told to their client: until it answers, nothing else counts.
                WalkCheck.walked(player, new BoatPayloads.Walk(boat.getId(), 0, FORE, 0, 0, true, boat.clock()));
                sea.near(step, sea.on(player), 1e-6, "with a correction out the player");
                Carrying.put(player, boat, FORE, 0);
                for (int i = 0; i < 40; i++) sea.walks(player, FORE, 0);
                // Not even in the open does one go eleven blocks at once.
                sea.walks(player, FORE.add(0, 11, 0), 0);
                sea.near(FORE, sea.on(player), 1e-6, "refused eleven blocks at once the player");
                // Off the boat they are not aboard, and have no place on it to tell.
                Vec3 stern = new Vec3(0, DECK, -5.5);
                Carrying.put(player, boat, stern, 0);
                sea.walks(player, stern, 0);
                sea.walks(player, new Vec3(0, DECK, -6.6), 0);
                sea.near(new Vec3(0, DECK, -6.6), sea.on(player), 1e-6, "over the ladder the player");
                sea.walks(player, new Vec3(0, DECK, -7.1), 0);
                sea.near(new Vec3(0, DECK, -6.6), sea.on(player), 1e-6, "refused a place beside the boat the player");
                sea.done(player);
            });
        });
    }

    @GameTest(template = ROOM, batch = "boat_blocks", timeoutTicks = 600)
    public static void letsNobodyWalkIntoBlocks(GameTestHelper h) {
        Sea sea = Sea.with(h, 0);
        CabinBoat boat = sea.boat();
        sea.after(20, () -> {
            ServerPlayer player = sea.player(new Vec3(0.5, DECK, 4.5));
            BlockPos post = BlockPos.containing(boat.pose().out(new Vec3(-0.9, DECK + 0.2, 4.5)));
            // Set down on the deck, so to speak; the boat was launched to the middle of a block.
            for (int y = 0; y < 3; y++) Sea.set(sea.level(), post.above(y), Blocks.STONE);
            Vec3 at = new Vec3(0.5, DECK, 4.5);
            sea.walks(player, at, 0);
            sea.walks(player, at.add(-0.9, 0, 0), 0);
            sea.near(at, sea.on(player), 1e-6, "refused the way into a post the player");
            // Where the server puts them they are heard, though the boat has them in blocks since: else no answer would ever do, and they could not even leave.
            for (int y = 0; y < 3; y++) Sea.set(sea.level(), post.above(y).north(2), Blocks.STONE);
            BoatPose lay = boat.pose();
            Carrying.put(player, boat, at.add(-0.9, 0, 0), 0);
            boat.put(new BoatPose(lay.x(), lay.y(), lay.z() - 1, lay.yaw()));
            sea.walks(player, at.add(-0.9, 0, 0), 0);
            Vec3 there = player.position();
            player.connection.handleMovePlayer(new ServerboundMovePlayerPacket.Pos(there.x, there.y + 0.1, there.z, false));
            h.assertTrue(Aboard.boat(player) == null, "they are not heard as they leave");
            for (int y = 0; y < 3; y++) Sea.set(sea.level(), post.above(y).north(2), Blocks.AIR);
            for (int y = 0; y < 3; y++) Sea.set(sea.level(), post.above(y), Blocks.AIR);
            sea.done(player);
        });
    }

    @GameTest(template = ROOM, batch = "boat_boards", timeoutTicks = 600)
    public static void isBoardedAtTheHullAlone(GameTestHelper h) {
        Sea sea = Sea.with(h, 0);
        CabinBoat boat = sea.boat();
        sea.after(20, () -> {
            ServerPlayer player = join(sea.level());
            Vec3 swims = boat.pose().out(new Vec3(0, -1.2, -7.5));
            player.connection.teleport(swims.x, swims.y, swims.z, 0, 0);
            answer(player);
            // In the air beside it.
            sea.walks(player, new Vec3(0, 1, -7.2), 0);
            h.assertTrue(Aboard.boat(player) == null, "they are aboard in the air");
            answer(player);
            // Through the stern, not where the ladder is.
            Vec3 beside = boat.pose().out(new Vec3(1.8, -1.2, -7.5));
            player.connection.teleport(beside.x, beside.y, beside.z, 0, 0);
            answer(player);
            sea.walks(player, new Vec3(1.8, DECK, -5.4), 0);
            h.assertTrue(Aboard.boat(player) == null, "they came aboard through the stern");
            answer(player);
            // Up the ladder.
            player.connection.teleport(swims.x, swims.y, swims.z, 0, 0);
            answer(player);
            sea.walks(player, new Vec3(0, -1.1, -6.5), 0);
            h.assertTrue(Aboard.boat(player) == boat, "they are not on the ladder");
            sea.walks(player, new Vec3(0, -0.9, -6.4), 0);
            sea.near(new Vec3(0, -0.9, -6.4), sea.on(player), 1e-6, "on the ladder the player");
            sea.done(player);
        });
    }

    /** The client has the last teleport there was: once for each, or the server throws them out. */
    private static void answer(ServerPlayer player) {
        for (int id = 0; id < 20; id++) player.connection.handleAcceptTeleportPacket(new net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket(id));
    }

    @GameTest(template = ROOM, batch = "boat_overboard", timeoutTicks = 600)
    public static void goesOnInTheWorldFromWhereTheirClientHadThem(GameTestHelper h) {
        Sea sea = Sea.with(h, 16);
        CabinBoat boat = sea.boat();
        sea.after(20, () -> {
            ServerPlayer helmsman = sea.steers(1, 0, 90), player = sea.player(new Vec3(0, DECK, -5.5)), swimmer = join(sea.level());
            sea.each(() -> {
                if (Aboard.boat(player) != null) sea.walks(player, new Vec3(0, DECK, -5.5), 6);
            });
            sea.after(70, () -> {
                h.assertTrue(BoatPayloads.seen(player) != null, "others are not told where on the boat they are");
                Vec3 server = player.position(), seen = server.add(0, 0, -6 * boat.speed());
                // A post between the two, which their client has passed already.
                BlockPos post = BlockPos.containing(server.x, server.y, Math.ceil(server.z - 2.1));
                for (int y = 0; y < 3; y++) Sea.set(sea.level(), post.above(y), Blocks.STONE);
                player.connection.handleMovePlayer(new ServerboundMovePlayerPacket.Pos(seen.x, seen.y, seen.z - 0.5, false));
                h.assertTrue(Aboard.boat(player) == null && BoatPayloads.seen(player) == null, "they are still aboard");
                sea.near(seen.add(0, 0, -0.5), player.position(), 0.05, "off the stern the player");
                // Those on no boat, near one or not, have vanilla's checks and no others.
                Vec3 at = boat.pose().out(new Vec3(6, 0, 0));
                swimmer.connection.teleport(at.x, at.y, at.z, 0, 0);
                answer(swimmer);
                swimmer.connection.handleMovePlayer(new ServerboundMovePlayerPacket.Pos(at.x, at.y + 11, at.z, false));
                sea.near(at, swimmer.position(), 1e-6, "refused eleven blocks at once the swimmer");
                answer(swimmer);
                swimmer.connection.handleMovePlayer(new ServerboundMovePlayerPacket.Pos(at.x, at.y + 1, at.z, false));
                sea.near(at.add(0, 1, 0), swimmer.position(), 1e-6, "let go a block the swimmer");
                sea.done(helmsman, player, swimmer);
            });
        });
    }

    @GameTest(template = ROOM, batch = "boat_logout", timeoutTicks = 700)
    public static void isBackAboardAfterLoggingOut(GameTestHelper h) {
        Sea sea = Sea.with(h, 16);
        CabinBoat boat = sea.boat();
        sea.after(20, () -> {
            ServerPlayer helmsman = sea.steers(1, 1, 60), player = sea.player(FORE), sits = sea.player(FORE);
            sea.seat(BoatShape.Place.BENCH_1).interact(sits, InteractionHand.MAIN_HAND);
            h.assertTrue(sits.isPassenger(), "nobody sat down on the bench");
            sea.after(5, () -> {
                TestPlayers.leave(player);
                TestPlayers.leave(sits);
            });
            sea.after(80, () -> {
                h.assertTrue(boat.seats().size() == BoatShape.Place.values().length && boat.seats().stream().noneMatch(Entity::isRemoved), "a seat is gone with who sat there");
                ServerPlayer back = hears(TestPlayers.rejoin(player)), up = hears(TestPlayers.rejoin(sits));
                h.assertTrue(Aboard.boat(back) == boat && Aboard.boat(up) == boat, "they are not aboard any more");
                sea.near(FORE, sea.on(back), 1e-6, "back again the player");
                h.assertTrue(sea.on(up).y > DECK - 1e-6 && sea.on(up).horizontalDistance() < 2.5, "who sat is at " + sea.on(up));
                // The boat goes while they are away.
                Vec3 left = back.position();
                TestPlayers.leave(back);
                TestPlayers.leave(up);
                TestPlayers.leave(helmsman);
                boat.discard();
                ServerPlayer wet = hears(TestPlayers.rejoin(player));
                h.assertTrue(Aboard.boat(wet) == null, "they are aboard a boat that is gone");
                sea.near(left, wet.position(), 1e-3, "without the boat the player");
                sea.done(wet);
            });
        });
    }

    /** Told where they are before they are in the level, they cannot be put aboard yet: it threw them out again, each time they tried. */
    @GameTest(template = ROOM, batch = "boat_rejoined", timeoutTicks = 600)
    public static void letsInWhoLoggedOutOnABoatThatLiesStill(GameTestHelper h) {
        Sea sea = Sea.with(h, 0);
        sea.after(20, () -> {
            ServerPlayer stays = sea.player(new Vec3(-1.2, DECK, -4)), player = sea.player(FORE);
            sea.after(5, () -> {
                TestPlayers.leave(player);
                sea.after(5, () -> {
                    ServerPlayer back = hears(TestPlayers.rejoin(player));
                    h.assertTrue(Aboard.boat(back) == sea.boat() && Aboard.boat(stays) == sea.boat(), "they are not both aboard");
                    sea.near(FORE, sea.on(back), 1e-6, "back again the player");
                    sea.done(stays, back);
                });
            });
        });
    }

    @GameTest(template = ROOM, batch = "boat_spectator", timeoutTicks = 600)
    public static void doesNotHoldWhoGoesThroughEverything(GameTestHelper h) {
        Sea sea = Sea.with(h, 0);
        Husk husk = sea.husk(new Vec3(-1, DECK + 0.1, 4));
        sea.after(20, () -> {
            h.assertTrue(Aboard.boat(husk) == sea.boat(), "the husk is not aboard");
            husk.noPhysics = true;
            husk.move(MoverType.SELF, new Vec3(0, 0.1, 0));
            h.assertTrue(Aboard.boat(husk) == null, "going through everything it is still aboard");
            ServerPlayer watches = join(sea.level());
            watches.setGameMode(GameType.SPECTATOR);
            Vec3 deck = sea.boat().pose().out(FORE);
            watches.teleportTo(sea.level(), deck.x, deck.y, deck.z, 0, 0);
            h.assertTrue(Aboard.boat(watches) == null, "a spectator is put aboard");
            sea.near(deck, watches.position(), 1e-6, "the spectator");
            husk.discard();
            sea.done(watches);
        });
    }

    /** Its chunk let go of and taken up again it is a boat as before; removed while nobody could see it, it is none. */
    @GameTest(template = ROOM, batch = "boat_kept", timeoutTicks = 600)
    public static void isKnownForAsLongAsItIsThere(GameTestHelper h) {
        Sea sea = Sea.with(h, 0);
        CabinBoat boat = sea.boat();
        sea.after(20, () -> {
            boat.onRemovedFromLevel();
            h.assertTrue(Boats.nearest(sea.level(), boat.position(), 5).isEmpty(), "it left the level, and is there");
            sea.after(3, () -> {
                h.assertTrue(Boats.nearest(sea.level(), boat.position(), 5).orElse(null) == boat, "it ticks, and is not there");
                boat.discard();
                boat.onAddedToLevel();
                sea.after(3, () -> {
                    h.assertTrue(Boats.nearest(sea.level(), boat.position(), 5).isEmpty(), "it is removed, and is there");
                    sea.done();
                });
            });
        });
    }

    @GameTest(template = ROOM, batch = "boat_frozen", timeoutTicks = 600)
    public static void liesAsHighFrozenIn(GameTestHelper h) {
        Sea sea = Sea.with(h, 0);
        sea.after(20, () -> {
            sea.rows(Blocks.ICE, 1 - LONG, LONG - 1, 0);
            sea.after(80, () -> {
                sea.near(sea.surface(), sea.boat().getY(), 0.02, "its height in the ice");
                sea.done();
            });
        });
    }

    @GameTest(template = ROOM, batch = "boat_launched", timeoutTicks = 600)
    public static void isLaunchedFromHighOverTheWater(GameTestHelper h) {
        Sea sea = Sea.with(h, 16);
        sea.after(20, () -> {
            Vec3 high = Vec3.atCenterOf(sea.middle()).add(0, 25, 8);
            CabinBoat second = Boats.launch(sea.level(), high, 90).orElse(null);
            h.assertTrue(second != null, "from 25 blocks over the water there is no boat");
            sea.near(sea.surface(), second.getY(), 0.01, "its height");
            second.discard();
            // Not through a floor.
            Sea.set(sea.level(), BlockPos.containing(high).below(10), Blocks.STONE);
            boolean under = Boats.launch(sea.level(), high, 90).isPresent();
            Sea.set(sea.level(), BlockPos.containing(high).below(10), Blocks.AIR);
            h.assertTrue(!under, "it went through a floor");
            sea.done();
        });
    }

    @GameTest(template = ROOM, batch = "boat_moved_off", timeoutTicks = 600)
    public static void letsGoOfWhoeverIsTakenElsewhereOrLosesIt(GameTestHelper h) {
        Sea sea = Sea.with(h, 0);
        CabinBoat boat = sea.boat();
        sea.after(20, () -> {
            ServerPlayer player = sea.player(FORE), other = sea.player(new Vec3(-1.2, DECK, -4)), dies = sea.player(new Vec3(0.6, DECK, -4));
            Husk husk = sea.husk(new Vec3(-1, DECK, 4));
            // Taken to somebody aboard one is aboard.
            Vec3 far = Vec3.atBottomCenterOf(sea.middle().offset(WIDE, 1, 0));
            player.teleportTo(sea.level(), far.x, far.y, far.z, 0, 0);
            h.assertTrue(Aboard.boat(player) == null, "taken ashore they are still aboard");
            sea.near(far, player.position(), 1e-6, "taken ashore the player");
            player.teleportTo(sea.level(), other.getX(), other.getY(), other.getZ(), 0, 0);
            h.assertTrue(Aboard.boat(player) == boat, "taken to somebody aboard they are not");
            sea.near(new Vec3(-1.2, DECK, -4), sea.on(player), 1e-4, "taken to somebody aboard the player");
            dies.hurt(sea.level().damageSources().genericKill(), 1000);
            ServerPlayer alive = sea.level().getServer().getPlayerList().respawn(dies, false, Entity.RemovalReason.KILLED);
            h.assertTrue(Aboard.boat(alive) == null, "they died aboard, and are aboard again");
            player.changeDimension(new net.minecraft.world.level.portal.DimensionTransition(sea.level().getServer().getLevel(net.minecraft.world.level.Level.NETHER), new Vec3(1000, 100, 1000), Vec3.ZERO, 0, 0,
                    net.minecraft.world.level.portal.DimensionTransition.DO_NOTHING));
            h.assertTrue(player.level() != sea.level() && Aboard.boat(player) == null, "in another dimension they are still aboard");
            // Back to where the boat lies: they come to its deck by themselves.
            Vec3 deck = boat.pose().out(FORE);
            player.changeDimension(new net.minecraft.world.level.portal.DimensionTransition(sea.level(), deck, Vec3.ZERO, 0, 0, net.minecraft.world.level.portal.DimensionTransition.DO_NOTHING));
            h.assertTrue(player.level() == sea.level(), "they did not get back to the boat's dimension");
            sea.near(deck, player.position(), 1e-6, "back in the boat's dimension the player");
            sea.after(10, () -> {
                h.assertTrue(Aboard.boat(husk) == boat, "the husk is not aboard");
                boat.discard();
                h.assertTrue(Aboard.boat(husk) == null && Aboard.boat(other) == null, "the boat is gone, and they are aboard");
                sea.after(30, () -> {
                    h.assertTrue(husk.isInWater(), "the husk did not fall in the water, but is at " + husk.position());
                    husk.discard();
                    sea.done(player, other, alive);
                });
            });
        });
    }

    @GameTest(template = ROOM, batch = "boat_shots", timeoutTicks = 600)
    public static void shootsFromWhereTheShooterSawThemselves(GameTestHelper h) {
        Sea sea = Sea.with(h, 16);
        CabinBoat boat = sea.boat();
        sea.after(20, () -> {
            ServerPlayer helmsman = sea.steers(1, 1, 90), player = sea.player(FORE);
            sea.each(() -> sea.walks(player, FORE, 6));
            sea.after(45, () -> {
                BoatPose now = boat.pose();
                // To port, over the gunwale: nobody is there.
                Arrow arrow = shoot(sea, player, -90);
                Vec3 off = arrow.position().subtract(player.getEyePosition());
                double late = 6 * boat.speed();
                h.assertTrue(off.horizontalDistance() > late * 0.8 && off.horizontalDistance() < late * 1.4, "it starts " + off.horizontalDistance() + " from the shooter, not " + late);
                h.assertTrue(now.turnIn(off).z < 0, "it starts ahead of the shooter");
                double turned = Math.toDegrees(Math.atan2(now.turnIn(arrow.getDeltaMovement()).z, now.turnIn(arrow.getDeltaMovement()).x));
                h.assertTrue(turned < -2 && turned > -10, "it flies " + turned + " degrees off");
                // Somebody aboard is in the way: from where both are, for the server.
                Husk husk = sea.husk(new Vec3(-1.1, DECK, 4.5));
                sea.after(3, () -> {
                    Arrow at = shoot(sea, player, 90);
                    h.assertTrue(at.position().distanceTo(player.getEyePosition()) < 0.5, "at somebody aboard it starts at " + sea.on(at));
                    h.assertTrue(boat.seats().stream().noneMatch(s -> s.isPickable() || s.canBeHitByProjectile()), "a seat stops shots");
                    arrow.discard();
                    at.discard();
                    husk.discard();
                    sea.done(helmsman, player);
                });
            });
        });
    }

    /** {@code turn} degrees to starboard of the bow. */
    static Arrow shoot(Sea sea, ServerPlayer player, float turn) {
        Arrow arrow = new Arrow(sea.level(), player, new ItemStack(Items.ARROW), new ItemStack(Items.BOW));
        arrow.shootFromRotation(player, 0, (float) sea.boat().pose().yaw() + turn, 0, 3, 0);
        arrow.setDeltaMovement(sea.boat().pose().turnOut(new Vec3(-Math.signum(turn) * 3, 0, 0)));
        sea.level().addFreshEntity(arrow);
        return arrow;
    }

    @GameTest(template = ROOM, batch = "boat_rain", timeoutTicks = 600)
    public static void isDryUnderItsRoof(GameTestHelper h) {
        Sea sea = Sea.with(h, 0);
        ServerLevel level = sea.level();
        sea.after(20, () -> {
            float was = level.rainLevel;
            level.setRainLevel(1);
            BlockPos cabin = BlockPos.containing(sea.boat().pose().out(new Vec3(0, DECK + 1, 0))), deck = BlockPos.containing(sea.boat().pose().out(new Vec3(0, DECK + 1, 4.5)));
            boolean under = level.isRainingAt(cabin), open = level.isRainingAt(deck), over = level.isRainingAt(cabin.above(4));
            level.setRainLevel(was);
            h.assertTrue(open && over, "it does not rain on the deck, or on the roof");
            h.assertTrue(!under, "it rains in the cabin");
            sea.done();
        });
    }

    @GameTest(template = ROOM, batch = "boat_saved", timeoutTicks = 600)
    public static void isSavedWhereItLies(GameTestHelper h) {
        Sea sea = Sea.with(h, 0);
        sea.after(1, () -> {
            sea.boat().put(new BoatPose(sea.boat().getX() + 0.123456789, sea.surface(), sea.boat().getZ(), 723.456789));
            CompoundTag tag = new CompoundTag();
            h.assertTrue(sea.boat().save(tag), "it is not saved");
            BoatPose was = sea.boat().pose();
            CabinBoat read = (CabinBoat) EntityType.loadEntityRecursive(tag, sea.level(), e -> e);
            sea.boat().discard();
            read.setUUID(java.util.UUID.randomUUID());
            sea.level().addFreshEntity(read);
            h.assertTrue(read.pose().equals(was), "saved at " + was + ", read at " + read.pose());
            sea.after(25, () -> {
                h.assertTrue(read.pose().equals(was) && read.asleep() && read.seats().size() == BoatShape.Place.values().length, "left alone it is at " + read.pose());
                read.discard();
                sea.done();
            });
        });
    }

    /** Shut a door stops whoever comes to it, a player by their own word and a mob by itself; it does not shut on one who stands in it. */
    @GameTest(template = ROOM, batch = "boat_doors", timeoutTicks = 700)
    public static void opensAndShutsItsDoorsForAll(GameTestHelper h) {
        Sea sea = Sea.with(h, 0);
        CabinBoat boat = sea.boat();
        Vec3 out = new Vec3(0, DECK, -2.8), door = new Vec3(0, DECK, -2.2), in = new Vec3(0, DECK, -1.6);
        sea.after(20, () -> {
            ServerPlayer player = sea.player(out);
            for (Fixture it : new Fixture[] {Fixture.DOOR_AFT, Fixture.DOOR_FORE}) h.assertTrue(!boat.on(it), "a new boat's door is open");
            sea.walks(player, out, 0);
            sea.walks(player, in, 0);
            sea.near(out, sea.on(player), 1e-6, "refused the way through the shut door the player");
            sea.after(1, () -> {
                sea.uses(player, Fixture.DOOR_AFT);
                h.assertTrue(boat.on(Fixture.DOOR_AFT) && !boat.on(Fixture.DOOR_FORE), "the aft door did not open, or the other did");
                h.assertTrue(boat.getEntityData().isDirty(), "nobody is told that it is open");
                Carrying.put(player, boat, out, 0);
                sea.walks(player, out, 0);
                sea.walks(player, door, 0);
                sea.near(door, sea.on(player), 1e-6, "in the doorway the player");
                sea.uses(player, Fixture.DOOR_AFT);
                h.assertTrue(boat.on(Fixture.DOOR_AFT), "it shut on who stands in it");
                sea.walks(player, in, 0);
                sea.uses(player, Fixture.DOOR_AFT);
                h.assertTrue(!boat.on(Fixture.DOOR_AFT), "it did not shut behind them");
                // Thrown against it from within.
                Husk husk = sea.husk(new Vec3(0.3, DECK, -1));
                sea.each(() -> husk.setDeltaMovement(0, husk.getDeltaMovement().y, -1.2));
                // From out of reach.
                Carrying.put(player, boat, new Vec3(-1, DECK, -5.5), 0);
                ServerPlayer far = sea.player(new Vec3(0, DECK, 4.9));
                far.setPos(boat.pose().out(new Vec3(0, DECK, 12)));
                sea.uses(far, Fixture.DOOR_AFT);
                h.assertTrue(!boat.on(Fixture.DOOR_AFT), "it opens to one who is ten blocks off");
                sea.after(20, () -> {
                    h.assertTrue(sea.on(husk).z > -2.2, "it went through the shut door, to " + sea.on(husk));
                    husk.discard();
                    sea.done(player, far);
                });
            });
        });
    }

    @GameTest(template = ROOM, batch = "boat_engine", timeoutTicks = 900)
    public static void goesAndIsHeardWhileItsEngineRuns(GameTestHelper h) {
        Sea sea = Sea.with(h, 16);
        CabinBoat boat = sea.boat();
        List<Float> heard = new ArrayList<>();
        java.util.function.Consumer<NoiseEvent> hears = e -> {
            if (e.kind().equals(ApocArk.id("boat_engine")) && e.pos().closerThan(boat.position(), 1)) heard.add(e.loudness());
        };
        NeoForge.EVENT_BUS.addListener(NoiseEvent.class, hears);
        sea.after(20, () -> {
            ServerPlayer player = sea.steers(1, 0, 400);
            // Sitting down does not start it, nor does anything but the levers.
            boat.set(Fixture.ENGINE, false);
            sea.after(110, () -> {
                h.assertTrue(boat.speed() == 0 && heard.isEmpty(), "with its engine off it goes at " + boat.speed() + " and is heard " + heard);
                sea.uses(player, Fixture.ENGINE);
                h.assertTrue(boat.on(Fixture.ENGINE), "the levers did not start it");
                sea.after(90, () -> {
                    sea.near(8, boat.speed() * 20, 0.01, "its speed");
                    h.assertTrue(heard.equals(List.of(16f)), "at rest as it started it was heard " + heard);
                    sea.after(20, () -> {
                        h.assertTrue(heard.equals(List.of(16f, 48f)), "under way it is heard " + heard);
                        sea.uses(player, Fixture.ENGINE);
                        double way = boat.speed();
                        sea.after(110, () -> {
                            h.assertTrue(way > 0 && boat.speed() == 0 && heard.size() == 2, "off again it goes at " + boat.speed() + " and is heard " + heard);
                            NeoForge.EVENT_BUS.unregister(hears);
                            sea.done(player);
                        });
                    });
                });
            });
        });
    }

    @GameTest(template = ROOM, batch = "boat_warmth", timeoutTicks = 600)
    public static void isWarmInItsCabinWhileItsEngineRuns(GameTestHelper h) {
        Sea sea = Sea.with(h, 0);
        CabinBoat boat = sea.boat();
        sea.after(20, () -> {
            ServerPlayer player = sea.player(new Vec3(1, DECK, 0)), sits = sea.player(new Vec3(1, DECK, 1)), deck = sea.player(FORE);
            sea.seat(BoatShape.Place.BENCH_4).interact(sits, InteractionHand.MAIN_HAND);
            h.assertTrue(warmth(player) == 0, "it is warm with the engine off");
            boat.set(Fixture.ENGINE, true);
            float shut = warmth(player);
            h.assertTrue(shut > 10 && warmth(sits) == shut, "in the cabin it is warmer by " + shut + ", on the bench by " + warmth(sits));
            h.assertTrue(warmth(deck) == 0, "it is warm on deck");
            boat.set(Fixture.DOOR_FORE, true);
            h.assertTrue(warmth(player) > 0 && warmth(player) < shut, "with a door open it is warmer by " + warmth(player));
            sea.done(player, sits, deck);
        });
    }

    private static float warmth(ServerPlayer player) {
        return NeoForge.EVENT_BUS.post(new ClimateEvent(player, player.blockPosition())).total();
    }

    @GameTest(template = ROOM, batch = "boat_bench", timeoutTicks = 700)
    public static void seatsFourOrWhoIsLaidThere(GameTestHelper h) {
        Sea sea = Sea.with(h, 16);
        CabinBoat boat = sea.boat();
        sea.after(20, () -> {
            List<ServerPlayer> four = new ArrayList<>();
            for (int i = 1; i <= 4; i++) {
                ServerPlayer player = sea.player(new Vec3(1, DECK, 0));
                sea.seat(BoatShape.Place.values()[i]).interact(player, InteractionHand.MAIN_HAND);
                h.assertTrue(player.getVehicle() == sea.seat(BoatShape.Place.values()[i]), "there is no place " + i + " on the bench");
                four.add(player);
            }
            ServerPlayer carrier = sea.player(new Vec3(0.8, DECK, 0));
            WalkableBoats boats = WalkableBoats.get();
            h.assertTrue(boats.seat(boat, carrier).isEmpty(), "the helm counted as a free bench place");
            Husk husk = sea.husk(new Vec3(0.8, DECK, 0.5));
            husk.startRiding(carrier, true);
            BoatSeat aft = sea.seat(BoatShape.Place.BENCH_2), fore = sea.seat(BoatShape.Place.BENCH_3);
            aft.interact(carrier, InteractionHand.MAIN_HAND);
            h.assertTrue(husk.getVehicle() == carrier, "laid on who sits there");
            four.get(0).stopRiding();
            aft.interact(carrier, InteractionHand.MAIN_HAND);
            h.assertTrue(husk.getVehicle() == carrier, "laid on the one who still sits there");
            four.get(1).stopRiding();
            h.assertTrue(boats.seat(boat, carrier).orElse(null) == aft, "did not offer the nearer of two free places");
            aft.interact(carrier, InteractionHand.MAIN_HAND);
            h.assertTrue(!husk.isPassenger() && !carrier.isPassenger() && Aboard.boat(husk) == boat, "nobody was laid on the bench");
            h.assertTrue(boats.lying(husk) && boats.seat(boat, carrier).isEmpty(), "offered a seat on somebody lying there");
            Vec3 lies = sea.on(husk);
            h.assertTrue(lies.x > 1.7 && lies.y > DECK + 0.4 && lies.z < -0.5, "they lie at " + lies);
            // Nobody sits on them, but there is room beside.
            sea.seat(BoatShape.Place.BENCH_1).interact(four.get(0), InteractionHand.MAIN_HAND);
            aft.interact(four.get(1), InteractionHand.MAIN_HAND);
            h.assertTrue(!four.get(0).isPassenger() && !four.get(1).isPassenger(), "somebody sits on who lies there");
            h.assertTrue(fore.isVehicle(), "the other end of the bench is not as it was");
            // And there they stay as the boat sails.
            ServerPlayer steers = sea.steers(1, 1, 60);
            sea.after(60, () -> {
                sea.near(lies, sea.on(husk), 0.3, "under way who lies there");
                husk.discard();
                four.add(carrier);
                four.add(steers);
                sea.done(four.toArray(ServerPlayer[]::new));
            });
        });
    }

    @GameTest(template = ROOM, batch = "boat_lockers", timeoutTicks = 700)
    public static void keepsWhatIsInItsLockersAndLeavesItWhereItWas(GameTestHelper h) {
        Sea sea = Sea.with(h, 0);
        CabinBoat boat = sea.boat();
        sea.after(20, () -> {
            ServerPlayer one = sea.player(new Vec3(-1, DECK, -0.8)), two = sea.player(new Vec3(-0.4, DECK, -0.8));
            sea.uses(one, Fixture.LOCKER_TOOLS);
            sea.uses(two, Fixture.LOCKER_TOOLS);
            h.assertTrue(one.containerMenu instanceof ChestMenu a && two.containerMenu instanceof ChestMenu b && a.getContainer() == b.getContainer() && a.getContainer().getContainerSize() == 27, "they do not both look into the one locker");
            // What the one puts in the other sees, and takes.
            one.containerMenu.getSlot(26).set(new ItemStack(Items.IRON_INGOT, 5));
            two.containerMenu.quickMoveStack(two, 26);
            h.assertTrue(two.getInventory().countItem(Items.IRON_INGOT) == 5 && boat.locker(Fixture.LOCKER_TOOLS).isEmpty(), "the other did not get what the one put in");
            boat.locker(Fixture.LOCKER_TOOLS).setItem(3, new ItemStack(Items.IRON_PICKAXE));
            boat.locker(Fixture.LOCKER_LIFESAVING).setItem(20, new ItemStack(Items.BREAD, 7));
            boat.set(Fixture.LAMP, true);
            boat.set(Fixture.LIGHTS, true);
            boat.set(Fixture.DOOR_FORE, true);
            CompoundTag tag = new CompoundTag();
            h.assertTrue(boat.save(tag), "it is not saved");
            CabinBoat read = (CabinBoat) EntityType.loadEntityRecursive(tag, sea.level(), e -> e);
            h.assertTrue(read.locker(Fixture.LOCKER_TOOLS).getItem(3).is(Items.IRON_PICKAXE) && read.locker(Fixture.LOCKER_LIFESAVING).getItem(20).getCount() == 7, "its lockers are not as they were saved");
            h.assertTrue(read.on(Fixture.LAMP) && read.on(Fixture.LIGHTS) && read.on(Fixture.DOOR_FORE) && !read.on(Fixture.DOOR_AFT) && !read.on(Fixture.ENGINE), "its lamp, lights and doors are not as they were saved");
            Vec3 lay = boat.position();
            // One who goes away from it no longer looks in.
            Carrying.put(two, boat, new Vec3(0, DECK, 5), 0);
            two.setPos(boat.pose().out(new Vec3(0, DECK, 20)));
            h.assertTrue(one.containerMenu.stillValid(one) && !two.containerMenu.stillValid(two), "the locker is open to one who is gone, or not to one who is there");
            boat.discard();
            h.assertTrue(!one.containerMenu.stillValid(one), "the locker of a boat that is gone is open");
            List<ItemEntity> left = sea.level().getEntitiesOfClass(ItemEntity.class, new AABB(lay, lay).inflate(4));
            h.assertTrue(left.stream().anyMatch(i -> i.getItem().is(Items.IRON_PICKAXE)) && left.stream().filter(i -> i.getItem().is(Items.BREAD)).mapToInt(i -> i.getItem().getCount()).sum() == 7, "there is left of it " + left);
            left.forEach(Entity::discard);
            sea.done(one, two);
        });
    }
}

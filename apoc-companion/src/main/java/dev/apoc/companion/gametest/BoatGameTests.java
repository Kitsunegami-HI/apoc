package dev.apoc.companion.gametest;

import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.brain.Job;
import dev.apoc.companion.brain.SquadBrains;
import dev.apoc.companion.brain.WeaponClass;
import dev.apoc.companion.recruit.Hires;
import dev.apoc.companion.recruit.Recruiting;
import dev.apoc.companion.rescue.Rescues;
import dev.apoc.companion.squad.Order;
import dev.apoc.companion.squad.OrderKind;
import dev.apoc.companion.squad.Squads;
import dev.apoc.companion.squad.Target;
import dev.apoc.companion.squad.WheelEntry;
import dev.apoc.lib.service.WalkableBoats;
import dev.apoc.mobs.ai.boat.Place;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/** A boat launched by the ark command, seen only through the library and what a player can do on her. */
@PrefixGameTestTemplate(false)
public final class BoatGameTests {
    private BoatGameTests() {}

    private record Trip(GameTestHelper h, Entity boat, ServerPlayer player, CompanionEntity her) {
        void aboard() {
            h.assertTrue(WalkableBoats.get().under(her).orElse(null) == boat,
                    "off the boat at " + her.position().subtract(boat.position()) + " " + her.goalsRunning());
        }

        void seated() {
            aboard();
            h.assertTrue(her.isPassenger() && her.getVehicle().getX() > boat.getX() + 1.5,
                    "not on the bench at " + her.position().subtract(boat.position()));
        }

        void helm() {
            Vec3 at = boat.position().add(-0.9, 0.95, 1.17);
            Entity seat = h.getLevel().getEntities(boat, AABB.ofSize(at, 1, 1, 1), e -> e.position().closerThan(at, 0.1)).getFirst();
            seat.interact(player, InteractionHand.MAIN_HAND);
            h.assertTrue(player.getVehicle() == seat, "he did not sit at the helm");
        }

        void sail() {
            helm();
            boat.interactAt(player, new Vec3(-0.35, 1.5, 2.2), InteractionHand.MAIN_HAND);
            h.onEachTick(() -> {
                if (player.isPassenger()) player.setPlayerInput(0, 1, false, false);
            });
        }

        void done() {
            Hires.of(player.server).forget(her.getUUID());
            Squaddies.leave(player);
            Squaddies.discard(her, boat);
            Squaddies.fill(h, 0, 0, 0, 39, 2, 39, Blocks.AIR);
        }
    }

    /** The quay is four blocks to port. The bow faces south, with room to sail. */
    private static Trip launch(GameTestHelper h, int x, int z) {
        var level = h.getLevel();
        ServerPlayer owner = Squaddies.player(h, x + 0.5, z - 6.5, 0);
        NetworkRegistry.configureMockConnection(owner.connection.getConnection());
        for (BlockPos p : BlockPos.betweenClosed(0, 0, 0, 39, 2, 39)) {
            boolean rim = p.getY() == 0 || p.getX() == 0 || p.getX() >= x + 4 || p.getZ() == 0 || p.getZ() == 39;
            Block block = rim ? Blocks.STONE : Blocks.WATER;
            level.setBlock(h.absolutePos(p), block.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
        Vec3 middle = h.absoluteVec(new Vec3(x + 0.5, 3, z + 0.5));
        owner.server.getCommands().performPrefixedCommand(owner.createCommandSourceStack().withPermission(2)
                .withPosition(middle.add(0, 0, -7)), "apoc_ark boat place");
        Entity boat = WalkableBoats.get().near(level, middle, 1).orElseThrow();
        owner.teleportTo(boat.getX() - 0.6, boat.getY() + 0.5, boat.getZ() - 4);
        h.assertTrue(WalkableBoats.get().under(owner).orElse(null) == boat, "he did not land on the afterdeck");
        CompanionEntity her = Squaddies.companion(h, 38.5, 38.5, owner, null, WeaponClass.RIFLE);
        Hires.of(owner.server).note(her.getUUID(), owner.getUUID(), Recruiting.who(her));
        CombatGameTests.loaded(her, WeaponClass.RIFLE);
        her.moveTo(boat.position().add(0.3, 0.5, -4));
        return new Trip(h, boat, owner, her);
    }

    @GameTest(templateNamespace = CompatTests.NAMESPACE, template = Squaddies.FIELD, batch = "boat_swim", timeoutTicks = 400)
    public static void swimsToHisBoatAndSitsOnTheBench(GameTestHelper h) {
        Trip t = launch(h, 18, 14);
        t.her.moveTo(t.boat.position().add(-8, -0.7, -4));
        h.startSequence().thenIdle(5).thenExecute(t::helm)
                .thenWaitUntil(t::aboard).thenWaitUntil(t::seated).thenExecute(t::done).thenSucceed();
    }

    @GameTest(templateNamespace = CompatTests.NAMESPACE, template = Squaddies.FIELD, batch = "boat_quay", timeoutTicks = 500)
    public static void comesOverTheSideFromTheQuayAndBack(GameTestHelper h) {
        Trip t = launch(h, 18, 14);
        Vec3 quay = h.absoluteVec(new Vec3(23.5, 3, 9.5));
        t.her.moveTo(quay);
        h.startSequence().thenWaitUntil(t::aboard).thenWaitUntil(t::seated)
                .thenExecute(() -> {
                    t.player.teleportTo(quay.x + 12, quay.y, quay.z);
                    t.player.setOnGround(true);
                    h.assertTrue(t.her.distanceTo(t.player) > 12, "he is still near the boat");
                })
                .thenWaitUntil(() -> h.assertTrue(WalkableBoats.get().under(t.her).isEmpty() && t.her.onGround()
                        && t.her.getX() >= quay.x - 1.5 && Math.abs(t.her.getY() - quay.y) < 0.1 && t.her.distanceTo(t.player) < 5,
                        "not on the quay at " + t.her.position().subtract(quay)))
                .thenExecute(t::done).thenSucceed();
    }

    @GameTest(templateNamespace = CompatTests.NAMESPACE, template = Squaddies.FIELD, batch = "boat_rejoin", timeoutTicks = 35)
    public static void farBehindSheRejoinsOnDeck(GameTestHelper h) {
        Trip t = launch(h, 5, 8);
        t.her.moveTo(h.absoluteVec(new Vec3(39.5, 3, 39.5)));
        h.assertTrue(t.her.distanceTo(t.player) >= 48, "too close to catch up");
        h.startSequence().thenWaitUntil(t::aboard).thenExecute(() -> {
            h.assertTrue(!t.her.isInWater() && !t.her.isPassenger() && t.her.distanceTo(t.player) < 2, "not beside him on deck");
            t.done();
        }).thenSucceed();
    }

    @GameTest(templateNamespace = CompatTests.NAMESPACE, template = Squaddies.FIELD, batch = "boat_full", timeoutTicks = 250)
    public static void withTheBenchFullSheLeavesTheHelmAlone(GameTestHelper h) {
        Trip t = launch(h, 18, 14);
        Entity[] others = new Entity[4];
        h.startSequence().thenIdle(3).thenExecute(() -> {
            for (int i = 0; i < others.length; i++) {
                others[i] = h.spawn(EntityType.ARMOR_STAND, new Vec3(24, 3, 10 + i));
                Entity seat = WalkableBoats.get().seat(t.boat, t.player).orElseThrow();
                h.assertTrue(others[i].startRiding(seat, true), "could not fill the bench");
            }
        }).thenIdle(60).thenExecute(() -> {
            t.aboard();
            h.assertTrue(!t.her.isPassenger() && t.her.distanceTo(t.player) < 3 && t.her.getZ() < t.boat.getZ() - 3, "not clear of the aft door");
            t.helm();
            others[0].discard();
        }).thenWaitUntil(t::seated).thenExecute(() -> {
            Squaddies.discard(others);
            t.done();
        }).thenSucceed();
    }

    @GameTest(templateNamespace = CompatTests.NAMESPACE, template = Squaddies.FIELD, batch = "boat_stern", timeoutTicks = 450)
    public static void withNoLandingSheSwimsFromTheStern(GameTestHelper h) {
        Trip t = launch(h, 18, 14);
        Squaddies.fill(h, 22, 1, 1, 26, 2, 38, Blocks.WATER);
        Vec3 quay = h.absoluteVec(new Vec3(28.5, 3, 9.5));
        h.startSequence().thenWaitUntil(t::seated).thenExecute(() -> {
            t.player.teleportTo(quay.x, quay.y, quay.z);
            t.player.setOnGround(true);
        }).thenWaitUntil(() -> h.assertTrue(!t.her.isPassenger(), "still seated")).thenExecute(() -> {
            t.player.teleportTo(quay.x + 6, quay.y, quay.z);
            t.player.setOnGround(true);
            h.assertTrue(t.her.distanceTo(t.player) > 12, "he did not go far enough");
        }).thenWaitUntil(() -> h.assertTrue(t.her.isInWater() && t.her.getZ() < t.boat.getZ() - 6, "not swimming at the stern"))
                .thenWaitUntil(() -> h.assertTrue(t.her.getX() > t.boat.getX() + 4 && t.her.distanceTo(t.player) < 7, "not swimming after him"))
                .thenExecute(t::done).thenSucceed();
    }

    @GameTest(templateNamespace = CompatTests.NAMESPACE, template = Squaddies.FIELD, batch = "boat_wait", timeoutTicks = 350)
    public static void waitsAboardWhileHeDives(GameTestHelper h) {
        Trip t = launch(h, 18, 14);
        h.startSequence().thenWaitUntil(t::seated).thenExecute(() -> {
            t.player.teleportTo(t.boat.getX() - 6, t.boat.getY() - 1.6, t.boat.getZ());
            t.player.doTick();
            h.assertTrue(t.player.isInWater() && WalkableBoats.get().under(t.player).isEmpty(), "he is not in the water");
            t.her.stopRiding();
        }).thenExecuteFor(40, t::aboard)
                // Vanilla lets nobody sit down again within three seconds.
                .thenWaitUntil(t::seated).thenExecute(t::done).thenSucceed();
    }

    @GameTest(templateNamespace = CompatTests.NAMESPACE, template = Squaddies.FIELD, batch = "boat_fight", timeoutTicks = 500)
    public static void getsUpToFireAndStaysAboard(GameTestHelper h) {
        Trip t = launch(h, 18, 14);
        Entity[] enemy = {null};
        h.startSequence().thenWaitUntil(t::seated).thenExecute(() -> {
            // On the far rim ahead, where both of them look.
            enemy[0] = CombatGameTests.shooter(h, 18.5, 39.5);
            enemy[0].moveTo(h.absoluteVec(new Vec3(18.5, 3, 39.5)));
            Squads.wheel(t.player, Squaddies.sky(), WheelEntry.FREE_FIRE);
        }).thenWaitUntil(() -> h.assertTrue(SquadBrains.of(t.her).fighting(), "the enemy is not known"))
                .thenIdle(2).thenExecute(() -> h.assertTrue(!t.her.isPassenger(), "still seated in a fight"))
                .thenWaitUntil(() -> h.assertTrue(t.her.shots() > 0, t.her.body().fight().describe()))
                .thenExecuteFor(60, () -> {
                    t.aboard();
                    h.assertTrue(!t.her.isPassenger() && !t.her.isInWater(), "left her firing position");
                }).thenExecute(() -> {
                    enemy[0].discard();
                    t.done();
                }).thenSucceed();
    }

    @GameTest(templateNamespace = CompatTests.NAMESPACE, template = Squaddies.FIELD, batch = "boat_watch", timeoutTicks = 300)
    public static void theChunkCanSaveHerAsSoonAsHerWatchBegins(GameTestHelper h) {
        Trip t = launch(h, 18, 14);
        h.startSequence().thenWaitUntil(t::seated).thenExecute(() -> {
            t.player.kill();
            h.assertTrue(Rescues.watching(t.her), "not keeping watch");
            h.assertTrue(!t.her.isPassenger() && t.her.save(new CompoundTag()), "her seat would take her with it");
            t.done();
        }).thenSucceed();
    }

    @GameTest(templateNamespace = CompatTests.NAMESPACE, template = Squaddies.FIELD, batch = "boat_job", timeoutTicks = 300)
    public static void getsUpForAnOrderEvenInPeace(GameTestHelper h) {
        Trip t = launch(h, 18, 14);
        h.startSequence().thenWaitUntil(t::seated).thenExecute(() -> Squads.wheel(t.player, Squaddies.sky(), WheelEntry.RETREAT))
                .thenWaitUntil(() -> h.assertTrue(t.her.body().job().kind() == Job.Kind.RETREAT, "no retreat order"))
                .thenIdle(2).thenExecute(() -> {
                    t.aboard();
                    h.assertTrue(!t.her.isPassenger(), "still seated on the job");
                    t.done();
                }).thenSucceed();
    }

    @GameTest(templateNamespace = CompatTests.NAMESPACE, template = Squaddies.FIELD, batch = "boat_roof", timeoutTicks = 350)
    public static void comesDownFromTheRoofBeforeSitting(GameTestHelper h) {
        Trip t = launch(h, 18, 14);
        t.her.moveTo(t.boat.position().add(1.98, 4, -1.28));
        h.startSequence().thenWaitUntil(() -> {
            t.aboard();
            h.assertTrue(t.her.getY() > t.boat.getY() + 2 && t.her.onGround(), "did not land above the bench");
        }).thenWaitUntil(() -> {
            t.aboard();
            h.assertTrue(!t.her.isPassenger() && t.her.onGround() && t.her.getY() < t.boat.getY() + 0.6, "not on foot on deck");
        }).thenWaitUntil(t::seated).thenExecute(t::done).thenSucceed();
    }

    @GameTest(templateNamespace = CompatTests.NAMESPACE, template = Squaddies.FIELD, batch = "boat_post", timeoutTicks = 500)
    public static void walksToHerPostAndReturnsToItAfterTheySail(GameTestHelper h) {
        Trip t = launch(h, 18, 14);
        Place post = Place.on(t.boat, t.boat.position().add(0.5, 0.5, -4.5));
        Runnable there = () -> {
            t.aboard();
            h.assertTrue(!t.her.isPassenger() && t.her.position().closerThan(post.now(), 0.6), "not at her post");
        };
        double z = t.boat.getZ();
        h.startSequence().thenWaitUntil(t::seated).thenExecute(() -> Squads.wheel(t.player, Squaddies.sky(), WheelEntry.HOLD_HERE))
                .thenExecuteFor(30, t::seated).thenExecute(() -> Squads.orders(t.player).give(
                        new Order(OrderKind.HOLD, Target.at(post.now()), null, h.getLevel().getGameTime())))
                .thenWaitUntil(there).thenExecute(() -> t.her.moveTo(post.now().add(-4, -1.2, 0)))
                .thenWaitUntil(() -> h.assertTrue(t.her.isInWater(), "she did not fall overboard"))
                .thenWaitUntil(there).thenExecute(t::sail)
                .thenWaitUntil(() -> h.assertTrue(t.boat.getZ() > z + 5, "they have not sailed"))
                .thenExecute(() -> t.her.moveTo(post.now().add(-2, 0, 0)))
                .thenWaitUntil(there).thenExecute(t::done).thenSucceed();
    }

    @GameTest(templateNamespace = CompatTests.NAMESPACE, template = Squaddies.FIELD, batch = "boat_hold", timeoutTicks = 240)
    public static void holdsHerPlaceAsTheySail(GameTestHelper h) {
        Trip t = launch(h, 18, 14);
        Squads.wheel(t.player, Squaddies.sky(), WheelEntry.HOLD_HERE);
        Place here = Place.on(t.boat, t.her.position());
        double z = t.boat.getZ();
        h.startSequence().thenIdle(10).thenExecute(t::aboard).thenExecute(t::sail)
                .thenWaitUntil(() -> h.assertTrue(t.boat.getZ() > z + 7, "they have not sailed"))
                .thenExecute(() -> {
                    t.aboard();
                    h.assertTrue(!t.her.isPassenger() && t.her.position().closerThan(here.now(), 0.6), "she left her post");
                    t.done();
                }).thenSucceed();
    }
}

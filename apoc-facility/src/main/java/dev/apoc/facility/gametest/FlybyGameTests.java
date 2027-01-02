package dev.apoc.facility.gametest;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.weapon.BallTurretSeat;
import dev.apoc.facility.weapon.BallTurretWeapon;
import dev.apoc.facility.weapon.FixedWeapons;
import dev.apoc.facility.weapon.Flybys;
import dev.apoc.lib.event.NearMissEvent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The AA turret's rounds going past people ({@link NearMissEvent}): who hears of one, and the whoosh in the ears of a
 * player it passes ({@link Flybys}).
 */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class FlybyGameTests {
    private static final String RANGE = "gametest/empty_48";
    private static final BlockPos CORE = new BlockPos(24, 1, 40);

    private FlybyGameTests() {}

    /**
     * Fired north at a golem 28 blocks off: a player 2.5 blocks to the side of its way hears it go past, nearest after
     * some 15 blocks, and gets the whoosh, and so does one 5 blocks to the side; one beside the muzzle is told of it too,
     * but the shot drowns the whoosh; the golem it hits, the gunner, one behind the turret and one 10 blocks aside are
     * not passed.
     */
    @GameTest(template = RANGE, batch = "aa-flyby", timeoutTicks = 100)
    public static void aRoundGoesPastThoseBesideItsWay(GameTestHelper h) {
        BallTurretGameTests.placeDirect(h, CORE, false);
        ServerPlayer gunner = BallTurretGameTests.player(h, new Vec3(24.5, 0, 41.0), 180, 0);
        ServerPlayer passer = BallTurretGameTests.player(h, new Vec3(27.0, 0, 22.5), 0, 0);
        ServerPlayer wider = BallTurretGameTests.player(h, new Vec3(29.5, 0, 26.5), 0, 0);
        ServerPlayer beside = BallTurretGameTests.player(h, new Vec3(26.5, 0, 35.5), 0, 0);
        ServerPlayer behind = BallTurretGameTests.player(h, new Vec3(24.5, 0, 46.5), 0, 0);
        IronGolem target = BallTurretGameTests.golem(h, 24.5, 0, 12.5);
        IronGolem aside = BallTurretGameTests.golem(h, 34.5, 0, 22.5);
        Map<LivingEntity, List<NearMissEvent>> past = new HashMap<>();
        Map<LivingEntity, Boolean> whooshes = new HashMap<>();
        // After the turret's own listeners, so that what they did with it shows.
        Consumer<NearMissEvent> listen = e -> {
            if (!e.round().equals(BallTurretWeapon.ROUND)) return;
            past.computeIfAbsent(e.target(), t -> new ArrayList<>()).add(e);
            if (e.target() instanceof ServerPlayer p) whooshes.merge(p, Flybys.waitingFor(p).contains(e.closest()), Boolean::logicalOr);
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, NearMissEvent.class, listen);
        try {
            BallTurretGameTests.useSeatPart(h, CORE, gunner);
            BallTurretSeat seat = (BallTurretSeat) gunner.getVehicle();
            h.assertTrue(seat != null, "the gunner is not in the turret");
            gunner.lookAt(EntityAnchorArgument.Anchor.EYES, target.getBoundingBox().getCenter());
            seat.pull(gunner, true);
        } catch (RuntimeException e) {
            NeoForge.EVENT_BUS.unregister(listen);
            BallTurretGameTests.leave(gunner, passer, wider, beside, behind);
            throw e;
        }
        h.runAfterDelay(4, () -> {
            try {
                ((BallTurretSeat) gunner.getVehicle()).pull(gunner, false);
                h.assertTrue(target.getHealth() < target.getMaxHealth(), "the golem was not hit");
                List<NearMissEvent> pass = past.getOrDefault(passer, List.of());
                h.assertFalse(pass.isEmpty(), "no round went past the player beside its way");
                for (NearMissEvent e : pass) {
                    h.assertTrue(e.shooter() == gunner, "it was fired by " + e.shooter());
                    h.assertTrue(e.miss() > 0.5 && e.miss() < 3.5, "it missed them by " + e.miss());
                    h.assertTrue(e.travelled() > 12 && e.travelled() < 20, "it went past them after " + e.travelled() + " blocks");
                    h.assertTrue(e.delay() == (int) Math.round(e.travelled() / BallTurretWeapon.ROUND_SPEED), "it gets there in " + e.delay() + " ticks");
                }
                h.assertTrue(whooshes.getOrDefault(passer, false), "the player it went past was not to hear it");
                List<NearMissEvent> wide = past.getOrDefault(wider, List.of());
                h.assertFalse(wide.isEmpty(), "no round went past the player 5 blocks aside");
                for (NearMissEvent e : wide) h.assertTrue(e.miss() > 3.5 && e.miss() < NearMissEvent.RADIUS, "it missed the one further off by " + e.miss());
                h.assertTrue(whooshes.getOrDefault(wider, false), "the player 5 blocks aside was not to hear it");
                h.assertFalse(past.getOrDefault(beside, List.of()).isEmpty(), "the one beside the muzzle was not told of it");
                h.assertFalse(whooshes.getOrDefault(beside, false), "the one beside the muzzle was to hear it whoosh");
                for (LivingEntity none : List.of(target, gunner, behind, aside)) {
                    h.assertTrue(past.getOrDefault(none, List.of()).isEmpty(), "it went past " + none.getName().getString() + " at " + none.blockPosition());
                }
            } finally {
                NeoForge.EVENT_BUS.unregister(listen);
                BallTurretGameTests.leave(gunner, passer, wider, beside, behind);
            }
            h.succeed();
        });
    }

    /**
     * A round going past a player 20 ticks off: the whoosh is sent to them when it gets there, from where it passes, and
     * to no one else; none for one just out of the muzzle, another sort of round, or someone not a player.
     */
    // In a batch of its own: it listens to every whoosh there is, and the other test's rounds have them too.
    @GameTest(template = RANGE, batch = "aa-flyby-heard", timeoutTicks = 100)
    public static void theWhooshComesWhenTheRoundDoes(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer player = BallTurretGameTests.player(h, new Vec3(10.5, 0, 10.5), 0, 0);
        IronGolem golem = BallTurretGameTests.golem(h, 20.5, 0, 10.5);
        Vec3 at = h.absoluteVec(new Vec3(12.5, 1.5, 10.5)), near = h.absoluteVec(new Vec3(12.5, 1.5, 12.5));
        record Heard(ServerPlayer player, ClientboundSoundPacket sound, long when) {}
        List<Heard> heard = new ArrayList<>();
        BiConsumer<ServerPlayer, ClientboundSoundPacket> was = Flybys.setSendForTests((p, sound) -> heard.add(new Heard(p, sound, level.getGameTime())));
        long now = level.getGameTime();
        try {
            NeoForge.EVENT_BUS.post(new NearMissEvent(level, player, null, BallTurretWeapon.ROUND, new NearMissEvent.Pass(30, at, 1.5), 20));
            NeoForge.EVENT_BUS.post(new NearMissEvent(level, player, null, BallTurretWeapon.ROUND, new NearMissEvent.Pass(4, near, 1.5), 20));
            NeoForge.EVENT_BUS.post(new NearMissEvent(level, player, null, ApocFacility.id("not_this"), new NearMissEvent.Pass(30, near, 1.5), 20));
            NeoForge.EVENT_BUS.post(new NearMissEvent(level, golem, null, BallTurretWeapon.ROUND, new NearMissEvent.Pass(30, near, 1.5), 20));
            h.assertTrue(Flybys.waitingFor(player).equals(List.of(at)), "waiting to be heard: " + Flybys.waitingFor(player));
        } catch (RuntimeException e) {
            Flybys.setSendForTests(was);
            BallTurretGameTests.leave(player);
            throw e;
        }
        h.runAfterDelay(25, () -> {
            try {
                h.assertTrue(heard.size() == 1, "whooshes sent: " + heard.size());
                Heard one = heard.getFirst();
                h.assertTrue(one.player == player, "sent to " + one.player.getName().getString());
                h.assertTrue(one.when == now + 20, "sent " + (one.when - now) + " ticks after the round was fired, not 20");
                h.assertTrue(one.sound.getSound().value() == FixedWeapons.ORDNANCE_FLYBY.get(), "not the whoosh: " + one.sound.getSound());
                // The packet keeps a place to an eighth of a block, and gives it back as a float: a block or so out here, far off.
                h.assertTrue(new Vec3(one.sound.getX(), one.sound.getY(), one.sound.getZ()).distanceTo(at) < 1, "from " + one.sound.getX() + ", " + one.sound.getY() + ", " + one.sound.getZ());
                h.assertTrue(Flybys.waitingFor(player).isEmpty(), "still waiting: " + Flybys.waitingFor(player));
            } finally {
                Flybys.setSendForTests(was);
                BallTurretGameTests.leave(player);
            }
            h.succeed();
        });
    }
}

package dev.apoc.facility.weapon;

import dev.apoc.facility.ApocFacility;
import dev.apoc.lib.event.NearMissEvent;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.function.BiConsumer;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * The whoosh of a shell going past close, in the ears of the one it passed and no one else's: from the place on its way
 * nearest them, when it gets there ({@link NearMissEvent#delay}), so that it goes by with its tracer. For the AA
 * turret's rounds; louder the nearer they come.
 */
@EventBusSubscriber(modid = ApocFacility.MODID)
public final class Flybys {
    /** Nearer the muzzle than this, the shot itself drowns it. */
    static final double CLEAR_OF_MUZZLE = 6;

    private record Flyby(ServerPlayer player, ServerLevel level, Vec3 at, long when, float volume, float pitch, long seed) {}

    private static final List<Flyby> WAITING = new ArrayList<>();
    /** How a whoosh gets to a player's ears: by their connection, but for tests. */
    private static BiConsumer<ServerPlayer, ClientboundSoundPacket> send = (player, packet) -> player.connection.send(packet);

    private Flybys() {}

    @SubscribeEvent
    static void passed(NearMissEvent event) {
        if (!(event.target() instanceof ServerPlayer player) || !event.round().equals(BallTurretWeapon.ROUND)
                || event.travelled() < CLEAR_OF_MUZZLE) return;
        RandomSource random = event.level().getRandom();
        float volume = (float) (1 + 0.6 * (1 - Math.min(1, event.miss() / NearMissEvent.RADIUS)));
        WAITING.add(new Flyby(player, event.level(), event.closest(), event.level().getGameTime() + event.delay(), volume,
                0.9F + random.nextFloat() * 0.2F, random.nextLong()));
    }

    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        for (Iterator<Flyby> it = WAITING.iterator(); it.hasNext(); ) {
            Flyby f = it.next();
            // Gone, or respawned (a new player then, on the same connection), or elsewhere: not for them now.
            if (f.player.hasDisconnected() || f.player.isRemoved() || f.player.level() != f.level) {
                it.remove();
            } else if (f.level.getGameTime() >= f.when) {
                it.remove();
                send.accept(f.player, new ClientboundSoundPacket(FixedWeapons.ORDNANCE_FLYBY, SoundSource.BLOCKS,
                        f.at.x, f.at.y, f.at.z, f.volume, f.pitch, f.seed));
            }
        }
    }

    @SubscribeEvent
    static void stopped(ServerStoppedEvent event) {
        WAITING.clear();
    }

    /** For tests: how whooshes are sent, in place of to the player's connection. Returns what it replaced, to put back. */
    public static BiConsumer<ServerPlayer, ClientboundSoundPacket> setSendForTests(BiConsumer<ServerPlayer, ClientboundSoundPacket> test) {
        BiConsumer<ServerPlayer, ClientboundSoundPacket> was = send;
        send = test;
        return was;
    }

    /** For tests: where the whooshes waiting to be heard by {@code player} will come from. */
    public static List<Vec3> waitingFor(ServerPlayer player) {
        return WAITING.stream().filter(f -> f.player == player).map(Flyby::at).toList();
    }
}

package dev.apoc.raid.skill;

import dev.apoc.lib.event.SortieEvent;
import dev.apoc.lib.service.Skills;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Stealth (lib 1.55.0 {@link Skills}): one who has practised it is heard less far as he sprints ({@code NoiseSources}). It is
 * practised by getting past an enemy: coming within as far as a sprint is heard and leaving on another side, the enemy alive
 * and after nobody all the while. Each enemy counts once.
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public final class Sneaking {
    /** How often it is looked at who is near whom, in ticks; and how far above or below, in blocks, still counts as past. */
    private static final int EVERY = 10, FLOOR = 4;

    /** By player: where he came near each enemy he is getting past now, and those he need not get past again. */
    private static final Map<UUID, Map<UUID, Vec3>> NEAR = new HashMap<>();
    private static final Map<UUID, Set<UUID>> OVER = new HashMap<>();

    private Sneaking() {}

    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % EVERY != 0) return;
        for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) look(player);
    }

    /** Whom {@code player} is near now, and whom he has got past. For the GameTests, public to them. */
    public static void look(ServerPlayer player) {
        double far = RaidConfig.noise().sprint();
        Map<UUID, Vec3> near = NEAR.computeIfAbsent(player.getUUID(), id -> new HashMap<>());
        // Whoever nobody is after, or who does not walk past, gets past nobody.
        if (far <= 0 || !player.isAlive() || player.isSpectator() || player.isCreative() || player.isPassenger()) {
            near.clear();
            return;
        }
        Set<UUID> over = OVER.computeIfAbsent(player.getUUID(), id -> new HashSet<>());
        for (Mob enemy : player.serverLevel().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(far, FLOOR, far),
                mob -> mob instanceof Enemy && mob.isAlive() && within(mob, player, far))) {
            if (enemy.getTarget() != null) {
                near.remove(enemy.getUUID());
                over.add(enemy.getUUID());
            } else if (!over.contains(enemy.getUUID())) near.putIfAbsent(enemy.getUUID(), player.position());
        }
        for (Iterator<Map.Entry<UUID, Vec3>> it = near.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Vec3> passing = it.next();
            boolean here = player.serverLevel().getEntity(passing.getKey()) instanceof Mob enemy && enemy.isAlive() && enemy.getTarget() == null;
            if (here && within((Mob) player.serverLevel().getEntity(passing.getKey()), player, far)) continue;
            it.remove();
            // Out the way he came in, he has not got past it: it may still be got past.
            if (!here || passing.getValue().subtract(player.position()).horizontalDistance() < far) continue;
            over.add(passing.getKey());
            Skills.get().did(player, Skills.SNEAKING, 1);
        }
    }

    private static boolean within(Mob enemy, ServerPlayer player, double far) {
        return enemy.position().subtract(player.position()).horizontalDistance() <= far && Math.abs(enemy.getY() - player.getY()) <= FLOOR;
    }

    private static void forget(UUID player) {
        NEAR.remove(player);
        OVER.remove(player);
    }

    @SubscribeEvent
    static void out(SortieEvent.Start event) {
        forget(event.player().getUUID());
    }

    @SubscribeEvent
    static void gone(PlayerEvent.PlayerLoggedOutEvent event) {
        forget(event.getEntity().getUUID());
    }

    @SubscribeEvent
    static void stopped(ServerStoppedEvent event) {
        NEAR.clear();
        OVER.clear();
    }
}

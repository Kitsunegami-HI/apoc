package dev.apoc.raid.director;

import com.mojang.logging.LogUtils;
import dev.apoc.lib.event.ReinforcementEvent;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import org.slf4j.Logger;

/**
 * Answers a leader's call for reinforcements (lib {@link ReinforcementEvent}, #106; apoc-mobs' elites call). The
 * director takes it as one small visit: the players within {@link #NEAR} of the call are the cluster, the director's
 * vetoes are asked where the call was made (the camp and the safehouses are no reason, as for any visit), and one look spawns up to the
 * call's size, within the budget (nothing above it) and every cap, by the director's own rules for spots. As vanilla's
 * zombies' reinforcements are, they are finalized as {@code REINFORCEMENT} (so apoc-mobs' infected come awake, not lying
 * dormant) and set on the caller's target. With no player near, nothing comes: a call nobody hears adds nothing
 * (decided item 37). How many came is written back into {@code granted}.
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public final class Reinforcements {
    private static final Logger LOG = LogUtils.getLogger();
    /** Players this close to a call are the cluster it is answered around. */
    public static final double NEAR = 64;

    private Reinforcements() {}

    @SubscribeEvent
    static void onCall(ReinforcementEvent event) {
        answer(event, RaidConfig.director(), SpawnPools.all());
    }

    /** Answers {@code event} with these settings and pools; returns what came. */
    public static List<Mob> answer(ReinforcementEvent event, DirectorSettings settings, List<SpawnPool> pools) {
        ServerLevel level = event.level();
        if (event.size() <= 0 || !Director.mobsSpawn(level)) return List.of();
        if (Director.visitVeto(level.getServer().isSpawningMonsters(), settings, level, event.pos()) != Director.Veto.NONE) return List.of();
        List<ServerPlayer> near = new ArrayList<>();
        for (ServerPlayer p : level.players()) {
            if (p.isAlive() && !p.isSpectator() && p.distanceToSqr(event.pos().getCenter()) <= NEAR * NEAR) near.add(p);
        }
        if (near.isEmpty()) return List.of();
        int max = Math.min(event.size(), settings.maxSpawnsPerEvaluation());
        Director.Look look = Director.look(level, near, settings, pools, level.getRandom(), max, 0, RaidConfig.roles(), MobSpawnType.REINFORCEMENT);
        LivingEntity target = event.target();
        // Not one in another dimension (the ark's gunner, who shelled a nest): there is no way to them.
        if (target != null && target.isAlive() && target.level() == level) for (Mob mob : look.spawned()) mob.setTarget(target);
        event.setGranted(look.spawned().size());
        if (!look.spawned().isEmpty()) {
            LOG.debug("Reinforcements for {} at {}: {} of {}", event.cause(), event.pos().toShortString(), look.spawned().size(), event.size());
        }
        return look.spawned();
    }
}

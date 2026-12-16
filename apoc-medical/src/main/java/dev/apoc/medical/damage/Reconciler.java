package dev.apoc.medical.damage;

import com.mojang.logging.LogUtils;
import dev.apoc.lib.log.ViolationLog;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.Subsystem;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.downed.Downed;
import java.util.Arrays;
import javax.annotation.Nullable;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

/**
 * Health changed past the damage and heal events (a mod calling {@code setHealth}, say) is found by comparing each
 * online player's health with their body's: at the end of the player's own tick, which comes just before the server
 * sends them their health, and again at the end of the server tick for anything written after; a non-player with a body
 * at the end of the server tick. The difference is booked
 * into the body as a whole ({@link Body#fitWithin}): a drop scales every part down by the same factor, a rise brings
 * every part that is emptier than the new health up to it but no part past its cap (disabled parts stay disabled,
 * heavily hurt ones stop at half). Vanilla health is then written back to what the body shows: what the other mod wrote,
 * unless the caps held it lower (a downed player's goes back to the downed health). A write that would have killed is refused as it comes ({@link HealthWrites})
 * and settled here as a death apoc-medical did not decide: the player is downed. Every reconciliation goes into the
 * lib's {@link ViolationLog}; in development it is also logged with the call stack of the write that caused it.
 */
@EventBusSubscriber(modid = ApocMedical.MODID)
public final class Reconciler {
    /** Health changed outside the damage and heal events. */
    public static final ResourceLocation GUARD = ApocMedical.id("health_reconcile");

    private static final Logger LOG = LogUtils.getLogger();

    private Reconciler() {}

    /** Before the server sends the player their health. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onPlayerTick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player) settle(player);
    }

    /** Whatever was written after the players' ticks, and the non-players with a body. */
    @SubscribeEvent
    static void onServerTick(ServerTickEvent.Post event) {
        for (LivingEntity entity : Bodies.all(event.getServer())) settle(entity);
    }

    /**
     * A player gets their body as they enter a level (joining, respawning, changing dimension), so it starts from the
     * health they arrive with rather than from whatever is done to them first; a non-player with a body gets its own
     * there too ({@link Bodies}).
     */
    @SubscribeEvent
    static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide || !(event.getEntity() instanceof LivingEntity entity) || !Bodies.has(entity)) return;
        // A body saved dead (the player left while the killing blow was being refused) is killed as soon as it can be.
        if (Bodies.of(entity).dead() && entity.getHealth() > 0) {
            DamagePipeline.killLater(entity, new DamageSource(entity.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(Downed.BLEED_OUT)));
        }
    }

    /**
     * Books any difference between the entity's health and its body's into the body, and returns the body; after it
     * the two agree exactly. Also run at the start of each damage and heal, so they start from agreement. Server side,
     * for an entity with a body.
     */
    public static Body settle(LivingEntity player) {
        Body body = Bodies.of(player);
        Throwable trace = HealthWrites.takeTrace(player);
        String who = who(player);
        if (HealthWrites.takeRefusedDeath(player) && !body.dead()) {
            ViolationLog.record(DamagePipeline.UNEXPLAINED_DEATH, "{}: a write would have set health to zero with the head still holding; downed instead", who);
            warn(trace, "A write would have set the health of {} to zero outside apoc-medical's damage events; refused, downed instead", who);
            Downed.enter(player, body, player.damageSources().generic());
            Bodies.apply(player, body);
            return body;
        }
        float expected = body.health(), actual = player.getHealth();
        if (actual == expected) return body;
        if (body.dead() && actual > 0 && !player.isRemoved()) {
            // apoc-medical decided this death. Either it is killing the player (DamagePipeline#kill, which retries a blow
            // that was refused, such as during the invulnerability after joining) and nothing was written past the
            // body, or another mod kept the player alive past it.
            if (!DamagePipeline.killing(player)) DamagePipeline.overturned(player, body);
            return body;
        }
        if (!Float.isFinite(actual)) {
            // Only reachable by writing the synced data past setHealth; the body's own health stands.
            ViolationLog.record(GUARD, "{}: health was {}; put back to {}", who, actual, expected);
            Bodies.apply(player, body);
            return body;
        }
        if (Math.abs(actual - expected) <= Bodies.EPSILON || player.isRemoved()) {
            Bodies.apply(player, body);
            return body;
        }
        if (actual <= 0) {
            // Written to death, and nothing to down them: dead, as in vanilla.
            if (!Subsystem.DOWNED.on()) return body;
            Downed.enter(player, body, player.damageSources().generic());
        } else {
            body.fitWithin(actual);
        }
        Bodies.apply(player, body);
        ViolationLog.record(GUARD, "{}: health went from {} to {} outside the damage and heal events; booked into the body", who, expected, actual);
        warn(trace, "Health of {} went from {} to {} outside apoc-medical's damage and heal events", who, expected, actual);
        return body;
    }

    /** Who {@code entity} is in the logs: a player by name, anything else by name and UUID. */
    static String who(LivingEntity entity) {
        return entity instanceof Player ? entity.getScoreboardName() : entity.getName().getString() + " " + entity.getStringUUID();
    }

    /** In development: logs {@code message}, with where the write came from if it was traced. */
    private static void warn(@Nullable Throwable trace, String message, Object... args) {
        if (!HealthWrites.TRACING) return;
        if (trace == null) {
            LOG.warn(message + " (not through setHealth)", args);
        } else {
            Object[] withTrace = Arrays.copyOf(args, args.length + 1);
            withTrace[args.length] = trace;
            LOG.warn(message + "; the write came from here:", withTrace);
        }
    }
}

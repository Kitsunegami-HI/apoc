package dev.apoc.medical.damage;

import com.mojang.logging.LogUtils;
import dev.apoc.lib.log.ViolationLog;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.downed.Downed;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

/**
 * Health changed past the damage and heal events (a mod calling {@code setHealth}, say) is found by comparing each
 * online player's health with their body's once a tick, at the end of the server tick. The difference is booked into
 * the body as a whole ({@link Body#fitTo}): a drop scales every part down by the same factor, a rise brings every part
 * that is emptier than the new health up to it, so afterwards vanilla health is what the other mod wrote (a downed
 * player's goes back to the downed health). Health set to zero by someone else is a death apoc-medical did not decide,
 * and downs the player.
 * Every reconciliation goes into the lib's {@link ViolationLog}; in development it is also logged with the call stack of
 * the write that caused it (see {@link HealthTrace}).
 */
@EventBusSubscriber(modid = ApocMedical.MODID)
public final class Reconciler {
    /** Health changed outside the damage and heal events. */
    public static final ResourceLocation GUARD = ApocMedical.id("health_reconcile");

    private static final Logger LOG = LogUtils.getLogger();

    private Reconciler() {}

    @SubscribeEvent
    static void onServerTick(ServerTickEvent.Post event) {
        for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) settle(player);
    }

    /**
     * A player gets their body as they enter a level (joining, respawning, changing dimension), so it starts from the
     * health they arrive with rather than from whatever is done to them first.
     */
    @SubscribeEvent
    static void onJoin(EntityJoinLevelEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) Bodies.of(player);
    }

    /**
     * Books any difference between the player's health and their body's into the body, and returns the body; after it
     * the two agree exactly. Also run at the start of each damage and heal, so they start from agreement.
     */
    public static Body settle(ServerPlayer player) {
        Body body = Bodies.of(player);
        Throwable trace = HealthTrace.take(player);
        float expected = body.health(), actual = player.getHealth();
        if (actual == expected) return body;
        if (Math.abs(actual - expected) <= Bodies.EPSILON || player.isRemoved()) {
            Bodies.apply(player, body);
            return body;
        }
        if (actual <= 0) Downed.enter(player, body, player.damageSources().generic());
        else body.fitTo(actual);
        Bodies.apply(player, body);
        String who = player.getScoreboardName();
        ViolationLog.record(GUARD, "{}: health went from {} to {} outside the damage and heal events; booked into the body", who, expected, actual);
        if (trace != null) {
            LOG.warn("Health of {} went from {} to {} outside apoc-medical's damage and heal events; the write came from here:", who, expected, actual, trace);
        } else if (HealthTrace.ENABLED) {
            LOG.warn("Health of {} went from {} to {} outside apoc-medical's damage and heal events, not through setHealth", who, expected, actual);
        }
        return body;
    }
}

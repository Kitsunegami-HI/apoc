package dev.apoc.medical.damage;

import com.mojang.logging.LogUtils;
import dev.apoc.lib.log.ViolationLog;
import dev.apoc.medical.Subsystem;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import java.util.Arrays;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.fml.loading.FMLEnvironment;
import org.slf4j.Logger;

/**
 * Every write to a player's health, as the mixin on {@code LivingEntity#setHealth} sees it before it lands.
 *
 * <ul>
 *   <li><b>Guard</b> (always): a write that is not a number, or that would kill a player whose body is still alive, is
 *       refused there and then, so it never reaches a client (a client shown 0 health opens the death screen, and the
 *       server could not take that back). A refused killing write is a death apoc-medical did not decide: the next
 *       reconciliation downs the player.</li>
 *   <li><b>Trace</b> (development only): any other write apoc-medical neither made nor expected keeps its call stack
 *       until the next reconciliation, which logs it with the change it caused. That is how the third-party damage
 *       compatibility table gets filled in (design doc, testing).</li>
 * </ul>
 */
public final class HealthWrites {
    /** Call stacks are kept in a development environment only. */
    public static final boolean TRACING = !FMLEnvironment.production;

    private static final Logger LOG = LogUtils.getLogger();
    private static final Map<ServerPlayer, Throwable> TRACES = new WeakHashMap<>();
    private static final Set<ServerPlayer> REFUSED_DEATHS = Collections.newSetFromMap(new WeakHashMap<>());
    private static int medicalWriting;

    private HealthWrites() {}

    /** From the mixin, before {@code entity.setHealth(value)}: whether to refuse the write. */
    public static boolean refuse(LivingEntity entity, float value) {
        if (medicalWriting > 0 || !(entity instanceof ServerPlayer player) || player.connection == null) return false;
        Body body = Bodies.peek(player);
        if (body == null) return false;
        if (!Float.isFinite(value)) {
            ViolationLog.record(Reconciler.GUARD, "{}: refused setHealth({})", player.getScoreboardName(), value);
            Throwable trace = trace(player, value, Bodies.expected(body));
            if (trace != null) LOG.warn("Refused setHealth({}) on {}; it came from here:", value, player.getScoreboardName(), trace);
            return true;
        }
        if (value <= 0 && !body.dead() && Subsystem.DOWNED.on()) {
            REFUSED_DEATHS.add(player);
            keep(player, trace(player, value, Bodies.expected(body)));
            return true;
        }
        float expected = Bodies.expected(body);
        if (TRACING && !Float.isNaN(expected) && Math.abs(Mth.clamp(value, 0, player.getMaxHealth()) - expected) > Bodies.EPSILON) {
            keep(player, trace(player, value, expected));
        }
        return false;
    }

    /** Runs {@code write}, a health write of apoc-medical's own, past the guard and the trace. */
    public static void asMedical(Runnable write) {
        medicalWriting++;
        try {
            write.run();
        } finally {
            medicalWriting--;
        }
    }

    /** Whether a write that would have killed the player was refused since the last reconciliation; forgets it. */
    static boolean takeRefusedDeath(ServerPlayer player) {
        return REFUSED_DEATHS.remove(player);
    }

    /** The last unexpected write to the player's health since the last reconciliation, if traced; forgets it. */
    static @Nullable Throwable takeTrace(ServerPlayer player) {
        return TRACES.remove(player);
    }

    /** For GameTests: the trace waiting for the next reconciliation, without taking it. */
    public static @Nullable Throwable peekTrace(ServerPlayer player) {
        return TRACES.get(player);
    }

    private static void keep(ServerPlayer player, @Nullable Throwable trace) {
        if (trace != null) TRACES.put(player, trace);
    }

    private static @Nullable Throwable trace(ServerPlayer player, float value, float expected) {
        if (!TRACING) return null;
        Throwable trace = new Throwable("setHealth(" + value + ") on " + player.getScoreboardName() + ", expected " + expected);
        StackTraceElement[] stack = trace.getStackTrace();
        // Start at setHealth itself: drop this class and the mixin's handler.
        int skip = 0;
        while (skip < stack.length && !stack[skip].getMethodName().equals("setHealth")) skip++;
        if (skip < stack.length) trace.setStackTrace(Arrays.copyOfRange(stack, skip, stack.length));
        return trace;
    }
}

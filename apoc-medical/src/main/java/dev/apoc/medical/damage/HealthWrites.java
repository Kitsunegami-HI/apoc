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
import net.minecraft.world.entity.player.Player;
import net.neoforged.fml.loading.FMLEnvironment;
import org.slf4j.Logger;

/**
 * Every write to the health of a player, or of a non-player with a body, as the mixin on {@code LivingEntity#setHealth}
 * sees it before it lands.
 *
 * <ul>
 *   <li><b>Guard</b> (always): a write that is not a number, or that would kill one whose body is still alive, is
 *       refused there and then, so it never reaches a client (a client shown 0 health opens the death screen, and the
 *       server could not take that back). A refused killing write is a death apoc-medical did not decide: the next
 *       reconciliation downs them.</li>
 *   <li><b>Trace</b> (development only): any other write apoc-medical neither made nor expected keeps its call stack
 *       until the next reconciliation, which logs it with the change it caused. That is how the third-party damage
 *       compatibility table gets filled in (design doc, testing).</li>
 * </ul>
 */
public final class HealthWrites {
    /** Call stacks are kept in a development environment only. */
    public static final boolean TRACING = !FMLEnvironment.production;

    private static final Logger LOG = LogUtils.getLogger();
    private static final Map<LivingEntity, Throwable> TRACES = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Set<LivingEntity> REFUSED_DEATHS = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
    private static int medicalWriting;

    private HealthWrites() {}

    /**
     * From the mixin, before {@code entity.setHealth(value)}: whether to refuse the write. Only on the server, and only
     * for a player on the server (not one still being loaded) or a non-player with a body that is in a level (not one
     * still being loaded, nor one being built).
     */
    public static boolean refuse(LivingEntity entity, float value) {
        if (medicalWriting > 0) return false;
        if (entity instanceof ServerPlayer p ? p.connection == null
                : entity instanceof Player || entity.level().isClientSide || !entity.isAddedToLevel() || !Bodies.has(entity)) return false;
        Body body = Bodies.peek(entity);
        if (body == null) return false;
        if (!Float.isFinite(value)) {
            ViolationLog.record(Reconciler.GUARD, "{}: refused setHealth({})", Reconciler.who(entity), value);
            Throwable trace = trace(entity, value, Bodies.expected(body));
            if (trace != null) LOG.warn("Refused setHealth({}) on {}; it came from here:", value, Reconciler.who(entity), trace);
            return true;
        }
        if (value <= 0 && !body.dead() && Subsystem.DOWNED.on()) {
            REFUSED_DEATHS.add(entity);
            keep(entity, trace(entity, value, Bodies.expected(body)));
            return true;
        }
        float expected = Bodies.expected(body);
        if (TRACING && !Float.isNaN(expected) && Math.abs(Mth.clamp(value, 0, entity.getMaxHealth()) - expected) > Bodies.EPSILON) {
            keep(entity, trace(entity, value, expected));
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

    /** Whether a write that would have killed the entity was refused since the last reconciliation; forgets it. */
    static boolean takeRefusedDeath(LivingEntity player) {
        return REFUSED_DEATHS.remove(player);
    }

    /** The last unexpected write to the entity's health since the last reconciliation, if traced; forgets it. */
    static @Nullable Throwable takeTrace(LivingEntity player) {
        return TRACES.remove(player);
    }

    /** For GameTests: the trace waiting for the next reconciliation, without taking it. */
    public static @Nullable Throwable peekTrace(ServerPlayer player) {
        return TRACES.get(player);
    }

    private static void keep(LivingEntity player, @Nullable Throwable trace) {
        if (trace != null) TRACES.put(player, trace);
    }

    private static @Nullable Throwable trace(LivingEntity player, float value, float expected) {
        if (!TRACING) return null;
        Throwable trace = new Throwable("setHealth(" + value + ") on " + Reconciler.who(player) + ", expected " + expected);
        StackTraceElement[] stack = trace.getStackTrace();
        // Start at setHealth itself: drop this class and the mixin's handler.
        int skip = 0;
        while (skip < stack.length && !stack[skip].getMethodName().equals("setHealth")) skip++;
        if (skip < stack.length) trace.setStackTrace(Arrays.copyOfRange(stack, skip, stack.length));
        return trace;
    }
}

package dev.apoc.medical.damage;

import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import java.util.Arrays;
import java.util.Map;
import java.util.WeakHashMap;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.fml.loading.FMLEnvironment;

/**
 * In development only: who set a player's health directly. The mixin on {@code LivingEntity#setHealth} reports every
 * write; one that apoc-medical neither made nor expected keeps its call stack until the next reconciliation, which logs
 * it with the drift it caused. That is how the third-party damage compatibility table gets filled in (design doc,
 * testing).
 */
public final class HealthTrace {
    /** On in a development environment, off for players. */
    public static final boolean ENABLED = !FMLEnvironment.production;

    private static final Map<ServerPlayer, Throwable> LAST = new WeakHashMap<>();
    private static int medicalWriting;

    private HealthTrace() {}

    /** From the mixin, before {@code entity.setHealth(value)}. */
    public static void onSetHealth(LivingEntity entity, float value) {
        if (!ENABLED || medicalWriting > 0 || !(entity instanceof ServerPlayer player) || player.connection == null) return;
        Body body = Bodies.peek(player);
        if (body == null) return;
        float expected = Bodies.expected(body);
        if (Float.isNaN(expected) || Math.abs(Mth.clamp(value, 0, player.getMaxHealth()) - expected) <= Bodies.EPSILON) return;
        Throwable trace = new Throwable("setHealth(" + value + ") on " + player.getScoreboardName() + ", expected " + expected);
        StackTraceElement[] stack = trace.getStackTrace();
        // Start at setHealth itself: drop this method and the mixin's handler.
        if (stack.length > 2) trace.setStackTrace(Arrays.copyOfRange(stack, 2, stack.length));
        LAST.put(player, trace);
    }

    /** Runs {@code write}, a health write of apoc-medical's own, without tracing it. */
    public static void asMedical(Runnable write) {
        medicalWriting++;
        try {
            write.run();
        } finally {
            medicalWriting--;
        }
    }

    /** The last unexpected write to the player's health since the last reconciliation, if traced; forgets it. */
    static @Nullable Throwable take(ServerPlayer player) {
        return ENABLED ? LAST.remove(player) : null;
    }

    /** For GameTests: the trace waiting for the next reconciliation, without taking it. */
    public static @Nullable Throwable peek(ServerPlayer player) {
        return LAST.get(player);
    }
}

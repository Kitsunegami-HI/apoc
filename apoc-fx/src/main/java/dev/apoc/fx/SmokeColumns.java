package dev.apoc.fx;

import dev.apoc.fx.client.smoke.SmokeColumn;
import dev.apoc.fx.net.FxPayloads;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Tall columns of coloured smoke that mark a place from hundreds of blocks away: a supply drop, a signal. Lit on the
 * server, drawn by each client with {@code apoc_fx} within {@link SmokeColumn#FAR} blocks; whoever comes within that later
 * is told then. Where it stands need not be loaded.
 *
 * <p>One burns for the ticks it was given, or until it is {@link #putOut put out}. None outlast the server: whoever keeps
 * one going lights it again when the world loads, with the time it was first lit, and it stands there full grown.
 *
 * <p>A column is a mark, not cover: it does not count for {@link Smokes#clearance}, so mobs see through it.
 */
@EventBusSubscriber(modid = ApocFx.MODID)
public final class SmokeColumns {
    /** Burns until it is put out. */
    public static final long NEVER = Long.MAX_VALUE;
    /** How far past what is drawn a client is told of one, in blocks. */
    private static final double MARGIN = 32;

    private static final class Lit {
        final int id;
        final ServerLevel level;
        final SmokeColumn column;
        final long since;
        long until;
        final Set<UUID> told = new HashSet<>();

        Lit(int id, ServerLevel level, SmokeColumn column, long since, long until) {
            this.id = id;
            this.level = level;
            this.column = column;
            this.since = since;
            this.until = until;
        }

        FxPayloads.AddColumn payload() {
            Vec3 base = column.base();
            return new FxPayloads.AddColumn(id, base.x, base.y, base.z, column.height(), column.radius(), column.color(), column.seed(), since, until);
        }

        /** Tells whoever is near enough and has not been told. */
        void tell() {
            FxPayloads.AddColumn payload = null;
            for (ServerPlayer player : level.players()) {
                if (told.contains(player.getUUID()) || column.across(player.position()) > SmokeColumn.FAR + MARGIN) continue;
                if (payload == null) payload = payload();
                if (FxPayloads.sendTo(List.of(player), payload) > 0) told.add(player.getUUID());
            }
        }
    }

    private static final Int2ObjectMap<Lit> LIT = new Int2ObjectOpenHashMap<>();
    private static int last;

    private SmokeColumns() {}

    /** Lights one now that burns until it is {@link #putOut put out}. Returns its handle, or 0 if it cannot be drawn. */
    public static int light(ServerLevel level, Vec3 base, float height, float radius, int color) {
        long now = level.getGameTime();
        return light(level, base, height, radius, color, now, NEVER);
    }

    /**
     * Lights one that burns from the game time {@code since} (in the past, for one that was burning before the world was
     * loaded) until the game time {@code until} ({@link #NEVER}: until it is {@link #putOut put out}). Returns its handle,
     * or 0 if it cannot be drawn: numbers out of {@link SmokeColumn}'s bounds, or over already.
     */
    public static int light(ServerLevel level, Vec3 base, float height, float radius, int color, long since, long until) {
        SmokeColumn column = new SmokeColumn(base, height, radius, color & 0xFFFFFF, level.random.nextFloat() * 100);
        if (!column.sound() || until <= since || until <= level.getGameTime()) return 0;
        do last = last == Integer.MAX_VALUE ? 1 : last + 1;
        while (LIT.containsKey(last));
        Lit lit = new Lit(last, level, column, since, until);
        LIT.put(lit.id, lit);
        lit.tell();
        return lit.id;
    }

    /** Puts one out: it comes off the ground and drifts away. Returns whether it was burning. */
    public static boolean putOut(int id) {
        Lit lit = LIT.get(id);
        if (lit == null || !burning(id)) return false;
        lit.until = lit.level.getGameTime();
        FxPayloads.EndColumn payload = new FxPayloads.EndColumn(id, lit.until);
        for (ServerPlayer player : lit.level.players()) {
            if (lit.told.contains(player.getUUID())) FxPayloads.sendTo(List.of(player), payload);
        }
        return true;
    }

    /** Whether one is still burning (not put out, its time not over). */
    public static boolean burning(int id) {
        Lit lit = LIT.get(id);
        return lit != null && lit.level.getGameTime() < lit.until;
    }

    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        if (LIT.isEmpty()) return;
        // The clients work out by themselves when one is over: nothing is sent then.
        LIT.values().removeIf(lit -> lit.level.getGameTime() - lit.until >= SmokeColumn.END_TICKS);
        LIT.values().forEach(Lit::tell);
    }

    @SubscribeEvent
    static void changedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        forget(event.getEntity().getUUID());
    }

    @SubscribeEvent
    static void respawned(PlayerEvent.PlayerRespawnEvent event) {
        forget(event.getEntity().getUUID());
    }

    @SubscribeEvent
    static void loggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        forget(event.getEntity().getUUID());
    }

    /** Their client has dropped what it was told: it is told again. */
    private static void forget(UUID player) {
        LIT.values().forEach(lit -> lit.told.remove(player));
    }

    @SubscribeEvent
    static void unload(LevelEvent.Unload event) {
        LIT.values().removeIf(lit -> lit.level == event.getLevel());
    }

    @SubscribeEvent
    static void stopped(ServerStoppedEvent event) {
        LIT.clear();
    }
}

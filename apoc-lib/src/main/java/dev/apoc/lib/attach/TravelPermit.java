package dev.apoc.lib.attach;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

/**
 * Leave for one entity to change dimension, once, before a deadline. apoc-ark's dimension gate (in the pack: every
 * dimension change) lets through only what holds a permit and spends it; whoever moves a player on purpose (a landing
 * pod, an extraction, the trip home) grants one just before. Server side only.
 *
 * @param to        the dimension it may go to
 * @param expiresAt the overworld game time after which it no longer counts
 * @param issuer    who granted it (such as {@code apoc_ark:landing_pod}), for logs
 */
public record TravelPermit(ResourceKey<Level> to, long expiresAt, ResourceLocation issuer) {
    public static final Codec<TravelPermit> CODEC = RecordCodecBuilder.create(i -> i.group(
            Level.RESOURCE_KEY_CODEC.fieldOf("to").forGetter(TravelPermit::to),
            Codec.LONG.fieldOf("expires_at").forGetter(TravelPermit::expiresAt),
            ResourceLocation.CODEC.fieldOf("issuer").forGetter(TravelPermit::issuer)
    ).apply(i, TravelPermit::new));

    /** Grants {@code entity} one trip to {@code to} within {@code ticks}; replaces an earlier permit to the same place. */
    public static void grant(Entity entity, ResourceKey<Level> to, int ticks, ResourceLocation issuer) {
        long now = now(entity);
        List<TravelPermit> permits = new ArrayList<>(entity.getData(ApocAttachments.TRAVEL_PERMITS));
        permits.removeIf(p -> p.to.equals(to) || p.expiresAt < now);
        permits.add(new TravelPermit(to, now + ticks, issuer));
        entity.setData(ApocAttachments.TRAVEL_PERMITS, List.copyOf(permits));
    }

    /** Whether {@code entity} holds a live permit to {@code to}. */
    public static boolean holds(Entity entity, ResourceKey<Level> to) {
        long now = now(entity);
        return entity.getData(ApocAttachments.TRAVEL_PERMITS).stream().anyMatch(p -> p.to.equals(to) && p.expiresAt >= now);
    }

    /** Spends {@code entity}'s permit to {@code to}, if it holds a live one; expired permits are dropped as well. */
    public static Optional<TravelPermit> consume(Entity entity, ResourceKey<Level> to) {
        if (!entity.hasData(ApocAttachments.TRAVEL_PERMITS)) return Optional.empty();
        long now = now(entity);
        List<TravelPermit> permits = new ArrayList<>(entity.getData(ApocAttachments.TRAVEL_PERMITS));
        Optional<TravelPermit> used = permits.stream().filter(p -> p.to.equals(to) && p.expiresAt >= now).findFirst();
        permits.removeIf(p -> p.expiresAt < now || used.map(u -> u == p).orElse(false));
        entity.setData(ApocAttachments.TRAVEL_PERMITS, List.copyOf(permits));
        return used;
    }

    private static long now(Entity entity) {
        MinecraftServer server = entity.getServer();
        if (server == null) throw new IllegalStateException("travel permits are server side only");
        return server.overworld().getGameTime();
    }
}

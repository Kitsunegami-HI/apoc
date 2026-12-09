package dev.apoc.raid.director;

import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.disaster.Disasters;
import dev.apoc.raid.noise.PlayerSide;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Noise heat: the player-side noises posted as {@link NoiseEvent}, kept as hot spots that halve every 45 seconds
 * (design doc: noise and looting). The director's budget rises with the heat around a cluster, and its spawns lean
 * towards the hottest spot. Only the server thread touches it; it lives in memory and starts cold with the server.
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public final class NoiseHeat {
    /** 45 seconds. */
    public static final double HALF_LIFE_TICKS = 900;
    /** Noises this close together heat one spot. */
    static final double MERGE_DISTANCE = 8;
    static final int MAX_SPOTS = 64;
    static final double MAX_HEAT = 256;

    private record Spot(Vec3 pos, double loudness, long tick) {
        double heat(long now) {
            return decayed(loudness, now - tick);
        }
    }

    private static final Map<ResourceKey<Level>, List<Spot>> SPOTS = new HashMap<>();

    private NoiseHeat() {}

    /** What {@code heat} has cooled to after {@code ticks}. */
    public static double decayed(double heat, long ticks) {
        return ticks <= 0 ? heat : heat * Math.pow(0.5, ticks / HALF_LIFE_TICKS);
    }

    /**
     * Monsters' own sounds do not count, whoever posts them: a noise with a source must come from the players' side. In a
     * disaster's wind (an ash storm) it carries less far.
     */
    @SubscribeEvent
    static void onNoise(NoiseEvent event) {
        if (event.source() != null && !PlayerSide.is(event.source())) return;
        double loudness = event.loudness() * Disasters.noiseFactor(event.level(), event.pos().x, event.pos().z);
        add(event.level().dimension(), event.pos(), loudness, event.level().getServer().getTickCount());
    }

    /** A noise as loud as {@code loudness} (blocks it carries) at {@code pos}, at server tick {@code now}. */
    public static void add(ResourceKey<Level> dimension, Vec3 pos, double loudness, long now) {
        if (loudness <= 0) return;
        List<Spot> spots = SPOTS.computeIfAbsent(dimension, d -> new ArrayList<>());
        spots.removeIf(s -> s.heat(now) < 1);
        for (int i = 0; i < spots.size(); i++) {
            Spot s = spots.get(i);
            if (s.pos().distanceToSqr(pos) <= MERGE_DISTANCE * MERGE_DISTANCE) {
                spots.set(i, new Spot(pos, Math.min(s.heat(now) + loudness, MAX_HEAT), now));
                return;
            }
        }
        spots.add(new Spot(pos, Math.min(loudness, MAX_HEAT), now));
        if (spots.size() > MAX_SPOTS) spots.remove(spots.stream().min(Comparator.comparingDouble(s -> s.heat(now))).orElseThrow());
    }

    /** The heat of the spots within {@code radius} of {@code pos}, added up. */
    public static double heatNear(ResourceKey<Level> dimension, Vec3 pos, double radius, long now) {
        double sum = 0;
        for (Spot s : SPOTS.getOrDefault(dimension, List.of())) {
            if (s.pos().distanceToSqr(pos) <= radius * radius) sum += s.heat(now);
        }
        return sum;
    }

    /** The hottest spot within {@code radius} of {@code pos} that is still warm. */
    public static Optional<Vec3> hottestNear(ResourceKey<Level> dimension, Vec3 pos, double radius, long now) {
        return SPOTS.getOrDefault(dimension, List.of()).stream()
                .filter(s -> s.pos().distanceToSqr(pos) <= radius * radius && s.heat(now) >= 1)
                .max(Comparator.comparingDouble(s -> s.heat(now)))
                .map(Spot::pos);
    }

    public static void clear() {
        SPOTS.clear();
    }
}

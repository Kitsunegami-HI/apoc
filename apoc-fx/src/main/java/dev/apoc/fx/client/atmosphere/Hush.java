package dev.apoc.fx.client.atmosphere;

import java.util.Set;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

/**
 * Turns down what a biome plays without end, its wind: by the atmosphere's {@code hush}, and by {@link #INDOORS} under a
 * roof. By the sound itself, whoever plays it: the game or a mod that took its loops over.
 */
public final class Hush {
    static final float INDOORS = 0.8f;
    private static @Nullable Level level;
    private static Set<ResourceLocation> loops = Set.of();

    private Hush() {}

    /** What is left of the loop, 0 to 1. */
    static float left(float hush, float indoors) {
        return (1 - hush) * (1 - INDOORS * indoors);
    }

    /** The volume of {@code sound}, {@code volume} without this. */
    public static float volume(SoundInstance sound, float volume) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !sound.isLooping()) return volume;
        if (level != mc.level) {
            level = mc.level;
            loops = level.registryAccess().registryOrThrow(Registries.BIOME).stream().flatMap(b -> b.getAmbientLoop().stream())
                    .map(s -> s.value().getLocation()).collect(Collectors.toUnmodifiableSet());
        }
        if (!loops.contains(sound.getLocation())) return volume;
        // Where there is no sky, a place without its light is no room.
        return volume * left(AtmosphereClient.mixed().hush, level.dimensionType().hasSkyLight() ? AtmosphereClient.hazeIndoor(1) : 0);
    }
}

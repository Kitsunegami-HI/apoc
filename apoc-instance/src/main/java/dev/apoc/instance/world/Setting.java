package dev.apoc.instance.world;

import com.mojang.serialization.Codec;
import dev.apoc.instance.ApocInstance;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.Level;

/**
 * The dimensions instances stand in ({@code data/apoc_instance/dimension}). Vanilla's time and weather are one for the
 * whole server, so each has an hour of its own that never moves, and no weather.
 */
public enum Setting implements StringRepresentable {
    /** Under the sky, at dusk. */
    OPEN_AIR("open_air"),
    /** No sky at all: black where no lamp is, and quicker to light. */
    INDOORS("indoors"),
    /** Under the stars, in the middle of the night, on a level that goes on for ever: where the last tram goes. */
    DREAM("dream");

    public static final Codec<Setting> CODEC = StringRepresentable.fromEnum(Setting::values);

    private final String name;
    private final ResourceKey<Level> dimension;

    Setting(String name) {
        this.name = name;
        this.dimension = ResourceKey.create(Registries.DIMENSION, ApocInstance.id(name));
    }

    /** As it is saved; the first for one there is none of. */
    public static Setting named(String name) {
        for (Setting setting : values()) if (setting.name.equals(name)) return setting;
        return OPEN_AIR;
    }

    public ResourceKey<Level> dimension() {
        return dimension;
    }

    /** Which of them {@code level} is, if any. */
    public static Optional<Setting> of(Level level) {
        for (Setting setting : values()) if (setting.dimension == level.dimension()) return Optional.of(setting);
        return Optional.empty();
    }

    /** Its level; null if a data pack has put something else in its place. */
    public @Nullable ServerLevel level(MinecraftServer server) {
        ServerLevel level = server.getLevel(dimension);
        return level != null && level.getChunkSource().getGenerator() instanceof PlotGenerator ? level : null;
    }

    public Component label() {
        return Component.translatable("apoc_instance.setting." + name);
    }

    @Override
    public String getSerializedName() {
        return name;
    }
}

package dev.apoc.anomaly.relic;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import dev.apoc.anomaly.ApocAnomaly;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.registries.RegistryBuilder;

/**
 * A kind of thing relics do: a record of its settings, read from {@link Relic}'s data ({@code effect}, with its
 * {@code type}), so nothing of what is going on may be kept in it. All of it on the server.
 *
 * <p>One that works on somebody has {@link #begin}, {@link #second} and {@link #end}: they are called for each it works on,
 * once however many such relics there are. One that works on the place has {@link #source}, for each relic there is. What
 * neither fits (a noise made quieter as it is made) asks {@link Relics#working} from an event.
 */
public interface RelicEffect {
    ResourceKey<Registry<MapCodec<? extends RelicEffect>>> TYPE = ResourceKey.createRegistryKey(ApocAnomaly.id("relic_effect_type"));
    Registry<MapCodec<? extends RelicEffect>> TYPES = new RegistryBuilder<>(TYPE).sync(false).create();
    Codec<RelicEffect> CODEC = Codec.lazyInitialized(() -> TYPES.byNameCodec().dispatch(RelicEffect::codec, c -> c));

    /** Its type, as registered in {@link #TYPES}. */
    MapCodec<? extends RelicEffect> codec();

    /** {@code who} comes under it; {@code name} is this working's own, for what has to be named (an attribute's modifier). */
    default void begin(LivingEntity who, ResourceLocation name) {}

    /** Each second {@code who} is under it, from the first. */
    default void second(LivingEntity who, Relics.Source source) {}

    /** {@code who} is no longer under it; not called for one who has died or left. */
    default void end(LivingEntity who, ResourceLocation name) {}

    /** Each second, for each relic where it has to be. */
    default void source(ServerLevel level, Relics.Source source, Relic.Working working) {}
}

package dev.apoc.anomaly.field;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import dev.apoc.anomaly.ApocAnomaly;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.registries.RegistryBuilder;

/**
 * What a kind of anomaly does. A record of its own settings, read from the kind's file ({@code behaviour}, with its
 * {@code type}), one for every anomaly of the kind: what one of them has to remember goes in {@link AnomalyEntity#memory}.
 * How it looks is another matter: {@code client.AnomalyLook}, for the same type.
 *
 * <p>An anomaly is calm until something in it sets it off ({@link #within}); it then goes on for {@code discharge} ticks
 * ({@link #discharging}), is over ({@link #over}), and is spent for {@code recover} ticks, when nothing in it matters to
 * it. All of it on the server, and only while a player is about ({@link AnomalyEntity#WATCHED}).
 */
public interface Behaviour {
    ResourceKey<Registry<MapCodec<? extends Behaviour>>> TYPE = ResourceKey.createRegistryKey(ApocAnomaly.id("behaviour_type"));
    Registry<MapCodec<? extends Behaviour>> TYPES = new RegistryBuilder<>(TYPE).create();
    Codec<Behaviour> CODEC = Codec.lazyInitialized(() -> TYPES.byNameCodec().dispatch(Behaviour::codec, c -> c));

    /** Its type, as registered in {@link #TYPES}. */
    MapCodec<? extends Behaviour> codec();

    /** The name its type is registered by. */
    default ResourceLocation type() {
        return TYPES.getKey(codec());
    }

    /**
     * Each tick it is calm with something in it: {@code inside}, at least one, all that an anomaly feels
     * ({@link AnomalyEntity#feels}). Whether that sets it off.
     */
    default boolean within(AnomalyEntity self, ServerLevel level, List<Entity> inside) {
        return false;
    }

    /** Each tick it goes on for, {@code tick} from 0. */
    default void discharging(AnomalyEntity self, ServerLevel level, int tick) {}

    /** It has gone off, and is spent from now on. */
    default void over(AnomalyEntity self, ServerLevel level) {}

    /**
     * Where it is at game time {@code time}, for one that moves; null for one that does not. Asked on both sides, each
     * tick, so it has to be the same on both: of nothing but the time, its placement and where it was put
     * ({@link AnomalyEntity#home}).
     */
    default @Nullable Vec3 at(AnomalyEntity self, long time) {
        return null;
    }

    /** Each tick, whatever it is doing, before the others. */
    default void tick(AnomalyEntity self, ServerLevel level) {}

    /** Each tick on a client that has it; for what a player's own client has to do to its player (which moves itself). */
    default void clientTick(AnomalyEntity self) {}

    /**
     * Whether what one remembers ({@link AnomalyEntity#memory}) outlasts its going off, for one that has to know who is in
     * it all along. Without, it is forgotten once that is over.
     */
    default boolean remembers() {
        return false;
    }

    /** Whether companions keep out of it ({@code mixin.WalkNodeEvaluatorMixin}): one that harms. */
    default boolean harms() {
        return true;
    }
}

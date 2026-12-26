package dev.apoc.instance;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.data.Condition;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;

/**
 * One way into an instance; it may have several, or none, and then something else opens it. The way in only says from where:
 * the screen, the squad and the rest are the same for all.
 */
public sealed interface Entrance {
    Codec<Entrance> CODEC = Codec.STRING.validate(type -> Types.BY_NAME.containsKey(type)
                    ? com.mojang.serialization.DataResult.success(type)
                    : com.mojang.serialization.DataResult.error(() -> "no way in is called \"" + type + "\"; there are " + Types.BY_NAME.keySet()))
            .dispatch(Entrance::type, Types.BY_NAME::get);

    String type();

    /** {@code ferry}: on the ark's ferry desk, beside the camp and the safehouses. */
    record Ferry() implements Entrance {
        static final MapCodec<Ferry> CODEC = MapCodec.unit(new Ferry());

        @Override
        public String type() {
            return "ferry";
        }
    }

    /**
     * {@code place}: at a building in the world.
     *
     * @param building the structure, such as {@code apoc_facility:bunker}
     * @param at       the marker in it that is the door
     */
    record Place(ResourceLocation building, String at) implements Entrance {
        static final MapCodec<Place> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                ResourceLocation.CODEC.fieldOf("building").forGetter(Place::building),
                Codec.STRING.fieldOf("at").forGetter(Place::at)
        ).apply(i, Place::new));

        @Override
        public String type() {
            return "place";
        }
    }

    /**
     * {@code npc}: by someone who knows of it.
     *
     * @param who      the trader or their faction
     * @param requires all of which have to hold for whoever asks
     */
    record Npc(ResourceLocation who, List<Condition> requires) implements Entrance {
        static final MapCodec<Npc> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                ResourceLocation.CODEC.fieldOf("who").forGetter(Npc::who),
                Condition.CODEC.listOf().optionalFieldOf("requires", List.of()).forGetter(Npc::requires)
        ).apply(i, Npc::new));

        @Override
        public String type() {
            return "npc";
        }
    }

    final class Types {
        private static final Map<String, MapCodec<? extends Entrance>> BY_NAME = Map.of("ferry", Ferry.CODEC, "place", Place.CODEC, "npc", Npc.CODEC);

        private Types() {}
    }
}

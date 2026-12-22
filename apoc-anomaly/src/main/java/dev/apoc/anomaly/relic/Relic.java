package dev.apoc.anomaly.relic;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.anomaly.ApocAnomaly;
import java.util.List;
import java.util.Set;
import net.minecraft.core.registries.Registries;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.registries.datamaps.DataMapType;

/**
 * What a relic does, for good and ill: the data map {@code data/<namespace>/data_maps/item/relic.json}
 * ({@code apoc_anomaly:relic}, sent to clients), by item. An item with one is a relic; {@link Relics} has it work.
 */
public record Relic(List<Working> does) {
    /** Where a relic is. */
    public enum Where implements StringRepresentable {
        /** In either hand of a player or a companion. */
        HELD("held"),
        /** Anywhere on a player or a companion: in a hand, the inventory, the rig or the backpack they wear. */
        CARRIED("carried"),
        /** On its own: dropped, or where it was found. */
        LYING("lying");

        public static final Codec<Where> CODEC = StringRepresentable.fromEnum(Where::values);
        private final String name;

        Where(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    /** Whom it works on. */
    public enum Whom implements StringRepresentable {
        /** Whoever has it. */
        HOLDER("holder"),
        /** Everyone living within its radius, who has it too. */
        ALL("all"),
        /** The same, but not who has it. */
        OTHERS("others"),
        /** Players and their companions within it, who has it too. */
        PEOPLE("people"),
        /** Players and their companions within it, but not who has it. */
        OTHER_PEOPLE("other_people"),
        /** All others within it: the infected, bandits, animals. */
        CREATURES("creatures");

        public static final Codec<Whom> CODEC = StringRepresentable.fromEnum(Whom::values);
        private final String name;

        Whom(String name) {
            this.name = name;
        }

        boolean is(LivingEntity who, Entity at) {
            boolean people = who instanceof Player || who.getType().is(dev.apoc.anomaly.AnomalyTags.WARY);
            return switch (this) {
                case HOLDER -> who == at;
                case ALL -> true;
                case OTHERS -> who != at;
                case PEOPLE -> people;
                case OTHER_PEOPLE -> people && who != at;
                case CREATURES -> !people;
            };
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    /**
     * One thing it does.
     *
     * @param when   where it has to be for that; of several, any
     * @param whom   on whom
     * @param radius how near they have to be, in blocks; does not matter to {@link Whom#HOLDER}
     * @param effect what
     */
    public record Working(Set<Where> when, Whom whom, float radius, RelicEffect effect) {
        private static final Codec<Set<Where>> ANY = Codec.withAlternative(Where.CODEC.listOf(), Where.CODEC, List::of).xmap(Set::copyOf, List::copyOf);
        public static final Codec<Working> CODEC = RecordCodecBuilder.create(i -> i.group(
                ANY.fieldOf("when").forGetter(Working::when),
                Whom.CODEC.optionalFieldOf("whom", Whom.HOLDER).forGetter(Working::whom),
                Codec.floatRange(0, 64).optionalFieldOf("radius", 0f).forGetter(Working::radius),
                RelicEffect.CODEC.fieldOf("effect").forGetter(Working::effect)
        ).apply(i, Working::new));
    }

    public static final Codec<Relic> CODEC = Working.CODEC.listOf().fieldOf("does").codec().xmap(Relic::new, Relic::does);
    public static final DataMapType<Item, Relic> MAP = DataMapType.builder(ApocAnomaly.id("relic"), Registries.ITEM, CODEC).synced(CODEC, true).build();
}

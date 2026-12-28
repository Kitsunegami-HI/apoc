package dev.apoc.medical.injury;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.data.ApocRegistries;
import dev.apoc.lib.data.Condition;
import dev.apoc.lib.service.CompanionQuery;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.drug.Drugs;
import java.util.Optional;
import java.util.stream.Stream;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

/** What data that goes by the lib's {@link Condition}s (a story of apoc-instance's, a commission) can ask of a player's body. */
public final class InjuryConditions {
    private static final DeferredRegister<MapCodec<? extends Condition>> TYPES = DeferredRegister.create(ApocRegistries.CONDITION_TYPE, ApocMedical.MODID);

    static {
        TYPES.register("injured", () -> Injured.CODEC);
        TYPES.register("bleeding", () -> Losing.CODEC);
        TYPES.register("disabled", () -> Disabled.CODEC);
    }

    private InjuryConditions() {}

    public static void register(IEventBus modBus) {
        TYPES.register(modBus);
    }

    /**
     * {@code apoc_medical:injured}: the player has the injury, on {@code part} or on any, and it has not been treated: a
     * splinted fracture does not count.
     *
     * @param companion not he, but any of his companions who are where he is
     */
    public record Injured(ResourceLocation injury, Optional<Part> part, boolean companion) implements Condition {
        static final MapCodec<Injured> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                ResourceLocation.CODEC.fieldOf("injury").forGetter(Injured::injury),
                Injury.PART.optionalFieldOf("part").forGetter(Injured::part),
                Codec.BOOL.optionalFieldOf("companion", false).forGetter(Injured::companion)
        ).apply(i, Injured::new));

        @Override
        public MapCodec<Injured> codec() {
            return CODEC;
        }

        @Override
        public boolean test(ServerPlayer player) {
            if (!companion) return test(Bodies.of(player));
            return CompanionQuery.get().companionsOf(player.getUUID()).stream().map(player.serverLevel()::getEntity)
                    .anyMatch(one -> one instanceof LivingEntity her && Bodies.has(her) && test(Bodies.of(her)));
        }

        private boolean test(Body body) {
            return Stream.of(Part.ALL).filter(on -> part.isEmpty() || part.get() == on).map(on -> body.wounds(on).get(injury)).anyMatch(wound -> wound != null && !wound.treated());
        }
    }

    /** {@code apoc_medical:disabled}: a part of the player's is at zero, {@code part} or any: only surgery brings it back. A limb that is off counts too. */
    public record Disabled(Optional<Part> part) implements Condition {
        static final MapCodec<Disabled> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Injury.PART.optionalFieldOf("part").forGetter(Disabled::part)
        ).apply(i, Disabled::new));

        @Override
        public MapCodec<Disabled> codec() {
            return CODEC;
        }

        @Override
        public boolean test(ServerPlayer player) {
            Body body = Bodies.of(player);
            return Stream.of(Part.ALL).filter(on -> part.isEmpty() || part.get() == on).anyMatch(body::disabled);
        }
    }

    /** {@code apoc_medical:bleeding}: the player loses blood now: a wound of theirs bleeds, and no tourniquet or drug holds all of it back. */
    public record Losing() implements Condition {
        static final MapCodec<Losing> CODEC = MapCodec.unit(new Losing());

        @Override
        public MapCodec<Losing> codec() {
            return CODEC;
        }

        @Override
        public boolean test(ServerPlayer player) {
            Body body = Bodies.of(player);
            return Stream.of(Part.ALL).anyMatch(part -> Injuries.bleed(body, part, Drugs.bleedFactor(body, part)) > 0);
        }
    }
}

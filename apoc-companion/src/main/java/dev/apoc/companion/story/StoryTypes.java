package dev.apoc.companion.story;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.hub.Duty;
import dev.apoc.companion.recruit.Hires;
import dev.apoc.companion.speech.Speech;
import dev.apoc.lib.data.ApocRegistries;
import dev.apoc.lib.data.Condition;
import dev.apoc.lib.data.Reward;
import dev.apoc.lib.service.CompanionQuery;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * What a story written as data (apoc-instance's; docs/instance-content.md), or anything else that goes by the lib's
 * {@link Condition}s and {@link Reward}s, can ask of a player's companion and have her do. {@code who} is her character's
 * id, such as {@code apoc_companion:kotoba}: a player has one of each at most.
 */
public final class StoryTypes {
    private static final DeferredRegister<MapCodec<? extends Condition>> CONDITIONS = DeferredRegister.create(ApocRegistries.CONDITION_TYPE, ApocCompanion.MODID);
    private static final DeferredRegister<MapCodec<? extends Reward>> REWARDS = DeferredRegister.create(ApocRegistries.REWARD_TYPE, ApocCompanion.MODID);

    static {
        CONDITIONS.register("companion", () -> With.CODEC);
        REWARDS.register("say", () -> Say.CODEC);
        REWARDS.register("hands_off", () -> LeaveHim.CODEC);
    }

    private StoryTypes() {}

    public static void register(IEventBus modBus) {
        CONDITIONS.register(modBus);
        REWARDS.register(modBus);
        HandsOff.register(modBus);
    }

    /** {@code player}'s companion who is {@code who}, if she is where he is. */
    static Optional<CompanionEntity> here(ServerPlayer player, ResourceLocation who) {
        return Hires.of(player.server).companionsOf(player.getUUID()).stream().map(player.serverLevel()::getEntity).filter(CompanionEntity.class::isInstance)
                .map(CompanionEntity.class::cast).filter(her -> her.isAlive() && her.character().equals(who)).findFirst();
    }

    /**
     * {@code apoc_companion:companion}: {@code who} is the player's companion, wherever she is. With any of the rest she has
     * to be in the same dimension as well, and as it says:
     *
     * @param up      true: on her feet, false: down, out cold or waiting to be rescued
     * @param within  no further from him than so many blocks
     * @param follows true: she follows him, false: he has told her to stay somewhere
     */
    public record With(ResourceLocation who, Optional<Boolean> up, Optional<Double> within, Optional<Boolean> follows) implements Condition {
        static final MapCodec<With> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                ResourceLocation.CODEC.fieldOf("who").forGetter(With::who),
                Codec.BOOL.optionalFieldOf("up").forGetter(With::up),
                Codec.doubleRange(0.5, 512).optionalFieldOf("within").forGetter(With::within),
                Codec.BOOL.optionalFieldOf("follows").forGetter(With::follows)
        ).apply(i, With::new));

        @Override
        public MapCodec<With> codec() {
            return CODEC;
        }

        @Override
        public boolean test(ServerPlayer player) {
            if (up.isEmpty() && within.isEmpty() && follows.isEmpty()) return Hires.of(player.server).has(player.getUUID(), who.getPath());
            return here(player, who).filter(her -> up.isEmpty() || up.get() == Duty.canAct(her))
                    .filter(her -> within.isEmpty() || her.closerThan(player, within.get()))
                    .filter(her -> follows.isEmpty() || follows.get() == CompanionQuery.get().follows(her.getUUID())).isPresent();
        }
    }

    /**
     * {@code apoc_companion:say}: the player's companion {@code who} says a line, as a subtitle to his squad near her, at once,
     * whatever she or another was saying. Nothing if she is not there or not on her feet.
     *
     * @param line    its translation key
     * @param seconds how long it stands there
     */
    public record Say(ResourceLocation who, String line, float seconds) implements Reward {
        static final MapCodec<Say> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                ResourceLocation.CODEC.fieldOf("who").forGetter(Say::who),
                Codec.STRING.fieldOf("line").forGetter(Say::line),
                Codec.floatRange(0.5F, 60).optionalFieldOf("seconds", 4F).forGetter(Say::seconds)
        ).apply(i, Say::new));

        @Override
        public MapCodec<Say> codec() {
            return CODEC;
        }

        @Override
        public void grant(ServerPlayer player) {
            here(player, who).filter(Duty::canAct).ifPresent(her -> Speech.tell(her, line, Math.round(seconds * 20)));
        }
    }

    /**
     * {@code apoc_companion:hands_off}: his companions do not treat the player's wounds from now on ({@link HandsOff}), so that
     * he does it himself; with {@code on} false they do again. Over in any case once he is in another dimension. Down, he is
     * helped up all the same.
     */
    public record LeaveHim(boolean on) implements Reward {
        static final MapCodec<LeaveHim> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.BOOL.fieldOf("on").forGetter(LeaveHim::on)
        ).apply(i, LeaveHim::new));

        @Override
        public MapCodec<LeaveHim> codec() {
            return CODEC;
        }

        @Override
        public void grant(ServerPlayer player) {
            HandsOff.set(player, on);
        }
    }
}

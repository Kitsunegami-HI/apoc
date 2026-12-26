package dev.apoc.companion.story;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.Carried;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.brain.Guns;
import dev.apoc.companion.hub.Duty;
import dev.apoc.companion.recruit.Hires;
import dev.apoc.companion.speech.Speech;
import dev.apoc.companion.squad.Squads;
import dev.apoc.gear.Gear;
import dev.apoc.gear.GearSlot;
import dev.apoc.lib.data.ApocRegistries;
import dev.apoc.lib.data.Condition;
import dev.apoc.lib.data.Reward;
import dev.apoc.lib.service.CompanionQuery;
import java.util.List;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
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
        REWARDS.register("give", () -> Give.CODEC);
        REWARDS.register("follow", () -> Follow.CODEC);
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
     * {@code apoc_companion:companion}: {@code who} is the player's companion, wherever she is. With any of the rest but
     * {@code on_duty} she has to be in the same dimension as well, and as it says:
     *
     * @param up      true: on her feet, false: down, out cold or waiting to be rescued
     * @param within  no further from him than so many blocks
     * @param follows true: she follows him, false: he has told her to stay somewhere
     * @param onDuty  true: she is in his squad's ranks, by his switch and well; false: she is not. Wherever she is: also while
     *                she is in no world, for a moment after he has come back into the game, and will be at his side in the next
     */
    public record With(ResourceLocation who, Optional<Boolean> up, Optional<Double> within, Optional<Boolean> follows, Optional<Boolean> onDuty) implements Condition {
        static final MapCodec<With> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                ResourceLocation.CODEC.fieldOf("who").forGetter(With::who),
                Codec.BOOL.optionalFieldOf("up").forGetter(With::up),
                Codec.doubleRange(0.5, 512).optionalFieldOf("within").forGetter(With::within),
                Codec.BOOL.optionalFieldOf("follows").forGetter(With::follows),
                Codec.BOOL.optionalFieldOf("on_duty").forGetter(With::onDuty)
        ).apply(i, With::new));

        @Override
        public MapCodec<With> codec() {
            return CODEC;
        }

        @Override
        public boolean test(ServerPlayer player) {
            Hires hires = Hires.of(player.server);
            if (onDuty.isPresent() && hires.companionsOf(player.getUUID()).stream().flatMap(id -> hires.of(id).stream())
                    .noneMatch(hire -> hire.who().equals(who.getPath()) && hire.active() == onDuty.get())) return false;
            if (up.isEmpty() && within.isEmpty() && follows.isEmpty()) return hires.has(player.getUUID(), who.getPath());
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
     * {@code apoc_companion:give}: the player's companion {@code who} has these from now on, each where she keeps such a thing:
     * a rig or a backpack on her, if she wears none; a gun in her hand, if that is empty; the rest in the rig and the backpack,
     * and what there is no room for at her feet. Nothing if she is not there.
     */
    public record Give(ResourceLocation who, List<ItemStack> items) implements Reward {
        static final MapCodec<Give> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                ResourceLocation.CODEC.fieldOf("who").forGetter(Give::who),
                ItemStack.STRICT_CODEC.listOf().fieldOf("items").forGetter(Give::items)
        ).apply(i, Give::new));

        @Override
        public MapCodec<Give> codec() {
            return CODEC;
        }

        @Override
        public void grant(ServerPlayer player) {
            here(player, who).ifPresent(her -> items.forEach(stack -> give(her, stack.copy())));
        }

        private static void give(CompanionEntity her, ItemStack stack) {
            Gear gear = Gear.of(her);
            for (GearSlot slot : List.of(GearSlot.RIG, GearSlot.BACKPACK)) {
                if (!slot.accepts(stack) || !gear.get(slot).isEmpty()) continue;
                gear.set(slot, stack);
                return;
            }
            if (her.getMainHandItem().isEmpty() && Guns.firearm(stack) != null) {
                her.setItemInHand(InteractionHand.MAIN_HAND, stack);
                return;
            }
            ItemStack left = Carried.put(her, stack);
            if (!left.isEmpty()) her.spawnAtLocation(left);
        }
    }

    /**
     * {@code apoc_companion:follow}: the player's companion {@code who} follows him from now on, wherever he had told her to wait.
     * Nothing if she is not there.
     */
    public record Follow(ResourceLocation who) implements Reward {
        static final MapCodec<Follow> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                ResourceLocation.CODEC.fieldOf("who").forGetter(Follow::who)
        ).apply(i, Follow::new));

        @Override
        public MapCodec<Follow> codec() {
            return CODEC;
        }

        @Override
        public void grant(ServerPlayer player) {
            here(player, who).ifPresent(her -> Squads.returned(player, her.getUUID()));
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

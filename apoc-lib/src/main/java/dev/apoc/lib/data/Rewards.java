package dev.apoc.lib.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.item.ItemStack;

/** The reward types every apoc mod can count on. */
public final class Rewards {
    private Rewards() {}

    /** {@code apoc:item}: an item stack, into the inventory or dropped at the player's feet if it does not fit. */
    public record Give(ItemStack item) implements Reward {
        public static final MapCodec<Give> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                ItemStack.CODEC.fieldOf("item").forGetter(Give::item)
        ).apply(i, Give::new));

        @Override
        public MapCodec<Give> codec() {
            return CODEC;
        }

        @Override
        public void grant(ServerPlayer player) {
            ItemStack stack = item.copy();
            boolean added = player.getInventory().add(stack);
            if (!added || !stack.isEmpty()) player.drop(stack, false);
        }
    }

    /** {@code apoc:experience}: experience points. */
    public record Experience(int points) implements Reward {
        public static final MapCodec<Experience> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                ExtraCodecs.POSITIVE_INT.fieldOf("points").forGetter(Experience::points)
        ).apply(i, Experience::new));

        @Override
        public MapCodec<Experience> codec() {
            return CODEC;
        }

        @Override
        public void grant(ServerPlayer player) {
            player.giveExperiencePoints(points);
        }
    }

    /**
     * {@code apoc:function}: runs a function as the player (at their position, permission level 2, output hidden).
     * The pack's way to a reward no type covers; a function that does not exist is skipped.
     */
    public record RunFunction(ResourceLocation function) implements Reward {
        public static final MapCodec<RunFunction> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                ResourceLocation.CODEC.fieldOf("function").forGetter(RunFunction::function)
        ).apply(i, RunFunction::new));

        @Override
        public MapCodec<RunFunction> codec() {
            return CODEC;
        }

        @Override
        public void grant(ServerPlayer player) {
            MinecraftServer server = player.server;
            server.getFunctions().get(function).ifPresent(f -> server.getFunctions().execute(f,
                    player.createCommandSourceStack().withPermission(2).withSuppressedOutput()));
        }
    }

    /** {@code apoc:all}: each of several rewards, in order. */
    public record All(List<Reward> rewards) implements Reward {
        public static final MapCodec<All> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.lazyInitialized(() -> Reward.CODEC.listOf()).fieldOf("rewards").forGetter(All::rewards)
        ).apply(i, All::new));

        @Override
        public MapCodec<All> codec() {
            return CODEC;
        }

        @Override
        public void grant(ServerPlayer player) {
            for (Reward r : rewards) r.grant(player);
        }
    }
}

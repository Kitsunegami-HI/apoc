package dev.apoc.trade.commission;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.data.CodecJsonLoader;
import dev.apoc.lib.data.Conditions;
import dev.apoc.lib.data.Reward;
import java.util.Optional;
import net.minecraft.advancements.Advancement;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.fml.ModList;

/**
 * Something a faction's merchants want done: {@code data/<namespace>/apoc_trade/commission/<path>.json}.
 *
 * <pre>{@code
 * {
 *   "faction": "apoc_trade:military",
 *   "title": "Powder run",
 *   "text": "We don't sell it. We'd like to have it, though.",
 *   "task": {"type": "deliver", "ingredient": {"item": "minecraft:gunpowder"}, "count": 8, "extracted": true},
 *   "reward": {"type": "apoc_trade:money", "amount": 120},
 *   "trust": 100
 * }
 * }</pre>
 *
 * A player takes it on at a merchant of the {@code faction}, does the {@link Task}, and comes back for the
 * {@code reward} (one of the lib's, optional) and {@code trust} (added to what they traded with the faction); once each.
 * With {@code "promotes": 2} it is the way to trust level 2: offered when enough was traded for that level, which comes
 * only with it. With {@code "daily": true} it is an order: each player gets {@link Commissions#DAILY} of all of them a
 * day, at any faction's merchant.
 */
public record Commission(ResourceLocation faction, Component title, Optional<Component> text, Task task, Optional<Reward> reward,
                         long trust, int promotes, boolean daily) {
    public static final Codec<Commission> CODEC = RecordCodecBuilder.create(i -> i.group(
            ResourceLocation.CODEC.fieldOf("faction").forGetter(Commission::faction),
            ComponentSerialization.CODEC.fieldOf("title").forGetter(Commission::title),
            ComponentSerialization.CODEC.optionalFieldOf("text").forGetter(Commission::text),
            Task.CODEC.fieldOf("task").forGetter(Commission::task),
            Reward.CODEC.optionalFieldOf("reward").forGetter(Commission::reward),
            Codec.LONG.optionalFieldOf("trust", 0L).forGetter(Commission::trust),
            ExtraCodecs.POSITIVE_INT.optionalFieldOf("promotes", 0).forGetter(Commission::promotes),
            Codec.BOOL.optionalFieldOf("daily", false).forGetter(Commission::daily)
    ).apply(i, Commission::new));

    public static final CodecJsonLoader<Commission> LOADER = new CodecJsonLoader<>("apoc_trade/commission", CODEC) {};

    /** What has to be done. */
    public sealed interface Task {
        Codec<Task> CODEC = Codec.STRING.partialDispatch("type", task -> DataResult.success(task.type()), type -> switch (type) {
            case "deliver" -> DataResult.success(Deliver.CODEC);
            case "kill" -> DataResult.success(Kill.CODEC);
            case "advancement" -> DataResult.success(Advance.CODEC);
            default -> DataResult.error(() -> "no such task: " + type);
        });

        String type();

        /** How much of it there is to do. */
        int goal();

        Component describe(ServerPlayer player);
    }

    /**
     * {@code deliver}: hand items in. With {@code extracted}, only what the player extracts with counts, and is taken
     * then; without apoc-raid nobody extracts, and it is handed in like any other.
     */
    public record Deliver(Ingredient ingredient, int count, boolean extracted) implements Task {
        private static final boolean RAID = ModList.get().isLoaded("apoc_raid");
        static final MapCodec<Deliver> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Ingredient.CODEC_NONEMPTY.fieldOf("ingredient").forGetter(Deliver::ingredient),
                ExtraCodecs.POSITIVE_INT.optionalFieldOf("count", 1).forGetter(Deliver::count),
                Codec.BOOL.optionalFieldOf("extracted", false).forGetter(Deliver::extracted)
        ).apply(i, Deliver::new));

        @Override
        public String type() {
            return "deliver";
        }

        @Override
        public int goal() {
            return count;
        }

        /** Whether it is handed to the merchant, rather than taken on extraction. */
        public boolean byHand() {
            return !extracted || !RAID;
        }

        @Override
        public Component describe(ServerPlayer player) {
            ItemStack[] options = ingredient.getItems();
            Component name = options.length == 0 ? Component.literal("?") : options[0].getHoverName();
            return Component.translatable(byHand() ? "apoc_trade.commission.task.deliver" : "apoc_trade.commission.task.bring", count, name);
        }
    }

    /** {@code kill}: kill so many of an entity type ({@code minecraft:zombie}) or tag ({@code #minecraft:undead}). */
    public record Kill(ExtraCodecs.TagOrElementLocation entity, int count) implements Task {
        static final MapCodec<Kill> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                ExtraCodecs.TAG_OR_ELEMENT_ID.fieldOf("entity").forGetter(Kill::entity),
                ExtraCodecs.POSITIVE_INT.optionalFieldOf("count", 1).forGetter(Kill::count)
        ).apply(i, Kill::new));

        @Override
        public String type() {
            return "kill";
        }

        @Override
        public int goal() {
            return count;
        }

        public boolean counts(EntityType<?> type) {
            return is(type, entity);
        }

        /** Whether {@code type} is {@code which}, or tagged with it. */
        public static boolean is(EntityType<?> type, ExtraCodecs.TagOrElementLocation which) {
            return which.tag() ? type.is(TagKey.create(Registries.ENTITY_TYPE, which.id())) : EntityType.getKey(type).equals(which.id());
        }

        @Override
        public Component describe(ServerPlayer player) {
            Component name = entity.tag() ? Component.translatableWithFallback("tag.entity_type." + entity.id().toLanguageKey(), entity.toString())
                    : BuiltInRegistries.ENTITY_TYPE.get(entity.id()).getDescription();
            return Component.translatable("apoc_trade.commission.task.kill", count, name);
        }
    }

    /** {@code advancement}: have an advancement. */
    public record Advance(ResourceLocation advancement) implements Task {
        static final MapCodec<Advance> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                ResourceLocation.CODEC.fieldOf("advancement").forGetter(Advance::advancement)
        ).apply(i, Advance::new));

        @Override
        public String type() {
            return "advancement";
        }

        @Override
        public int goal() {
            return 1;
        }

        public boolean done(ServerPlayer player) {
            return new Conditions.Advancement(advancement).test(player);
        }

        @Override
        public Component describe(ServerPlayer player) {
            AdvancementHolder holder = player.server.getAdvancements().get(advancement);
            Component name = holder == null ? Component.literal(advancement.toString()) : Advancement.name(holder);
            return Component.translatable("apoc_trade.commission.task.advancement", name);
        }
    }
}

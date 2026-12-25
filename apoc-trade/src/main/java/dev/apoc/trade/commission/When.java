package dev.apoc.trade.commission;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.data.ApocRegistries;
import dev.apoc.lib.data.Condition;
import dev.apoc.lib.data.Conditions;
import dev.apoc.lib.service.GearQuery;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.compat.GunMods;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Conditions on whoever does a thing: what they wear, what they hold, whether it is dark. Lib {@link Condition}s like any
 * other, so {@code apoc:all_of}, {@code apoc:any_of} and {@code apoc:not} put them together, and they go in a goal's
 * {@code when} or anywhere else a condition does. What sets them apart: a kill counts for the whole squad, and these look
 * at the one who made it, a companion too, where the rest (trust, a region) look at the player whose commission it is.
 */
public interface When extends Condition {
    DeferredRegister<MapCodec<? extends Condition>> CONDITIONS = DeferredRegister.create(ApocRegistries.CONDITION_TYPE, ApocTrade.MODID);

    static void register(IEventBus modBus) {
        CONDITIONS.register("wearing", () -> Wearing.CODEC);
        CONDITIONS.register("holding", () -> Holding.CODEC);
        CONDITIONS.register("time", () -> Time.CODEC);
        CONDITIONS.register("done", () -> Done.CODEC);
        CONDITIONS.register(modBus);
    }

    boolean test(LivingEntity who);

    @Override
    default boolean test(ServerPlayer player) {
        return test((LivingEntity) player);
    }

    /** In a word or two, for the list of what there is to do. */
    Component describe();

    /** Whether {@code condition} holds for {@code player}'s commission, with what is done done by {@code who}. */
    static boolean holds(Condition condition, ServerPlayer player, LivingEntity who) {
        return switch (condition) {
            case Conditions.AllOf all -> all.conditions().stream().allMatch(c -> holds(c, player, who));
            case Conditions.AnyOf any -> any.conditions().stream().anyMatch(c -> holds(c, player, who));
            case Conditions.Not not -> !holds(not.condition(), player, who);
            case When when -> when.test(who);
            default -> condition.test(player);
        };
    }

    /** {@code condition} in words; nothing for a type nobody has words for: the goal's own {@code text} says it then. */
    static Optional<Component> describe(Condition condition) {
        return switch (condition) {
            case Conditions.AllOf all -> joined(all.conditions(), true);
            case Conditions.AnyOf any -> joined(any.conditions(), false);
            case Conditions.Not not -> describe(not.condition()).map(c -> Component.translatable("apoc_trade.when.not", c));
            case Conditions.Region region when !region.types().isEmpty() -> Optional.of(Component.translatable("apoc_trade.when.region",
                    GunSpec.or(region.types().stream().<Component>map(t -> Component.translatable(t.toLanguageKey("region_type"))).toList())));
            case When when -> Optional.of(when.describe());
            default -> Optional.empty();
        };
    }

    private static Optional<Component> joined(List<Condition> conditions, boolean all) {
        List<Component> parts = conditions.stream().flatMap(c -> describe(c).stream()).toList();
        return parts.isEmpty() ? Optional.empty() : Optional.of(all ? GunSpec.and(parts) : GunSpec.or(parts));
    }

    /** Whether {@link #describe(Condition)} says all of {@code condition}, and nothing wrong. */
    static boolean spoken(Condition condition) {
        return switch (condition) {
            case Conditions.AllOf all -> all.conditions().stream().allMatch(When::spoken);
            case Conditions.AnyOf any -> any.conditions().stream().allMatch(c -> spoken(c) && !several(c));
            case Conditions.Not not -> spoken(not.condition()) && !several(not.condition());
            case Conditions.Region r -> !r.types().isEmpty() && r.minTier().isEmpty() && r.maxTier().isEmpty() && r.surge().isEmpty() && r.safeZone().isEmpty();
            case Wearing wearing -> wearing.items().stream().allMatch(When::named);
            case Holding holding -> holding.item().stream().allMatch(When::named);
            case When when -> true;
            default -> false;
        };
    }

    /** Whether its words are a list of things that must all hold: after a "not" or beside an "or" that reads as something else. */
    private static boolean several(Condition condition) {
        return condition instanceof Conditions.AllOf all && all.conditions().size() > 1 || condition instanceof Wearing wearing && wearing.items().size() > 1;
    }

    /** Whether {@link #name} says what {@code ingredient} takes: one item, not a tag or several, of which it says the first. */
    static boolean named(Ingredient ingredient) {
        return !ingredient.isCustom() && ingredient.getValues().length == 1 && ingredient.getValues()[0] instanceof Ingredient.ItemValue;
    }

    /** The name of the first thing {@code ingredient} takes. */
    static Component name(Ingredient ingredient) {
        ItemStack[] options = ingredient.getItems();
        return options.length == 0 ? Component.literal("?") : GunMods.name(options[0]);
    }

    /**
     * {@code apoc_trade:wearing}: each of {@code items} is worn, as armour or in apoc-gear's slots (eyes, face, rig,
     * backpack). {@code {"type": "apoc_trade:wearing", "items": [{"item": "apoc_guns:press_helmet"}, {"tag": "minecraft:chest_armor"}]}}.
     */
    record Wearing(List<Ingredient> items) implements When {
        public static final MapCodec<Wearing> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                GunSpec.someOf(Ingredient.CODEC_NONEMPTY).fieldOf("items").forGetter(Wearing::items)
        ).apply(i, Wearing::new));

        @Override
        public MapCodec<Wearing> codec() {
            return CODEC;
        }

        @Override
        public boolean test(LivingEntity who) {
            List<ItemStack> worn = new ArrayList<>(GearQuery.get().worn(who));
            for (EquipmentSlot slot : EquipmentSlot.values()) if (slot.isArmor()) worn.add(who.getItemBySlot(slot));
            return items.stream().allMatch(item -> worn.stream().anyMatch(item));
        }

        @Override
        public Component describe() {
            return Component.translatable("apoc_trade.when.wearing", GunSpec.and(items.stream().map(When::name).toList()));
        }
    }

    /**
     * {@code apoc_trade:holding}: what is in the main hand: a {@code gun} ({@link GunSpec}) or an {@code item}.
     * {@code {"type": "apoc_trade:holding", "gun": {"id": "tacz:ak47"}}}.
     */
    record Holding(Optional<GunSpec> gun, Optional<Ingredient> item) implements When {
        public static final MapCodec<Holding> CODEC = RecordCodecBuilder.<Holding>mapCodec(i -> i.group(
                GunSpec.CODEC.optionalFieldOf("gun").forGetter(Holding::gun),
                Ingredient.CODEC_NONEMPTY.optionalFieldOf("item").forGetter(Holding::item)
        ).apply(i, Holding::new)).validate(h -> h.gun.isPresent() == h.item.isPresent()
                ? DataResult.error(() -> "holding takes a gun or an item, one of them") : DataResult.success(h));

        @Override
        public MapCodec<Holding> codec() {
            return CODEC;
        }

        @Override
        public boolean test(LivingEntity who) {
            ItemStack held = who.getMainHandItem();
            return gun.map(g -> g.test(held)).orElseGet(() -> item.orElseThrow().test(held));
        }

        @Override
        public Component describe() {
            return Component.translatable("apoc_trade.when.holding", gun.map(GunSpec::describe).orElseGet(() -> name(item.orElseThrow())));
        }
    }

    /** {@code apoc_trade:time}: it is {@code day} or {@code night} where they are. {@code {"type": "apoc_trade:time", "is": "night"}}. */
    record Time(Is is) implements When {
        enum Is implements StringRepresentable {
            DAY("day"), NIGHT("night");

            static final Codec<Is> CODEC = StringRepresentable.fromEnum(Is::values);
            private final String name;

            Is(String name) {
                this.name = name;
            }

            @Override
            public String getSerializedName() {
                return name;
            }
        }

        public static final MapCodec<Time> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Is.CODEC.fieldOf("is").forGetter(Time::is)
        ).apply(i, Time::new));

        @Override
        public MapCodec<Time> codec() {
            return CODEC;
        }

        @Override
        public boolean test(LivingEntity who) {
            // By the clock: a storm, dark as it is, is no night.
            long time = who.level().getDayTime() % 24000;
            return (time >= 13000 && time < 23000) == (is == Is.NIGHT);
        }

        @Override
        public Component describe() {
            return Component.translatable("apoc_trade.when.time." + is.name);
        }
    }

    /**
     * {@code apoc_trade:done}: the player has done a commission, at any time.
     * {@code {"type": "apoc_trade:done", "commission": "apoc_trade:military_powder"}}. Of the player, whoever acts.
     */
    record Done(ResourceLocation commission) implements Condition {
        public static final MapCodec<Done> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                ResourceLocation.CODEC.fieldOf("commission").forGetter(Done::commission)
        ).apply(i, Done::new));

        @Override
        public MapCodec<Done> codec() {
            return CODEC;
        }

        @Override
        public boolean test(ServerPlayer player) {
            return Commissions.done(player, commission);
        }
    }
}

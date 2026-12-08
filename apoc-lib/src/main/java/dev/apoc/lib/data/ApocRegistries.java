package dev.apoc.lib.data;

import com.mojang.serialization.MapCodec;
import dev.apoc.lib.ApocLib;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NewRegistryEvent;
import net.neoforged.neoforge.registries.RegistryBuilder;

/**
 * The registries the lib owns (the types of {@link Reward}, {@link Cost} and {@link Condition}; any mod may add types)
 * and the names of the data-pack registries other apoc mods own.
 */
public final class ApocRegistries {
    public static final ResourceKey<Registry<MapCodec<? extends Reward>>> REWARD_TYPE = ResourceKey.createRegistryKey(ApocLib.id("reward_type"));
    public static final ResourceKey<Registry<MapCodec<? extends Cost>>> COST_TYPE = ResourceKey.createRegistryKey(ApocLib.id("cost_type"));
    public static final ResourceKey<Registry<MapCodec<? extends Condition>>> CONDITION_TYPE = ResourceKey.createRegistryKey(ApocLib.id("condition_type"));

    public static final Registry<MapCodec<? extends Reward>> REWARD_TYPES = new RegistryBuilder<>(REWARD_TYPE).create();
    public static final Registry<MapCodec<? extends Cost>> COST_TYPES = new RegistryBuilder<>(COST_TYPE).create();
    public static final Registry<MapCodec<? extends Condition>> CONDITION_TYPES = new RegistryBuilder<>(CONDITION_TYPE).create();

    /*
     * Data-pack registries owned by one apoc mod each. The lib holds only their names, so the others can refer to an
     * entry (by key, or by tag) without the owner's classes; the owner registers the registry with its element codec.
     */
    /** Region types (city, military, sorcery workshop, frozen…): apoc-raid. */
    public static final ResourceLocation REGION_TYPES = ApocLib.id("region_type");
    /** Relics: apoc-anomaly. */
    public static final ResourceLocation RELICS = ApocLib.id("relic");
    /** Companion traits: apoc-ark. */
    public static final ResourceLocation COMPANION_TRAITS = ApocLib.id("companion_trait");

    private static final DeferredRegister<MapCodec<? extends Reward>> REWARDS = DeferredRegister.create(REWARD_TYPE, ApocLib.MODID);
    private static final DeferredRegister<MapCodec<? extends Cost>> COSTS = DeferredRegister.create(COST_TYPE, ApocLib.MODID);
    private static final DeferredRegister<MapCodec<? extends Condition>> CONDITIONS = DeferredRegister.create(CONDITION_TYPE, ApocLib.MODID);

    static {
        REWARDS.register("item", () -> Rewards.Give.CODEC);
        REWARDS.register("experience", () -> Rewards.Experience.CODEC);
        REWARDS.register("function", () -> Rewards.RunFunction.CODEC);
        REWARDS.register("all", () -> Rewards.All.CODEC);

        COSTS.register("items", () -> Costs.Items.CODEC);
        COSTS.register("experience_levels", () -> Costs.ExperienceLevels.CODEC);
        COSTS.register("money", () -> Costs.Money.CODEC);
        COSTS.register("all_of", () -> Costs.AllOf.CODEC);
        COSTS.register("any_of", () -> Costs.AnyOf.CODEC);
        COSTS.register("fallback", () -> Costs.Fallback.CODEC);

        CONDITIONS.register("all_of", () -> Conditions.AllOf.CODEC);
        CONDITIONS.register("any_of", () -> Conditions.AnyOf.CODEC);
        CONDITIONS.register("not", () -> Conditions.Not.CODEC);
        CONDITIONS.register("advancement", () -> Conditions.Advancement.CODEC);
        CONDITIONS.register("region", () -> Conditions.Region.CODEC);
    }

    private ApocRegistries() {}

    /** The key of an apoc data-pack registry, typed by its owner, which knows the element class. */
    public static <T> ResourceKey<Registry<T>> dataRegistry(ResourceLocation name) {
        return ResourceKey.createRegistryKey(name);
    }

    public static void register(IEventBus modBus) {
        modBus.addListener((NewRegistryEvent event) -> {
            event.register(REWARD_TYPES);
            event.register(COST_TYPES);
            event.register(CONDITION_TYPES);
        });
        REWARDS.register(modBus);
        COSTS.register(modBus);
        CONDITIONS.register(modBus);
    }
}

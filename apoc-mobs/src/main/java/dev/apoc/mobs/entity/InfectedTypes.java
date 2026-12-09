package dev.apoc.mobs.entity;

import dev.apoc.mobs.ApocMobs;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.DeferredSpawnEggItem;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * The infected's entity types, one per {@link Archetype}, with their attributes, spawn placement and spawn eggs. Where
 * and how many spawn is apoc-raid's director's call (its spawn pools, which list these by id); this mod spawns none on its
 * own until standalone spawning comes in M4a.
 */
public final class InfectedTypes {
    private static final DeferredRegister<EntityType<?>> TYPES = DeferredRegister.create(Registries.ENTITY_TYPE, ApocMobs.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ApocMobs.MODID);
    private static final Map<Archetype, DeferredHolder<EntityType<?>, EntityType<Infected>>> BY_ARCHETYPE = new EnumMap<>(Archetype.class);
    private static final Map<Archetype, DeferredItem<Item>> EGGS = new EnumMap<>(Archetype.class);

    public static final DeferredHolder<EntityType<?>, EntityType<Infected>> SHAMBLER = type(Archetype.SHAMBLER, 0x7E807A, 0x6B5A45);
    public static final DeferredHolder<EntityType<?>, EntityType<Infected>> RUNNER = type(Archetype.RUNNER, 0x7E807A, 0x3A3D42);

    private InfectedTypes() {}

    private static DeferredHolder<EntityType<?>, EntityType<Infected>> type(Archetype archetype, int eggBase, int eggSpots) {
        // A zombie's size and eyes.
        DeferredHolder<EntityType<?>, EntityType<Infected>> type = TYPES.register(archetype.id(), () ->
                EntityType.Builder.of(Infected::new, MobCategory.MONSTER)
                        .sized(0.6F, 1.95F)
                        .eyeHeight(1.74F)
                        .clientTrackingRange(8)
                        .build(ApocMobs.MODID + ":" + archetype.id()));
        BY_ARCHETYPE.put(archetype, type);
        Supplier<EntityType<Infected>> eggType = type;
        EGGS.put(archetype, ITEMS.register(archetype.id() + "_spawn_egg", () ->
                new DeferredSpawnEggItem(eggType, eggBase, eggSpots, new Item.Properties())));
        return type;
    }

    /** Every infected entity type, one per archetype. */
    public static Collection<DeferredHolder<EntityType<?>, EntityType<Infected>>> all() {
        return Collections.unmodifiableCollection(BY_ARCHETYPE.values());
    }

    /** The entity type of {@code archetype}. */
    public static EntityType<Infected> of(Archetype archetype) {
        return BY_ARCHETYPE.get(archetype).get();
    }

    /** The archetype {@code type} is, or null when it is none of this mod's. */
    public static Archetype archetypeOf(EntityType<?> type) {
        for (Map.Entry<Archetype, DeferredHolder<EntityType<?>, EntityType<Infected>>> e : BY_ARCHETYPE.entrySet()) {
            if (e.getValue().get() == type) return e.getKey();
        }
        return null;
    }

    public static void register(IEventBus modBus) {
        TYPES.register(modBus);
        ITEMS.register(modBus);
        modBus.addListener(InfectedTypes::attributes);
        modBus.addListener(InfectedTypes::placements);
        modBus.addListener(InfectedTypes::creativeTab);
    }

    private static void attributes(EntityAttributeCreationEvent event) {
        BY_ARCHETYPE.forEach((archetype, type) -> event.put(type.get(), archetype.attributes().build()));
    }

    /**
     * On the ground, by the usual monster rules (dark enough, not peaceful) for whatever spawns by those rules. apoc-raid's
     * director checks only the placement, not the rules, so its spawns ignore light (design decision 17).
     */
    private static void placements(RegisterSpawnPlacementsEvent event) {
        BY_ARCHETYPE.values().forEach(type -> event.register(type.get(), SpawnPlacementTypes.ON_GROUND,
                Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Monster::checkMonsterSpawnRules, RegisterSpawnPlacementsEvent.Operation.REPLACE));
    }

    private static void creativeTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.SPAWN_EGGS) EGGS.values().forEach(event::accept);
    }
}

package dev.apoc.mobs.entity;

import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.anatomy.FallenPart;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import javax.annotation.Nullable;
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
 * The infected's entity types, one per {@link Archetype} and one per elite ({@link Elite}), with their
 * attributes, spawn placement and spawn eggs. Where and how many spawn is apoc-raid's director's call (its spawn pools,
 * which list these by id); this mod spawns none on its own until standalone spawning comes in M4a.
 */
public final class InfectedTypes {
    private static final DeferredRegister<EntityType<?>> TYPES = DeferredRegister.create(Registries.ENTITY_TYPE, ApocMobs.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ApocMobs.MODID);
    /** What each type is, in registration order. */
    private static final Map<DeferredHolder<EntityType<?>, EntityType<Infected>>, Kind> KINDS = new LinkedHashMap<>();
    private static final List<DeferredItem<Item>> EGGS = new ArrayList<>();

    public static final DeferredHolder<EntityType<?>, EntityType<Infected>> SHAMBLER = type(Archetype.SHAMBLER, false, 0x7E807A, 0x6B5A45);
    public static final DeferredHolder<EntityType<?>, EntityType<Infected>> RUNNER = type(Archetype.RUNNER, false, 0x7E807A, 0x3A3D42);
    public static final DeferredHolder<EntityType<?>, EntityType<Infected>> SHAMBLER_ELITE = type(Archetype.SHAMBLER, true, 0x5E6A78, 0x7A62D8);
    public static final DeferredHolder<EntityType<?>, EntityType<Infected>> RUNNER_ELITE = type(Archetype.RUNNER, true, 0x5E6A78, 0x2E3A52);

    // Those that go off: amber (dev.apoc.mobs.kind.Blast).
    public static final DeferredHolder<EntityType<?>, EntityType<Infected>> LUNGER = type(Archetype.LUNGER, false, 0x3A3D42, 0xE79A1E);
    public static final DeferredHolder<EntityType<?>, EntityType<Infected>> BLOATER = type(Archetype.BLOATER, false, 0x8A8078, 0xE79A1E);
    public static final DeferredHolder<EntityType<?>, EntityType<Infected>> FESTERER = type(Archetype.FESTERER, false, 0x345A54, 0xE79A1E);

    /** What gets up of a player ({@link Risen}): a shambler of its own kind, which nothing else spawns. */
    public static final DeferredHolder<EntityType<?>, EntityType<Risen>> RISEN = TYPES.register("risen", () ->
            EntityType.Builder.<Risen>of(Risen::new, MobCategory.MONSTER).sized(0.6F, 1.95F).eyeHeight(1.74F).clientTrackingRange(8)
                    .build(ApocMobs.MODID + ":risen"));

    /** What came off one: a head, an arm, a leg ({@link FallenPart}). Never saved: it is ash within seconds. */
    public static final DeferredHolder<EntityType<?>, EntityType<FallenPart>> FALLEN_PART = TYPES.register("fallen_part", () ->
            EntityType.Builder.<FallenPart>of(FallenPart::new, MobCategory.MISC).sized(0.25F, 0.25F).noSave().noSummon().fireImmune()
                    .clientTrackingRange(4).updateInterval(20).build(ApocMobs.MODID + ":fallen_part"));

    /** An infected entity type's archetype, and whether it is that archetype's elite. */
    public record Kind(Archetype archetype, boolean elite) {}

    private InfectedTypes() {}

    private static DeferredHolder<EntityType<?>, EntityType<Infected>> type(Archetype archetype, boolean elite, int eggBase, int eggSpots) {
        String id = archetype.id(elite);
        // A zombie's size and eyes, elites too (any taller and two-high doors would stop them).
        DeferredHolder<EntityType<?>, EntityType<Infected>> type = TYPES.register(id, () ->
                EntityType.Builder.of(Infected::new, MobCategory.MONSTER)
                        .sized(0.6F, 1.95F)
                        .eyeHeight(1.74F)
                        .clientTrackingRange(8)
                        .build(ApocMobs.MODID + ":" + id));
        KINDS.put(type, new Kind(archetype, elite));
        Supplier<EntityType<Infected>> eggType = type;
        EGGS.add(ITEMS.register(id + "_spawn_egg", () -> new DeferredSpawnEggItem(eggType, eggBase, eggSpots, new Item.Properties())));
        return type;
    }

    /** Every infected entity type, the elites too. */
    public static Collection<DeferredHolder<EntityType<?>, EntityType<Infected>>> all() {
        return Collections.unmodifiableCollection(KINDS.keySet());
    }

    /** The entity type of {@code archetype}. */
    public static EntityType<Infected> of(Archetype archetype) {
        return of(archetype, false);
    }

    /** The entity type of {@code archetype}, or of its elite. */
    public static EntityType<Infected> of(Archetype archetype, boolean elite) {
        for (Map.Entry<DeferredHolder<EntityType<?>, EntityType<Infected>>, Kind> e : KINDS.entrySet()) {
            if (e.getValue().equals(new Kind(archetype, elite))) return e.getKey().get();
        }
        throw new IllegalArgumentException(archetype + (elite ? " elite" : ""));
    }

    /** What {@code type} is, or null when it is none of this mod's. */
    public static @Nullable Kind kindOf(EntityType<?> type) {
        for (Map.Entry<DeferredHolder<EntityType<?>, EntityType<Infected>>, Kind> e : KINDS.entrySet()) {
            if (e.getKey().get() == type) return e.getValue();
        }
        return null;
    }

    /** The archetype {@code type} is, or null when it is none of this mod's. */
    public static @Nullable Archetype archetypeOf(EntityType<?> type) {
        Kind kind = kindOf(type);
        return kind == null ? null : kind.archetype();
    }

    public static void register(IEventBus modBus) {
        TYPES.register(modBus);
        ITEMS.register(modBus);
        modBus.addListener(InfectedTypes::attributes);
        modBus.addListener(InfectedTypes::placements);
        modBus.addListener(InfectedTypes::creativeTab);
    }

    private static void attributes(EntityAttributeCreationEvent event) {
        KINDS.forEach((type, kind) -> event.put(type.get(), kind.archetype().attributes().build()));
        event.put(RISEN.get(), Archetype.SHAMBLER.attributes().build());
    }

    /**
     * On the ground, by the usual monster rules (dark enough, not peaceful) for whatever spawns by those rules. apoc-raid's
     * director checks only the placement, not the rules, so its spawns ignore light (design decision 17).
     */
    private static void placements(RegisterSpawnPlacementsEvent event) {
        KINDS.keySet().forEach(type -> event.register(type.get(), SpawnPlacementTypes.ON_GROUND,
                Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Monster::checkMonsterSpawnRules, RegisterSpawnPlacementsEvent.Operation.REPLACE));
    }

    private static void creativeTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.SPAWN_EGGS) EGGS.forEach(event::accept);
    }
}

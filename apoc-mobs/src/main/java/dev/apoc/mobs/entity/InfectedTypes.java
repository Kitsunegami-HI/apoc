package dev.apoc.mobs.entity;

import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.anatomy.FallenPart;
import dev.apoc.mobs.horde.HordeCrowd;
import dev.apoc.mobs.horde.HordeSea;
import dev.apoc.mobs.kind.Gob;
import dev.apoc.mobs.kind.Puddle;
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
    // Those that spit: acid green, fire red (dev.apoc.mobs.kind.Spit, Breath).
    public static final DeferredHolder<EntityType<?>, EntityType<Infected>> SPITTER = type(Archetype.SPITTER, false, 0x4E533E, 0x97DD47);
    public static final DeferredHolder<EntityType<?>, EntityType<Infected>> SCORCHER = type(Archetype.SCORCHER, false, 0x2E2A22, 0xE2541A);
    // Those with a voice: cyan calls, magenta strikes (dev.apoc.mobs.kind.Scream); and the one that takes down walls (Smash).
    public static final DeferredHolder<EntityType<?>, EntityType<Infected>> SCREAMER = type(Archetype.SCREAMER, false, 0xBCB8A5, 0x35B1C0);
    public static final DeferredHolder<EntityType<?>, EntityType<Infected>> RESONATOR = type(Archetype.RESONATOR, false, 0x313237, 0xF15FB4);
    public static final DeferredHolder<EntityType<?>, EntityType<Infected>> BREAKER = type(Archetype.BREAKER, false, 0x777C71, 0xD3A531);
    public static final DeferredHolder<EntityType<?>, EntityType<Infected>> GUNNER = type(Archetype.GUNNER, false, 0x515741, 0x292C2E);
    // Those of the water (WaterInfected; Finned).
    public static final DeferredHolder<EntityType<?>, EntityType<Infected>> SUNKEN = type(Archetype.SUNKEN, false, 0x2F4A45, 0x7A62D8);
    public static final DeferredHolder<EntityType<?>, EntityType<Infected>> FINNED = type(Archetype.FINNED, false, 0x191F25, 0x3C6075);
    public static final DeferredHolder<EntityType<?>, EntityType<Infected>> FLOATER = type(Archetype.FLOATER, false, 0xBD511D, 0xE79A1E);
    public static final DeferredHolder<EntityType<?>, EntityType<Infected>> LURER = type(Archetype.LURER, false, 0x263448, 0xE6A53C);
    public static final DeferredHolder<EntityType<?>, EntityType<Infected>> HAULER = type(Archetype.HAULER, false, 0x736C58, 0xC2A254);
    /** What a hauler throws. Never saved: loaded again, it is in his hand. */
    public static final DeferredHolder<EntityType<?>, EntityType<Anchor>> ANCHOR = TYPES.register("anchor", () ->
            EntityType.Builder.<Anchor>of(Anchor::new, MobCategory.MISC).sized(0.5F, 0.5F).noSave().noSummon().fireImmune()
                    .clientTrackingRange(8).updateInterval(1).build(ApocMobs.MODID + ":anchor"));

    public static final DeferredHolder<EntityType<?>, EntityType<WreckMimic>> WRECK_MIMIC = TYPES.register("wreck_mimic", () ->
            EntityType.Builder.<WreckMimic>of(WreckMimic::new, MobCategory.MONSTER).sized(1.95F, 2.35F).eyeHeight(1.35F)
                    .clientTrackingRange(8).build(ApocMobs.MODID + ":wreck_mimic"));
    private static final DeferredItem<Item> WRECK_EGG = ITEMS.register("wreck_mimic_spawn_egg", () ->
            new DeferredSpawnEggItem(WRECK_MIMIC, 0xBFB9A9, 0x812F46, new Item.Properties()));

    public static final DeferredHolder<EntityType<?>, EntityType<Bulwark>> BULWARK = TYPES.register("bulwark", () ->
            EntityType.Builder.<Bulwark>of(Bulwark::new, MobCategory.MONSTER).sized(1.8F, 4.2F).eyeHeight(3.65F)
                    .clientTrackingRange(10).updateInterval(1).build(ApocMobs.MODID + ":bulwark"));
    private static final DeferredItem<Item> BULWARK_EGG = ITEMS.register("bulwark_spawn_egg", () ->
            new DeferredSpawnEggItem(BULWARK, 0xC6B899, 0x815FAD, new Item.Properties()));
    public static final DeferredHolder<EntityType<?>, EntityType<Ray>> RAY = TYPES.register("ray", () ->
            EntityType.Builder.<Ray>of(Ray::new, MobCategory.MONSTER).sized(0.8F, 1.8F).eyeHeight(1.5F)
                    .clientTrackingRange(10).updateInterval(2).build(ApocMobs.MODID + ":ray"));
    public static final DeferredHolder<EntityType<?>, EntityType<Clump>> CLUMP = TYPES.register("clump", () ->
            EntityType.Builder.<Clump>of(Clump::new, MobCategory.MONSTER).sized(1.5F, 1.5F).eyeHeight(0.75F)
                    .clientTrackingRange(10).updateInterval(2).build(ApocMobs.MODID + ":clump"));
    private static final DeferredItem<Item> RAY_EGG = ITEMS.register("ray_spawn_egg", () ->
            new DeferredSpawnEggItem(RAY, 0x484353, 0x9F8CFF, new Item.Properties()));

    /** What gets up of a player ({@link Risen}): a shambler of its own kind, which nothing else spawns. */
    public static final DeferredHolder<EntityType<?>, EntityType<Risen>> RISEN = TYPES.register("risen", () ->
            EntityType.Builder.<Risen>of(Risen::new, MobCategory.MONSTER).sized(0.6F, 1.95F).eyeHeight(1.74F).clientTrackingRange(8)
                    .build(ApocMobs.MODID + ":risen"));

    public static final DeferredHolder<EntityType<?>, EntityType<HordeCrowd>> HORDE_CROWD = TYPES.register("horde_crowd", () ->
            EntityType.Builder.<HordeCrowd>of(HordeCrowd::new, MobCategory.MISC).sized(0.1F, 0.1F).noSave().noSummon().fireImmune()
                    .clientTrackingRange(10).updateInterval(20).build(ApocMobs.MODID + ":horde_crowd"));

    public static final DeferredHolder<EntityType<?>, EntityType<HordeSea>> HORDE_SEA = TYPES.register("horde_sea", () ->
            EntityType.Builder.<HordeSea>of(HordeSea::new, MobCategory.MISC).sized(0.1F, 0.1F).noSave().noSummon().fireImmune()
                    .clientTrackingRange(16).updateInterval(5).build(ApocMobs.MODID + ":horde_sea"));

    /** What came off one: a head, an arm, a leg ({@link FallenPart}). Never saved: it is ash within seconds. */
    public static final DeferredHolder<EntityType<?>, EntityType<FallenPart>> FALLEN_PART = TYPES.register("fallen_part", () ->
            EntityType.Builder.<FallenPart>of(FallenPart::new, MobCategory.MISC).sized(0.25F, 0.25F).noSave().noSummon().fireImmune()
                    .clientTrackingRange(4).updateInterval(20).build(ApocMobs.MODID + ":fallen_part"));

    /** What a spitter spits, and what that and a scorcher's breath leave on the ground. Never saved. */
    public static final DeferredHolder<EntityType<?>, EntityType<Gob>> GOB = TYPES.register("gob", () ->
            EntityType.Builder.<Gob>of(Gob::new, MobCategory.MISC).sized(0.4F, 0.4F).noSave().noSummon()
                    .clientTrackingRange(6).updateInterval(5).build(ApocMobs.MODID + ":gob"));
    public static final DeferredHolder<EntityType<?>, EntityType<Puddle>> PUDDLE = TYPES.register("puddle", () ->
            EntityType.Builder.<Puddle>of(Puddle::new, MobCategory.MISC).sized(2, 0.5F).noSave().noSummon().fireImmune()
                    .clientTrackingRange(6).updateInterval(40).build(ApocMobs.MODID + ":puddle"));

    /** An infected entity type's archetype, and whether it is that archetype's elite. */
    public record Kind(Archetype archetype, boolean elite) {}

    private InfectedTypes() {}

    private static DeferredHolder<EntityType<?>, EntityType<Infected>> type(Archetype archetype, boolean elite, int eggBase, int eggSpots) {
        String id = archetype.id(elite);
        // A zombie's height and eyes, elites too (any taller and two-high doors would stop them); one that never stands, a crawler's.
        DeferredHolder<EntityType<?>, EntityType<Infected>> type = TYPES.register(id, () -> {
            EntityType.Builder<Infected> of = EntityType.Builder.<Infected>of(maker(archetype), MobCategory.MONSTER)
                    .sized(archetype.width(), archetype.flat() ? Infected.CRAWLING.height() : 1.95F)
                    .eyeHeight(archetype.flat() ? Infected.CRAWLING.eyeHeight() : 1.74F)
                    .clientTrackingRange(8);
            return (archetype.fireProof() ? of.fireImmune() : of).build(ApocMobs.MODID + ":" + id);
        });
        KINDS.put(type, new Kind(archetype, elite));
        Supplier<EntityType<Infected>> eggType = type;
        EGGS.add(ITEMS.register(id + "_spawn_egg", () -> new DeferredSpawnEggItem(eggType, eggBase, eggSpots, new Item.Properties())));
        return type;
    }

    /** Those that do more than data can say have a class of their own. */
    private static EntityType.EntityFactory<Infected> maker(Archetype archetype) {
        return switch (archetype) {
            case GUNNER -> Gunner::new;
            case FINNED -> Finned::new;
            case FLOATER -> Floater::new;
            case LURER -> Lurer::new;
            case HAULER -> Hauler::new;
            default -> archetype.ofTheWater() ? WaterInfected::new : Infected::new;
        };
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
        event.put(BULWARK.get(), Bulwark.attributes().build());
        event.put(RAY.get(), Ray.attributes().build());
        event.put(CLUMP.get(), Clump.attributes().build());
        event.put(WRECK_MIMIC.get(), WreckMimic.attributes().build());
    }

    /**
     * On the ground, by the usual monster rules (dark enough, not peaceful) for whatever spawns by those rules. apoc-raid's
     * director checks only the placement, not the rules, so its spawns ignore light (design decision 17). Those of the water in it.
     */
    private static void placements(RegisterSpawnPlacementsEvent event) {
        event.register(BULWARK.get(), SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                Monster::checkMonsterSpawnRules, RegisterSpawnPlacementsEvent.Operation.REPLACE);
        event.register(WRECK_MIMIC.get(), WreckMimic.ROAD, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                Monster::checkMonsterSpawnRules, RegisterSpawnPlacementsEvent.Operation.REPLACE);
        KINDS.forEach((type, kind) -> event.register(type.get(), kind.archetype().ofTheWater() ? SpawnPlacementTypes.IN_WATER : SpawnPlacementTypes.ON_GROUND,
                Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, kind.archetype().ofTheWater() ? WaterInfected::mayComeAt : Monster::checkMonsterSpawnRules,
                RegisterSpawnPlacementsEvent.Operation.REPLACE));
    }

    private static void creativeTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.SPAWN_EGGS) {
            EGGS.forEach(event::accept);
            event.accept(WRECK_EGG);
            event.accept(BULWARK_EGG);
            event.accept(RAY_EGG);
        }
    }
}

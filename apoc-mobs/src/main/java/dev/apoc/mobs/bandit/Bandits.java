package dev.apoc.mobs.bandit;

import dev.apoc.mobs.ApocMobs;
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
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Registers the {@link Bandit}, and the data that makes one ({@link BanditTier}, {@link BanditArms}). */
public final class Bandits {
    private static final DeferredRegister<EntityType<?>> TYPES = DeferredRegister.create(Registries.ENTITY_TYPE, ApocMobs.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ApocMobs.MODID);

    public static final DeferredHolder<EntityType<?>, EntityType<Bandit>> BANDIT = TYPES.register("bandit", () ->
            EntityType.Builder.of(Bandit::new, MobCategory.MONSTER)
                    .sized(0.6F, 1.8F)
                    .eyeHeight(1.62F)
                    .clientTrackingRange(8)
                    .build(ApocMobs.MODID + ":bandit"));
    private static final DeferredItem<Item> EGG = ITEMS.register("bandit_spawn_egg", () -> new DeferredSpawnEggItem(BANDIT, 0x4A4A3A, 0x8A6A4A, new Item.Properties()));

    private Bandits() {}

    public static void register(IEventBus modBus) {
        TYPES.register(modBus);
        ITEMS.register(modBus);
        modBus.addListener((EntityAttributeCreationEvent event) -> event.put(BANDIT.get(), Bandit.createAttributes().build()));
        modBus.addListener((RegisterSpawnPlacementsEvent event) -> event.register(BANDIT.get(), SpawnPlacementTypes.ON_GROUND,
                Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Monster::checkMonsterSpawnRules, RegisterSpawnPlacementsEvent.Operation.REPLACE));
        modBus.addListener((BuildCreativeModeTabContentsEvent event) -> {
            if (event.getTabKey() == CreativeModeTabs.SPAWN_EGGS) event.accept(EGG);
        });
        NeoForge.EVENT_BUS.addListener((AddReloadListenerEvent event) -> {
            event.addListener(BanditTier.LOADER);
            event.addListener(BanditArms.LOADER);
        });
    }
}

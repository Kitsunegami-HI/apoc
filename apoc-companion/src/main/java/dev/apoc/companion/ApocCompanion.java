package dev.apoc.companion;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.DeferredSpawnEggItem;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * apoc-companion: the player's companion, drawn on the TLM maid skeleton (design doc: companions). For now a prototype
 * to try things on in the game: she stands where she is put, opens her equipment screen when a player uses her, and
 * wears what a player wears (vanilla armour, apoc-guns' armour, apoc-gear's rigs, backpacks, masks and goggles), drawn on
 * her own body. Unlike the other gameplay mods she uses apoc-gear's classes, by the lead's decision (2026-12-16).
 */
@Mod(ApocCompanion.MODID)
public final class ApocCompanion {
    public static final String MODID = "apoc_companion";

    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MODID);
    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, MODID);

    /** The companion: a little smaller than a player, about as tall as her ears. */
    public static final DeferredHolder<EntityType<?>, EntityType<CompanionEntity>> COMPANION = ENTITIES.register("companion",
            () -> EntityType.Builder.<CompanionEntity>of(CompanionEntity::new, MobCategory.MISC)
                    .sized(0.6F, 1.6F).eyeHeight(1.3F).clientTrackingRange(10).build("companion"));
    public static final DeferredItem<Item> COMPANION_EGG = ITEMS.registerItem("companion_spawn_egg",
            p -> new DeferredSpawnEggItem(COMPANION, 0xF2A55A, 0x1F6B73, p));
    /**
     * The lining of 千两's trader's apron (design doc: the trader): under her clothes, chest and belly (as a chain shirt),
     * nothing for her head. Hers alone: not drawn, not left when she dies, not in any tab.
     */
    public static final DeferredItem<Item> SHOP_LINING = ITEMS.registerItem("shop_lining",
            p -> new net.minecraft.world.item.ArmorItem(net.minecraft.world.item.ArmorMaterials.CHAIN, net.minecraft.world.item.ArmorItem.Type.CHESTPLATE, p.stacksTo(1)));
    /** Her equipment screen; the client is told which companion by its entity id. */
    public static final DeferredHolder<MenuType<?>, MenuType<CompanionMenu>> MENU = MENUS.register("companion",
            () -> IMenuTypeExtension.create(CompanionMenu::client));

    public ApocCompanion(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, dev.apoc.companion.squad.SquadConfig.SPEC);
        ENTITIES.register(modBus);
        ITEMS.register(modBus);
        MENUS.register(modBus);
        modBus.addListener(ApocCompanion::attributes);
        modBus.addListener(ApocCompanion::tabs);
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }

    private static void attributes(EntityAttributeCreationEvent event) {
        event.put(COMPANION.get(), CompanionEntity.attributes().build());
    }

    private static void tabs(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.SPAWN_EGGS) event.accept(COMPANION_EGG.get());
    }

    /** The name her screen shows. */
    static Component title() {
        return Component.translatable("entity." + MODID + ".companion");
    }
}

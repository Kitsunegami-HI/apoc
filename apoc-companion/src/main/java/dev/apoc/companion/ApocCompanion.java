package dev.apoc.companion;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import dev.apoc.companion.recruit.CompanionQueries;
import dev.apoc.companion.recruit.RecruitMenu;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.CompanionQuery;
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
 * apoc-companion: the player's companion, drawn on the TLM maid skeleton (design doc: companions). 千两 keeps shop at her
 * stall until a player pays her price, then goes with him as his companion, in his squad, which a squad brain leads by
 * his orders ({@code brain}); she opens her equipment screen for him and wears what a player wears (vanilla armour,
 * apoc-guns' armour, apoc-gear's rigs, backpacks, masks and goggles), drawn on her own body. Unlike the other gameplay mods she uses apoc-gear's and apoc-mobs' classes, by the
 * lead's decisions (2026-12-16, 2026-12-18).
 */
@Mod(ApocCompanion.MODID)
public final class ApocCompanion {
    public static final String MODID = "apoc_companion";

    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MODID);
    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, MODID);

    /** The companion: a little smaller than a player, about as tall as her ears. */
    // A separate inert type: no recruitment, body, surgery or squad tags.
    public static final DeferredHolder<EntityType<?>, EntityType<CompanionEntity>> FALLEN = ENTITIES.register("fallen_reserve",
            () -> EntityType.Builder.<CompanionEntity>of(dev.apoc.companion.rescue.Fallen::new, MobCategory.MISC)
                    .sized(.85F, .48F).eyeHeight(.25F).clientTrackingRange(10).noSummon().build("fallen_reserve"));
    public static final DeferredHolder<EntityType<?>, EntityType<CompanionEntity>> COMPANION = ENTITIES.register("companion",
            () -> EntityType.Builder.<CompanionEntity>of(CompanionEntity::new, MobCategory.MISC)
                    .sized(0.6F, 1.6F).eyeHeight(1.3F).clientTrackingRange(10).build("companion"));
    public static final java.util.Map<String, DeferredItem<Item>> MEMENTOS = new java.util.LinkedHashMap<>();
    static {
        for (String name : java.util.List.of("shop_pass", "shadow_charm", "snow_prescription", "moon_bell",
                "paused_watch", "rescue_tags", "star_wrapper"))
            MEMENTOS.put(name, ITEMS.registerItem(name, p -> new dev.apoc.companion.bond.Memento(p.stacksTo(1))));
    }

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
    /** 千两's screen at her stall, to take her on; the client is told which companion, her price and the player's balance. */
    public static final DeferredHolder<MenuType<?>, MenuType<RecruitMenu>> RECRUIT_MENU = MENUS.register("recruit",
            () -> IMenuTypeExtension.create(RecruitMenu::client));

    public ApocCompanion(IEventBus modBus, ModContainer container) {
        // One server config for the module: the squad key's pings and 千两's price (squad.SquadConfig).
        container.registerConfig(ModConfig.Type.SERVER, dev.apoc.companion.squad.SquadConfig.SPEC);
        // Client preferences: voices and secondary motion.
        container.registerConfig(ModConfig.Type.CLIENT, dev.apoc.companion.speech.VoiceConfig.SPEC);
        container.registerConfig(ModConfig.Type.CLIENT, dev.apoc.companion.client.motion.MotionConfig.SPEC, "apoc_companion-motion.toml");
        ENTITIES.register(modBus);
        ITEMS.register(modBus);
        MENUS.register(modBus);
        dev.apoc.companion.story.StoryTypes.register(modBus);
        modBus.addListener(ApocCompanion::attributes);
        modBus.addListener(ApocCompanion::tabs);
        // The companions' characters and the scopes' powers, as data (the squad brain's).
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(ApocCompanion::reloads);
        // Who owns which companion, for squads (lib 1.24.0).
        ApocServices.provide(CompanionQuery.KEY, CompanionQueries.INSTANCE, MODID);
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }

    private static void attributes(EntityAttributeCreationEvent event) {
        event.put(COMPANION.get(), CompanionEntity.attributes().build());
        event.put(FALLEN.get(), CompanionEntity.attributes().build());
    }

    private static void reloads(net.neoforged.neoforge.event.AddReloadListenerEvent event) {
        event.addListener(dev.apoc.companion.character.Personas.LOADER);
        event.addListener(dev.apoc.companion.character.Aptitudes.LOADER);
        event.addListener(dev.apoc.companion.reserve.Kit.LOADER);
        event.addListener(dev.apoc.companion.reserve.Rank.LOADER);
        event.addListener(dev.apoc.companion.bond.Disposition.LOADER);
        event.addListener(dev.apoc.companion.brain.Scopes.LOADER);
        event.addListener(dev.apoc.companion.speech.VoiceTable.LOADER);
    }

    private static void tabs(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.SPAWN_EGGS) event.accept(COMPANION_EGG.get());
    }

    /** The name her screen shows. */
    static Component title() {
        return Component.translatable("entity." + MODID + ".companion");
    }
}

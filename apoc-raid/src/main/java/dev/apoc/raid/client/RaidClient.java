package dev.apoc.raid.client;

import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.arcade.ArcadePayloads;
import dev.apoc.raid.client.nest.NestCoreRenderer;
import dev.apoc.raid.client.supply.SupplyClient;
import dev.apoc.raid.collectible.NeuralyzerFlash;
import dev.apoc.raid.corpse.Corpses;
import dev.apoc.raid.director.SpawnMarkers;
import dev.apoc.raid.food.RaidFoods;
import dev.apoc.raid.loot.ContainerLook;
import dev.apoc.raid.loot.Loot;
import dev.apoc.raid.nest.Nesting;
import dev.apoc.raid.search.SearchHints;
import dev.apoc.raid.search.SearchMenu;
import dev.apoc.raid.secure.SecureBoxMenu;
import dev.apoc.raid.sortie.SortieSummary;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.item.ItemProperties;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/**
 * apoc-raid's client side: the screens for its menus, the sortie summary, how corpses look, container items' looks, and
 * the hint under the crosshair of what may be searched ({@link SearchHintHud}).
 */
@SuppressWarnings("removal") // Bus.MOD, as apoc-fx does: these are mod-bus events
@EventBusSubscriber(modid = ApocRaid.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class RaidClient {
    private RaidClient() {}

    @SubscribeEvent
    static void registerScreens(RegisterMenuScreensEvent event) {
        for (var type : SearchMenu.TYPES) event.register(type.get(), SearchScreen::new);
        event.register(SecureBoxMenu.TYPE.get(), SecureBoxScreen::new);
    }

    @SubscribeEvent
    static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(Corpses.TYPE.get(), CorpseRenderer::new);
        event.registerEntityRenderer(Corpses.MOB.get(), MobCorpseRenderer::new);
        SupplyClient.renderers(event);
        event.registerEntityRenderer(Nesting.CORE.get(), NestCoreRenderer::new);
        event.registerBlockEntityRenderer(SpawnMarkers.ENTITY.get(), context -> new MarkerRenderer<>(SpawnMarkers.ITEM, 1, 0.15f, 0.15f));
        event.registerBlockEntityRenderer(Nesting.MARKER_ENTITY.get(), context -> new MarkerRenderer<>(Nesting.MARKER_ITEM, 0.8f, 0.2f, 1));
    }

    @SubscribeEvent
    static void models(EntityRenderersEvent.RegisterLayerDefinitions event) {
        SupplyClient.models(event);
    }

    @SubscribeEvent
    static void layers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.CAMERA_OVERLAYS, ApocRaid.id("mango_box_overlay"), MangoBoxClient::renderHudOverlay);
        event.registerAbove(VanillaGuiLayers.CROSSHAIR, ApocRaid.id("search_hint"), SearchHintHud::render);
        event.registerAboveAll(ApocRaid.id("neuralyzer_flash"), NeuralyzerFlashHud::render);
    }

    @SubscribeEvent
    static void setup(FMLClientSetupEvent event) {
        SortieSummary.clientHandler = SummaryPopups::receive;
        SearchHints.clientHandler = SearchHintHud::receive;
        SupplyClient.setup();
        NeuralyzerFlash.clientHandler = NeuralyzerFlashHud::trigger;
        ArcadePayloads.openConsoleClient = p -> Minecraft.getInstance().setScreen(new TheWorldConsoleScreen(p.session(), p.world()));
        ArcadePayloads.openPachinkoClient = p -> Minecraft.getInstance().setScreen(new PachinkoScreen(p));
        ArcadePayloads.pachinkoResultClient = p -> {
            if (Minecraft.getInstance().screen instanceof PachinkoScreen screen) screen.onBallsResult(p);
        };
        // A container item shows the look its block_state names: the item model's overrides go by the look's ordinal.
        event.enqueueWork(() -> {
            ItemProperties.register(Loot.ITEM.get(), ApocRaid.id("look"), (stack, level, entity, seed) -> {
                ContainerLook look = Loot.look(stack);
                return look == null ? 0 : look.ordinal();
            });
            ItemProperties.register(RaidFoods.DOCTOR_KETTLE.get(), ApocRaid.id("kettle_stage"),
                    (stack, level, entity, seed) -> RaidFoods.kettleStage(stack, entity));
        });
    }
}

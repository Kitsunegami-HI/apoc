package dev.apoc.gear.client;

import dev.apoc.fx.client.light.Flicker;
import dev.apoc.fx.client.light.LocalLight;
import dev.apoc.fx.client.light.LocalLights;
import dev.apoc.fx.client.veil.Veils;
import dev.apoc.gear.ApocGear;
import dev.apoc.gear.BladeLight;
import dev.apoc.gear.Weapons;
import dev.apoc.gear.client.ordnance.BouncingBettyRenderer;
import dev.apoc.gear.client.ordnance.DoorBoobyTrapRenderer;
import dev.apoc.gear.client.ordnance.GlowStickIrRenderer;
import dev.apoc.gear.client.ordnance.HazardZoneRenderer;
import dev.apoc.gear.client.ordnance.LaserTripAlarmRenderer;
import dev.apoc.gear.client.ordnance.OrdnanceClientFx;
import dev.apoc.gear.client.ordnance.ReconClient;
import dev.apoc.gear.client.ordnance.SlamMineIrRenderer;
import dev.apoc.gear.client.ordnance.ThrownGlowStickRenderer;
import dev.apoc.gear.client.ordnance.ThrownOrdnanceRenderer;
import dev.apoc.gear.client.ordnance.TripwireTrapRenderer;
import dev.apoc.gear.ground.GroundBackpackMenu;
import dev.apoc.gear.ground.GroundBackpacks;
import dev.apoc.gear.loadout.LoadoutMenu;
import dev.apoc.gear.loadout.LoadoutPackets;
import dev.apoc.gear.ordnance.Ordnance;
import dev.apoc.gear.ordnance.OrdnancePackets;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.item.ItemProperties;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.event.RegisterRenderBuffersEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** The inventory screen in vanilla's place, what is worn drawn on players, and the patterned pieces' icons. */
@EventBusSubscriber(modid = ApocGear.MODID, value = Dist.CLIENT)
public final class GearClient {
    private GearClient() {}

    /** Submit the halo after the opaque item sheet, even when its batch is held for the rest of the hand. */
    @SubscribeEvent
    static void bladeBuffer(RegisterRenderBuffersEvent event) {
        event.registerRenderBuffer(BladeGlow.HALO);
    }

    @SubscribeEvent
    static void screens(RegisterMenuScreensEvent event) {
        event.register(LoadoutMenu.TYPE.get(), LoadoutScreen::new);
        event.register(GroundBackpackMenu.TYPE.get(), GroundBackpackScreen::new);
    }

    /**
     * Vanilla's inventory screen, about to open (the inventory key, or a screen going back to it): the server is asked to
     * open ours instead. Not in creative mode, whose own inventory vanilla's gives way to; not on a server without
     * apoc-gear.
     */
    @SubscribeEvent
    static void opening(ScreenEvent.Opening event) {
        if (event.getNewScreen() == null || event.getNewScreen().getClass() != InventoryScreen.class) return;
        Minecraft mc = Minecraft.getInstance();
        ClientPacketListener connection = mc.getConnection();
        if (mc.player == null || mc.gameMode == null || mc.gameMode.hasInfiniteItems() || connection == null || !connection.hasChannel(LoadoutPackets.Open.TYPE)) return;
        event.setCanceled(true);
        PacketDistributor.sendToServer(LoadoutPackets.Open.INSTANCE);
    }

    @SubscribeEvent
    static void itemRenderers(RegisterClientExtensionsEvent event) {
        GearItemRenderer.register(event);
    }

    @SubscribeEvent
    static void layerDefinitions(EntityRenderersEvent.RegisterLayerDefinitions event) {
        for (String name : GearModels.LAYERS) event.registerLayerDefinition(GearLayer.layer(name), () -> GearModels.createLayer(name));
    }

    @SubscribeEvent
    static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(GroundBackpacks.TYPE.get(), GroundBackpackRenderer::new);
        event.registerEntityRenderer(Ordnance.THROWN_ORDNANCE.get(), ThrownOrdnanceRenderer::new);
        event.registerEntityRenderer(Ordnance.THROWN_GLOW_STICK.get(), ThrownGlowStickRenderer::new);
        event.registerEntityRenderer(Ordnance.HAZARD_ZONE.get(), HazardZoneRenderer::new);
        event.registerBlockEntityRenderer(Ordnance.TRIPWIRE_TRAP_BE.get(), TripwireTrapRenderer::new);
        event.registerBlockEntityRenderer(Ordnance.GLOW_STICK_BE.get(), GlowStickIrRenderer::new);
        event.registerBlockEntityRenderer(Ordnance.BOUNCING_BETTY_BE.get(), BouncingBettyRenderer::new);
        event.registerBlockEntityRenderer(Ordnance.DOOR_BOOBY_TRAP_BE.get(), DoorBoobyTrapRenderer::new);
        event.registerBlockEntityRenderer(Ordnance.SLAM_MINE_BE.get(), SlamMineIrRenderer::new);
        event.registerBlockEntityRenderer(Ordnance.LASER_TRIP_ALARM_BE.get(), LaserTripAlarmRenderer::new);
    }

    @SubscribeEvent
    static void guiLayers(RegisterGuiLayersEvent event) {
        event.registerAboveAll(ApocGear.id("recon_hud"), ReconClient::renderHud);
    }

    /**
     * Players wear it; and any mob drawn on a humanoid model may (apoc-mobs' bandits and bosses put rigs and masks on): it
     * is drawn on those that have anything on.
     */
    @SubscribeEvent
    @SuppressWarnings({"unchecked", "rawtypes"})
    static void addLayers(EntityRenderersEvent.AddLayers event) {
        event.getSkins().forEach(skin -> {
            if (event.getSkin(skin) instanceof PlayerRenderer player) player.addLayer(new GearLayer<>(player, event.getEntityModels()));
        });
        for (net.minecraft.world.entity.EntityType<?> type : event.getEntityTypes()) {
            if (event.getRenderer(type) instanceof net.minecraft.client.renderer.entity.LivingEntityRenderer living
                    && living.getModel() instanceof net.minecraft.client.model.HumanoidModel) {
                living.addLayer(new GearLayer(living, event.getEntityModels()));
            }
        }
    }

    @SubscribeEvent
    static void reloadListeners(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener(Patterns.INSTANCE);
    }

    /** The item property the patterned pieces' models pick their icon by, plus client local lights & smoke clouds. */
    @SubscribeEvent
    static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            ApocGear.CARRIERS.forEach(item ->
                    ItemProperties.register(item.get(), Patterns.property(), (stack, level, entity, seed) -> Patterns.index(stack)));
            ApocGear.WEARABLES.forEach(item ->
                    ItemProperties.register(item.get(), Patterns.property(), (stack, level, entity, seed) -> Patterns.index(stack)));
            Weapons.PATTERNS.keySet().forEach(item ->
                    ItemProperties.register(item.get(), Patterns.property(), (stack, level, entity, seed) -> Patterns.index(stack)));
            ResourceLocation blocking = ResourceLocation.withDefaultNamespace("blocking");
            for (var shield : java.util.List.of(Ordnance.RIOT_SHIELD, Ordnance.BALLISTIC_SHIELD, Ordnance.BRIEFCASE_SHIELD)) {
                ItemProperties.register(shield.get(), blocking,
                        (stack, level, entity, seed) -> entity != null && entity.isUsingItem() && entity.getUseItem() == stack ? 1.0F : 0.0F);
            }
            OrdnancePackets.bindClientHandlers(ReconClient::onAcousticPing, ReconClient::onSensorAlert);
            OrdnanceClientFx.init();
            Veils.register(BladeGlow::beginFrame);
            LocalLights.register(BladeLight.LIGHT.get(), state -> {
                BladeLight.Hue hue = state.getValue(BladeLight.HUE);
                return new LocalLight(hue.rgb, hue == BladeLight.Hue.WHITE ? .13f : .33f, hue.reach, Flicker.STEADY, 0);
            });
        });
    }
}

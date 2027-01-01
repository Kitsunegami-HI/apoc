package dev.apoc.mobs.client;

import dev.apoc.fx.client.light.Flicker;
import dev.apoc.fx.client.light.LocalLight;
import dev.apoc.fx.client.light.LocalLights;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.bandit.Bandits;
import dev.apoc.mobs.client.crow.CrowModel;
import dev.apoc.mobs.client.crow.CrowRenderer;
import dev.apoc.mobs.client.crow.FlockRenderer;
import dev.apoc.mobs.crow.Crows;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.InfectedTypes;
import dev.apoc.mobs.entity.LureLight;
import net.minecraft.world.entity.EntityType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.registries.DeferredHolder;

/** Client registration: the infected's model layers and renderer. */
@EventBusSubscriber(modid = ApocMobs.MODID, value = Dist.CLIENT)
public final class MobsClient {
    private MobsClient() {}

    /** A lurer's lamp, as apoc-facility has its buoys': the same colour, and all of the haze that is shared there by four blocks. */
    @SubscribeEvent
    static void lights(FMLClientSetupEvent event) {
        event.enqueueWork(() -> LocalLights.register(LureLight.BLOCK.get(), state -> new LocalLight(0xFFB040, 0.35F, LureLight.LIGHT, Flicker.STEADY, 0.55F)));
    }

    @SubscribeEvent
    static void models(ModelEvent.RegisterAdditional event) {
        event.register(WreckMimicRenderer.SHELL);
    }

    @SubscribeEvent
    static void layers(EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(InfectedModel.LAYER, InfectedModel::createBodyLayer);
        event.registerLayerDefinition(InfectedModel.OUTER, InfectedModel::createOuterLayer);
        event.registerLayerDefinition(RisenRenderer.CORE, RisenRenderer::createCore);
        event.registerLayerDefinition(Cuts.LAYER, Cuts::create);
        event.registerLayerDefinition(GobRenderer.LAYER, GobRenderer::create);
        Growths.ALL.forEach((id, create) -> event.registerLayerDefinition(Growth.layer(id), create));
        event.registerLayerDefinition(RayRenderer.LAYER, GreatModels::ray);
        event.registerLayerDefinition(ClumpRenderer.LAYER, GreatModels::clump);
        event.registerLayerDefinition(CrowModel.LAYER, CrowModel::createBodyLayer);
    }

    @SubscribeEvent
    static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        for (DeferredHolder<EntityType<?>, EntityType<Infected>> type : InfectedTypes.all()) {
            event.registerEntityRenderer(type.get(), context -> new InfectedRenderer(context, type.getId()));
        }
        event.registerEntityRenderer(InfectedTypes.HORDE_CROWD.get(), CrowdRenderer::new);
        event.registerEntityRenderer(InfectedTypes.HORDE_SEA.get(), SeaRenderer::new);
        event.registerEntityRenderer(InfectedTypes.RISEN.get(), RisenRenderer::new);
        event.registerEntityRenderer(InfectedTypes.BULWARK.get(), BulwarkRenderer::new);
        event.registerEntityRenderer(InfectedTypes.RAY.get(), RayRenderer::new);
        event.registerEntityRenderer(InfectedTypes.CLUMP.get(), ClumpRenderer::new);
        event.registerEntityRenderer(InfectedTypes.WRECK_MIMIC.get(), WreckMimicRenderer::new);
        event.registerEntityRenderer(InfectedTypes.FALLEN_PART.get(), FallenPartRenderer::new);
        event.registerEntityRenderer(InfectedTypes.GOB.get(), GobRenderer::new);
        event.registerEntityRenderer(InfectedTypes.PUDDLE.get(), PuddleRenderer::new);
        event.registerEntityRenderer(InfectedTypes.ANCHOR.get(), AnchorRenderer::new);
        event.registerEntityRenderer(Bandits.BANDIT.get(), BanditRenderer::new);
        event.registerEntityRenderer(Bandits.BOSS.get(), BanditRenderer::new);
        event.registerEntityRenderer(Crows.CROW.get(), CrowRenderer::new);
        event.registerEntityRenderer(Crows.FLOCK.get(), FlockRenderer.Nothing::new);
    }
}

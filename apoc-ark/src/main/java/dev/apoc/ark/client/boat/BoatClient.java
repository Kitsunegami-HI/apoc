package dev.apoc.ark.client.boat;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.boat.BoatPayloads;
import dev.apoc.ark.boat.Boats;
import dev.apoc.ark.boat.Shown;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** The boats one walks about on, on the client: when {@link Shown} does what it does, and the renderer. */
@EventBusSubscriber(modid = ApocArk.MODID, value = Dist.CLIENT)
public final class BoatClient {
    /** Ticks between two words of what one who sits aboard sees; one who walks says so with every step. */
    private static final int SITTING = 5;

    private BoatClient() {}

    @SubscribeEvent
    static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(Boats.BOAT.get(), BoatRenderer::new);
        event.registerEntityRenderer(Boats.SEAT.get(), NoopRenderer::new);
    }

    @SubscribeEvent
    static void left(ClientPlayerNetworkEvent.LoggingOut event) {
        Shown.forget();
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void tick(ClientTickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.isPaused()) return;
        Shown.tick(mc.player);
        if (!mc.player.isPassenger() || mc.player.tickCount % SITTING != 0) return;
        BoatPayloads.Walk walk = Shown.walk(mc.player);
        if (walk != null) PacketDistributor.sendToServer(walk);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    static void before(EntityTickEvent.Pre event) {
        if (!event.getEntity().level().isClientSide()) return;
        float by = Shown.before(event.getEntity());
        if (by != 0 && event.getEntity() instanceof LocalPlayer player) {
            // The hand, which swings after the view.
            player.yBob += by;
            player.yBobO += by;
        }
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    static void after(EntityTickEvent.Post event) {
        if (!event.getEntity().level().isClientSide()) return;
        float by = Shown.after(event.getEntity());
        if (by != 0 && event.getEntity() instanceof LocalPlayer player) player.yBobO += by;
    }
}

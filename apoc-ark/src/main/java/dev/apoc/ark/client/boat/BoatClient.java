package dev.apoc.ark.client.boat;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.boat.Aboard;
import dev.apoc.ark.boat.BoatAim;
import dev.apoc.ark.boat.BoatPayloads;
import dev.apoc.ark.boat.BoatShape;
import dev.apoc.ark.boat.Boats;
import dev.apoc.ark.boat.CabinBoat;
import dev.apoc.ark.boat.Shown;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.world.entity.Entity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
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
    static void models(ModelEvent.RegisterAdditional event) {
        BoatRenderer.register(event);
    }

    /** {@code light} for {@code entity}: by the lamp of the cabin it is in, if that is lit. What is not aboard is not lit by it, nor the sea about her. */
    public static int lit(int light, Entity entity) {
        return Aboard.boat(entity) instanceof CabinBoat boat && boat.on(BoatShape.Fixture.LAMP) && boat.inCabin(entity.position()) ? BoatRenderer.lit(light) : light;
    }

    /** Each boat's engine as it is played: turning over, and at work. */
    private static final Map<CabinBoat, List<BoatSound>> ENGINES = new HashMap<>();
    /** Ticks between two looks whether an engine is still played: with the sound turned off, or loaded anew, it stops for good. */
    private static final int LISTENS = 20;

    private static void engines(Minecraft mc) {
        // Out of sight with her engine on: her sound has stopped itself, and would keep her, and her level, for good.
        ENGINES.keySet().removeIf(boat -> boat.isRemoved() || boat.level() != mc.level);
        for (CabinBoat boat : CabinBoat.in(mc.level)) {
            if (!boat.on(BoatShape.Fixture.ENGINE)) {
                ENGINES.remove(boat);
                continue;
            }
            List<BoatSound> played = ENGINES.get(boat);
            if (played != null && (mc.player.tickCount % LISTENS != 0 || played.stream().allMatch(mc.getSoundManager()::isActive))) continue;
            if (played != null) played.forEach(mc.getSoundManager()::stop);
            List<BoatSound> anew = List.of(new BoatSound(boat, Boats.ENGINE_IDLES.get(), false), new BoatSound(boat, Boats.ENGINE_WORKS.get(), true));
            anew.forEach(mc.getSoundManager()::play);
            ENGINES.put(boat, anew);
        }
    }

    @SubscribeEvent
    static void left(ClientPlayerNetworkEvent.LoggingOut event) {
        Shown.forget();
        ENGINES.clear();
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void tick(ClientTickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.isPaused()) return;
        Shown.tick(mc.player);
        BoatAim.ahead(true);
        engines(mc);
        if (!mc.player.isPassenger() || mc.player.tickCount % SITTING != 0) return;
        BoatPayloads.Walk walk = Shown.walk(mc.player);
        if (walk != null) PacketDistributor.sendToServer(walk);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void ticked(ClientTickEvent.Post event) {
        BoatAim.ahead(false);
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

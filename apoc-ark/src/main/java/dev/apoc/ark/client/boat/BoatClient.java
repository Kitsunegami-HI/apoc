package dev.apoc.ark.client.boat;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.boat.Aboard;
import dev.apoc.ark.boat.BoatAim;
import dev.apoc.ark.boat.BoatPayloads;
import dev.apoc.ark.boat.BoatPose;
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
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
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
        event.registerEntityRenderer(Boats.CRATE.get(), BoatRenderer.Crate::new);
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

    /** The wake follows the boat as seen here, even while she coasts with the engine off. */
    private static void trail(CabinBoat boat, Vec3 eye) {
        double off = boat.distanceToSqr(eye);
        if (off > 64 * 64) return;
        BoatPose pose = boat.pose();
        var random = boat.getRandom();
        if (!boat.derelict() && boat.holed() && random.nextInt(9) == 0) {
            Vec3 at = pose.out(BoatShape.Fixture.HATCH.handle(false));
            boat.level().addParticle(ParticleTypes.LARGE_SMOKE, at.x, at.y + 0.1, at.z, 0, 0.04, 0);
        }
        if (off > 48 * 48) return;
        double speed = pose.minus(boat.drawn(0)).horizontalDistance();
        if (speed <= 1 / 20.0) return;
        for (int side = -1; side <= 1; side += 2) {
            if (random.nextDouble() > speed / 0.4) continue;
            Vec3 bow = pose.out(new Vec3(side * 1.65, 0, 5.4 + random.nextDouble() * 0.3));
            Vec3 spray = pose.turnOut(new Vec3(side * speed * 0.3, 0.08, -speed * 0.4));
            if (boat.level().getFluidState(BlockPos.containing(bow.add(0, -0.2, 0))).is(FluidTags.WATER)) {
                boat.level().addParticle(ParticleTypes.SPLASH, bow.x, bow.y, bow.z, spray.x, spray.y, spray.z);
            }
            Vec3 stern = pose.out(new Vec3(side * random.nextDouble() * 2, 0, -6.1 - random.nextDouble()));
            if (boat.level().getFluidState(BlockPos.containing(stern.add(0, -0.2, 0))).is(FluidTags.WATER)) {
                boat.level().addParticle(ParticleTypes.BUBBLE_POP, stern.x, stern.y, stern.z, 0, 0.01, 0);
            }
        }
    }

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
        if (event.getEntity() instanceof CabinBoat boat) trail(boat, Minecraft.getInstance().gameRenderer.getMainCamera().getPosition());
        float by = Shown.after(event.getEntity());
        if (by != 0 && event.getEntity() instanceof LocalPlayer player) player.yBobO += by;
    }
}

package dev.apoc.ark.client.ferry;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ferry.Ferry;
import dev.apoc.ark.ferry.FerryArrival;
import dev.apoc.fx.CameraPoint;
import dev.apoc.fx.CameraShot;
import dev.apoc.fx.client.FxClient;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** Shows the player the ferry that has brought them down ({@link FerryArrival}), as soon as the ground is there, and it on it. */
@EventBusSubscriber(modid = ApocArk.MODID, value = Dist.CLIENT)
public final class FerryArrivals {
    /** In ticks: the ferry from outside, at first behind the white that the take-off ended in; and the way in. */
    private static final int OUTSIDE = 70, IN = 35;
    /** How long it waits for the ferry, once the ground is there. */
    private static final int MAX_WAIT = 100;
    /** What the camera looks at, over the pad. */
    private static final Vec3 LOOKS = new Vec3(0, 1.8, 0);

    private static @Nullable FerryArrival arrival;
    /** Where the camera comes in from. */
    private static Vec3 spot = Vec3.ZERO;
    private static @Nullable ClientLevel level;
    /** How long it has waited; and once it shows, how long until it is over. */
    private static int waited, left;

    private FerryArrivals() {}

    public static void show(FerryArrival arrival) {
        FerryArrivals.arrival = arrival;
        spot = arrival.spot();
        level = Minecraft.getInstance().level;
        waited = left = 0;
    }

    /** Whether the player is watching themselves arrive. */
    static boolean showing() {
        return left > 0;
    }

    /** Nobody is in the camera's way as it comes in. */
    @SubscribeEvent
    static void player(RenderPlayerEvent.Pre event) {
        Player self = Minecraft.getInstance().player;
        if (!showing() || left > IN || event.getEntity() == self || self == null) return;
        if (event.getEntity().getBoundingBox().inflate(0.4).clip(spot, self.getEyePosition()).isPresent()) event.setCanceled(true);
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (level == null || mc.isPaused()) return;
        if (mc.level != level) {
            arrival = null;
            level = null;
            left = 0;
        } else if (arrival != null) {
            if (mc.screen instanceof ReceivingLevelScreen) return;
            boolean there = !level.getEntitiesOfClass(Ferry.class, AABB.ofSize(arrival.pad(), 2, 2, 2)).isEmpty();
            if (!there && ++waited < MAX_WAIT) return;
            if (there) FxClient.play(CameraShot.of(CameraPoint.world(spot), CameraPoint.world(arrival.pad().add(LOOKS))).timing(0, OUTSIDE, IN).letterbox().cinema());
            left = there ? OUTSIDE + IN : 0;
            arrival = null;
        } else if (--left <= 0) {
            level = null;
            PacketDistributor.sendToServer(new FerryArrival.Over());
        }
    }
}

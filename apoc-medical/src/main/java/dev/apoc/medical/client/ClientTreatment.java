package dev.apoc.medical.client;

import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.net.TreatPackets;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;

/**
 * What the server last said about uses from the medical screen (#135), kept for the screen to show (it comes with
 * apoc-ui's named skins): requests waiting for this player's answer, and the use this player is part of, with the game
 * time it began. Nothing draws them yet.
 */
@EventBusSubscriber(modid = ApocMedical.MODID, value = Dist.CLIENT)
public final class ClientTreatment {
    /** A request, and the game time it runs out. */
    public record Request(TreatPackets.Asked asked, long until) {}

    /** A use, and the game time it began. */
    public record Use(TreatPackets.Under under, long since) {}

    private static final List<Request> REQUESTS = new ArrayList<>();
    private static @Nullable Use use;

    private ClientTreatment() {}

    public static void asked(TreatPackets.Asked asked) {
        long now = now();
        REQUESTS.removeIf(r -> r.asked().user() == asked.user() || r.until() < now);
        REQUESTS.add(new Request(asked, now + 20L * asked.seconds()));
    }

    public static void under(TreatPackets.Under under) {
        use = under.length() > 0 ? new Use(under, now()) : null;
    }

    /** Requests still open, oldest first. */
    public static List<Request> requests() {
        long now = now();
        REQUESTS.removeIf(r -> r.until() < now);
        return List.copyOf(REQUESTS);
    }

    public static @Nullable Use use() {
        return use;
    }

    /** Nothing carries over to the next server. */
    @SubscribeEvent
    static void loggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        REQUESTS.clear();
        use = null;
    }

    private static long now() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level == null ? 0 : mc.level.getGameTime();
    }
}

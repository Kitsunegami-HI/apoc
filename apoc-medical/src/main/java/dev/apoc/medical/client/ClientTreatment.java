package dev.apoc.medical.client;

import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.net.TreatPackets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;

/**
 * What the server last said about uses from the medical screen (#135), for the screen's bar and the user's arms: the
 * uses this player is part of (their own, and any on them, of which there can be several), with the game time each began.
 */
@EventBusSubscriber(modid = ApocMedical.MODID, value = Dist.CLIENT)
public final class ClientTreatment {
    /** A use, and the game time it began. */
    public record Use(TreatPackets.Under under, long since) {
        /** How far along it is, 0–1, {@code partialTick} into this tick. */
        float progress(float partialTick) {
            return Math.min(1, (now() - since + partialTick) / under.length());
        }
    }

    /** By the entity id of the user. */
    private static final Map<Integer, Use> USES = new HashMap<>();

    private ClientTreatment() {}

    public static void under(TreatPackets.Under under) {
        if (under.length() > 0) USES.put(under.user(), new Use(under, now()));
        else USES.remove(under.user());
    }

    /** The use by the player with entity id {@code user}, if it is on this player or is their own. */
    public static @Nullable Use use(int user) {
        return USES.get(user);
    }

    public static List<Use> uses() {
        return List.copyOf(USES.values());
    }

    /** Nothing carries over to the next server. */
    @SubscribeEvent
    static void loggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        USES.clear();
    }

    private static long now() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level == null ? 0 : mc.level.getGameTime();
    }
}

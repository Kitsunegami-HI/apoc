package dev.apoc.map.client;

import com.mojang.logging.LogUtils;
import dev.apoc.map.ApocMap;
import dev.apoc.map.MapPayloads;
import dev.apoc.map.Silhouette;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.slf4j.Logger;

/**
 * The client's silhouettes: asked of the server when first wanted, and again every {@link #RECHECK_MILLIS} while in use
 * (with the version held, so an unchanged one costs a few bytes). Cleared on logging out.
 */
@EventBusSubscriber(modid = ApocMap.MODID, value = Dist.CLIENT)
public final class SilhouetteClient {
    private static final Logger LOG = LogUtils.getLogger();
    public static final long RECHECK_MILLIS = 30_000, TIMEOUT_MILLIS = 10_000;

    private static final class Entry {
        @Nullable
        Silhouette silhouette;
        long askedAt;
        boolean waiting, none;
    }

    private static final Map<ResourceLocation, Entry> ENTRIES = new HashMap<>();

    private SilhouetteClient() {}

    /** The silhouette, if the server has sent it; asks for it (or whether it changed) when due. */
    @Nullable
    public static Silhouette get(ResourceLocation id) {
        Entry e = ENTRIES.computeIfAbsent(id, i -> new Entry());
        long now = Util.getMillis();
        if (e.waiting ? now - e.askedAt > TIMEOUT_MILLIS : e.askedAt == 0 || now - e.askedAt > RECHECK_MILLIS) {
            e.waiting = true;
            e.askedAt = now;
            PacketDistributor.sendToServer(new MapPayloads.RequestSilhouette(id, e.silhouette == null ? 0 : e.silhouette.version()));
        }
        return e.silhouette;
    }

    /** Whether the server said it has nothing under this id (last time it was asked). */
    public static boolean none(ResourceLocation id) {
        Entry e = ENTRIES.get(id);
        return e != null && e.none;
    }

    public static void receive(MapPayloads.SilhouetteReply reply) {
        Entry e = ENTRIES.computeIfAbsent(reply.id(), i -> new Entry());
        e.waiting = false;
        e.none = reply.reply() == MapPayloads.Reply.EMPTY;
        switch (reply.reply()) {
            case DATA -> {
                try {
                    e.silhouette = Silhouette.decode(reply.data());
                } catch (IOException ex) {
                    LOG.warn("apoc-map: silhouette {} came unreadable", reply.id(), ex);
                }
            }
            case EMPTY -> e.silhouette = null;
            default -> {}
        }
    }

    @SubscribeEvent
    static void loggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        ENTRIES.clear();
    }
}

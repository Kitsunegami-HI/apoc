package dev.apoc.medical.injury;

import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Blood draws monsters (decision 44): a bleeding player gives off a scent every five seconds, as a lib {@link NoiseEvent}
 * of kind {@link #BLOOD} as loud as their worst bleed ({@link Bleeding}). It hangs on for half a minute once the
 * bleeding stops.
 */
@EventBusSubscriber(modid = ApocMedical.MODID)
public final class Scent {
    public static final ResourceLocation BLOOD = ApocMedical.id("blood");
    /** How often it is given off, in ticks. */
    public static final int INTERVAL = 100;

    /** Per player, not saved: how strong the scent on them is, and how many ticks of it are left. */
    private static final class Trail {
        float loudness;
        int left;
    }

    private static final Map<ServerPlayer, Trail> TRAILS = Collections.synchronizedMap(new WeakHashMap<>());

    private Scent() {}

    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
            Body body = Bodies.peek(player);
            if (body != null && !player.isDeadOrDying()) tick(player, body, event.getServer().getTickCount());
        }
    }

    /** One tick of it, at server tick {@code now}. Public for GameTests, which run the clock by hand. */
    public static void tick(ServerPlayer player, Body body, int now) {
        Bleeding bleeding = Bleeding.worst(body);
        Trail trail;
        if (bleeding != Bleeding.NONE) {
            trail = TRAILS.computeIfAbsent(player, p -> new Trail());
            trail.loudness = (float) (double) MedicalConfig.value(switch (bleeding) {
                case HEMORRHAGE -> MedicalConfig.HEMORRHAGE_SCENT;
                case HEAVY -> MedicalConfig.HEAVY_BLEED_SCENT;
                default -> MedicalConfig.LIGHT_BLEED_SCENT;
            });
            trail.left = 20 * MedicalConfig.value(MedicalConfig.SCENT_SECONDS);
        } else {
            trail = TRAILS.get(player);
            if (trail == null) return;
            if (--trail.left < 0) {
                TRAILS.remove(player);
                return;
            }
        }
        if (now % INTERVAL == 0) NoiseEvent.post(player.serverLevel(), player.position(), trail.loudness, BLOOD, player);
    }
}

package dev.apoc.anomaly.client;

import dev.apoc.anomaly.ApocAnomaly;
import dev.apoc.anomaly.field.AnomalyEntity;
import dev.apoc.anomaly.field.AnomalyKind;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;

/** The looks there are, by the type of behaviour they are for ({@code apoc_anomaly:crusher}). One without any is not seen, only felt. */
public final class AnomalyLooks {
    private static final AnomalyLook NONE = new AnomalyLook() {};
    private static final Map<ResourceLocation, AnomalyLook> LOOKS = new HashMap<>();

    static {
        LOOKS.put(ApocAnomaly.id("crusher"), new CrusherLook());
        LOOKS.put(ApocAnomaly.id("inverted_column"), new InvertedColumnLook());
        LOOKS.put(ApocAnomaly.id("slow_bubble"), new SlowBubbleLook());
        LOOKS.put(ApocAnomaly.id("black_cloud"), new BlackCloudLook());
        LOOKS.put(ApocAnomaly.id("torn_cloud"), new TornCloudLook());
        LOOKS.put(ApocAnomaly.id("ball_lightning"), new BallLightningLook());
        LOOKS.put(ApocAnomaly.id("echo"), new EchoLook());
    }

    private AnomalyLooks() {}

    /** As the client is set up, on its thread. */
    public static void register(ResourceLocation behaviour, AnomalyLook look) {
        LOOKS.put(behaviour, look);
    }

    static AnomalyLook of(AnomalyEntity one) {
        AnomalyKind kind = one.kind();
        return kind == null ? NONE : LOOKS.getOrDefault(kind.behaviour().type(), NONE);
    }
}

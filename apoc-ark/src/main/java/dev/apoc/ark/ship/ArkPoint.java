package dev.apoc.ark.ship;

import dev.apoc.ark.ApocArk;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;

/**
 * The named places aboard, read from the hull template's data markers ({@code apoc_ark:<name>}). There is one of each,
 * but for {@link #BERTH}: there may be any number of those ({@link ArkState#berths}).
 */
public enum ArkPoint {
    /** Where people come aboard: extractions, the beacon. */
    ARRIVALS("arrivals"),
    /** Where the landing pods are. */
    POD_BAY("pod_bay"),
    /** The middle of a ferry berth, 7 by 7; a ferry stands there facing the way the marker does. There may be several. */
    BERTH("berth"),
    /** Where casualties are brought; its beds are the only ones that set a respawn point. */
    INFIRMARY("infirmary"),
    /** Where the infected are brought. */
    QUARANTINE("quarantine");

    private final String name;
    private final ResourceLocation id;

    ArkPoint(String name) {
        this.name = name;
        this.id = ApocArk.id(name);
    }

    public String serializedName() {
        return name;
    }

    /** The marker that names it, {@code apoc_ark:<name>}. */
    public ResourceLocation id() {
        return id;
    }

    public static Optional<ArkPoint> byId(ResourceLocation id) {
        for (ArkPoint p : values()) {
            if (p.id.equals(id)) return Optional.of(p);
        }
        return Optional.empty();
    }

    public static Optional<ArkPoint> byName(String name) {
        for (ArkPoint p : values()) {
            if (p.name.equals(name)) return Optional.of(p);
        }
        return Optional.empty();
    }
}

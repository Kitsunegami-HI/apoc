package dev.apoc.medical.client;

import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.body.Part;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.resources.ResourceLocation;

/**
 * The body HUD's GUI sprites ({@code textures/gui/sprites/hud/…}), drawn by the art session (#90). The figure's layers
 * share one canvas and are drawn at the same origin: the seven part masks (white, tinted with each part's colour), the
 * shade over them, then the outline. A wound's mark is white too, tinted with the injury's colour, and found by the
 * injury's id, so a pack that adds an injury can add its mark in its own namespace; one without gets {@link #UNKNOWN}.
 */
public final class HudSprites {
    public static final ResourceLocation OUTLINE = ApocMedical.id("hud/body/outline");
    public static final ResourceLocation SHADE = ApocMedical.id("hud/body/shade");
    public static final ResourceLocation PANEL = ApocMedical.id("hud/panel");
    public static final ResourceLocation BAR_BACKGROUND = ApocMedical.id("hud/bar_background");
    public static final ResourceLocation BAR_PROGRESS = ApocMedical.id("hud/bar_progress");
    /** The mark for an injury that has none of its own. */
    public static final ResourceLocation UNKNOWN = ApocMedical.id("hud/wound/unknown");

    private static final Map<Part, ResourceLocation> PARTS = new EnumMap<>(Part.class);
    /** Injury id to mark id, so the HUD does not build ids every frame. */
    private static final Map<ResourceLocation, ResourceLocation> WOUNDS = new ConcurrentHashMap<>();

    static {
        for (Part p : Part.ALL) PARTS.put(p, ApocMedical.id("hud/body/" + p.id()));
    }

    private HudSprites() {}

    /** A part's mask. */
    public static ResourceLocation part(Part part) {
        return PARTS.get(part);
    }

    /** {@code injury}'s mark, on the figure and before its line in the wound list. */
    public static ResourceLocation wound(ResourceLocation injury) {
        return WOUNDS.computeIfAbsent(injury, i -> i.withPath("hud/wound/" + i.getPath()));
    }

    /** Every sprite apoc-medical itself needs: the figure, the panel, the bar, and the marks of the injuries it ships. */
    public static List<ResourceLocation> required(List<ResourceLocation> injuries) {
        List<ResourceLocation> out = new ArrayList<>(List.of(OUTLINE, SHADE, PANEL, BAR_BACKGROUND, BAR_PROGRESS, UNKNOWN));
        for (Part p : Part.ALL) out.add(part(p));
        for (ResourceLocation injury : injuries) out.add(wound(injury));
        return out;
    }
}

package dev.apoc.medical.client;

import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.body.Part;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.resources.ResourceLocation;

/**
 * The body HUD's GUI sprites ({@code textures/gui/sprites/hud/…}), drawn by the art session (#90). Every figure layer
 * has the same canvas and is drawn at the same origin: the contour, the seven part masks (white, tinted with the part's
 * colour), then the shading. A wound's marks are found by the injury's id, so a pack that adds an injury can add its
 * marks in its own namespace; one without them gets {@link #UNKNOWN}'s.
 */
public final class HudSprites {
    public static final ResourceLocation CONTOUR = ApocMedical.id("hud/figure/contour");
    public static final ResourceLocation SHADING = ApocMedical.id("hud/figure/shading");
    public static final ResourceLocation PANEL = ApocMedical.id("hud/panel");
    public static final ResourceLocation BAR_BACKGROUND = ApocMedical.id("hud/bar_background");
    public static final ResourceLocation BAR_PROGRESS = ApocMedical.id("hud/bar_progress");
    /** The injury whose marks stand in for an injury without its own. */
    public static final ResourceLocation UNKNOWN = ApocMedical.id("unknown");

    private HudSprites() {}

    /** A part's mask. */
    public static ResourceLocation part(Part part) {
        return ApocMedical.id("hud/figure/" + part.id());
    }

    /** The mark drawn on the figure for {@code injury}. */
    public static ResourceLocation mark(ResourceLocation injury, boolean treated) {
        return sprite("hud/mark/", injury, treated);
    }

    /** The mark before {@code injury}'s line in the wound list. */
    public static ResourceLocation wound(ResourceLocation injury, boolean treated) {
        return sprite("hud/wound/", injury, treated);
    }

    private static ResourceLocation sprite(String folder, ResourceLocation injury, boolean treated) {
        return injury.withPath(folder + injury.getPath() + (treated ? "_treated" : ""));
    }

    /**
     * Every sprite apoc-medical itself needs: the figure, the panel, the bar, and both marks (fresh and treated) of every
     * injury it ships and of {@link #UNKNOWN}.
     */
    public static List<ResourceLocation> required(List<ResourceLocation> injuries) {
        List<ResourceLocation> out = new ArrayList<>(List.of(CONTOUR, SHADING, PANEL, BAR_BACKGROUND, BAR_PROGRESS));
        for (Part p : Part.ALL) out.add(part(p));
        List<ResourceLocation> all = new ArrayList<>(injuries);
        all.add(UNKNOWN);
        for (ResourceLocation injury : all) {
            for (boolean treated : new boolean[] {false, true}) {
                out.add(mark(injury, treated));
                out.add(wound(injury, treated));
            }
        }
        return out;
    }
}

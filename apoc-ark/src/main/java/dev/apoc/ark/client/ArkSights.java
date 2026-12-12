package dev.apoc.ark.client;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.client.voyage.VoyageClient;
import dev.apoc.ark.ship.ArkHull;
import dev.apoc.ark.ship.ArkPlace;
import dev.apoc.map.client.FarTerrain;
import dev.apoc.map.client.FarTerrain.FarView;
import dev.apoc.map.client.FarTerrain.SilhouetteView;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;

/**
 * What is seen of the ark and from it, drawn by apoc-map: aboard, the ground far below; on the ground, the ark's
 * silhouette far above. Checked before every frame, so it comes back by itself after a change of dimension or a respawn
 * (apoc-map hides everything then), follows the ark when the server says it is elsewhere, and glides along with it while
 * it sails: where it seems to be is worked out each frame from the voyage's plan ({@link VoyageClient#over}), and
 * apoc-map moves what it has already built.
 */
@EventBusSubscriber(modid = ApocArk.MODID, value = Dist.CLIENT)
public final class ArkSights {
    /** How far round the ark the ground below is drawn (apoc-map leaves out what was never surveyed). */
    private static final int SIGHT = (int) FarView.DEFAULT_RADIUS;

    /** Where the ark is moored, as the server says; null with no ark. */
    private static @Nullable ArkPlace place;
    /** The ground view shown last: only that one is taken away again. */
    private static @Nullable FarView shown;

    private ArkSights() {}

    /** The server says where the ark is. */
    public static void receive(Optional<ArkPlace> newPlace) {
        place = newPlace.orElse(null);
    }

    /** Where the ark is moored, as the server last said. */
    public static Optional<ArkPlace> place() {
        return Optional.ofNullable(place);
    }

    /** The ground seen from aboard with the hull's middle over {@code over}. */
    static FarView ground(ArkPlace p, Vec3 over) {
        int x = Mth.floor(over.x), z = Mth.floor(over.z);
        return FarView.of(p.surface(), p.dimension(), x - SIGHT, z - SIGHT, x + SIGHT - 1, z + SIGHT - 1, p.surfaceToAboard(over));
    }

    @SubscribeEvent
    static void frame(RenderFrameEvent.Pre event) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        ArkPlace p = place;
        Vec3 over = p == null ? null : VoyageClient.over(p, event.getPartialTick().getGameTimeDeltaPartialTick(false));
        FarView below = p != null && p.dimension().equals(level.dimension()) ? ground(p, over) : null;
        FarView current = FarTerrain.shown();
        if (below != null ? !below.equals(current) : current != null && current == shown) {
            FarTerrain.show(below);
            shown = below;
        }
        SilhouetteView silhouette = p == null ? null : SilhouetteView.of(ArkHull.SILHOUETTE, p.surface(), p.cornerOverSurface(over));
        if (silhouette == null || !silhouette.shownIn().equals(level.dimension())) FarTerrain.hideSilhouette(ArkHull.SILHOUETTE);
        else if (!FarTerrain.shownSilhouettes().contains(silhouette)) FarTerrain.showSilhouette(silhouette);
    }

    @SubscribeEvent
    static void loggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        place = null;
        shown = null;
    }
}

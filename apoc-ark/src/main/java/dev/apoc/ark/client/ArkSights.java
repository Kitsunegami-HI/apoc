package dev.apoc.ark.client;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ship.ArkHull;
import dev.apoc.ark.ship.ArkPlace;
import dev.apoc.map.client.FarTerrain;
import dev.apoc.map.client.FarTerrain.FarView;
import dev.apoc.map.client.FarTerrain.SilhouetteView;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * What is seen of the ark and from it, drawn by apoc-map: aboard, the ground far below; on the ground, the ark's
 * silhouette far above. Checked every tick, so it comes back by itself after a change of dimension or a respawn
 * (apoc-map hides everything then) and follows the ark when the server says it is elsewhere.
 */
@EventBusSubscriber(modid = ApocArk.MODID, value = Dist.CLIENT)
public final class ArkSights {
    /** How far round the ark the ground below is drawn (apoc-map leaves out what was never surveyed). */
    private static final int SIGHT = (int) FarView.DEFAULT_RADIUS;

    /** The ground seen from aboard, and the silhouette seen from the ground; null with no ark. */
    private static @Nullable FarView ground;
    private static @Nullable SilhouetteView silhouette;
    /** The ground view shown last: only that one is taken away again. */
    private static @Nullable FarView shown;

    private ArkSights() {}

    /** The server says where the ark is. */
    public static void receive(Optional<ArkPlace> place) {
        ground = place.map(ArkSights::ground).orElse(null);
        silhouette = place.map(p -> SilhouetteView.of(ArkHull.SILHOUETTE, p.surface(), p.cornerOverSurface())).orElse(null);
    }

    static FarView ground(ArkPlace p) {
        BlockPos at = p.over();
        return FarView.of(p.surface(), p.dimension(), at.getX() - SIGHT, at.getZ() - SIGHT, at.getX() + SIGHT - 1, at.getZ() + SIGHT - 1, p.surfaceToAboard());
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        FarView below = ground != null && ground.shownIn().equals(level.dimension()) ? ground : null;
        FarView current = FarTerrain.shown();
        if (below != null ? !below.equals(current) : current != null && current == shown) {
            FarTerrain.show(below);
            shown = below;
        }
        if (silhouette == null || !silhouette.shownIn().equals(level.dimension())) FarTerrain.hideSilhouette(ArkHull.SILHOUETTE);
        else if (!FarTerrain.shownSilhouettes().contains(silhouette)) FarTerrain.showSilhouette(silhouette);
    }

    @SubscribeEvent
    static void loggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        ground = null;
        silhouette = null;
        shown = null;
    }
}

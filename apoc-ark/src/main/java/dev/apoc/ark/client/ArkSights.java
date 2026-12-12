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
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;

/**
 * What is seen of the ark and from it, drawn by apoc-map: aboard, the ground far below, surveyed and estimated, out to
 * the horizon; on the ground, the ark's silhouette far above; and after jumping off ({@code Jumps}), the same ground
 * still, on the way down, where it really is (no offset), while the world's own chunks load and draw over it. The
 * server's word that they jumped ({@link #jumped}) counts only for the very next change of player, and only if it puts
 * them in the surface's dimension; the ground then stays in sight until they are on the ground, in water or dead, out
 * of that dimension, or {@value #FALL_SECONDS} seconds have gone. Checked before every frame.
 *
 * <p>The ground is shown once ({@link FarTerrain#show}), and shown again only when apoc-map has dropped it (a change of
 * dimension, a respawn) or the ark is over another surface; after that it is only moved ({@link FarTerrain#move}): every
 * frame to where the ark seems to be by the voyage's plan ({@link VoyageClient#over}), with how fast that is changing,
 * so apoc-map makes ready the ground ahead. Moored, it moves only if the ark is put elsewhere.
 */
@EventBusSubscriber(modid = ApocArk.MODID, value = Dist.CLIENT)
public final class ArkSights {
    /** Where the ark is moored, as the server says; null with no ark. */
    private static @Nullable ArkPlace place;
    /** The ground view as last shown or moved here: only that one is moved, or taken away again. */
    private static @Nullable FarView shown;
    /** How many times the ground has been shown (not moved) since logging in: for the development scenes. */
    private static int shows;
    /** The longest the ground stays in sight after a jump, in seconds; how long word of a jump waits for the switch. */
    static final int FALL_SECONDS = 60, ARMED_SECONDS = 2;
    /** When the server said this player jumped ({@link System#nanoTime}), until the next change of player; -1 when it did not. */
    private static long armedAt = -1;
    /** When this player arrived on the surface after jumping ({@link System#nanoTime}); -1 when they are not falling from it. */
    private static long jumpedAt = -1;

    private ArkSights() {}

    /** The server says where the ark is. */
    public static void receive(Optional<ArkPlace> newPlace) {
        place = newPlace.orElse(null);
    }

    /** Where the ark is moored, as the server last said. */
    public static Optional<ArkPlace> place() {
        return Optional.ofNullable(place);
    }

    /** How many times the ground below has been shown afresh, rather than moved, since logging in. */
    public static int shows() {
        return shows;
    }

    /** The server says this player has jumped off the ark and is about to be taken down to the surface. */
    public static void jumped() {
        armedAt = System.nanoTime();
    }

    /**
     * A new player: a change of dimension or a respawn. Falling from a jump only if the server said so just before and
     * this puts them in the surface's dimension; any other change of player ends a fall.
     */
    @SubscribeEvent
    static void clone(ClientPlayerNetworkEvent.Clone event) {
        ArkPlace p = place;
        boolean jumped = armedAt >= 0 && p != null && event.getNewPlayer().level().dimension().equals(p.surface());
        armedAt = -1;
        jumpedAt = jumped ? System.nanoTime() : -1;
    }

    /** Whether the ground is kept in sight for a jump: falling to the surface, not yet down, in water or dead. */
    public static boolean falling() {
        return jumpedAt >= 0;
    }

    /** Whether the player, in {@code level}, is still falling from a jump over {@code p}'s surface; forgets the jump if not. */
    private static boolean stillFalling(@Nullable ArkPlace p, ClientLevel level) {
        long now = System.nanoTime();
        LocalPlayer player = Minecraft.getInstance().player;
        // Word of a jump that no switch followed (another mod called it off; they died): it is not for a later trip.
        if (armedAt >= 0 && (now - armedAt > ARMED_SECONDS * 1_000_000_000L || player == null || !player.isAlive())) armedAt = -1;
        if (jumpedAt < 0) return false;
        boolean on = p != null && level.dimension().equals(p.surface()) && player != null && player.isAlive() && !player.onGround()
                && !player.isInWater() && now - jumpedAt < FALL_SECONDS * 1_000_000_000L;
        if (!on) jumpedAt = -1;
        return on;
    }

    @SubscribeEvent
    static void frame(RenderFrameEvent.Pre event) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        ArkPlace p = place;
        Vec3 over = p == null ? null : VoyageClient.over(p);
        FarView current = FarTerrain.shown();
        boolean falling = stillFalling(p, level);
        if (p != null && p.dimension().equals(level.dimension())) {
            Vec3 offset = p.surfaceToAboard(over);
            FarView mine = FarView.of(p.surface(), p.dimension(), offset);
            if (current == null || current != shown || !current.tiles().equals(mine.tiles()) || !current.shownIn().equals(mine.shownIn())) {
                FarTerrain.show(mine);
                shows++;
            } else {
                // The ground slides the other way to the ark.
                Vec3 velocity = VoyageClient.velocity(p);
                if (velocity != null) FarTerrain.move(offset, velocity.scale(-1));
                else if (!offset.equals(current.offset())) FarTerrain.move(offset);
            }
            shown = FarTerrain.shown();
        } else if (falling) {
            // Where it really is: offset nothing. The chunks loading draw over it, and it fills in round and below them.
            FarView mine = FarView.of(p.surface(), p.surface(), Vec3.ZERO);
            if (current == null || current != shown || !current.tiles().equals(mine.tiles()) || !current.shownIn().equals(mine.shownIn())
                    || !current.offset().equals(Vec3.ZERO)) {
                FarTerrain.show(mine);
                shows++;
            }
            shown = FarTerrain.shown();
        } else if (current != null && current == shown) {
            FarTerrain.show(null);
            shown = null;
        }
        SilhouetteView silhouette = p == null ? null : SilhouetteView.of(ArkHull.SILHOUETTE, p.surface(), p.cornerOverSurface(over));
        if (silhouette == null || !silhouette.shownIn().equals(level.dimension())) FarTerrain.hideSilhouette(ArkHull.SILHOUETTE);
        else if (!FarTerrain.shownSilhouettes().contains(silhouette)) FarTerrain.showSilhouette(silhouette);
    }

    @SubscribeEvent
    static void loggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        place = null;
        shown = null;
        shows = 0;
        armedAt = -1;
        jumpedAt = -1;
    }
}

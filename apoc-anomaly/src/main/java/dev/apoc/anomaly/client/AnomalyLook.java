package dev.apoc.anomaly.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.apoc.anomaly.field.AnomalyEntity;
import dev.apoc.fx.client.veil.Veil;
import dev.apoc.fx.client.warp.SpaceWarp;
import java.util.function.Consumer;
import net.minecraft.client.renderer.MultiBufferSource;

/**
 * How one kind of behaviour looks: one for each type ({@link AnomalyLooks#register}), shared by all its anomalies, so what
 * one of them has going is worked out from its {@link AnomalyEntity#phase phase} and {@link AnomalyEntity#age age}, or kept
 * by {@link AnomalyEntity#getId id}. The hum, the sounds of it going off and recovering, and the pressure of it being near
 * are its kind's signs and not of its look ({@link AnomalySigns}).
 */
public interface AnomalyLook {
    /** Draws it, the pose at its position ({@link AnomalyEntity#position}). */
    default void render(AnomalyEntity one, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {}

    /** Where space is bent by it now, in the world, if anywhere (apoc-fx {@code SpaceWarps}). */
    default void warps(AnomalyEntity one, float partialTick, Consumer<SpaceWarp> warps) {}

    /**
     * What of it is thin or of nothing but light, if anything (apoc-fx {@code Veils}): what {@link #render} draws half seen
     * through is solid under some shader packs.
     */
    default void veils(AnomalyEntity one, float partialTick, Consumer<Veil> veils) {}

    /** Each tick, for one within sight: particles. */
    default void tick(AnomalyEntity one) {}

    /** How far past its edge, in blocks, what is drawn of it now may be: with all of that out of view it is not drawn. */
    default double reach(AnomalyEntity one) {
        return 1;
    }

    /** {@code one} is no longer there: whatever was kept for it goes. */
    default void gone(AnomalyEntity one) {}
}

package dev.apoc.gear.client.ordnance;

import dev.apoc.fx.client.light.Flicker;
import dev.apoc.fx.client.light.LocalLight;
import dev.apoc.fx.client.light.LocalLights;
import dev.apoc.gear.ordnance.GlowStickBlock;
import dev.apoc.gear.ordnance.Ordnance;

/**
 * Registers client-only light integrations with {@code apoc-fx} for Batch 2 tactical illumination items.
 * Kept strictly in the client package so dedicated-server launches never touch {@code dev.apoc.fx.client.*}.
 */
public final class OrdnanceClientFx {
    private static boolean initialized;

    private OrdnanceClientFx() {}

    public static void init() {
        if (initialized) return;
        initialized = true;

        LocalLights.register(Ordnance.CHEMLIGHT_GREEN_BLOCK.get(),
                state -> new LocalLight(0x4CFF6A, 0.78F, 9, Flicker.STEADY, 0.42F));
        LocalLights.register(Ordnance.CHEMLIGHT_RED_BLOCK.get(),
                state -> new LocalLight(0xFF3B30, 0.80F, 9, Flicker.STEADY, 0.42F));
        LocalLights.register(Ordnance.CHEMLIGHT_BLUE_BLOCK.get(),
                state -> new LocalLight(0x3898FF, 0.80F, 9, Flicker.STEADY, 0.42F));
        LocalLights.register(Ordnance.ROAD_FLARE_BLOCK.get(),
                state -> state.getValue(GlowStickBlock.LIT)
                        ? new LocalLight(0xFF4824, 0.82F, 14, Flicker.STEADY, 0.65F)
                        : null);
        // chemlight_ir intentionally has NO LocalLight entry so it stays completely dark to the naked eye.
    }
}

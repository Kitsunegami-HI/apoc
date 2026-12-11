package dev.apoc.fx.client.view;

import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;

/**
 * Has the world itself drawn as with vanilla's night vision, so that there is something to see in the dark: brightening
 * the finished picture would only make black grey. Shader packs go by it too. The player has the effect only while the
 * world is drawn, so nothing else ever finds it there (the inventory lists every effect one has); one of the server's
 * own is left alone.
 */
public final class BrightWorld {
    private static @Nullable MobEffectInstance ours;
    private static @Nullable LocalPlayer on;
    private static float light;

    private BrightWorld() {}

    /** Before the world is drawn; {@code amount} 0–1, of night vision. */
    static void begin(float amount) {
        end();
        Minecraft mc = Minecraft.getInstance();
        // The light map is made anew once a tick: at once, or the world would show bright, or dark, for the rest of this one.
        if (amount > 0 != light > 0) mc.gameRenderer.lightTexture().tick();
        light = amount;
        LocalPlayer player = mc.player;
        if (amount <= 0 || player == null || player.hasEffect(MobEffects.NIGHT_VISION)) return;
        ours = new MobEffectInstance(MobEffects.NIGHT_VISION, MobEffectInstance.INFINITE_DURATION, 0, false, false, false);
        on = player;
        player.getActiveEffectsMap().put(MobEffects.NIGHT_VISION, ours);
    }

    /** The world is drawn. */
    public static void end() {
        if (on != null) on.getActiveEffectsMap().remove(MobEffects.NIGHT_VISION, ours);
        on = null;
        ours = null;
    }

    /** How strong the night vision is that the world is being drawn with; -1 if it is none of ours. */
    public static float strength() {
        return on == null ? -1 : light;
    }
}

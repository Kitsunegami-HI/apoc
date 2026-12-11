package dev.apoc.fx.client.view;

import dev.apoc.fx.client.CameraView;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.LightLayer;

/**
 * How this client's player sees: in the dark with the bare eye ({@link Darkness}), by a lamp, or through goggles
 * ({@link View}). The way in for a client feature, which says what is on and stays responsible for it; leaving the world
 * takes the view off. Not while a shot has the camera away from the player's eyes.
 */
public final class Views {
    /** From day to night, and back, for the eye. */
    private static final int EASE_TICKS = 40;

    private static @Nullable View view;
    private static @Nullable ResourceLocation id;
    private static boolean dark;
    private static @Nullable Darkness darkness;
    /** How dark it is for the eye, and for a lamp, a tick ago and now; less than 0 until there is a world to look at. */
    private static float night = -1, nightBefore, gloom, gloomBefore;

    /** What this frame is drawn with. */
    static @Nullable View shown;
    static Darkness darkShown = Darkness.STANDARD;
    static float nightShown, gloomShown;

    private Views() {}

    public static void show(@Nullable View newView) {
        view = newView;
        id = null;
    }

    /** As the resource packs have it now and after every reload. */
    public static void show(ResourceLocation newId) {
        view = null;
        id = newId;
    }

    public static void hide() {
        show((View) null);
    }

    /** Whether the dark is dark; as the resource packs have it. */
    public static void darkness(boolean on) {
        dark = on;
        darkness = null;
    }

    public static void darkness(Darkness of) {
        dark = true;
        darkness = of;
    }

    /** In another world, or none. */
    public static void reset() {
        hide();
        night = -1;
    }

    /** Each client tick the world runs. */
    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        LocalPlayer player = mc.player;
        if (level == null || player == null) return;
        float darkNow = 0, gloomNow = 0;
        // Night vision of the server's own: no dark for them. Nor in a world that is bright all over.
        if (!level.effects().forceBrightLightmap() && !player.hasEffect(MobEffects.NIGHT_VISION)) {
            BlockPos eye = BlockPos.containing(player.getEyePosition());
            int sky = level.getBrightness(LightLayer.SKY, eye), block = level.getBrightness(LightLayer.BLOCK, eye);
            float daylight = Darkness.daylight(level.getSkyDarken(1));
            darkNow = Darkness.nightness(sky, daylight);
            gloomNow = Darkness.gloom(sky, block, daylight);
        }
        if (night < 0) {
            night = darkNow;
            gloom = gloomNow;
        }
        nightBefore = night;
        gloomBefore = gloom;
        night = Mth.approach(night, darkNow, 1f / EASE_TICKS);
        gloom = Mth.approach(gloom, gloomNow, 1f / EASE_TICKS);
    }

    /** Before a frame: whether there is anything to draw. */
    public static boolean frame() {
        Minecraft mc = Minecraft.getInstance();
        boolean there = mc.level != null && mc.player != null && night >= 0 && !CameraView.away();
        shown = !there ? null : id != null ? ViewFiles.get(id) : view;
        darkShown = darkness != null ? darkness : ViewFiles.darkness();
        float t = mc.getTimer().getGameTimeDeltaPartialTick(false);
        nightShown = there && dark ? Mth.lerp(t, nightBefore, night) * darkShown.strength() : 0;
        gloomShown = there ? Mth.lerp(t, gloomBefore, gloom) : 0;
        // A lamp has the dark as its own outside; goggles let none of it in.
        if (lamp()) nightShown *= 1 - gloomShown;
        else if (shown != null) nightShown = 0;
        BrightWorld.begin(shown == null ? 0 : shown.picture().light() * (lamp() ? gloomShown : 1));
        return shown != null && !(lamp() && gloomShown <= 0) || nightShown > 0;
    }

    static boolean lamp() {
        return shown != null && shown.kind() == View.Kind.LAMP;
    }

    /** Whether what is drawn goes by where things are. */
    public static boolean needsDepth() {
        return shown != null && (lamp() || shown.picture().range() > 0);
    }
}

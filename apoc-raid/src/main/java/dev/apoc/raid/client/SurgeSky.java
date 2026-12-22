package dev.apoc.raid.client;

import com.mojang.blaze3d.shaders.FogShape;
import dev.apoc.lib.region.SurgePhase;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.surge.SurgeSync;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.material.FogType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

/**
 * The surge's sky, minimal version: as the warning runs, the fog closes in and takes a murky violet-grey, and the sky
 * fades into it (the sky's own fog is drawn in close too); it stays through the waves and the ebb and clears early in
 * the aftermath ({@link SurgeSync#intensity}). What is drawn follows that at {@link SurgeSync#FADE_TICKS} at the quickest,
 * so a stop or a skipped phase fades rather than jumps. Only in the dimensions the surge reaches, and only in open air (water,
 * lava and powder snow keep their own fog). Works the same with or without shaders that honour vanilla fog.
 */
@EventBusSubscriber(modid = ApocRaid.MODID, value = Dist.CLIENT)
public final class SurgeSky {
    /** The colour the fog turns towards. */
    private static final float RED = 0.36f, GREEN = 0.33f, BLUE = 0.42f;
    /** How close the fog's far edge comes at its thickest, in blocks. */
    private static final float FAR = 40;

    private static @Nullable SurgeSync state;
    /** The client's game time when {@link #state} arrived; negative until there was a level to read it from. */
    private static long receivedAt = -1;
    /** How thick the fog is drawn, this tick and the last (drawn in between by the frame's partial tick). */
    private static float shown, shownBefore;

    private SurgeSky() {}

    /** A new state from the server. */
    public static void receive(SurgeSync sync) {
        state = sync;
        ClientLevel level = Minecraft.getInstance().level;
        receivedAt = level == null ? -1 : level.getGameTime();
    }

    /**
     * The surge clock as the server last told it: the phase, the ticks of it left now, and whether the surge reaches the
     * dimension the player is in. Null before the server has said (or it has no apoc-raid). For the status panel
     * ({@link SurgePanel}).
     */
    public static @Nullable Clock clock() {
        SurgeSync s = state;
        ClientLevel level = Minecraft.getInstance().level;
        if (s == null || level == null) return null;
        long since = receivedAt < 0 ? 0 : Math.max(0, level.getGameTime() - receivedAt);
        return new Clock(s.phase(), Math.max(0, s.length() - s.elapsed() - since), s.inSeason(), s.season(), s.peace(), s.dimensions().contains(level.dimension().location()));
    }

    /**
     * Where the surge clock stands: {@code ticksLeft} of {@code phase} to go; which surge of its {@code season} it is, or the
     * last was; {@code peace}, whether this is the calm between two seasons; {@code here}, whether it reaches the player.
     */
    public record Clock(SurgePhase phase, long ticksLeft, int inSeason, int season, boolean peace, boolean here) {}

    /** How thick the server says the surge's fog is right now where the player is, 0-1. */
    static float target() {
        SurgeSync s = state;
        ClientLevel level = Minecraft.getInstance().level;
        if (s == null || level == null || s.phase() == SurgePhase.CALM) return 0;
        List<?> dimensions = s.dimensions();
        if (!dimensions.contains(level.dimension().location())) return 0;
        if (receivedAt < 0) receivedAt = level.getGameTime();
        return s.intensity(level.getGameTime() - receivedAt);
    }

    /** How thick the fog is drawn this frame, 0-1. */
    public static float intensity(float partialTick) {
        return Mth.lerp(partialTick, shownBefore, shown);
    }

    @SubscribeEvent
    static void onTick(ClientTickEvent.Post event) {
        shownBefore = shown;
        shown = SurgeSync.approach(shown, Minecraft.getInstance().level == null ? 0 : target());
    }

    @SubscribeEvent
    static void onFogColor(ViewportEvent.ComputeFogColor event) {
        if (event.getCamera().getFluidInCamera() != FogType.NONE) return;
        float t = intensity((float) event.getPartialTick());
        if (t <= 0) return;
        event.setRed(Mth.lerp(t, event.getRed(), RED));
        event.setGreen(Mth.lerp(t, event.getGreen(), GREEN));
        event.setBlue(Mth.lerp(t, event.getBlue(), BLUE));
    }

    @SubscribeEvent
    static void onFog(ViewportEvent.RenderFog event) {
        if (event.getType() != FogType.NONE) return;
        float t = intensity((float) event.getPartialTick());
        if (t <= 0) return;
        float far = Mth.lerp(t, event.getFarPlaneDistance(), Math.min(FAR, event.getFarPlaneDistance()));
        event.setFarPlaneDistance(far);
        event.setNearPlaneDistance(Mth.lerp(t, event.getNearPlaneDistance(), 0));
        event.setFogShape(FogShape.SPHERE);
        event.setCanceled(true); // the changed distances only apply to a cancelled event
    }

    @SubscribeEvent
    static void onLogOut(ClientPlayerNetworkEvent.LoggingOut event) {
        state = null;
        receivedAt = -1;
        shown = shownBefore = 0;
    }
}

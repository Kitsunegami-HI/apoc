package dev.apoc.raid.client;

import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.disaster.DisasterWind;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;

/**
 * The sound a disaster keeps up ({@link DisasterWind}): one loop, easing to the volume the server says and down under a
 * roof. The server says it again after a change of dimension, so the old one is let die away there.
 */
@EventBusSubscriber(modid = ApocRaid.MODID, value = Dist.CLIENT)
public final class DisasterWindSound extends AbstractTickableSoundInstance {
    /** How loud it is under a roof. */
    private static final float INDOORS = 0.4f;
    /** The most the volume moves in a tick: two seconds from silence to full. */
    private static final float STEP = 1 / 40f;

    private static @Nullable DisasterWindSound playing;

    private final ResourceLocation id;
    private final ResourceLocation dimension;
    private float target;

    private DisasterWindSound(ResourceLocation id, ResourceLocation dimension) {
        super(SoundEvent.createVariableRangeEvent(id), SoundSource.WEATHER, SoundInstance.createUnseededRandom());
        this.id = id;
        this.dimension = dimension;
        looping = true;
        delay = 0;
        relative = true;
        attenuation = Attenuation.NONE;
        volume = 0;
    }

    /** What the server says now. */
    public static void receive(DisasterWind wind) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (wind.sound().isEmpty()) {
            if (playing != null) playing.target = 0;
            playing = null;
            return;
        }
        ResourceLocation id = wind.sound().get();
        ResourceLocation dimension = mc.level.dimension().location();
        // Not active: it was over, the sound engine would not take it (no volume, no free channel), or it reloaded since.
        if (playing == null || !mc.getSoundManager().isActive(playing) || !playing.id.equals(id) || !playing.dimension.equals(dimension)) {
            if (playing != null) playing.target = 0;
            playing = new DisasterWindSound(id, dimension);
            mc.getSoundManager().play(playing);
        }
        playing.target = wind.volume();
    }

    /** How loud it plays now, 0-1; for the screenshot scenes' log. */
    public static float loudness() {
        return playing == null ? 0 : playing.volume;
    }

    @Override
    public void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            stop();
            return;
        }
        if (!mc.level.dimension().location().equals(dimension)) target = 0;
        BlockPos at = BlockPos.containing(mc.gameRenderer.getMainCamera().getPosition());
        boolean roofed = at.getY() < mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING, at.getX(), at.getZ());
        float want = target * (roofed ? INDOORS : 1);
        volume = volume < want ? Math.min(want, volume + STEP) : Math.max(want, volume - STEP);
        if (target <= 0 && volume <= 0) stop();
    }

    /** It starts from silence; the sound engine would not start it otherwise. */
    @Override
    public boolean canStartSilent() {
        return true;
    }

    @SubscribeEvent
    static void onLogOut(ClientPlayerNetworkEvent.LoggingOut event) {
        if (playing != null) playing.stop();
        playing = null;
    }
}

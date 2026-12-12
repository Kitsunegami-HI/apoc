package dev.apoc.ark.client.voyage;

import dev.apoc.ark.voyage.VoyagePlan;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/**
 * The wind aboard while the ark flies: vanilla's elytra wind, played low and all round (not from a place), louder and
 * higher the faster it goes, quieter under a roof. It fades out once the ark has moored or the player has left it.
 */
final class WindSound extends AbstractTickableSoundInstance {
    /** How loud at full speed, out on the deck; under a roof it is this share of that. */
    private static final float LOUD = 0.55f, INDOORS = 0.35f;

    WindSound() {
        super(SoundEvents.ELYTRA_FLYING, SoundSource.AMBIENT, SoundInstance.createUnseededRandom());
        looping = true;
        delay = 0;
        relative = true;
        attenuation = Attenuation.NONE;
        volume = 0.01f;
        pitch = 0.5f;
    }

    @Override
    public void tick() {
        Minecraft mc = Minecraft.getInstance();
        VoyagePlan plan = VoyageClient.plan();
        float want = 0, throttle = 0;
        if (plan != null && mc.player != null && mc.level != null && VoyageClient.aboard()) {
            throttle = (float) plan.throttle(VoyageClient.time(0));
            boolean open = mc.level.canSeeSky(BlockPos.containing(mc.player.getEyePosition()));
            want = LOUD * throttle * (open ? 1 : INDOORS);
        }
        volume += (want - volume) * 0.05f;
        pitch = 0.5f + 0.3f * throttle;
        if (want <= 0 && volume < 0.005f) stop();
    }
}

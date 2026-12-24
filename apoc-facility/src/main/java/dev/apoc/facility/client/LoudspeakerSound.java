package dev.apoc.facility.client;

import dev.apoc.facility.broadcast.Speakers;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/**
 * One loudspeaker's voice, as it is or as its echo: a pole has both, and which of the two is heard goes by how far off it is.
 * How loud it is it works out itself; the game only has it come from where it is.
 */
final class LoudspeakerSound extends AbstractTickableSoundInstance {
    /** Ticks it takes to give way to a nearer one. */
    private static final int FADE = 8;

    /** Seconds into the file at which it begins. */
    final float from;
    private final boolean echo, small;
    private int going;

    private LoudspeakerSound(ResourceLocation sound, Vec3 at, boolean echo, boolean small, float from) {
        super(SoundEvent.createVariableRangeEvent(sound), SoundSource.AMBIENT, SoundInstance.createUnseededRandom());
        attenuation = Attenuation.NONE;
        x = at.x;
        y = at.y;
        z = at.z;
        this.echo = echo;
        this.small = small;
        this.from = from;
        volume = now();
    }

    static LoudspeakerSound of(ResourceLocation sound, Speakers.Speaker speaker, boolean echo, float from) {
        return new LoudspeakerSound(echo ? sound.withSuffix("_far") : sound, speaker.mouth(), echo, speaker.small(), from);
    }

    /** One nobody hears, for the game to have read the file by the time it is wanted. */
    static LoudspeakerSound unheard(ResourceLocation sound, boolean echo) {
        LoudspeakerSound one = new LoudspeakerSound(echo ? sound.withSuffix("_far") : sound, new Vec3(0, -1.0e6, 0), echo, false, 0);
        // Out of the subtitles as well.
        one.attenuation = Attenuation.LINEAR;
        one.volume = 0;
        return one;
    }

    private float now() {
        double off = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceTo(new Vec3(x, y, z));
        float plain = Speakers.plain(off);
        // A small one has no street to ring in: it is quiet, and gone, before it is dull.
        float loud = small ? 0.6f * Speakers.loud(off * Speakers.SMALLER) * (echo ? 0 : 1) : Speakers.loud(off) * (echo ? 1 - plain : plain);
        return loud * (1 - going / (float) FADE);
    }

    void go() {
        if (going == 0) going = 1;
    }

    /** At once: it has been shot down. */
    void end() {
        stop();
    }

    @Override
    public void tick() {
        if (going > 0 && ++going >= FADE) stop();
        else if (attenuation == Attenuation.NONE) volume = now();
    }

    @Override
    public boolean canStartSilent() {
        return true;
    }
}

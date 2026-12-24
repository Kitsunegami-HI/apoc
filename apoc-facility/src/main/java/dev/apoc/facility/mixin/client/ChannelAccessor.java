package dev.apoc.facility.mixin.client;

import com.mojang.blaze3d.audio.Channel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The OpenAL source a sound is played by: for {@code client.LoudspeakerSounds}, who has some begin in the middle. */
@Mixin(Channel.class)
public interface ChannelAccessor {
    @Accessor("source")
    int apoc_facility$source();
}

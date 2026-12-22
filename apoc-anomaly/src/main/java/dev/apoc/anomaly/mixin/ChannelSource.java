package dev.apoc.anomaly.mixin;

import com.mojang.blaze3d.audio.Channel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The OpenAL source a sound is played by: for {@code client.EchoSound}, which has it heard through a filter. */
@Mixin(Channel.class)
public interface ChannelSource {
    @Accessor("source")
    int apoc_anomaly$source();
}

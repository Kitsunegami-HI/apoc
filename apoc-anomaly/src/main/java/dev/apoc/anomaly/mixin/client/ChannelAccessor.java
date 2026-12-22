package dev.apoc.anomaly.mixin.client;

import com.mojang.blaze3d.audio.Channel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The OpenAL source a sound is played by: for {@code client.Muffled} and {@code client.EchoSound}, which have it heard through a filter. */
@Mixin(Channel.class)
public interface ChannelAccessor {
    @Accessor("source")
    int apoc_anomaly$source();
}

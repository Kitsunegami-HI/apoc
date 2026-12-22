package dev.apoc.anomaly.mixin.client;

import com.mojang.blaze3d.audio.Channel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** For {@code client.Muffled}, which filters what is playing. */
@Mixin(Channel.class)
public interface ChannelAccessor {
    @Accessor("source")
    int apoc_anomaly$source();
}

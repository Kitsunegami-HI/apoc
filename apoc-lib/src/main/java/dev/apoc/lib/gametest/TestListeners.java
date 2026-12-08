package dev.apoc.lib.gametest;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.ApocLib;
import dev.apoc.lib.data.CodecJsonLoader;
import dev.apoc.lib.event.PlayerActionEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

/** What the lib's GameTests listen with: a sample data loader, and a rule that refuses one action. */
@EventBusSubscriber(modid = ApocLib.MODID)
public final class TestListeners {
    static final ResourceLocation DENIED = ApocLib.id("gametest/denied");

    record Sample(String name) {
        static final Codec<Sample> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("name").forGetter(Sample::name)
        ).apply(i, Sample::new));
    }

    static final CodecJsonLoader<Sample> SAMPLES = new CodecJsonLoader<>("gametest/samples", Sample.CODEC) {};

    private TestListeners() {}

    @SubscribeEvent
    static void addLoaders(AddReloadListenerEvent event) {
        event.addListener(SAMPLES);
    }

    @SubscribeEvent
    static void refuse(PlayerActionEvent event) {
        if (event.action().equals(DENIED)) event.deny(Component.literal("refused by the GameTest rule"));
    }
}

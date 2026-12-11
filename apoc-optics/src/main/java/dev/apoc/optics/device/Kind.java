package dev.apoc.optics.device;

import dev.apoc.optics.ApocOptics;
import java.util.Locale;
import net.minecraft.resources.ResourceLocation;

/** What a device is for, and so which key turns it on and off. */
public enum Kind {
    /** Lights what is ahead, for others to see too. */
    LAMP,
    /** Before the eyes: night vision, and heat. */
    GOGGLES;

    /** The action ({@link dev.apoc.lib.event.PlayerActionEvent}) of turning one on or off. */
    public final ResourceLocation action = ResourceLocation.fromNamespaceAndPath(ApocOptics.MODID, name().toLowerCase(Locale.ROOT));
}

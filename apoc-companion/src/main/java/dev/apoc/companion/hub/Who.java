package dev.apoc.companion.hub;

import dev.apoc.companion.recruit.Hires;
import java.util.Optional;
import net.minecraft.network.chat.Component;

/**
 * Who a companion is, as the hires name her ({@link Hires.Hire#who}): her name when she is nowhere loaded, and her
 * specialty (design doc: squad AI, 擅长; 千两擅长医疗). A stand-in until the squad brain brings each companion's character
 * data.
 */
public final class Who {
    private Who() {}

    public static Component name(String who) {
        return Hires.SENRYOU.equals(who) ? Component.translatable("apoc_companion.senryou") : Component.literal(who);
    }

    /** Her specialty's key under {@code apoc_companion.hub.specialty.}; empty for none known. */
    public static Optional<String> specialty(String who) {
        return Hires.SENRYOU.equals(who) ? Optional.of("medic") : Optional.empty();
    }
}

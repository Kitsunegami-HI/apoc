package dev.apoc.companion.speech;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.data.CodecJsonLoader;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;

/**
 * A character's voice: which of her lines are recorded and the sounds she makes with no words, and how long each runs
 * (design doc: companions, 配音). Data, {@code data/<namespace>/apoc_companion/voices/<path>.json}, named as her character
 * is ({@link dev.apoc.companion.character.Personas}); {@code tools/audio} writes it with the sounds themselves, so the
 * server knows how long each holds her squad's turn to speak without reading the sounds. A character with none has no
 * voice: her lines show as subtitles only.
 *
 * <pre>{@code
 * {
 *   "lines": {"recruited.1": 209, "ack_follow.quiet.1": 97},   // <event>.<n> or <event>.quiet.<n> of her lines: ticks
 *   "reactions": {"hurt": [9, 16, 22], "fall": [21, 26]}      // a kind of Reactions: each take's ticks, take n from 1
 * }
 * }</pre>
 *
 * The sound of a line is {@code <namespace>:voice.<path>.<event>[.quiet].<n>}, of a reaction {@code
 * <namespace>:voice.<path>.react.<kind>.<n>}, in the client's {@code sounds.json}.
 */
public record VoiceTable(Map<String, Integer> lines, Map<String, List<Integer>> reactions) {
    public static final VoiceTable NONE = new VoiceTable(Map.of(), Map.of());
    public static final Codec<VoiceTable> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.unboundedMap(Codec.STRING, Codec.intRange(1, 2400)).optionalFieldOf("lines", Map.of()).forGetter(VoiceTable::lines),
            Codec.unboundedMap(Codec.STRING, Codec.intRange(1, 2400).listOf()).optionalFieldOf("reactions", Map.of()).forGetter(VoiceTable::reactions)
    ).apply(i, VoiceTable::new));
    public static final CodecJsonLoader<VoiceTable> LOADER = new CodecJsonLoader<>("apoc_companion/voices", CODEC) {};

    /** The voice of the character {@code character}; {@link #NONE} for one without. */
    public static VoiceTable of(ResourceLocation character) {
        return LOADER.get(character).orElse(NONE);
    }

    /** The numbers of {@code event}'s recorded lines (said quietly or aloud), lowest first. */
    public List<Integer> voiced(String event, boolean quiet) {
        String prefix = event + (quiet ? ".quiet." : ".");
        List<Integer> out = new ArrayList<>();
        for (String key : lines.keySet()) {
            if (!key.startsWith(prefix)) continue;
            try {
                out.add(Integer.parseInt(key.substring(prefix.length())));
            } catch (NumberFormatException e) {
                // another event's, whose name begins with this one's
            }
        }
        out.sort(null);
        return out;
    }

    /** How long line {@code n} of {@code event} runs, in ticks; 0 for one not recorded. */
    public int lineTicks(String event, boolean quiet, int n) {
        return lines.getOrDefault(event + (quiet ? ".quiet." : ".") + n, 0);
    }

    /** How many takes the reaction {@code kind} has; 0 for none. */
    public int takes(String kind) {
        return reactions.getOrDefault(kind, List.of()).size();
    }

    /** How long take {@code n} (from 1) of {@code kind} runs, in ticks; 0 for none. */
    public int reactionTicks(String kind, int n) {
        List<Integer> t = reactions.getOrDefault(kind, List.of());
        return n >= 1 && n <= t.size() ? t.get(n - 1) : 0;
    }

    /** The sound of line {@code n} of {@code event}, in the voice of {@code character}. */
    public static ResourceLocation lineSound(ResourceLocation character, String event, boolean quiet, int n) {
        return ResourceLocation.fromNamespaceAndPath(character.getNamespace(), "voice." + character.getPath() + "." + event + (quiet ? ".quiet." : ".") + n);
    }

    /** The sound of take {@code n} of the reaction {@code kind}, in the voice of {@code character}. */
    public static ResourceLocation reactionSound(ResourceLocation character, String kind, int n) {
        return ResourceLocation.fromNamespaceAndPath(character.getNamespace(), "voice." + character.getPath() + ".react." + kind + "." + n);
    }
}

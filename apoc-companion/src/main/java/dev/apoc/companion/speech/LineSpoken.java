package dev.apoc.companion.speech;

import dev.apoc.companion.CompanionEntity;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.Event;

/**
 * A companion said a line, shown now as a subtitle to the players listed: posted on the game bus, on the server, by
 * {@link Speech}. For whoever wants to know what the squad hears (the GameTests listen with it).
 */
public final class LineSpoken extends Event {
    private final CompanionEntity her;
    private final String event, key;
    private final boolean quiet;
    private final int ticks;
    private final long at;
    private final List<ServerPlayer> heard;
    private final java.util.Map<String, net.minecraft.network.chat.Component> fills;
    private final @Nullable ResourceLocation voice;

    public LineSpoken(CompanionEntity her, String event, String key, boolean quiet, int ticks, long at, List<ServerPlayer> heard,
                      java.util.Map<String, net.minecraft.network.chat.Component> fills, @Nullable ResourceLocation voice) {
        this.her = her;
        this.event = event;
        this.key = key;
        this.quiet = quiet;
        this.ticks = ticks;
        this.at = at;
        this.heard = heard;
        this.fills = fills;
        this.voice = voice;
    }

    public CompanionEntity her() {
        return her;
    }

    /** The event she spoke to ({@code ack_move}, {@code rest_chat}, ...), or the translation key of a plain line. */
    public String event() {
        return event;
    }

    /** The translation key of the line. */
    public String key() {
        return key;
    }

    /** Whether it was said quietly (her player sneaks, or holds fire). */
    public boolean quiet() {
        return quiet;
    }

    /** How long it shows, in ticks. */
    public int ticks() {
        return ticks;
    }

    /** When, in game time. */
    public long at() {
        return at;
    }

    /** Who was shown it. */
    public List<ServerPlayer> heard() {
        return heard;
    }

    /** What its placeholders were filled with, by name (without braces). */
    public java.util.Map<String, net.minecraft.network.chat.Component> fills() {
        return fills;
    }

    /** Her recording of it, heard with it (speech.VoiceTable); null for a line shown only. */
    public @Nullable ResourceLocation voice() {
        return voice;
    }
}

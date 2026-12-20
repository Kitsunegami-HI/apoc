package dev.apoc.companion.client.speech;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.speech.ReactionPayload;
import dev.apoc.companion.speech.Reactions;
import dev.apoc.companion.speech.SubtitlePayload;
import dev.apoc.companion.speech.VoiceConfig;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.EntityBoundSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * The companions' voices, heard (design doc: companions, 配音): their recorded lines, with the subtitles, and the sounds
 * they make ({@link Reactions}), from where each stands, on the game's Voice/Speech slider. Client side.
 *
 * <ul>
 *   <li>One voice in the squad at a time, as the subtitles: a line stops the line before it, whoever was saying it.</li>
 *   <li>One mouth each: a sound of hers goes over what she is making only if it is as sure to be heard or surer
 *       ({@link Reactions#BREATH} to {@link Reactions#KNOCKED_OUT}); otherwise it is dropped.</li>
 *   <li>A line she is to say while a sound of hers is heard (a groan, not breathing) waits for it to end, up to
 *       {@link #WAIT_MS}: she groans as she falls, then speaks.</li>
 * </ul>
 */
@EventBusSubscriber(modid = ApocCompanion.MODID, value = Dist.CLIENT)
public final class Voices {
    /** How long a line waits for a sound of hers to end (milliseconds). */
    static final long WAIT_MS = 3000;

    /** What is heard from her now: the sound, how sure, whether a line, until when (milliseconds). */
    record Mouth(SoundInstance sound, int priority, boolean line, long until) {}

    /** A line waiting for a sound of hers to end, until when at most. */
    record Waiting(ResourceLocation sound, int priority, int ticks, long by) {}

    private static final Map<Integer, Mouth> MOUTHS = new HashMap<>();
    private static final Map<Integer, Waiting> WAITING = new HashMap<>();

    private Voices() {}

    /** A line shown: heard as well, if it is recorded and lines are heard. */
    public static void line(SubtitlePayload p) {
        if (p.voice().isEmpty() || !VoiceConfig.lines()) return;
        ResourceLocation sound = ResourceLocation.tryParse(p.voice());
        if (sound == null) return;
        long now = Util.getMillis();
        // One voice in the squad: what anyone else was saying, or waiting to say, stops.
        for (Iterator<Map.Entry<Integer, Mouth>> it = MOUTHS.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Integer, Mouth> e = it.next();
            if (e.getValue().line() && e.getKey() != p.speaker()) {
                stop(e.getValue());
                it.remove();
            }
        }
        WAITING.keySet().removeIf(id -> id != p.speaker());
        Mouth hers = heard(p.speaker(), now);
        if (hers != null && !hers.line() && hers.priority() > Reactions.BREATH) {
            // A groan, a cry: she has her breath back first.
            if (hers.priority() < Reactions.KNOCKED_OUT) WAITING.put(p.speaker(), new Waiting(sound, p.priority(), p.ticks(), now + WAIT_MS));
            return;
        }
        play(p.speaker(), sound, p.priority(), true, p.ticks(), now);
    }

    /** A sound she makes: heard if sounds are, and her mouth is not taken by something surer. "" for falling silent. */
    public static void reaction(ReactionPayload p) {
        long now = Util.getMillis();
        if (p.sound().isEmpty()) {
            hush(p.speaker());
            return;
        }
        if (!VoiceConfig.reactions()) return;
        ResourceLocation sound = ResourceLocation.tryParse(p.sound());
        if (sound == null) return;
        Mouth hers = heard(p.speaker(), now);
        if (hers != null && p.priority() < hers.priority()) return;
        if (p.priority() >= Reactions.KNOCKED_OUT) WAITING.remove(p.speaker());
        play(p.speaker(), sound, p.priority(), false, p.ticks(), now);
    }

    /** What is heard from her now; null for nothing. */
    private static @Nullable Mouth heard(int speaker, long now) {
        Mouth m = MOUTHS.get(speaker);
        if (m == null) return null;
        if (now >= m.until()) {
            MOUTHS.remove(speaker);
            return null;
        }
        return m;
    }

    private static void play(int speaker, ResourceLocation sound, int priority, boolean line, int ticks, long now) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Entity her = mc.level.getEntity(speaker);
        // Not here, or a sound this game's resources do not have (a resource pack without it): not heard.
        if (her == null || mc.getSoundManager().getSoundEvent(sound) == null) return;
        Mouth before = MOUTHS.remove(speaker);
        if (before != null) stop(before);
        SoundInstance s = new EntityBoundSoundInstance(SoundEvent.createVariableRangeEvent(sound), SoundSource.VOICE, 1F, 1F, her, her.getRandom().nextLong());
        mc.getSoundManager().play(s);
        MOUTHS.put(speaker, new Mouth(s, priority, line, now + ticks * 50L));
    }

    /** She falls silent: what she was saying or making stops, and what she was to say is not said. */
    private static void hush(int speaker) {
        Mouth m = MOUTHS.remove(speaker);
        if (m != null) stop(m);
        WAITING.remove(speaker);
    }

    private static void stop(Mouth m) {
        Minecraft.getInstance().getSoundManager().stop(m.sound());
    }

    /** Lines waiting for her breath: said once it is back, or over it when they have waited {@link #WAIT_MS}. */
    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (WAITING.isEmpty()) return;
        long now = Util.getMillis();
        for (Iterator<Map.Entry<Integer, Waiting>> it = WAITING.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Integer, Waiting> e = it.next();
            Waiting w = e.getValue();
            if (heard(e.getKey(), now) != null && now < w.by()) continue;
            it.remove();
            play(e.getKey(), w.sound(), w.priority(), true, w.ticks(), now);
        }
    }

    @SubscribeEvent
    static void left(ClientPlayerNetworkEvent.LoggingOut event) {
        MOUTHS.clear();
        WAITING.clear();
    }

    /** For the scenes: whether a sound of {@code speaker}'s is heard now, and which. */
    public static @Nullable ResourceLocation hearing(int speaker) {
        Mouth m = heard(speaker, Util.getMillis());
        return m == null || !Minecraft.getInstance().getSoundManager().isActive(m.sound()) ? null : m.sound().getLocation();
    }
}

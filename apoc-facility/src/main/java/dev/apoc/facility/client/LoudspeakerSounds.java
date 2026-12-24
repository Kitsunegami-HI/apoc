package dev.apoc.facility.client;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.broadcast.OnAir;
import dev.apoc.facility.broadcast.Speakers;
import dev.apoc.facility.mixin.client.ChannelAccessor;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.sound.PlaySoundSourceEvent;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.AL11;

/**
 * What the towns' loudspeakers say ({@link OnAir}), out of those round the player: each a little later than the one before it,
 * so that the same words come from everywhere and into each other. One comes in as he walks up to it, in the middle of what is
 * said, and one whose pole is brought down is silent.
 */
@EventBusSubscriber(modid = ApocFacility.MODID, value = Dist.CLIENT)
public final class LoudspeakerSounds {
    /** Ticks between two looks for poles. */
    private static final int LOOK = 10;
    private static final List<Station> ON = new ArrayList<>();

    private LoudspeakerSounds() {}

    public static void hear(OnAir told) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        // What the town heard until now is over.
        ON.removeIf(s -> {
            if (s.level == level && !s.told.centre().equals(told.centre())) return false;
            s.over();
            return true;
        });
        ON.add(new Station(level, told));
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (ON.isEmpty() || Minecraft.getInstance().isPaused()) return;
        ClientLevel level = Minecraft.getInstance().level;
        ON.removeIf(s -> {
            if (s.level == level && s.tick()) return false;
            s.over();
            return true;
        });
    }

    /** On the sound engine's thread, as a file begins to play: some begin in the middle. */
    @SubscribeEvent
    static void plays(PlaySoundSourceEvent event) {
        if (!(event.getSound() instanceof LoudspeakerSound sound) || sound.from <= 0) return;
        AL10.alSourcef(((ChannelAccessor) event.getChannel()).apoc_facility$source(), AL11.AL_SEC_OFFSET, sound.from);
        // Whatever it did not like is not for the game to find.
        AL10.alGetError();
    }

    /** One town's. */
    private static final class Station {
        private final ClientLevel level;
        private final OnAir told;
        private final SoundManager sounds = Minecraft.getInstance().getSoundManager();
        private final Map<BlockPos, List<LoudspeakerSound>> voices = new HashMap<>();
        private final List<LoudspeakerSound> unheard;
        private List<Speakers.Speaker> round = List.of();
        private int age, looked;

        Station(ClientLevel level, OnAir told) {
            this.level = level;
            this.told = told;
            age = told.age();
            unheard = List.of(LoudspeakerSound.unheard(told.sound(), false), LoudspeakerSound.unheard(told.sound(), true));
            unheard.forEach(sounds::play);
        }

        /** Whether it goes on. */
        boolean tick() {
            if (looked++ % LOOK == 0) look();
            // Read by now, or never: they have done their work.
            if (age == 0) unheard.forEach(sounds::stop);
            for (Speakers.Speaker one : round) {
                int in = age - Speakers.late(one.at(), told.centre(), told.radius());
                if (in < 0 || in >= told.ticks() || voices.containsKey(one.at())) continue;
                // A tick or two late is no matter, and the file's start is better than its second sample.
                float from = in <= 2 ? 0 : in / 20f;
                List<LoudspeakerSound> both = List.of(LoudspeakerSound.of(told.sound(), one, false, from), LoudspeakerSound.of(told.sound(), one, true, from));
                both.forEach(sounds::play);
                voices.put(one.at(), both);
            }
            return ++age < told.ticks() + 40;
        }

        /** Which of them are heard now. One that is stays, though another has come as near: only the farthest give way. */
        private void look() {
            Vec3 ear = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
            List<Speakers.Speaker> all = Speakers.round(level, ear, told.centre(), told.radius());
            List<Speakers.Speaker> keep = new ArrayList<>(all.stream().limit(Speakers.MOST + 2).filter(s -> voices.containsKey(s.at())).limit(Speakers.MOST).toList());
            for (Speakers.Speaker one : all) if (keep.size() < Speakers.MOST && !keep.contains(one)) keep.add(one);
            round = keep;
            voices.entrySet().removeIf(voice -> {
                if (keep.stream().anyMatch(s -> s.at().equals(voice.getKey()))) return false;
                boolean there = Speakers.speaks(level, voice.getKey());
                voice.getValue().forEach(there ? LoudspeakerSound::go : LoudspeakerSound::end);
                return true;
            });
        }

        void over() {
            unheard.forEach(sounds::stop);
            voices.values().forEach(both -> both.forEach(LoudspeakerSound::go));
        }
    }
}

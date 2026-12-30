package dev.apoc.medical.client;

import dev.apoc.fx.ScreenBlur;
import dev.apoc.fx.client.Malaise;
import dev.apoc.fx.client.ScreenState;
import dev.apoc.fx.client.Timed;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.illness.Symptom;
import dev.apoc.medical.net.BodyState;
import dev.apoc.medical.net.ClientBody;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** The symptoms, pain, and unconsciousness that are seen in how the world looks to the player (apoc-fx's {@link Malaise} and {@link ScreenState}). */
@EventBusSubscriber(modid = ApocMedical.MODID, value = Dist.CLIENT)
public final class SickSight {
    private static boolean medicalBlur;

    private SickSight() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        BodyState body = ClientBody.get();
        Malaise.set(body == null ? Malaise.NONE : of(body));
        float blur = body == null ? 0f : blurStrength(body);
        if (blur > 0) {
            Timed<ScreenBlur> current = ScreenState.blur();
            if (current == null || medicalBlur || current.effect().strength() < blur) {
                ScreenState.blur(ScreenBlur.of(blur, 0, 10, 10));
                medicalBlur = true;
            }
        } else {
            medicalBlur = false;
        }
    }

    /** Dizzy, the view sways; badly, it tilts and doubles as well. */
    public static Malaise of(BodyState.Symptoms symptoms) {
        int dizzy = symptoms.level(Symptom.DIZZINESS);
        return new Malaise(dizzy > 0 ? 1 : 0, dizzy >= Symptom.BAD ? 1 : 0, symptoms.level(Symptom.FEVER) / (float) Symptom.BAD,
                symptoms.level(Symptom.LIGHTS) / (float) Symptom.BAD, symptoms.level(Symptom.COLORLESS) > 0 ? 1 : 0);
    }

    /** Combines illness symptoms with pain sway and severe-pain vertigo (double vision). */
    public static Malaise of(BodyState state) {
        Malaise m = of(state.feel().symptoms());
        float pain = state.pain();
        float sway = pain >= 5f ? 0.9f : pain >= 3f ? 0.55f : pain >= 1f ? 0.25f : 0f;
        sway *= 1 - 0.5f * Math.min(1, state.feel().symptoms().calm());
        float vertigo = pain >= 5f ? 0.65f : 0f;
        return new Malaise(Math.max(m.sway(), sway), Math.max(m.vertigo(), vertigo), m.fever(), m.lights(), m.gray());
    }

    /** Screen blur strength for unconsciousness/fainting or moderate/severe pain. */
    public static float blurStrength(BodyState state) {
        if (state.down().unconscious() || state.down().faintSeconds() > 0) return 0.85f;
        float pain = state.pain();
        return Math.max(state.feel().symptoms().blur(), pain >= 5f ? 0.38f : pain >= 3f ? 0.18f : 0f);
    }
}

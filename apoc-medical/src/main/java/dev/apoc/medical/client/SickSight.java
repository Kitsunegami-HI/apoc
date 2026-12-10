package dev.apoc.medical.client;

import dev.apoc.fx.client.Malaise;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.illness.Symptom;
import dev.apoc.medical.net.BodyState;
import dev.apoc.medical.net.ClientBody;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** The symptoms that are seen, in how the world looks to the player (apoc-fx's {@link Malaise}). */
@EventBusSubscriber(modid = ApocMedical.MODID, value = Dist.CLIENT)
public final class SickSight {
    private SickSight() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        BodyState body = ClientBody.get();
        Malaise.set(body == null ? Malaise.NONE : of(body.feel().symptoms()));
    }

    /** Dizzy, the view sways; badly, it tilts and doubles as well. */
    public static Malaise of(BodyState.Symptoms symptoms) {
        int dizzy = symptoms.level(Symptom.DIZZINESS);
        return new Malaise(dizzy > 0 ? 1 : 0, dizzy >= Symptom.BAD ? 1 : 0, symptoms.level(Symptom.FEVER) / (float) Symptom.BAD,
                symptoms.level(Symptom.LIGHTS) / (float) Symptom.BAD, symptoms.level(Symptom.COLORLESS) > 0 ? 1 : 0);
    }
}

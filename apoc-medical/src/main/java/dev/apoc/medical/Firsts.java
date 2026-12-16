package dev.apoc.medical;

import dev.apoc.lib.data.Milestones;
import dev.apoc.lib.event.DownedEvent;
import dev.apoc.medical.injury.Injuries;
import dev.apoc.medical.injury.Injury;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * The firsts apoc-medical marks with a milestone (#234, the lib's {@link Milestones}), for quests to wait on. Treatment
 * counts for whoever is treated, whoever does it.
 */
@EventBusSubscriber(modid = ApocMedical.MODID)
public final class Firsts {
    /** A bleeding wound stopped for good. */
    public static final ResourceLocation STOP_BLEEDING = id("stop_bleeding");
    /** A fracture splinted or operated on. */
    public static final ResourceLocation SET_BONE = id("set_bone");
    /** Got up from being downed by someone else. */
    public static final ResourceLocation GOT_UP = id("got_up");
    /** Got someone else up. */
    public static final ResourceLocation HELP_UP = id("help_up");
    /** Surgery, with a kit or at a bed. */
    public static final ResourceLocation SURGERY = id("surgery");
    /** An infection ended, and not just held back. */
    public static final ResourceLocation CURE = id("cure");

    private Firsts() {}

    private static ResourceLocation id(String path) {
        return ApocMedical.id("milestone/" + path);
    }

    /** {@code patient}'s {@code injury} was treated, or taken off by treatment. */
    public static void treated(LivingEntity treated, ResourceLocation injury) {
        if (!(treated instanceof ServerPlayer patient)) return;
        Injury def = Injuries.get(injury);
        if (def != null && def.effects().bleed() > 0) Milestones.grant(patient, STOP_BLEEDING);
        if (injury.equals(Injuries.FRACTURE)) Milestones.grant(patient, SET_BONE);
    }

    @SubscribeEvent
    static void gotUp(DownedEvent.Revive event) {
        if (!(event.rescuer() instanceof ServerPlayer rescuer)) return;
        Milestones.grant(rescuer, HELP_UP);
        if (event.entity() instanceof ServerPlayer player) Milestones.grant(player, GOT_UP);
    }
}

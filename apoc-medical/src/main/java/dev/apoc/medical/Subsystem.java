package dev.apoc.medical;

import com.mojang.logging.LogUtils;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import org.slf4j.Logger;

/**
 * The parts of apoc-medical that can be switched off, each on its own, in the server config ({@code [systems]}), and
 * the ones it leaves to another mod that does the same (design doc, medical). Looked up as it is needed, so a switch
 * thrown in the middle of a world takes at once.
 */
@EventBusSubscriber(modid = ApocMedical.MODID)
public enum Subsystem {
    /** Off: one health for the whole body, as vanilla has it. Hurt is taken off and healed from all parts alike. */
    PARTS("parts", "Health by part of the body, and what hurt and disabled parts do. Off: one health, as in vanilla."),
    /** Off: injuries that bleed are neither given nor do anything. */
    BLEEDING("bleeding", "Wounds that bleed, and the scent of blood."),
    /** Off: fractures are neither given nor do anything. */
    FRACTURES("fractures", "Fractures."),
    /** Off: what would down a player kills them. */
    DOWNED("downed", "Going down and being got up, and the lethal wound. Off: dead at once."),
    /** Off: nobody is infected, and whoever was no longer is. */
    INFECTION("infection", "The infection."),
    /** Off: drugs leave no load behind. */
    OVERDOSE("overdose", "Drug load and overdoses."),
    /** Off: nobody falls ill of anything else, and whoever was no longer is. */
    ILLNESS("illness", "Illnesses other than the infection, an overdose, radiation and miasma sickness."),
    /** Off: nobody takes a dose of radiation, and whoever has one no longer does. */
    RADIATION("radiation", "Radiation and the sickness it makes."),
    /** Off: everyone's core temperature stays at 37, and the cold does nothing. */
    TEMPERATURE("temperature", "Body temperature: the cold, and hypothermia."),
    /** Off: nobody breathes in miasma, and whoever has a dose of it no longer does. */
    MIASMA("miasma", "Miasma breathed in, and the sickness it makes.");

    private static final Logger LOG = LogUtils.getLogger();
    private static volatile Set<Subsystem> yielded = Set.of();

    final String key, comment;

    Subsystem(String key, String comment) {
        this.key = key;
        this.comment = comment;
    }

    /** Whether it is at work: switched on, and not left to another mod. */
    public boolean on() {
        return !yields() && MedicalConfig.value(MedicalConfig.SYSTEMS.get(this));
    }

    /** Whether it is left to another mod. */
    public boolean yields() {
        return yielded.contains(this);
    }

    /** For GameTests: as if another mod did it. */
    public static void yielding(Subsystem system, Runnable body) {
        Set<Subsystem> was = yielded;
        yielded = EnumSet.of(system);
        try {
            body.run();
        } finally {
            yielded = was;
        }
    }

    /** Server configs are loaded by now. */
    @SubscribeEvent
    static void starting(ServerAboutToStartEvent event) {
        List<? extends String> found = MedicalConfig.value(MedicalConfig.DOWNED_MODS).stream().filter(ModList.get()::isLoaded).toList();
        yielded = found.isEmpty() ? Set.of() : EnumSet.of(DOWNED);
        if (!found.isEmpty()) LOG.info("{} downs players: apoc-medical leaves going down, rescues and the lethal wound to it", found);
    }
}

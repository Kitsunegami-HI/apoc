package dev.apoc.companion.hub;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.character.Persona;
import dev.apoc.companion.character.Personas;
import dev.apoc.companion.recruit.Hires;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * Who a companion is, as the hires name her ({@link Hires.Hire#who}: her character's id under {@code apoc_companion:},
 * {@code senryou} for 千两): her name and her specialty, from her character's data ({@link Personas}), as the squad brain
 * reads them. On the server, where the data is; the screen is sent her specialty ({@link HubView.Mate#specialty}).
 */
public final class Who {
    private Who() {}

    public static Component name(Hires.Hire hire) {
        return dev.apoc.companion.character.Reserves.is(hire.who())
                ? dev.apoc.companion.character.Reserves.name(hire.who(), hire.companion()) : name(hire.who());
    }

    public static Component name(String who) {
        Persona p = persona(who);
        return p != null ? Component.translatable(p.name()) : Component.literal(who);
    }

    /** Her specialty's key under {@code apoc_companion.hub.specialty.}; empty for none known. */
    public static Optional<String> specialty(String who) {
        Persona p = persona(who);
        return p == null ? Optional.empty() : Optional.of(p.specialty().getSerializedName());
    }

    /** Her character, if the data has it (千两's stands in for her own when the data is not read). */
    private static @Nullable Persona persona(String who) {
        ResourceLocation id = ResourceLocation.tryBuild(ApocCompanion.MODID, who);
        if (id == null) return null;
        Optional<Persona> p = Personas.LOADER.get(id);
        if (p.isPresent()) return p.get();
        return Hires.SENRYOU.equals(who) ? Persona.DEFAULT : null;
    }
}

package dev.apoc.companion.character;

import dev.apoc.lib.data.CodecJsonLoader;
import net.minecraft.resources.ResourceLocation;

/**
 * The companions' characters ({@code data/<namespace>/apoc_companion/characters/}), read on every data load: who each
 * is, by id ({@link Persona}). On the server, for the squad brain and her lines.
 */
public final class Personas {
    public static final CodecJsonLoader<Persona> LOADER = new CodecJsonLoader<>("apoc_companion/characters", Persona.CODEC) {};

    private Personas() {}

    /** The character {@code id}; {@link Persona#DEFAULT} (千两) for one not in the data. */
    public static Persona of(ResourceLocation id) {
        return LOADER.get(id).orElse(Persona.DEFAULT);
    }
}

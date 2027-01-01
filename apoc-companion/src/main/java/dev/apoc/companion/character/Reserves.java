package dev.apoc.companion.character;

import dev.apoc.companion.ApocCompanion;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** Stable menu order. Only the duty officer has a public post, never one post per player or role. */
public final class Reserves {
    public static final List<Specialty> ROLES = List.of(Specialty.ASSAULT, Specialty.MARKSMAN, Specialty.SUPPORT,
            Specialty.MEDIC, Specialty.BREACHER, Specialty.SCOUT, Specialty.RECLAIMER);
    public static final ResourceLocation DESK = id(Specialty.ASSAULT);
    private static final List<String> ACTORS = ROLES.stream().map(role -> id(role).getPath()).toList();
    private static final String PREFIX = "apoc_companion.reserve.";
    // The random hire UUID is also persisted in Hires when the actual entity is unloaded.
    // Treat this first edition of the name list as immutable, like item ids.
    public static final int NAMES = 160;

    private Reserves() {}

    public static ResourceLocation id(Specialty role) {
        return ApocCompanion.id("reserve_" + role.getSerializedName());
    }

    public static boolean is(String path) {
        return ACTORS.contains(path);
    }

    public static boolean is(ResourceLocation who) {
        return who.getNamespace().equals(ApocCompanion.MODID) && is(who.getPath());
    }

    public static boolean available(Specialty role) {
        return Personas.LOADER.get(id(role)).filter(p -> p.recruit() == Recruitment.RESERVE && p.specialty() == role).isPresent();
    }

    /** Same optional gun pack as the Ark's stock. The starter still works without it. */
    public static String weapon(Specialty role) {
        return switch (role) {
            case ASSAULT -> "tacz:ak47";
            case MARKSMAN -> "tacz:m700";
            case SUPPORT -> "tacz:rpk";
            case MEDIC -> "tacz:hk_mp5a5";
            case BREACHER -> "tacz:m870";
            case SCOUT -> "tacz:hk_mp7a1";
            case RECLAIMER -> "tacz:hk_mp5a5";
        };
    }

    public static Component givenName(UUID uuid) {
        return Component.translatable(PREFIX + "given." + Math.floorMod(uuid.hashCode(), NAMES));
    }

    public static Component name(String path, UUID uuid) {
        return Component.translatable(PREFIX + "name", Component.translatable(PREFIX + "role." + path),
                givenName(uuid));
    }
}

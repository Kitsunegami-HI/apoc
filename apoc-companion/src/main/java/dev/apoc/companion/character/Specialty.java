package dev.apoc.companion.character;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

/**
 * What a companion is good at (design doc: companions, squad AI, 擅长和武器定站位; the lead, 2026-12-18): which jobs she
 * takes first and which part of the formation is hers. Where the gun she holds says otherwise, this decides the part and
 * the gun the point in it.
 */
public enum Specialty implements StringRepresentable {
    /** 突击: first through doors, the corners, the infected that come close; the forward flank. */
    ASSAULT,
    /** 射手: watches far off, shoots their marksmen, covers from high ground; behind and high. */
    MARKSMAN,
    /** 火力: keeps them down, holds the way they come; the flank with the widest field of fire. */
    SUPPORT,
    /** 医疗: helps up and treats; in the middle, close to the player. */
    MEDIC,
    /** 爆破: charges on doors and walls; by the door when stacked, and no part of the formation of her own. */
    BREACHER,
    /** Watches the open flank and gets stranded squadmates to cover. */
    SCOUT,
    /** Salvage surveyor. Searches and repairs equipment, stays near the guarded flank. */
    RECLAIMER;

    public static final Codec<Specialty> CODEC = StringRepresentable.fromEnum(Specialty::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}

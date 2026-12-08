package dev.apoc.mobs.threat;

import com.mojang.serialization.Codec;
import net.minecraft.util.StringRepresentable;

/**
 * What an infected can do beyond walking and clawing, each unlocked from some threat level and drawn when it spawns
 * (design doc, mobs: the ladder; M1 does T0–T35). Shambling, the T0 gait, is the archetype's own and not drawn. When each
 * comes and how likely is data ({@link AbilityLadder}); what each does is code.
 */
public enum Ability implements StringRepresentable {
    /** T0: breaks wooden doors in the way of its target. */
    BREAK_DOORS("break_doors"),
    /** T0: goes to see what made a noise. */
    HEAR("hear"),
    /** T20: breaks glass, planks, fences and barricades in the way too ({@code #apoc:breakable}). */
    BREACH("breach"),
    /** T20: follows others of its kind that are going somewhere. */
    HERD("herd"),
    /** T35: leaps at a target a few blocks off (runners always do). */
    LEAP("leap");

    public static final Codec<Ability> CODEC = StringRepresentable.fromEnum(Ability::values);
    private final String name;

    Ability(String name) {
        this.name = name;
    }

    @Override
    public String getSerializedName() {
        return name;
    }
}

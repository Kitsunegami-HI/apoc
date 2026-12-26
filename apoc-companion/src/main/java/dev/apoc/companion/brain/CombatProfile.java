package dev.apoc.companion.brain;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.character.Specialty;
import dev.apoc.mobs.npc.Marksmanship;
import dev.apoc.mobs.npc.Senses;
import net.minecraft.resources.ResourceLocation;

/**
 * How a companion sees and shoots, as apoc-mobs' data has it for bandits ({@code apoc_mobs/senses},
 * {@code apoc_mobs/marksmanship}), in apoc-companion's own profiles (design doc, the squad AI: 不透视; the squad AI plan, 二
 * and 六): between a gunman's and a veteran's; the marksman sees further and notices sooner, and shoots further and truer;
 * the support's bursts climb less; the assault settles on a target quicker.
 */
public final class CombatProfile {
    public static final ResourceLocation SENSES = ApocCompanion.id("companion"), SENSES_MARKSMAN = ApocCompanion.id("companion_marksman");
    public static final ResourceLocation SENSES_SCOUT = ApocCompanion.id("companion_scout");
    public static final ResourceLocation SHOOTING = ApocCompanion.id("companion"), SHOOTING_MARKSMAN = ApocCompanion.id("companion_marksman"),
            SHOOTING_SUPPORT = ApocCompanion.id("companion_support"), SHOOTING_ASSAULT = ApocCompanion.id("companion_assault");

    private CombatProfile() {}

    public static ResourceLocation sensesId(Specialty specialty) {
        if (specialty == Specialty.SCOUT) return SENSES_SCOUT;
        return specialty == Specialty.MARKSMAN ? SENSES_MARKSMAN : SENSES;
    }

    public static ResourceLocation shootingId(Specialty specialty) {
        return switch (specialty) {
            case MARKSMAN -> SHOOTING_MARKSMAN;
            case SUPPORT -> SHOOTING_SUPPORT;
            case ASSAULT -> SHOOTING_ASSAULT;
            default -> SHOOTING;
        };
    }

    public static Senses senses(Specialty specialty) {
        return Senses.of(sensesId(specialty));
    }

    public static Marksmanship shooting(Specialty specialty) {
        return Marksmanship.of(shootingId(specialty));
    }
}

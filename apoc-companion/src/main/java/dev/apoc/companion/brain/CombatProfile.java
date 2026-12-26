package dev.apoc.companion.brain;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.character.Specialty;
import dev.apoc.mobs.npc.Marksmanship;
import dev.apoc.mobs.npc.Senses;
import net.minecraft.resources.ResourceLocation;

/**
 * How a companion sees and shoots, as apoc-mobs' data has it for bandits ({@code apoc_mobs/senses},
 * {@code apoc_mobs/marksmanship}), in apoc-companion's own profiles (design doc, the squad AI: 不透视; the squad AI plan, 二
 * and 六): between a gunman's and a veteran's; the marksman sees further and notices sooner. How much better one is with a gun
 * is her skill with it ({@code GunSkill}), and what her specialty gives her of that, where she starts ({@code Aptitudes}). The
 * marksman has besides, as a habit whatever her gun, that she aims at the head more, and from further off, and what no skill
 * changes as she always had it: moving targets and fire on her put her off less.
 */
public final class CombatProfile {
    public static final ResourceLocation SENSES = ApocCompanion.id("companion"), SENSES_MARKSMAN = ApocCompanion.id("companion_marksman");
    public static final ResourceLocation SENSES_SCOUT = ApocCompanion.id("companion_scout");
    public static final ResourceLocation SHOOTING = ApocCompanion.id("companion"), SHOOTING_MARKSMAN = ApocCompanion.id("companion_marksman");

    private CombatProfile() {}

    public static ResourceLocation sensesId(Specialty specialty) {
        if (specialty == Specialty.SCOUT) return SENSES_SCOUT;
        return specialty == Specialty.MARKSMAN ? SENSES_MARKSMAN : SENSES;
    }

    public static Senses senses(Specialty specialty) {
        return Senses.of(sensesId(specialty));
    }

    public static Marksmanship shooting(Specialty specialty) {
        return Marksmanship.of(specialty == Specialty.MARKSMAN ? SHOOTING_MARKSMAN : SHOOTING);
    }
}

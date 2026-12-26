package dev.apoc.companion.gametest;

import static dev.apoc.companion.gametest.Squaddies.companion;
import static dev.apoc.companion.gametest.Squaddies.leave;
import static dev.apoc.companion.gametest.Squaddies.player;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.GunSkill;
import dev.apoc.companion.brain.CombatProfile;
import dev.apoc.companion.brain.WeaponClass;
import dev.apoc.companion.character.Specialty;
import dev.apoc.lib.service.Skills;
import dev.apoc.mobs.npc.Marksmanship;
import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** What a companion's skill with a gun is good for (lib's {@code Skills}; {@link TestSkills} answers for apoc-skills). */
@GameTestHolder(ApocCompanion.MODID)
@PrefixGameTestTemplate(false)
public final class SkillGameTests {
    private SkillGameTests() {}

    /** Of one who has practised nothing every number is as the data has it, whatever she is good at; of one who has, those of the gun in her hand. */
    @GameTest(template = Squaddies.FIELD, batch = "skills")
    public static void sheShootsAsWellAsShePractised(GameTestHelper h) {
        ServerPlayer owner = player(h, 20.5, 20.5, 0);
        CompanionEntity her = companion(h, 20.5, 22.5, owner, null, WeaponClass.MG);
        for (Specialty specialty : Specialty.values()) {
            h.assertTrue(GunSkill.with(her, CombatProfile.shooting(specialty)) == CombatProfile.shooting(specialty), specialty + " shoots otherwise than she did");
        }
        h.assertTrue(GunSkill.ticks(her, 60, Skills.RELOAD_TIME) == 60, "unpractised, she reloads in other than it takes");
        TestSkills.level(her, Skills.MACHINE_GUN, 5);
        TestSkills.give(her, Skills.MACHINE_GUN, Skills.SPREAD, 0.7);
        TestSkills.give(her, Skills.MACHINE_GUN, Skills.RELOAD_TIME, 0.9);
        Marksmanship plain = CombatProfile.shooting(Specialty.MEDIC), hers = GunSkill.with(her, plain);
        h.assertTrue(Math.abs(hers.spread() - plain.spread() * 0.7) < 1e-4, "with it her rounds stray " + hers.spread() + "°");
        h.assertTrue(GunSkill.ticks(her, 60, Skills.RELOAD_TIME) == 54, "with it she reloads in " + GunSkill.ticks(her, 60, Skills.RELOAD_TIME) + " ticks of 60");
        her.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, TestWeapons.of(WeaponClass.SMG));
        h.assertTrue(GunSkill.with(her, plain) == plain && GunSkill.ticks(her, 60, Skills.RELOAD_TIME) == 60, "her skill with a machine gun is one with another");
        her.discard();
        leave(owner);
        h.succeed();
    }

    /** Each class of weapon is a skill of its own; a launcher and an empty hand are none. */
    @GameTest(template = Squaddies.FIELD, batch = "skills")
    public static void eachClassIsItsOwn(GameTestHelper h) {
        List<WeaponClass> classes = List.of(WeaponClass.PISTOL, WeaponClass.SMG, WeaponClass.RIFLE, WeaponClass.MARKSMAN, WeaponClass.SHOTGUN, WeaponClass.MG);
        for (int i = 0; i < classes.size(); i++) h.assertTrue(Skills.ALL.get(i).equals(GunSkill.of(TestWeapons.of(classes.get(i)))), classes.get(i) + " is " + GunSkill.of(TestWeapons.of(classes.get(i))));
        h.assertTrue(GunSkill.of(TestWeapons.of(WeaponClass.LAUNCHER)) == null && GunSkill.of(net.minecraft.world.item.ItemStack.EMPTY) == null, "a launcher or nothing is a skill");
        h.succeed();
    }
}

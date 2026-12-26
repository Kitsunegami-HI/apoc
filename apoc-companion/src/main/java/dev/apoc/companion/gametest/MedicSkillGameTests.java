package dev.apoc.companion.gametest;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.recruit.Recruiting;
import dev.apoc.lib.service.MedicalApi;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Companions with apoc-medical and apoc-skills there ({@link CompatTests}): a medic treats a quarter faster than the others, as she always did, now by her skill. */
@GameTestHolder(CompatTests.NAMESPACE)
@PrefixGameTestTemplate(false)
public final class MedicSkillGameTests {
    private MedicSkillGameTests() {}

    @GameTest(template = "gametest/arena", batch = "skills")
    public static void aMedicTreatsAQuarterFaster(GameTestHelper h) {
        RecruitGameTests.noHires(h);
        ServerPlayer owner = RecruitGameTests.player(h, 8.5, 10.5);
        try {
            MedicalApi.get().injure(owner, ResourceLocation.parse("apoc_medical:light_bleed"), 0.5F, null);
            h.assertTrue(Recruiting.enlist(owner, AskGameTests.candidate(h, "kotoba", 8.5, 8.5)).ok(), "she does not join");
            CompanionEntity medic = RecruitGameTests.follower(owner), other = h.spawn(ApocCompanion.COMPANION.get(), 6, 1, 8);
            other.setCharacter(ApocCompanion.id("nekoyashiki"));
            int hers = ticks(h, medic, owner), usual = ticks(h, other, owner);
            h.assertTrue(usual > 0 && hers == Math.round(usual * 0.75), "a medic takes " + hers + " ticks over a bandage, and another " + usual);
            other.discard();
        } finally {
            RecruitGameTests.leave(owner);
            RecruitGameTests.noHires(h);
        }
        h.succeed();
    }

    private static int ticks(GameTestHelper h, CompanionEntity her, ServerPlayer patient) {
        MedicalApi.Use use = MedicalApi.get().plan(her, patient, new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("apoc_medical:bandage"))));
        h.assertTrue(use != null, her.getName().getString() + " would use no bandage on a bleed");
        return use.ticks();
    }
}

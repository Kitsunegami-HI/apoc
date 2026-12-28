package dev.apoc.medical.gametest;

import static dev.apoc.medical.gametest.TestPlayers.leave;
import static dev.apoc.medical.gametest.TestPlayers.survivor;

import dev.apoc.lib.service.MedicalApi;
import dev.apoc.lib.service.Skills;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.drug.Drugs;
import dev.apoc.medical.drug.MedicalItems;
import dev.apoc.medical.drug.Surgery;
import dev.apoc.medical.injury.Injuries;
import dev.apoc.medical.net.BodySync;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** What dressing and surgery are practised by, and what they are good for (lib's {@code Skills}; {@link TestSkills}). */
@GameTestHolder(ApocMedical.MODID)
@PrefixGameTestTemplate(false)
public final class SkillGameTests {
    private static final String EMPTY = "gametest/empty";
    private static final ResourceLocation BANDAGE = ApocMedical.id("bandage"), KIT = ApocMedical.id("surgery_kit");

    private SkillGameTests() {}

    /** One who has dressed many wounds takes less time over any medical item, a player or a companion (a sheep stands in for her). */
    @GameTest(template = EMPTY)
    public static void usesAreQuicker(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        ItemStack bandage = new ItemStack(MedicalItems.BANDAGE.get());
        int plain = Drugs.get(BANDAGE).useTicks();
        h.assertTrue(bandage.getUseDuration(player) == plain, "without the skill it takes " + bandage.getUseDuration(player));
        TestSkills.give(player, Skills.DRESSING, Skills.USE_TIME, 0.75);
        h.assertTrue(bandage.getUseDuration(player) == Math.round(plain * 0.75), "with it " + bandage.getUseDuration(player) + ", of " + plain);

        Bodies.of(player).addWound(Part.LEFT_ARM, Injuries.LIGHT_BLEED, 1);
        Sheep her = h.spawnWithNoFreeWill(EntityType.SHEEP, new Vec3(1.5, 1, 2.5));
        MedicalApi.Use use = MedicalApi.get().plan(her, player, bandage);
        h.assertTrue(use != null && use.ticks() == plain, "hers without the skill: " + use);
        TestSkills.give(her, Skills.DRESSING, Skills.USE_TIME, 0.75);
        use = MedicalApi.get().plan(her, player, bandage);
        h.assertTrue(use != null && use.ticks() == Math.round(plain * 0.75), "hers with it: " + use);
        her.discard();
        leave(player);
        h.succeed();
    }

    /** Seeing to a real hurt is practice, whosever it is; a medicine for no wound, a tourniquet on and off again, is not. */
    @GameTest(template = EMPTY)
    public static void dressingAWoundIsPractice(GameTestHelper h) {
        ServerPlayer player = survivor(h), other = survivor(h);
        Body body = Bodies.of(player), his = Bodies.of(other);
        dressed(h, player, "nothing", 0);
        Drugs.administer(player, player, BANDAGE, Part.LEFT_ARM);
        Drugs.administer(player, player, ApocMedical.id("painkiller"), Part.CHEST);
        dressed(h, player, "a bandage on no wound and a painkiller", 0);
        body.addWound(Part.LEFT_ARM, Injuries.LIGHT_BLEED, 1);
        Drugs.administer(player, player, BANDAGE, Part.LEFT_ARM);
        dressed(h, player, "his own bleed", 1);
        his.addWound(Part.LEFT_LEG, Injuries.FRACTURE, 1);
        Drugs.administer(player, other, ApocMedical.id("splint"), Part.LEFT_LEG);
        dressed(h, player, "another's fracture", 2);
        dressed(h, other, "having it seen to", 0);
        his.addWound(Part.RIGHT_LEG, Injuries.HEAVY_BLEED, 1);
        for (int i = 0; i < 4; i++) Drugs.administer(player, other, ApocMedical.id("tourniquet"), Part.RIGHT_LEG);
        dressed(h, player, "a tourniquet on and off", 2);
        his.set(Part.CHEST, his.max(Part.CHEST) - 5);
        Bodies.apply(other, his);
        Drugs.administer(player, other, ApocMedical.id("field_kit"), Part.CHEST);
        dressed(h, player, "health given back", 3);

        // One not a player, of what she uses herself.
        LivingEntity her = h.spawnWithNoFreeWill(EntityType.SHEEP, new Vec3(1.5, 1, 2.5));
        his.addWound(Part.LEFT_ARM, Injuries.LIGHT_BLEED, 1);
        h.assertTrue(MedicalApi.get().use(her, other, new ItemStack(MedicalItems.BANDAGE.get())), "she used no bandage");
        dressed(h, her, "her bandage", 1);
        her.discard();
        leave(player);
        leave(other);
        h.succeed();
    }

    private static void dressed(GameTestHelper h, LivingEntity who, String with, double times) {
        double is = TestSkills.done(who, Skills.DRESSING);
        h.assertTrue(is == times, "with " + with + ", " + is + " dressed, not " + times);
        h.assertTrue(TestSkills.done(who, Skills.SURGERY) == 0, with + " is surgery");
    }

    /** Off a bed a part operated on loses less of its maximum by one who has operated much; each surgery is practice at that, not at dressing. */
    @GameTest(template = EMPTY)
    public static void surgeryTakesLess(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        for (Part leg : new Part[] {Part.LEFT_LEG, Part.RIGHT_LEG}) {
            boolean skilled = leg == Part.RIGHT_LEG;
            if (skilled) TestSkills.give(player, Skills.SURGERY, Skills.MAX_LOSS, 2 / 3.0);
            body.set(leg, 0);
            float full = body.fullMax(leg);
            h.assertTrue(Drugs.operate(player, player, KIT, leg, Surgery.Site.FIELD) == Drugs.Result.USED, "it did not operate");
            float loss = 1 - body.max(leg) / full;
            h.assertTrue(Math.abs(loss - (skilled ? 0.35F * 2 / 3 : 0.35F)) < 1e-3, (skilled ? "with" : "without") + " the skill it took " + loss);
        }
        h.assertTrue(TestSkills.done(player, Skills.SURGERY) == 2 && TestSkills.done(player, Skills.DRESSING) == 0,
                TestSkills.done(player, Skills.SURGERY) + " surgeries, " + TestSkills.done(player, Skills.DRESSING) + " dressings");
        leave(player);
        h.succeed();
    }

    /** A body tells whether it is near too much of what it has taken, before it shows. */
    @GameTest(template = EMPTY)
    public static void anOverdoseIsSeenComing(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        float mild = (float) (double) MedicalConfig.value(MedicalConfig.LOAD_MILD);
        for (float[] load : new float[][] {{0, 0}, {mild * 0.5F, 0}, {mild * 0.7F, 1}, {mild * 1.5F, 1}}) {
            body.setDrugLoad(load[0]);
            h.assertTrue(BodySync.state(player, body).feel().nearOverdose() == (load[1] == 1), "with " + load[0] + " of " + mild + " it says the other");
        }
        body.setDrugLoad(0);
        leave(player);
        h.succeed();
    }
}

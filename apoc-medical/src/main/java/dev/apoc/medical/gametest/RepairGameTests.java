package dev.apoc.medical.gametest;

import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.injury.Injuries;
import dev.apoc.medical.injury.Repair;
import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(ApocMedical.MODID)
@PrefixGameTestTemplate(false)
public final class RepairGameTests {
    private static final String EMPTY = "gametest/empty";

    @GameTest(template = EMPTY)
    public static void craftDrinkAndInterrupt(GameTestHelper h) {
        var level = h.getLevel();
        var input = CraftingInput.of(2, 2, List.of(new ItemStack(Items.SUGAR), new ItemStack(Items.RED_MUSHROOM),
                new ItemStack(Items.GLASS_BOTTLE), new ItemStack(Items.DANDELION)));
        var recipe = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level).orElseThrow();
        ItemStack potion = recipe.value().assemble(input, level.registryAccess());
        h.assertTrue(potion.is(Items.POTION) && potion.getDescriptionId().equals("item.minecraft.potion.effect.apoc_medical_repair"),
                "wrong potion or missing translation key: " + potion.getDescriptionId());
        var player = TestPlayers.survivor(h);
        Body body = Bodies.of(player);
        body.set(Part.CHEST, 8);
        var burn = body.addWound(Part.LEFT_ARM, Injuries.BURN, .25f);
        var pain = body.addWound(Part.RIGHT_LEG, Injuries.PAIN, .125f);
        Bodies.apply(player, body);
        var empty = potion.finishUsingItem(level, player);
        h.assertTrue(empty.is(Items.GLASS_BOTTLE) && player.getEffect(Repair.EFFECT).getDuration() == 600, "drink");
        // TestPlayers has no network tick. Advance the actual potion through the player tick,
        // and the independent server wound clock explicitly.
        for (int tick = 1; tick <= 120; tick++) {
            player.doTick();
            Injuries.age(body);
            if (tick == 39) h.assertTrue(body.hp(Part.CHEST) == 8 && burn.severity() == .25f, "instant healing");
            if (tick == 40) {
                h.assertTrue(body.hp(Part.CHEST) == 8.75f && burn.severity() == .125f && burn.age() == 40,
                        "first pulse: " + body.hp(Part.CHEST) + " / " + burn + " / " + player.getEffect(Repair.EFFECT));
                h.assertTrue(pain.severity() == .125f && player.getHealth() == body.health(), "two wounds at once or health drift");
            }
            if (tick == 80) {
                h.assertTrue(body.wound(Part.LEFT_ARM, Injuries.BURN) == null && body.hp(Part.CHEST) == 9.5f, "second pulse");
                new ItemStack(Items.MILK_BUCKET).finishUsingItem(level, player);
            }
        }
        h.assertTrue(!player.hasEffect(Repair.EFFECT) && body.hp(Part.CHEST) == 9.5f
                && body.wound(Part.RIGHT_LEG, Injuries.PAIN) == pain, "milk must stop the course only");
        TestPlayers.leave(player);
        h.succeed();
    }

    @GameTest(template = EMPTY)
    public static void repairRespectsSurgeryAndBleeding(GameTestHelper h) {
        var player = TestPlayers.survivor(h);
        Body body = Bodies.of(player);
        body.set(Part.LEFT_LEG, 2);
        body.set(Part.ABDOMEN, 0);
        body.set(Part.CHEST, 1);
        body.setLethal(true);
        body.sever(Part.RIGHT_ARM);
        var stump = body.addWound(Part.RIGHT_ARM, Injuries.HEMORRHAGE, 1);
        var broken = body.addWound(Part.LEFT_LEG, Injuries.FRACTURE, 1);
        var heavy = body.addWound(Part.LEFT_LEG, Injuries.HEAVY_BLEED, 1);
        var minor = body.addWound(Part.HEAD, Injuries.LIGHT_BLEED, .375f);
        var old = body.addWound(Part.LEFT_ARM, Injuries.PAIN, .125f);
        Bodies.apply(player, body);
        var effect = Repair.EFFECT.get();
        int pulses = 0;
        for (int tick = 600; tick > 0; tick--) {
            if (effect.shouldApplyEffectTickThisTick(tick, 0)) {
                effect.applyEffectTick(player, 0);
                pulses++;
            }
        }
        h.assertTrue(pulses == 15 && minor.severity() == 0 && old.severity() == 0
                && body.wound(Part.HEAD, Injuries.LIGHT_BLEED) == null && body.wound(Part.LEFT_ARM, Injuries.PAIN) == null, "minor wounds still present");
        h.assertTrue(heavy.severity() == .5f && !heavy.treated() && broken.severity() == 1, "lost trauma");
        h.assertTrue(body.heavy(Part.LEFT_LEG) && body.hp(Part.LEFT_LEG) == 5 && body.hp(Part.ABDOMEN) == 0, "passed cap");
        h.assertTrue(body.lethal() && body.hp(Part.CHEST) == 1 && body.severed(Part.RIGHT_ARM)
                && stump.severity() == 1, "replaced surgery or cautery");
        TestPlayers.leave(player);
        h.succeed();
    }

    @GameTest(template = EMPTY)
    public static void noRepairWhileDown(GameTestHelper h) {
        var player = TestPlayers.survivor(h);
        Body body = Bodies.of(player);
        body.set(Part.LEFT_ARM, 6);
        var burn = body.addWound(Part.LEFT_ARM, Injuries.BURN, 1);
        body.setDowned(true);
        Bodies.apply(player, body);
        Repair.EFFECT.get().applyEffectTick(player, 0);
        h.assertTrue(body.downed() && burn.severity() == 1 && body.hp(Part.LEFT_ARM) == 6, "revived or healed while down");
        TestPlayers.leave(player);
        h.succeed();
    }
}

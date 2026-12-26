package dev.apoc.medical.gametest;

import static dev.apoc.medical.gametest.TestPlayers.leave;
import static dev.apoc.medical.gametest.TestPlayers.survivor;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.apoc.lib.data.Condition;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.drug.MedicalItems;
import dev.apoc.medical.injury.Injuries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** What a story or a commission can ask of a player's body ({@code InjuryConditions}). */
@GameTestHolder(ApocMedical.MODID)
@PrefixGameTestTemplate(false)
public final class ConditionGameTests {
    private ConditionGameTests() {}

    private static boolean holds(ServerPlayer player, String condition) {
        return Condition.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(condition)).getOrThrow().test(player);
    }

    private static String injured(String injury, String more) {
        return "{\"type\": \"apoc_medical:injured\", \"injury\": \"apoc_medical:" + injury + "\"" + more + "}";
    }

    /** Injured: that injury, on that part if one is said, until it is treated; a splinted fracture is. */
    @GameTest(template = "gametest/empty")
    public static void injuredUntilTreated(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        h.assertFalse(holds(player, injured("fracture", "")), "unhurt, he has a fracture");
        body.addWound(Part.LEFT_LEG, Injuries.FRACTURE, 1);
        h.assertTrue(holds(player, injured("fracture", "")) && holds(player, injured("fracture", ", \"part\": \"left_leg\"")), "his broken leg does not count");
        h.assertFalse(holds(player, injured("fracture", ", \"part\": \"right_leg\"")) || holds(player, injured("light_bleed", "")), "the other leg is broken too, or it bleeds");
        new ItemStack(MedicalItems.SPLINT.get()).finishUsingItem(h.getLevel(), player);
        h.assertTrue(body.wound(Part.LEFT_LEG, Injuries.FRACTURE) != null && !holds(player, injured("fracture", "")), "splinted, it counts still");
        leave(player);
        h.succeed();
    }

    /** Bleeding: as long as blood is lost; not with a tourniquet on, though the wound is there still. */
    @GameTest(template = "gametest/empty")
    public static void bleedingTillItIsHeldBack(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        String bleeding = "{\"type\": \"apoc_medical:bleeding\"}";
        h.assertFalse(holds(player, bleeding), "unhurt, he bleeds");
        Bodies.of(player).addWound(Part.LEFT_ARM, Injuries.HEAVY_BLEED, 1);
        h.assertTrue(holds(player, bleeding), "with a heavy bleed he does not");
        new ItemStack(MedicalItems.TOURNIQUET.get()).finishUsingItem(h.getLevel(), player);
        h.assertFalse(holds(player, bleeding), "with a tourniquet on he bleeds");
        h.assertTrue(holds(player, injured("heavy_bleed", "")), "with a tourniquet on the wound is gone");
        leave(player);
        h.succeed();
    }
}
